package com.alpha10.webserver.infrastructure.engine

import android.content.Context
import com.alpha10.webserver.domain.engine.ServerEngine
import com.alpha10.webserver.domain.model.DatabasePrivilege
import com.alpha10.webserver.domain.model.DatabaseSchemaInfo
import com.alpha10.webserver.domain.model.DatabaseUserInfo
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.domain.model.MySqlSettings
import com.alpha10.webserver.domain.model.SqlExecutionResult
import com.alpha10.webserver.infrastructure.logging.A10Logger
import com.alpha10.webserver.infrastructure.nativebridge.NativeProcessSupervisor
import com.alpha10.webserver.infrastructure.network.PortChecker
import com.alpha10.webserver.infrastructure.storage.A10StorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class MySqlEngine(
    private val context: Context,
    private val storageManager: A10StorageManager,
    private val logger: A10Logger
) : ServerEngine {

    override val engineType: EngineType = EngineType.MYSQL

    private val mutex = Mutex()
    private var currentSettings: MySqlSettings = MySqlSettings()
    private var currentVersion: String? = null
    private var currentPid: Int? = null
    private var lastError: String? = null
    private var currentState: EngineState = EngineState.NOT_INSTALLED

    private val daemonBinary: File
        get() = storageManager.getNativeLibraryFile("liba10_mysqld.so")

    private val clientBinary: File
        get() = storageManager.getNativeLibraryFile("liba10_mysql.so")

    private val dumpBinary: File
        get() = storageManager.getNativeLibraryFile("liba10_mysqldump.so")

    val myCnfFile: File
        get() = File(storageManager.mysqlConfigDir, "my.cnf")

    private val clientCnfFile: File
        get() = File(storageManager.mysqlConfigDir, ".a10_mysql_client.cnf")

    private val pidFile: File
        get() = File(storageManager.mysqlTempDir, "mysqld.pid")

    val socketFile: File
        get() = File(storageManager.mysqlTempDir, "mysql.sock")

    val errorLogFile: File
        get() = File(storageManager.mysqlLogsDir, "mysql-error.log")

    val slowLogFile: File
        get() = File(storageManager.mysqlLogsDir, "mysql-slow.log")

    fun configureSettings(settings: MySqlSettings): Result<Unit> = runCatching {
        require(settings.port in 1024..65535) { "MySQL port must be between 1024 and 65535" }
        currentSettings = settings
        if (storageManager.mysqlConfigDir.exists()) {
            writeMyCnf(overwrite = true)
            refreshClientCnfPortOnly()
        }
    }

    override suspend fun install(): Result<Unit> = mutex.withLock {
        withContext(Dispatchers.IO) {
            currentState = EngineState.INSTALLING
            lastError = null
            runCatching {
                storageManager.ensureDirectoryLayout().getOrThrow()
                val bin = daemonBinary
                if (!bin.exists() || !bin.canExecute()) {
                    error("Native MySQL binary (liba10_mysqld.so) is not present in ${storageManager.nativeLibraryDir.absolutePath}")
                }
                if (!NativeProcessSupervisor.isNativeLibraryLoaded()) {
                    error("JNI core library liba10_core.so failed to load: ${NativeProcessSupervisor.getLoadError()}")
                }

                extractShareAssetsInternal()
                writeMyCnf(overwrite = !myCnfFile.exists())
                sanitizeExistingMyCnfIfNeeded()
                if (!clientCnfFile.exists()) {
                    writeAdminClientCnf("")
                } else {
                    refreshClientCnfPortOnly()
                }

                val verRes = NativeProcessSupervisor.nativeExecSync(
                    executablePath = bin.absolutePath,
                    args = arrayOf("--version"),
                    envVars = buildEnvVars(),
                    workingDir = storageManager.mysqlRuntimeDir.absolutePath
                )
                val verCombined = (verRes.stdout + "\n" + verRes.stderr).trim()
                currentVersion = parseMySqlVersion(verCombined)

                if (!isDataDirectoryInitialized()) {
                    initializeDataDirectoryInternal(savedRootPasswordOrEmpty()).getOrThrow()
                }

                runConfigValidationInternal().getOrThrow()
                currentState = if (isAliveInternal()) EngineState.RUNNING else EngineState.STOPPED
                logger.info("mysql", "MySQL verified (${currentVersion ?: "8.0"}) at ${storageManager.mysqlDataDir.absolutePath}")
            }.onFailure { err ->
                currentState = if (!daemonBinary.exists()) EngineState.NOT_INSTALLED else EngineState.ERROR
                lastError = err.message
                logger.error("mysql", "Install/verification failed: ${err.message}")
            }
        }
    }

    override suspend fun validate(): Result<Unit> = withContext(Dispatchers.IO) {
        runConfigValidationInternal()
    }

    override suspend fun start(): Result<Unit> = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (isAliveInternal()) {
                currentState = EngineState.RUNNING
                return@withContext Result.success(Unit)
            }

            currentState = EngineState.STARTING
            lastError = null

            runCatching {
                storageManager.ensureDirectoryLayout().getOrThrow()
                val bin = daemonBinary
                require(bin.exists() && bin.canExecute()) {
                    "Native MySQL daemon (liba10_mysqld.so) missing from ${bin.absolutePath}"
                }

                extractShareAssetsInternal()
                writeMyCnf(overwrite = !myCnfFile.exists())
                sanitizeExistingMyCnfIfNeeded()
                if (!clientCnfFile.exists()) {
                    writeAdminClientCnf("")
                }

                if (!isDataDirectoryInitialized()) {
                    initializeDataDirectoryInternal(savedRootPasswordOrEmpty()).getOrThrow()
                }

                val bindHost = currentSettings.bindAddress
                if (!PortChecker.isPortAvailable(bindHost, currentSettings.port)) {
                    error("Port ${currentSettings.port} is already in use on $bindHost")
                }

                runConfigValidationInternal().getOrThrow()

                if (pidFile.exists()) pidFile.delete()
                if (socketFile.exists()) socketFile.delete()

                val stdoutLog = File(storageManager.getLogDir("mysql"), "stdout.log")
                val stderrLog = File(storageManager.getLogDir("mysql"), "stderr.log")

                val spawnedPid = NativeProcessSupervisor.nativeSpawnDaemon(
                    executablePath = bin.absolutePath,
                    args = arrayOf("--defaults-file=${myCnfFile.absolutePath}"),
                    envVars = buildEnvVars(),
                    workingDir = storageManager.mysqlRuntimeDir.absolutePath,
                    stdoutLogPath = stdoutLog.absolutePath,
                    stderrLogPath = stderrLog.absolutePath
                )

                if (spawnedPid <= 0) {
                    error("Failed to spawn MySQL daemon (errno=${-spawnedPid})")
                }

                currentPid = spawnedPid
                var ready = false
                for (attempt in 0 until 24) {
                    delay(250)
                    if (!NativeProcessSupervisor.nativeIsProcessAlive(spawnedPid)) {
                        currentPid = null
                        val errDetail = readCombinedStartupError(stderrLog)
                        error("MySQL exited immediately after launch. $errDetail")
                    }
                    if (socketFile.exists() || attempt >= 5) {
                        val ping = runClientSqlRaw("SELECT 1;", null)
                        if (ping.isSuccess) {
                            ready = true
                            break
                        }
                    }
                }

                if (!ready && !NativeProcessSupervisor.nativeIsProcessAlive(spawnedPid)) {
                    currentPid = null
                    error("MySQL failed to become ready. ${readCombinedStartupError(stderrLog)}")
                }

                currentState = EngineState.RUNNING
                logger.info("mysql", "MySQL 8.0 started (PID=$spawnedPid) on ${currentSettings.bindAddress}:${currentSettings.port}")
            }.onFailure { err ->
                currentPid = null
                currentState = EngineState.ERROR
                lastError = err.message
                logger.error("mysql", "Start failed: ${err.message}")
            }
        }
    }

    override suspend fun stop(): Result<Unit> = mutex.withLock {
        withContext(Dispatchers.IO) {
            currentState = EngineState.STOPPING
            runCatching {
                val pid = resolveActivePid()
                if (pid != null && pid > 0) {
                    if (isAliveInternal()) {
                        runCatching { runClientSqlRaw("SHUTDOWN;", null) }
                    }
                    val rc = NativeProcessSupervisor.nativeTerminateProcess(pid, 6000)
                    if (rc != 0) {
                        error("Failed to terminate MySQL PID=$pid (rc=$rc)")
                    }
                }
                if (pidFile.exists()) pidFile.delete()
                if (socketFile.exists()) socketFile.delete()
                currentPid = null
                currentState = if (daemonBinary.exists()) EngineState.STOPPED else EngineState.NOT_INSTALLED
                lastError = null
                logger.info("mysql", "MySQL stopped cleanly")
            }.onFailure { err ->
                currentState = EngineState.ERROR
                lastError = err.message
                logger.error("mysql", "Stop failed: ${err.message}")
            }
        }
    }

    override suspend fun restart(): Result<Unit> {
        val stopRes = stop()
        if (stopRes.isFailure) return stopRes
        return start()
    }

    override suspend fun getStatus(): EngineStatus = mutex.withLock {
        val binExists = daemonBinary.exists() && daemonBinary.canExecute()
        val alive = isAliveInternal()

        val computedState = when {
            !binExists -> EngineState.NOT_INSTALLED
            alive -> EngineState.RUNNING
            currentState == EngineState.RUNNING && !alive -> {
                currentPid = null
                lastError = "MySQL process terminated unexpectedly"
                EngineState.ERROR
            }
            currentState == EngineState.NOT_INSTALLED && binExists -> EngineState.STOPPED
            else -> currentState
        }
        currentState = computedState

        EngineStatus(
            type = engineType,
            state = computedState,
            pid = if (alive) currentPid else null,
            port = currentSettings.port,
            version = currentVersion,
            bindAddress = currentSettings.bindAddress,
            isSupportedInCurrentBuild = binExists,
            errorMessage = lastError
        )
    }

    suspend fun listDatabases(): Result<List<DatabaseSchemaInfo>> = withContext(Dispatchers.IO) {
        val sql = """
            SELECT
                s.SCHEMA_NAME,
                s.DEFAULT_CHARACTER_SET_NAME,
                s.DEFAULT_COLLATION_NAME,
                COALESCE(COUNT(t.TABLE_NAME), 0) AS table_count,
                COALESCE(SUM(COALESCE(t.DATA_LENGTH, 0) + COALESCE(t.INDEX_LENGTH, 0)), 0) AS size_bytes
            FROM information_schema.SCHEMATA s
            LEFT JOIN information_schema.TABLES t ON t.TABLE_SCHEMA = s.SCHEMA_NAME
            GROUP BY s.SCHEMA_NAME, s.DEFAULT_CHARACTER_SET_NAME, s.DEFAULT_COLLATION_NAME
            ORDER BY s.SCHEMA_NAME;
        """.trimIndent()

        executeSql(sql).map { res ->
            res.rows.mapNotNull { row ->
                val name = row.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                DatabaseSchemaInfo(
                    name = name,
                    charset = row.getOrNull(1) ?: "utf8mb4",
                    collation = row.getOrNull(2) ?: "utf8mb4_0900_ai_ci",
                    tablesCount = row.getOrNull(3)?.toIntOrNull() ?: 0,
                    sizeBytes = row.getOrNull(4)?.toLongOrNull() ?: 0L,
                    isSystemDatabase = name.lowercase(Locale.US) in MariaDbInputValidator.systemDatabases
                )
            }
        }
    }

    suspend fun createDatabase(
        name: String,
        charset: String = currentSettings.charset,
        collation: String = currentSettings.collation
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val sql = MySqlConfigGenerator.buildCreateDatabaseSql(name, charset, collation)
            runClientSqlRaw(sql, null).getOrThrow()
            logger.info("mysql", "Created MySQL database '${name.trim()}'")
        }
    }

    suspend fun dropDatabase(name: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val sql = MySqlConfigGenerator.buildDropDatabaseSql(name)
            runClientSqlRaw(sql, null).getOrThrow()
            logger.warning("mysql", "Dropped MySQL database '${name.trim()}'")
        }
    }

    suspend fun listTables(databaseName: String): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val sql = MySqlConfigGenerator.buildListTablesSql(databaseName)
            val res = executeSql(sql, databaseName).getOrThrow()
            res.rows.mapNotNull { it.firstOrNull()?.takeIf { name -> name.isNotBlank() } }
        }
    }

    suspend fun listUsers(): Result<List<DatabaseUserInfo>> = withContext(Dispatchers.IO) {
        val sql = "SELECT User, Host, plugin FROM mysql.user ORDER BY User, Host;"
        executeSql(sql).map { res ->
            res.rows.mapNotNull { row ->
                val user = row.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val host = row.getOrNull(1) ?: "localhost"
                val plugin = row.getOrNull(2).orEmpty()
                val protected = user.lowercase(Locale.US) in MariaDbInputValidator.mysqlProtectedUsers
                DatabaseUserInfo(
                    username = user,
                    host = host,
                    privilegesSummary = if (user == "root") "SUPER / ALL ($plugin)" else plugin.ifBlank { "Configured" },
                    isProtectedAccount = protected
                )
            }
        }
    }

    suspend fun createUser(
        username: String,
        host: String,
        password: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val sql = MySqlConfigGenerator.buildCreateUserSql(username, host, password)
            runClientSqlRaw(sql, null).getOrThrow()
            logger.info("mysql", "Created MySQL user '${username.trim()}'@'${host.trim()}'")
        }
    }

    suspend fun dropUser(username: String, host: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val sql = MySqlConfigGenerator.buildDropUserSql(username, host)
            runClientSqlRaw(sql, null).getOrThrow()
            logger.warning("mysql", "Deleted MySQL user '${username.trim()}'@'${host.trim()}'")
        }
    }

    suspend fun grantPrivileges(
        username: String,
        host: String,
        databaseName: String,
        privilege: DatabasePrivilege
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val sql = MySqlConfigGenerator.buildGrantPrivilegesSql(username, host, databaseName, privilege)
            runClientSqlRaw(sql, null).getOrThrow()
            logger.info("mysql", "Granted ${privilege.label} on $databaseName to '${username.trim()}'@'${host.trim()}'")
        }
    }

    suspend fun revokeAllPrivileges(
        username: String,
        host: String,
        databaseName: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val sql = MySqlConfigGenerator.buildRevokeAllPrivilegesSql(username, host, databaseName)
            runClientSqlRaw(sql, null).getOrThrow()
            logger.info("mysql", "Revoked MySQL privileges on $databaseName from '${username.trim()}'@'${host.trim()}'")
        }
    }

    suspend fun changeRootPassword(newPassword: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(isAliveInternal()) { "Start MySQL server before changing the root password" }
            val sql = MySqlConfigGenerator.buildChangeRootPasswordSql(newPassword)
            runClientSqlRaw(sql, null).getOrThrow()
            writeAdminClientCnf(newPassword)
            logger.info("mysql", "Updated MySQL root localhost password and client credentials")
        }
    }

    suspend fun executeSql(sql: String, databaseName: String? = null): Result<SqlExecutionResult> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmedSql = sql.trim()
            require(trimmedSql.isNotEmpty()) { "SQL query cannot be empty" }
            val validDb = databaseName?.takeIf { it.isNotBlank() }?.let { MariaDbInputValidator.validateDatabaseName(it) }

            val startNs = System.nanoTime()
            val stdout = runClientSqlRaw(trimmedSql, validDb).getOrThrow()
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

            parseTsvResult(stdout, elapsedMs)
        }
    }

    suspend fun exportDatabaseSql(databaseName: String?, destinationFile: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(isAliveInternal()) { "MySQL server must be running to create a consistent logical SQL dump" }
            val bin = dumpBinary
            require(bin.exists() && bin.canExecute()) {
                "Native mysqldump binary (liba10_mysqldump.so) missing from ${bin.absolutePath}"
            }
            destinationFile.parentFile?.mkdirs()

            val args = mutableListOf(
                "--defaults-extra-file=${clientCnfFile.absolutePath}",
                "--single-transaction",
                "--routines",
                "--triggers",
                "--events",
                "--set-gtid-purged=OFF",
                "--result-file=${destinationFile.absolutePath}"
            )
            if (databaseName.isNullOrBlank()) {
                args.add("--all-databases")
            } else {
                val validDb = MariaDbInputValidator.validateDatabaseName(databaseName)
                args.add("--databases")
                args.add(validDb)
            }

            val res = NativeProcessSupervisor.nativeExecSync(
                executablePath = bin.absolutePath,
                args = args.toTypedArray(),
                envVars = emptyArray(),
                workingDir = storageManager.mysqlRuntimeDir.absolutePath
            )
            if (res.exitCode != 0) {
                if (destinationFile.exists() && destinationFile.length() == 0L) destinationFile.delete()
                error("mysqldump failed (code=${res.exitCode}): ${(res.stderr + "\n" + res.stdout).trim()}")
            }
            logger.info("mysql", "Exported MySQL SQL dump to ${destinationFile.name} (${destinationFile.length()} bytes)")
            destinationFile
        }
    }

    suspend fun importSqlFile(sqlFile: File, databaseName: String? = null): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(isAliveInternal()) { "Start MySQL server before importing a .sql file" }
            require(sqlFile.exists() && sqlFile.isFile) { "SQL file not found: ${sqlFile.name}" }
            require(sqlFile.length() <= 100L * 1024L * 1024L) { "SQL import file exceeds 100 MB limit" }

            val bin = clientBinary
            require(bin.exists() && bin.canExecute()) {
                "Native mysql client binary (liba10_mysql.so) missing"
            }

            val args = mutableListOf(
                "--defaults-extra-file=${clientCnfFile.absolutePath}",
                "--default-character-set=utf8mb4"
            )
            if (!databaseName.isNullOrBlank()) {
                args.add(MariaDbInputValidator.validateDatabaseName(databaseName))
            }

            val res = NativeProcessSupervisor.nativeExecWithIo(
                executablePath = bin.absolutePath,
                args = args.toTypedArray(),
                envVars = emptyArray(),
                workingDir = storageManager.mysqlRuntimeDir.absolutePath,
                stdinFilePath = sqlFile.absolutePath,
                stdoutFilePath = null
            )
            if (res.exitCode != 0) {
                error("MySQL SQL import failed (code=${res.exitCode}): ${(res.stderr + "\n" + res.stdout).trim()}")
            }
            logger.info("mysql", "Imported SQL file ${sqlFile.name}${databaseName?.let { " into $it" } ?: ""}")
        }
    }

    fun listBackupFiles(): List<File> =
        storageManager.mysqlBackupsDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".sql", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()

    fun readErrorLogTail(maxLines: Int = 120): String {
        if (!errorLogFile.exists()) return ""
        return runCatching { errorLogFile.readLines().takeLast(maxLines).joinToString("\n") }.getOrDefault("")
    }

    private fun runClientSqlRaw(sql: String, databaseName: String?): Result<String> = runCatching {
        val bin = clientBinary
        require(bin.exists() && bin.canExecute()) {
            "Native mysql client binary (liba10_mysql.so) missing from ${bin.absolutePath}"
        }
        require(isAliveInternal()) {
            "MySQL server is not running"
        }

        val tempSql = File.createTempFile("a10_mysql_query_", ".sql", storageManager.mysqlTempDir)
        try {
            tempSql.writeText(sql)
            val args = mutableListOf(
                "--defaults-extra-file=${clientCnfFile.absolutePath}",
                "--batch",
                "--raw"
            )
            if (!databaseName.isNullOrBlank()) {
                args.add(MariaDbInputValidator.validateDatabaseName(databaseName))
            }
            val res = NativeProcessSupervisor.nativeExecWithIo(
                executablePath = bin.absolutePath,
                args = args.toTypedArray(),
                envVars = emptyArray(),
                workingDir = storageManager.mysqlRuntimeDir.absolutePath,
                stdinFilePath = tempSql.absolutePath,
                stdoutFilePath = null
            )
            if (res.exitCode != 0) {
                error((res.stderr.ifBlank { res.stdout }).trim().ifBlank { "MySQL client exited with code ${res.exitCode}" })
            }
            res.stdout
        } finally {
            tempSql.delete()
        }
    }

    private fun initializeDataDirectoryInternal(rootPassword: String): Result<Unit> = runCatching {
        storageManager.ensureDirectoryLayout().getOrThrow()
        extractShareAssetsInternal()

        val errmsgFile = File(storageManager.mysqlShareDir, "english/errmsg.sys")
        require(errmsgFile.exists()) {
            "Missing MySQL error messages asset (english/errmsg.sys). Rebuild APK with CI native mysql-share assets."
        }

        // Clean incomplete data-dir files left by an interrupted initialization
        val existingEntries = storageManager.mysqlDataDir.listFiles().orEmpty()
        if (existingEntries.isNotEmpty() && !isDataDirectoryInitialized()) {
            existingEntries.forEach { it.deleteRecursively() }
        }

        val initSqlFile = File(storageManager.mysqlTempDir, "mysql_init_finalize.sql")
        val errorLogOffset = errorLogFile.takeIf { it.exists() }?.length() ?: 0L
        try {
            initSqlFile.writeText(MySqlConfigGenerator.generateInitFinalizeSql(rootPassword))

            val res = NativeProcessSupervisor.nativeExecSync(
                executablePath = daemonBinary.absolutePath,
                args = arrayOf(
                    "--defaults-file=${myCnfFile.absolutePath}",
                    "--initialize-insecure",
                    "--init-file=${initSqlFile.absolutePath}"
                ),
                envVars = buildEnvVars(),
                workingDir = storageManager.mysqlRuntimeDir.absolutePath
            )
            if (res.exitCode != 0) {
                val detail = formatFailureDetail(res.stderr, res.stdout, errorLogOffset)
                error("MySQL --initialize-insecure failed (code=${res.exitCode}): $detail")
            }
            logger.info("mysql", "Initialized MySQL 8.0 InnoDB data dictionary at ${storageManager.mysqlDataDir.absolutePath}")
        } finally {
            initSqlFile.delete()
        }
    }

    private fun extractShareAssetsInternal() {
        val assetPaths = listOf(
            "english/errmsg.sys"
        )
        for (rel in assetPaths) {
            val dest = File(storageManager.mysqlShareDir, rel)
            if (dest.exists() && dest.length() > 0L) continue
            dest.parentFile?.mkdirs()
            runCatching {
                context.assets.open("mysql/$rel").use { input ->
                    dest.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }
        }
    }

    private fun runConfigValidationInternal(): Result<Unit> = runCatching {
        val bin = daemonBinary
        require(bin.exists() && bin.canExecute()) {
            "Native MySQL daemon missing from ${bin.absolutePath}"
        }
        require(myCnfFile.exists()) {
            "my.cnf missing at ${myCnfFile.absolutePath}"
        }
        sanitizeExistingMyCnfIfNeeded()
        val errorLogOffset = errorLogFile.takeIf { it.exists() }?.length() ?: 0L
        val res = NativeProcessSupervisor.nativeExecSync(
            executablePath = bin.absolutePath,
            args = arrayOf(
                "--defaults-file=${myCnfFile.absolutePath}",
                "--validate-config"
            ),
            envVars = buildEnvVars(),
            workingDir = storageManager.mysqlRuntimeDir.absolutePath
        )
        if (res.exitCode != 0) {
            val detail = formatFailureDetail(res.stderr, res.stdout, errorLogOffset)
            error("mysqld --validate-config failed (code=${res.exitCode}): $detail")
        }
    }

    private fun writeMyCnf(overwrite: Boolean) {
        if (!overwrite && myCnfFile.exists()) return
        myCnfFile.writeText(
            MySqlConfigGenerator.generateMyCnf(
                baseDir = storageManager.mysqlRuntimeDir,
                dataDir = storageManager.mysqlDataDir,
                tempDir = storageManager.mysqlTempDir,
                shareDir = storageManager.mysqlShareDir,
                socketFile = socketFile,
                pidFile = pidFile,
                errorLogFile = errorLogFile,
                slowLogFile = slowLogFile,
                settings = currentSettings
            )
        )
    }

    private fun writeAdminClientCnf(rootPassword: String) {
        clientCnfFile.writeText(
            MySqlConfigGenerator.generateAdminClientDefaultsCnf(
                socketFile = socketFile,
                port = currentSettings.port,
                rootPassword = rootPassword
            )
        )
        if (NativeProcessSupervisor.isNativeLibraryLoaded()) {
            NativeProcessSupervisor.nativeChmod(clientCnfFile.absolutePath, 0b110_000_000) // 0600
        }
    }

    private fun refreshClientCnfPortOnly() {
        val existingPw = savedRootPasswordOrEmpty()
        writeAdminClientCnf(existingPw)
    }

    private fun savedRootPasswordOrEmpty(): String {
        if (!clientCnfFile.exists()) return ""
        val line = runCatching {
            clientCnfFile.readLines().firstOrNull { it.startsWith("password=") }
        }.getOrNull() ?: return ""
        val raw = line.substringAfter("password=").trim()
        if (raw.startsWith("\"") && raw.endsWith("\"") && raw.length >= 2) {
            val inner = raw.substring(1, raw.length - 1)
            return inner
                .replace("\\n", "\n")
                .replace("\\r", "\r")
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
        }
        return raw
    }

    private fun isDataDirectoryInitialized(): Boolean =
        File(storageManager.mysqlDataDir, "mysql.ibd").exists() &&
            File(storageManager.mysqlDataDir, "ibdata1").exists()

    private fun buildEnvVars(): Array<String> = arrayOf(
        "TMPDIR=${storageManager.mysqlTempDir.absolutePath}",
        "TEMP=${storageManager.mysqlTempDir.absolutePath}",
        "HOME=${storageManager.mysqlRuntimeDir.absolutePath}"
    )

    private fun sanitizeExistingMyCnfIfNeeded() {
        if (!myCnfFile.exists()) return
        val lines = runCatching { myCnfFile.readLines() }.getOrNull() ?: return
        val filtered = lines.filterNot { line ->
            val trimmed = line.trim()
            trimmed.startsWith("mysqlx=", ignoreCase = true) ||
                trimmed.startsWith("mysqlx ", ignoreCase = true) && trimmed.contains("=")
        }
        if (filtered.size != lines.size) {
            myCnfFile.writeText(filtered.joinToString("\n") + "\n")
            logger.info("mysql", "Removed unsupported mysqlx option from existing my.cnf")
        }
    }

    private fun readErrorLogSince(offset: Long, fallbackMaxLines: Int = 12): String {
        if (!errorLogFile.exists()) return ""
        return runCatching {
            val len = errorLogFile.length()
            if (len > offset && offset >= 0L) {
                errorLogFile.inputStream().use { input ->
                    if (offset > 0L) input.skip(offset)
                    val delta = input.readBytes().toString(Charsets.UTF_8)
                    val lines = delta.lines().filter { it.isNotBlank() }.takeLast(fallbackMaxLines)
                    if (lines.isNotEmpty()) return@runCatching lines.joinToString("\n")
                }
            }
            errorLogFile.readLines().filter { it.isNotBlank() }.takeLast(fallbackMaxLines).joinToString("\n")
        }.getOrDefault("")
    }

    private fun formatFailureDetail(stderr: String, stdout: String, errorLogOffset: Long): String {
        val processOut = (stderr + "\n" + stdout).trim()
        if (processOut.isNotBlank()) return processOut
        val logOut = readErrorLogSince(errorLogOffset, 12)
        return logOut.ifBlank { "Check mysql-error.log for details." }
    }

    private fun readCombinedStartupError(stderrLog: File): String {
        val errTail = errorLogFile.takeIf { it.exists() }?.readLines()?.takeLast(8)?.joinToString("\n").orEmpty()
        val stdTail = stderrLog.takeIf { it.exists() }?.readText()?.takeLast(400).orEmpty()
        return (errTail.ifBlank { stdTail }).ifBlank { "Check MySQL error log for details." }
    }

    private fun parseMySqlVersion(output: String): String? {
        val verRegex = Regex("Ver\\s+([0-9]+\\.[0-9]+\\.[0-9]+[^,\\s]*)")
        return verRegex.find(output)?.groupValues?.getOrNull(1)
    }

    private fun parseTsvResult(stdout: String, elapsedMs: Long): SqlExecutionResult {
        val lines = stdout.lines().filter { it.isNotEmpty() }
        if (lines.isEmpty()) {
            return SqlExecutionResult(
                columns = emptyList(),
                rows = emptyList(),
                rawOutput = "Statement executed successfully ($elapsedMs ms).",
                executionTimeMs = elapsedMs
            )
        }
        val columns = lines.first().split('\t')
        val rows = lines.drop(1).map { line ->
            val parts = line.split('\t')
            parts.map { cell -> if (cell == "NULL") "NULL" else cell }
        }
        val formattedRaw = buildString {
            appendLine(columns.joinToString(" | "))
            appendLine("-".repeat((columns.sumOf { it.length } + (columns.size - 1) * 3).coerceAtMost(80).coerceAtLeast(12)))
            rows.forEach { r -> appendLine(r.joinToString(" | ")) }
            append("(${rows.size} row(s), ${elapsedMs} ms)")
        }
        return SqlExecutionResult(
            columns = columns,
            rows = rows,
            rawOutput = formattedRaw,
            executionTimeMs = elapsedMs
        )
    }

    private fun resolveActivePid(): Int? {
        currentPid?.let { if (it > 0) return it }
        if (pidFile.exists()) {
            val parsed = pidFile.readText().trim().toIntOrNull()
            if (parsed != null && parsed > 0) {
                currentPid = parsed
                return parsed
            }
        }
        return null
    }

    private fun isAliveInternal(): Boolean {
        if (!NativeProcessSupervisor.isNativeLibraryLoaded()) return false
        val pid = resolveActivePid() ?: return false
        return NativeProcessSupervisor.nativeIsProcessAlive(pid)
    }
}

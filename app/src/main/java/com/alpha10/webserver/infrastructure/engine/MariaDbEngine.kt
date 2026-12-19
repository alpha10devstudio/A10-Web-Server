package com.alpha10.webserver.infrastructure.engine

import android.content.Context
import com.alpha10.webserver.domain.engine.ServerEngine
import com.alpha10.webserver.domain.model.DatabasePrivilege
import com.alpha10.webserver.domain.model.DatabaseSchemaInfo
import com.alpha10.webserver.domain.model.DatabaseUserInfo
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.domain.model.MariaDbSettings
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

class MariaDbEngine(
    private val context: Context,
    private val storageManager: A10StorageManager,
    private val logger: A10Logger
) : ServerEngine {

    override val engineType: EngineType = EngineType.MARIADB

    private val mutex = Mutex()
    private var currentSettings: MariaDbSettings = MariaDbSettings()
    private var currentVersion: String? = null
    private var currentPid: Int? = null
    private var lastError: String? = null
    private var currentState: EngineState = EngineState.NOT_INSTALLED

    private val daemonBinary: File
        get() = storageManager.getNativeLibraryFile("liba10_mariadbd.so")

    private val clientBinary: File
        get() = storageManager.getNativeLibraryFile("liba10_mariadb.so")

    private val dumpBinary: File
        get() = storageManager.getNativeLibraryFile("liba10_mariadb_dump.so")

    val myCnfFile: File
        get() = File(storageManager.mariadbConfigDir, "my.cnf")

    private val clientCnfFile: File
        get() = File(storageManager.mariadbConfigDir, ".a10_client.cnf")

    private val pidFile: File
        get() = File(storageManager.mariadbTempDir, "mysqld.pid")

    val socketFile: File
        get() = File(storageManager.mariadbTempDir, "mysqld.sock")

    val errorLogFile: File
        get() = File(storageManager.mariadbLogsDir, "mariadb-error.log")

    val slowLogFile: File
        get() = File(storageManager.mariadbLogsDir, "mariadb-slow.log")

    private val systemTablesMarkerDir: File
        get() = File(storageManager.mariadbDataDir, "mysql")

    private val initMarkerFile: File
        get() = File(storageManager.mariadbDataDir, ".a10_initialized")

    fun configureSettings(settings: MariaDbSettings): Result<Unit> = runCatching {
        require(settings.port in 1024..65535) { "MariaDB port must be between 1024 and 65535" }
        currentSettings = settings
        if (storageManager.mariadbConfigDir.exists()) {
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
                    error("Native MariaDB binary (liba10_mariadbd.so) is not present in ${storageManager.nativeLibraryDir.absolutePath}")
                }
                if (!NativeProcessSupervisor.isNativeLibraryLoaded()) {
                    error("JNI core library liba10_core.so failed to load: ${NativeProcessSupervisor.getLoadError()}")
                }

                extractShareAssetsInternal()
                writeMyCnf(overwrite = !myCnfFile.exists())
                ensureMyCnfCompatibility()
                if (!clientCnfFile.exists()) {
                    writeAdminClientCnf("")
                } else {
                    refreshClientCnfPortOnly()
                }

                val verRes = NativeProcessSupervisor.nativeExecSync(
                    executablePath = bin.absolutePath,
                    args = arrayOf("--version"),
                    envVars = buildEnvVars(),
                    workingDir = storageManager.mariadbRuntimeDir.absolutePath
                )
                val verCombined = (verRes.stdout + "\n" + verRes.stderr).trim()
                currentVersion = parseMariaDbVersion(verCombined)

                if (!isDataDirectoryInitialized()) {
                    bootstrapDataDirectoryInternal(savedRootPasswordOrEmpty()).getOrThrow()
                }

                runConfigValidationInternal().getOrThrow()
                currentState = if (isAliveInternal()) EngineState.RUNNING else EngineState.STOPPED
                logger.info("mariadb", "MariaDB verified (${currentVersion ?: "10.11"}) at ${storageManager.mariadbDataDir.absolutePath}")
            }.onFailure { err ->
                currentState = if (!daemonBinary.exists()) EngineState.NOT_INSTALLED else EngineState.ERROR
                lastError = err.message
                logger.error("mariadb", "Install/verification failed: ${err.message}")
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
                    "Native MariaDB daemon (liba10_mariadbd.so) missing from ${bin.absolutePath}"
                }

                extractShareAssetsInternal()
                writeMyCnf(overwrite = !myCnfFile.exists())
                ensureMyCnfCompatibility()
                if (!clientCnfFile.exists()) {
                    writeAdminClientCnf("")
                }

                if (!isDataDirectoryInitialized()) {
                    bootstrapDataDirectoryInternal(savedRootPasswordOrEmpty()).getOrThrow()
                }

                val bindHost = currentSettings.bindAddress
                if (!PortChecker.isPortAvailable(bindHost, currentSettings.port)) {
                    error("Port ${currentSettings.port} is already in use on $bindHost")
                }

                runConfigValidationInternal().getOrThrow()

                if (pidFile.exists()) pidFile.delete()
                if (socketFile.exists()) socketFile.delete()

                val stdoutLog = File(storageManager.getLogDir("mariadb"), "stdout.log")
                val stderrLog = File(storageManager.getLogDir("mariadb"), "stderr.log")

                val spawnedPid = NativeProcessSupervisor.nativeSpawnDaemon(
                    executablePath = bin.absolutePath,
                    args = arrayOf("--defaults-file=${myCnfFile.absolutePath}"),
                    envVars = buildEnvVars(),
                    workingDir = storageManager.mariadbRuntimeDir.absolutePath,
                    stdoutLogPath = stdoutLog.absolutePath,
                    stderrLogPath = stderrLog.absolutePath
                )

                if (spawnedPid <= 0) {
                    error("Failed to spawn MariaDB daemon (errno=${-spawnedPid})")
                }

                currentPid = spawnedPid
                var ready = false
                for (attempt in 0 until 20) {
                    delay(250)
                    if (!NativeProcessSupervisor.nativeIsProcessAlive(spawnedPid)) {
                        currentPid = null
                        val errDetail = readCombinedStartupError(stderrLog)
                        error("MariaDB exited immediately after launch. $errDetail")
                    }
                    if (socketFile.exists() || attempt >= 4) {
                        val ping = runClientSqlRaw("SELECT 1;", null)
                        if (ping.isSuccess) {
                            ready = true
                            break
                        }
                    }
                }

                if (!ready && !NativeProcessSupervisor.nativeIsProcessAlive(spawnedPid)) {
                    currentPid = null
                    error("MariaDB failed to become ready. ${readCombinedStartupError(stderrLog)}")
                }

                currentState = EngineState.RUNNING
                logger.info("mariadb", "MariaDB started (PID=$spawnedPid) on ${currentSettings.bindAddress}:${currentSettings.port}")
            }.onFailure { err ->
                currentPid = null
                currentState = EngineState.ERROR
                lastError = err.message
                logger.error("mariadb", "Start failed: ${err.message}")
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
                    // Allow generous time for InnoDB buffer/undo flush before SIGKILL escalation
                    val rc = NativeProcessSupervisor.nativeTerminateProcess(pid, 6000)
                    if (rc != 0) {
                        error("Failed to terminate MariaDB PID=$pid (rc=$rc)")
                    }
                }
                if (pidFile.exists()) pidFile.delete()
                if (socketFile.exists()) socketFile.delete()
                currentPid = null
                currentState = if (daemonBinary.exists()) EngineState.STOPPED else EngineState.NOT_INSTALLED
                lastError = null
                logger.info("mariadb", "MariaDB stopped cleanly")
            }.onFailure { err ->
                currentState = EngineState.ERROR
                lastError = err.message
                logger.error("mariadb", "Stop failed: ${err.message}")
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
                lastError = "MariaDB process terminated unexpectedly"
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
                    collation = row.getOrNull(2) ?: "utf8mb4_unicode_ci",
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
            val sql = MariaDbConfigGenerator.buildCreateDatabaseSql(name, charset, collation)
            runClientSqlRaw(sql, null).getOrThrow()
            logger.info("mariadb", "Created database '${name.trim()}'")
        }
    }

    suspend fun dropDatabase(name: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val sql = MariaDbConfigGenerator.buildDropDatabaseSql(name)
            runClientSqlRaw(sql, null).getOrThrow()
            logger.warning("mariadb", "Dropped database '${name.trim()}'")
        }
    }

    suspend fun listTables(databaseName: String): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val sql = MariaDbConfigGenerator.buildListTablesSql(databaseName)
            val res = executeSql(sql, databaseName).getOrThrow()
            res.rows.mapNotNull { it.firstOrNull()?.takeIf { name -> name.isNotBlank() } }
        }
    }

    suspend fun listUsers(): Result<List<DatabaseUserInfo>> = withContext(Dispatchers.IO) {
        val sql = "SELECT User, Host FROM mysql.global_priv ORDER BY User, Host;"
        executeSql(sql).map { res ->
            res.rows.mapNotNull { row ->
                val user = row.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val host = row.getOrNull(1) ?: "localhost"
                DatabaseUserInfo(
                    username = user,
                    host = host,
                    privilegesSummary = if (user == "root") "SUPER / ALL PRIVILEGES" else "Configured",
                    isProtectedAccount = user.lowercase(Locale.US) in MariaDbInputValidator.protectedUsers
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
            val sql = MariaDbConfigGenerator.buildCreateUserSql(username, host, password)
            runClientSqlRaw(sql, null).getOrThrow()
            logger.info("mariadb", "Created database user '${username.trim()}'@'${host.trim()}'")
        }
    }

    suspend fun dropUser(username: String, host: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val sql = MariaDbConfigGenerator.buildDropUserSql(username, host)
            runClientSqlRaw(sql, null).getOrThrow()
            logger.warning("mariadb", "Deleted database user '${username.trim()}'@'${host.trim()}'")
        }
    }

    suspend fun grantPrivileges(
        username: String,
        host: String,
        databaseName: String,
        privilege: DatabasePrivilege
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val sql = MariaDbConfigGenerator.buildGrantPrivilegesSql(username, host, databaseName, privilege)
            runClientSqlRaw(sql, null).getOrThrow()
            logger.info("mariadb", "Granted ${privilege.label} on $databaseName to '${username.trim()}'@'${host.trim()}'")
        }
    }

    suspend fun revokeAllPrivileges(
        username: String,
        host: String,
        databaseName: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val sql = MariaDbConfigGenerator.buildRevokeAllPrivilegesSql(username, host, databaseName)
            runClientSqlRaw(sql, null).getOrThrow()
            logger.info("mariadb", "Revoked privileges on $databaseName from '${username.trim()}'@'${host.trim()}'")
        }
    }

    suspend fun changeRootPassword(newPassword: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(isAliveInternal()) { "Start MariaDB server before changing the root password" }
            val sql = MariaDbConfigGenerator.buildChangeRootPasswordSql(newPassword)
            runClientSqlRaw(sql, null).getOrThrow()
            writeAdminClientCnf(newPassword)
            logger.info("mariadb", "Updated MariaDB root localhost password and client credentials")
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
            require(isAliveInternal()) { "MariaDB server must be running to create a consistent logical SQL dump" }
            val bin = dumpBinary
            require(bin.exists() && bin.canExecute()) {
                "Native mariadb-dump binary (liba10_mariadb_dump.so) missing from ${bin.absolutePath}"
            }
            destinationFile.parentFile?.mkdirs()

            val args = mutableListOf(
                "--defaults-extra-file=${clientCnfFile.absolutePath}",
                "--single-transaction",
                "--routines",
                "--triggers",
                "--events",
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
                workingDir = storageManager.mariadbRuntimeDir.absolutePath
            )
            if (res.exitCode != 0) {
                if (destinationFile.exists() && destinationFile.length() == 0L) destinationFile.delete()
                error("mariadb-dump failed (code=${res.exitCode}): ${(res.stderr + "\n" + res.stdout).trim()}")
            }
            logger.info("mariadb", "Exported SQL dump to ${destinationFile.name} (${destinationFile.length()} bytes)")
            destinationFile
        }
    }

    suspend fun importSqlFile(sqlFile: File, databaseName: String? = null): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(isAliveInternal()) { "Start MariaDB server before importing a .sql file" }
            require(sqlFile.exists() && sqlFile.isFile) { "SQL file not found: ${sqlFile.name}" }
            require(sqlFile.length() <= 100L * 1024L * 1024L) { "SQL import file exceeds 100 MB limit" }

            val bin = clientBinary
            require(bin.exists() && bin.canExecute()) {
                "Native mariadb client binary (liba10_mariadb.so) missing"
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
                workingDir = storageManager.mariadbRuntimeDir.absolutePath,
                stdinFilePath = sqlFile.absolutePath,
                stdoutFilePath = null
            )
            if (res.exitCode != 0) {
                error("SQL import failed (code=${res.exitCode}): ${(res.stderr + "\n" + res.stdout).trim()}")
            }
            logger.info("mariadb", "Imported SQL file ${sqlFile.name}${databaseName?.let { " into $it" } ?: ""}")
        }
    }

    fun listBackupFiles(): List<File> =
        storageManager.mariadbBackupsDir.listFiles()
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
            "Native mariadb client binary (liba10_mariadb.so) missing from ${bin.absolutePath}"
        }
        require(isAliveInternal()) {
            "MariaDB server is not running"
        }

        val tempSql = File.createTempFile("a10_query_", ".sql", storageManager.mariadbTempDir)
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
                workingDir = storageManager.mariadbRuntimeDir.absolutePath,
                stdinFilePath = tempSql.absolutePath,
                stdoutFilePath = null
            )
            if (res.exitCode != 0) {
                error((res.stderr.ifBlank { res.stdout }).trim().ifBlank { "MariaDB client exited with code ${res.exitCode}" })
            }
            res.stdout
        } finally {
            tempSql.delete()
        }
    }

    private fun bootstrapDataDirectoryInternal(rootPassword: String): Result<Unit> = runCatching {
        storageManager.ensureDirectoryLayout().getOrThrow()
        extractShareAssetsInternal()

        val sysTables = File(storageManager.mariadbShareDir, "mysql_system_tables.sql")
        val sysData = File(storageManager.mariadbShareDir, "mysql_system_tables_data.sql")
        val perfTables = File(storageManager.mariadbShareDir, "mysql_performance_tables.sql")
        val errmsgFile = File(storageManager.mariadbShareDir, "english/errmsg.sys")

        require(errmsgFile.exists()) {
            "Missing MariaDB error messages asset (english/errmsg.sys). Rebuild APK with CI native mariadb-share assets."
        }
        require(sysTables.exists() && sysData.exists()) {
            "Missing MariaDB bootstrap SQL assets (mysql_system_tables.sql / mysql_system_tables_data.sql)."
        }

        // Clean incomplete data-dir files left by an interrupted/failed bootstrap
        val existingEntries = storageManager.mariadbDataDir.listFiles().orEmpty()
        if (existingEntries.isNotEmpty() && !isDataDirectoryInitialized()) {
            existingEntries.forEach { it.deleteRecursively() }
        }

        val bootstrapSqlFile = File(storageManager.mariadbTempDir, "bootstrap_init.sql")
        val errorLogOffset = errorLogFile.takeIf { it.exists() }?.length() ?: 0L
        try {
            bootstrapSqlFile.writeText(buildString {
                appendLine("CREATE DATABASE IF NOT EXISTS mysql;")
                appendLine("USE mysql;")
                appendLine("SET sql_mode='';")
                appendLine(sysTables.readText())
                appendLine(sysData.readText())
                if (perfTables.exists()) {
                    appendLine(perfTables.readText())
                }
                appendLine(MariaDbConfigGenerator.generateBootstrapFinalizeSql(rootPassword))
            })

            val res = NativeProcessSupervisor.nativeExecWithIo(
                executablePath = daemonBinary.absolutePath,
                args = arrayOf(
                    "--defaults-file=${myCnfFile.absolutePath}",
                    "--bootstrap",
                    "--loose-skip-innodb-buffer-pool-load-at-startup",
                    "--loose-simple-password-check=OFF"
                ),
                envVars = buildEnvVars(),
                workingDir = storageManager.mariadbRuntimeDir.absolutePath,
                stdinFilePath = bootstrapSqlFile.absolutePath,
                stdoutFilePath = null
            )
            if (res.exitCode != 0) {
                val detail = formatFailureDetail(res.stderr, res.stdout, errorLogOffset)
                error("MariaDB bootstrap failed (code=${res.exitCode}): $detail")
            }
            initMarkerFile.writeText("ok\n")
            logger.info("mariadb", "Bootstrapped MariaDB system tables in ${storageManager.mariadbDataDir.absolutePath}")
        } finally {
            bootstrapSqlFile.delete()
        }
    }

    private fun extractShareAssetsInternal() {
        val assetPaths = listOf(
            "english/errmsg.sys",
            "mysql_system_tables.sql",
            "mysql_system_tables_data.sql",
            "mysql_performance_tables.sql",
            "maria_add_gis_sp_bootstrap.sql"
        )
        for (rel in assetPaths) {
            val dest = File(storageManager.mariadbShareDir, rel)
            if (dest.exists() && dest.length() > 0L) continue
            dest.parentFile?.mkdirs()
            runCatching {
                context.assets.open("mariadb/$rel").use { input ->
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
            "Native MariaDB daemon missing from ${bin.absolutePath}"
        }
        require(myCnfFile.exists()) {
            "my.cnf missing at ${myCnfFile.absolutePath}"
        }
        ensureMyCnfCompatibility()
        // MariaDB 10.11 does not support MySQL 8.0's --validate-config flag;
        // --verbose --help parses defaults-file, initializes plugin options, validates all options, and exits 0.
        val helpOutFile = File(storageManager.mariadbTempDir, "mariadb_validate_out.tmp")
        val errorLogOffset = errorLogFile.takeIf { it.exists() }?.length() ?: 0L
        try {
            val res = NativeProcessSupervisor.nativeExecWithIo(
                executablePath = bin.absolutePath,
                args = arrayOf(
                    "--defaults-file=${myCnfFile.absolutePath}",
                    "--verbose",
                    "--help"
                ),
                envVars = buildEnvVars(),
                workingDir = storageManager.mariadbRuntimeDir.absolutePath,
                stdinFilePath = null,
                stdoutFilePath = helpOutFile.absolutePath
            )
            if (res.exitCode != 0) {
                val detail = formatFailureDetail(res.stderr, res.stdout, errorLogOffset)
                error("mariadbd config validation failed (code=${res.exitCode}): $detail")
            }
        } finally {
            helpOutFile.delete()
        }
    }

    private fun writeMyCnf(overwrite: Boolean) {
        if (!overwrite && myCnfFile.exists()) return
        myCnfFile.writeText(
            MariaDbConfigGenerator.generateMyCnf(
                baseDir = storageManager.mariadbRuntimeDir,
                dataDir = storageManager.mariadbDataDir,
                tempDir = storageManager.mariadbTempDir,
                shareDir = storageManager.mariadbShareDir,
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
            MariaDbConfigGenerator.generateAdminClientDefaultsCnf(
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
        initMarkerFile.exists() &&
            systemTablesMarkerDir.isDirectory &&
            (File(systemTablesMarkerDir, "global_priv.frm").exists() ||
                File(systemTablesMarkerDir, "user.frm").exists())

    private fun buildEnvVars(): Array<String> = arrayOf(
        "TMPDIR=${storageManager.mariadbTempDir.absolutePath}",
        "TEMP=${storageManager.mariadbTempDir.absolutePath}",
        "HOME=${storageManager.mariadbRuntimeDir.absolutePath}"
    )

    private fun ensureMyCnfCompatibility() {
        if (!myCnfFile.exists()) return
        val content = runCatching { myCnfFile.readText() }.getOrNull() ?: return
        if (content.contains("simple-password-check", ignoreCase = true) ||
            content.contains("simple_password_check", ignoreCase = true)
        ) {
            return
        }
        val lines = content.lines().toMutableList()
        val sectionIdx = lines.indexOfFirst { it.trim().equals("[mariadbd]", ignoreCase = true) }
        if (sectionIdx >= 0) {
            lines.add(sectionIdx + 1, "loose-simple-password-check=OFF")
        } else {
            lines.add(0, "[mariadbd]")
            lines.add(1, "loose-simple-password-check=OFF")
        }
        myCnfFile.writeText(lines.joinToString("\n").trimEnd() + "\n")
        logger.info("mariadb", "Added loose-simple-password-check=OFF to existing my.cnf")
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
        val logOut = readErrorLogSince(errorLogOffset, 12)
        val combinedLines = (logOut + "\n" + stderr + "\n" + stdout)
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        // Android sandboxes deny MAC address reads, causing a harmless non-fatal line before the real error.
        val meaningful = combinedLines.filterNot {
            it.contains("feedback plugin: failed to retrieve the MAC address", ignoreCase = true)
        }
        val selected = meaningful.ifEmpty { combinedLines }
        return selected.takeLast(12).joinToString("\n").ifBlank { "Check mariadb-error.log for details." }
    }

    private fun readCombinedStartupError(stderrLog: File): String {
        val errTail = errorLogFile.takeIf { it.exists() }?.readLines()?.takeLast(8)?.joinToString("\n").orEmpty()
        val stdTail = stderrLog.takeIf { it.exists() }?.readText()?.takeLast(400).orEmpty()
        return (errTail.ifBlank { stdTail }).ifBlank { "Check MariaDB error log for details." }
    }

    private fun parseMariaDbVersion(output: String): String? {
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

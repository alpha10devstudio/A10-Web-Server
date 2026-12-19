package com.alpha10.webserver.infrastructure.engine

import com.alpha10.webserver.domain.engine.ServerEngine
import com.alpha10.webserver.domain.model.ApacheConfigSettings
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.domain.model.LocalWebsite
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

class ApacheEngine(
    private val storageManager: A10StorageManager,
    private val logger: A10Logger
) : ServerEngine {

    override val engineType: EngineType = EngineType.APACHE

    private val mutex = Mutex()
    private var currentPort: Int = 8080
    private var currentBindHost: String = "127.0.0.1"
    private var currentSettings: ApacheConfigSettings = ApacheConfigSettings()
    private var virtualHosts: List<LocalWebsite> = emptyList()
    private var activeWebsiteFolder: String = "default"
    private var phpSocketFile: File? = null
    private var currentVersion: String? = null
    private var loadedModules: List<String> = emptyList()
    private var currentPid: Int? = null
    private var lastError: String? = null
    private var currentState: EngineState = EngineState.NOT_INSTALLED

    private val binaryFile: File
        get() = storageManager.getNativeLibraryFile("liba10_apache.so")

    val confFile: File
        get() = File(storageManager.apacheConfigDir, "httpd.conf")

    private val mimeFile: File
        get() = File(storageManager.apacheConfigDir, "mime.types")

    val sslCertFile: File
        get() = File(storageManager.apacheSslDir, "server.crt")

    val sslKeyFile: File
        get() = File(storageManager.apacheSslDir, "server.key")

    private val pidFile: File
        get() = File(storageManager.apacheTempDir, "httpd.pid")

    private val accessLogFile: File
        get() = File(storageManager.getLogDir("apache"), "access.log")

    private val errorLogFile: File
        get() = File(storageManager.getLogDir("apache"), "error.log")

    fun hasSslCertificate(): Boolean = sslCertFile.exists() && sslKeyFile.exists()

    fun getVhostFile(folderName: String): File =
        File(storageManager.apacheVhostsDir, "$folderName.conf")

    fun configureEndpoint(port: Int, allowLan: Boolean): Result<Unit> = runCatching {
        require(port in 1024..65535) { "Port must be between 1024 and 65535 on Android" }
        currentPort = port
        currentBindHost = if (allowLan) "0.0.0.0" else "127.0.0.1"
        if (storageManager.apacheConfigDir.exists()) {
            writeConfigs(overwriteConf = true)
        }
    }

    fun configureSettings(settings: ApacheConfigSettings): Result<Unit> = runCatching {
        require(settings.httpsPort in 1024..65535) { "HTTPS port must be between 1024 and 65535" }
        require(settings.httpsPort != currentPort) { "HTTPS port must differ from HTTP port ($currentPort)" }
        currentSettings = settings
        if (storageManager.apacheConfigDir.exists()) {
            writeConfigs(overwriteConf = true)
        }
    }

    fun configureVirtualHosts(
        websites: List<LocalWebsite>,
        activeFolder: String,
        socketFile: File
    ): Result<Unit> = runCatching {
        virtualHosts = websites
        activeWebsiteFolder = activeFolder
        phpSocketFile = socketFile
        storageManager.ensureDirectoryLayout().getOrThrow()
        writeConfigs(overwriteConf = true)
    }

    fun getLoadedModulesSnapshot(): List<String> = loadedModules

    override suspend fun install(): Result<Unit> = mutex.withLock {
        withContext(Dispatchers.IO) {
            currentState = EngineState.INSTALLING
            lastError = null
            runCatching {
                storageManager.ensureDirectoryLayout().getOrThrow()
                val bin = binaryFile
                if (!bin.exists() || !bin.canExecute()) {
                    error("Native Apache binary (liba10_apache.so) is not present in ${storageManager.nativeLibraryDir.absolutePath}")
                }
                if (!NativeProcessSupervisor.isNativeLibraryLoaded()) {
                    error("JNI core library liba10_core.so failed to load: ${NativeProcessSupervisor.getLoadError()}")
                }

                writeConfigs(overwriteConf = !confFile.exists())

                val verRes = NativeProcessSupervisor.nativeExecSync(
                    executablePath = bin.absolutePath,
                    args = arrayOf("-v"),
                    envVars = buildEnvVars(),
                    workingDir = storageManager.apacheRuntimeDir.absolutePath
                )
                val combined = (verRes.stdout + "\n" + verRes.stderr).trim()
                currentVersion = combined.lineSequence()
                    .firstOrNull { it.contains("Server version:", ignoreCase = true) }
                    ?.substringAfter("Server version:", "")
                    ?.trim()
                    ?.ifEmpty { null }

                val modRes = NativeProcessSupervisor.nativeExecSync(
                    executablePath = bin.absolutePath,
                    args = arrayOf(
                        "-M",
                        "-d", storageManager.apacheRuntimeDir.absolutePath,
                        "-f", confFile.absolutePath
                    ),
                    envVars = buildEnvVars(),
                    workingDir = storageManager.apacheRuntimeDir.absolutePath
                )
                if (modRes.exitCode == 0) {
                    loadedModules = (modRes.stdout + "\n" + modRes.stderr)
                        .lineSequence()
                        .map { it.trim() }
                        .filter { it.endsWith("(static)") || it.endsWith("(shared)") }
                        .map { it.substringBefore(" ").trim() }
                        .filter { it.isNotEmpty() }
                        .distinct()
                        .sorted()
                        .toList()
                }

                runConfigTestInternal().getOrThrow()
                currentState = if (isAliveInternal()) EngineState.RUNNING else EngineState.STOPPED
                logger.info("apache", "Apache HTTP Server verified (${currentVersion ?: "httpd 2.4"})")
            }.onFailure { err ->
                currentState = if (!binaryFile.exists()) EngineState.NOT_INSTALLED else EngineState.ERROR
                lastError = err.message
                logger.error("apache", "Install/verification failed: ${err.message}")
            }
        }
    }

    override suspend fun validate(): Result<Unit> = withContext(Dispatchers.IO) {
        runConfigTestInternal()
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
                val bin = binaryFile
                require(bin.exists() && bin.canExecute()) {
                    "Native Apache binary missing from ${bin.absolutePath}"
                }

                if (!confFile.exists() || !mimeFile.exists()) {
                    writeConfigs(overwriteConf = true)
                }

                if (!PortChecker.isPortAvailable(currentBindHost, currentPort)) {
                    error("Port $currentPort is already in use on $currentBindHost")
                }
                if (currentSettings.httpsEnabled && hasSslCertificate() &&
                    !PortChecker.isPortAvailable(currentBindHost, currentSettings.httpsPort)
                ) {
                    error("HTTPS port ${currentSettings.httpsPort} is already in use on $currentBindHost")
                }

                runConfigTestInternal().getOrThrow()

                if (pidFile.exists()) pidFile.delete()

                val stdoutLog = File(storageManager.getLogDir("apache"), "stdout.log")
                val stderrLog = File(storageManager.getLogDir("apache"), "stderr.log")
                val errorLogOffset = errorLogFile.takeIf { it.exists() }?.length() ?: 0L
                val stdoutOffset = stdoutLog.takeIf { it.exists() }?.length() ?: 0L
                val stderrOffset = stderrLog.takeIf { it.exists() }?.length() ?: 0L

                val spawnedPid = NativeProcessSupervisor.nativeSpawnDaemon(
                    executablePath = bin.absolutePath,
                    args = arrayOf(
                        "-d", storageManager.apacheRuntimeDir.absolutePath,
                        "-f", confFile.absolutePath,
                        "-DFOREGROUND"
                    ),
                    envVars = buildEnvVars(),
                    workingDir = storageManager.apacheRuntimeDir.absolutePath,
                    stdoutLogPath = stdoutLog.absolutePath,
                    stderrLogPath = stderrLog.absolutePath
                )

                if (spawnedPid <= 0) {
                    error("Failed to spawn Apache httpd daemon (errno=${-spawnedPid})")
                }

                currentPid = spawnedPid
                delay(450)

                if (!NativeProcessSupervisor.nativeIsProcessAlive(spawnedPid)) {
                    currentPid = null
                    val errDetail = readCombinedStartupError(
                        stderrLog = stderrLog,
                        stdoutLog = stdoutLog,
                        errorLogOffset = errorLogOffset,
                        stderrOffset = stderrOffset,
                        stdoutOffset = stdoutOffset
                    )
                    error("Apache httpd exited immediately after launch. $errDetail")
                }

                currentState = EngineState.RUNNING
                logger.info("apache", "Apache started (PID=$spawnedPid) on http://$currentBindHost:$currentPort")
            }.onFailure { err ->
                currentPid = null
                currentState = EngineState.ERROR
                lastError = err.message
                logger.error("apache", "Start failed: ${err.message}")
            }
        }
    }

    override suspend fun stop(): Result<Unit> = mutex.withLock {
        withContext(Dispatchers.IO) {
            currentState = EngineState.STOPPING
            runCatching {
                val pid = resolveActivePid()
                if (pid != null && pid > 0) {
                    val rc = NativeProcessSupervisor.nativeTerminateProcess(pid, 3500)
                    if (rc != 0) {
                        error("Failed to terminate Apache PID=$pid (rc=$rc)")
                    }
                }
                if (pidFile.exists()) pidFile.delete()
                currentPid = null
                currentState = if (binaryFile.exists()) EngineState.STOPPED else EngineState.NOT_INSTALLED
                lastError = null
                logger.info("apache", "Apache stopped")
            }.onFailure { err ->
                currentState = EngineState.ERROR
                lastError = err.message
                logger.error("apache", "Stop failed: ${err.message}")
            }
        }
    }

    override suspend fun restart(): Result<Unit> {
        val stopRes = stop()
        if (stopRes.isFailure) return stopRes
        return start()
    }

    override suspend fun getStatus(): EngineStatus = mutex.withLock {
        val binExists = binaryFile.exists() && binaryFile.canExecute()
        val alive = isAliveInternal()

        val computedState = when {
            !binExists -> EngineState.NOT_INSTALLED
            alive -> EngineState.RUNNING
            currentState == EngineState.RUNNING && !alive -> {
                currentPid = null
                lastError = "Apache process terminated unexpectedly"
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
            port = currentPort,
            version = currentVersion,
            bindAddress = currentBindHost,
            isSupportedInCurrentBuild = binExists,
            errorMessage = lastError
        )
    }

    private fun runConfigTestInternal(): Result<Unit> = runCatching {
        val bin = binaryFile
        require(bin.exists() && bin.canExecute()) {
            "Native Apache binary missing from ${bin.absolutePath}"
        }
        require(confFile.exists()) {
            "httpd.conf missing at ${confFile.absolutePath}"
        }
        val res = NativeProcessSupervisor.nativeExecSync(
            executablePath = bin.absolutePath,
            args = arrayOf(
                "-t",
                "-d", storageManager.apacheRuntimeDir.absolutePath,
                "-f", confFile.absolutePath
            ),
            envVars = buildEnvVars(),
            workingDir = storageManager.apacheRuntimeDir.absolutePath
        )
        if (res.exitCode != 0) {
            error("httpd -t failed (code=${res.exitCode}): ${(res.stderr + "\n" + res.stdout).trim()}")
        }
    }

    private fun writeConfigs(overwriteConf: Boolean) {
        if (!mimeFile.exists()) {
            mimeFile.writeText(ApacheConfigGenerator.generateMimeTypes())
        }

        val effectiveSites = if (virtualHosts.isNotEmpty()) {
            virtualHosts
        } else {
            listOf(
                LocalWebsite(
                    id = "default",
                    name = "Default Site",
                    folderName = "default",
                    domainName = "localhost",
                    directory = storageManager.defaultWebsiteDir
                )
            )
        }

        val specs = effectiveSites.map { site ->
            val dir = site.directory.takeIf { it.exists() && it.isDirectory }
                ?: storageManager.defaultWebsiteDir
            ApacheVirtualHostSpec(
                folderName = site.folderName,
                domainName = site.domainName.ifBlank {
                    if (site.folderName == "default") "localhost" else "${site.folderName}.localhost"
                },
                documentRoot = dir,
                phpEnabled = site.phpEnabled,
                isActiveRoot = site.folderName == activeWebsiteFolder
            )
        }

        val activeSpec = specs.firstOrNull { it.isActiveRoot } ?: specs.first()
        val orderedSpecs = listOf(activeSpec) + specs.filter { it.folderName != activeSpec.folderName }
        val activeVhostNames = specs.map { "${it.folderName}.conf" }.toSet()

        storageManager.apacheVhostsDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".conf") && it.name !in activeVhostNames }
            ?.forEach { it.delete() }

        val orderedVhostFiles = orderedSpecs.map { spec ->
            val vhostFile = getVhostFile(spec.folderName)
            if (overwriteConf || !vhostFile.exists()) {
                vhostFile.writeText(
                    ApacheConfigGenerator.generateVirtualHostConf(
                        spec = spec,
                        httpPort = currentPort,
                        settings = currentSettings,
                        phpFpmSocket = phpSocketFile
                    )
                )
            }
            vhostFile
        }

        if (overwriteConf || !confFile.exists()) {
            confFile.writeText(
                ApacheConfigGenerator.generateHttpdConf(
                    serverRoot = storageManager.apacheRuntimeDir,
                    tempDir = storageManager.apacheTempDir,
                    locksDir = storageManager.apacheLocksDir,
                    pidFile = pidFile,
                    mimeTypesFile = mimeFile,
                    accessLogFile = accessLogFile,
                    errorLogFile = errorLogFile,
                    listenHost = currentBindHost,
                    port = currentPort,
                    settings = currentSettings,
                    vhostFilesOrdered = orderedVhostFiles,
                    activeDocumentRoot = activeSpec.documentRoot,
                    activePhpEnabled = activeSpec.phpEnabled,
                    phpFpmSocket = phpSocketFile,
                    sslCertFile = sslCertFile,
                    sslKeyFile = sslKeyFile
                )
            )
        }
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

    private fun buildEnvVars(): Array<String> = arrayOf(
        "TMPDIR=${storageManager.apacheTempDir.absolutePath}",
        "TEMP=${storageManager.apacheTempDir.absolutePath}",
        "HOME=${storageManager.apacheRuntimeDir.absolutePath}"
    )

    private fun readFileDeltaOrTail(file: File, offset: Long, maxLines: Int = 10): String {
        if (!file.exists()) return ""
        return runCatching {
            val len = file.length()
            if (len > offset && offset >= 0L) {
                file.inputStream().use { input ->
                    if (offset > 0L) input.skip(offset)
                    val delta = input.readBytes().toString(Charsets.UTF_8)
                    val lines = delta.lines().filter { it.isNotBlank() }.takeLast(maxLines)
                    if (lines.isNotEmpty()) return@runCatching lines.joinToString("\n")
                }
            }
            file.readLines().filter { it.isNotBlank() }.takeLast(maxLines).joinToString("\n")
        }.getOrDefault("")
    }

    private fun readCombinedStartupError(
        stderrLog: File,
        stdoutLog: File,
        errorLogOffset: Long,
        stderrOffset: Long,
        stdoutOffset: Long
    ): String {
        val errorTail = readFileDeltaOrTail(errorLogFile, errorLogOffset, 10)
        val stderrTail = readFileDeltaOrTail(stderrLog, stderrOffset, 8)
        val stdoutTail = readFileDeltaOrTail(stdoutLog, stdoutOffset, 6)
        val combined = listOf(errorTail, stderrTail, stdoutTail)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString("\n")
        return combined.ifBlank { "Check apache error.log for details." }
    }

    private fun isAliveInternal(): Boolean {
        if (!NativeProcessSupervisor.isNativeLibraryLoaded()) return false
        val pid = resolveActivePid() ?: return false
        return NativeProcessSupervisor.nativeIsProcessAlive(pid)
    }
}

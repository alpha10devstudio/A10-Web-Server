package com.alpha10.webserver.infrastructure.engine

import com.alpha10.webserver.domain.engine.ServerEngine
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType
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

class NginxEngine(
    private val storageManager: A10StorageManager,
    private val logger: A10Logger
) : ServerEngine {

    override val engineType: EngineType = EngineType.NGINX

    private val mutex = Mutex()
    private var currentPort: Int = 8080
    private var currentBindHost: String = "127.0.0.1"
    private var activeWebsiteFolder: String = "default"
    private var phpEnabledForActiveSite: Boolean = false
    private var phpSocketFile: File? = null
    private var currentVersion: String? = null
    private var currentPid: Int? = null
    private var lastError: String? = null
    private var currentState: EngineState = EngineState.NOT_INSTALLED

    private val binaryFile: File
        get() = storageManager.getNativeLibraryFile("liba10_nginx.so")

    private val confFile: File
        get() = File(storageManager.nginxConfigDir, "nginx.conf")

    private val mimeFile: File
        get() = File(storageManager.nginxConfigDir, "mime.types")

    private val fastcgiParamsFile: File
        get() = File(storageManager.nginxConfigDir, "fastcgi_params")

    private val pidFile: File
        get() = File(storageManager.nginxTempDir, "nginx.pid")

    private val accessLogFile: File
        get() = File(storageManager.getLogDir("nginx"), "access.log")

    private val errorLogFile: File
        get() = File(storageManager.getLogDir("nginx"), "error.log")

    fun configureEndpoint(port: Int, allowLan: Boolean): Result<Unit> = runCatching {
        require(port in 1024..65535) { "Port must be between 1024 and 65535 on Android" }
        currentPort = port
        currentBindHost = if (allowLan) "0.0.0.0" else "127.0.0.1"
        if (confFile.exists()) {
            writeDefaultConfigs(overwriteConf = true)
        }
    }

    fun getActiveWebsiteFolder(): String = activeWebsiteFolder

    fun configureDocumentRoot(folderName: String): Result<Unit> = runCatching {
        val cleanName = folderName.trim()
        require(cleanName.isNotEmpty() && !cleanName.contains("..") && !cleanName.contains('/')) {
            "Invalid site folder name"
        }
        val targetDir = File(storageManager.websitesDir, cleanName)
        val canonicalBase = storageManager.websitesDir.canonicalPath
        val canonicalTarget = targetDir.canonicalPath
        require(canonicalTarget.startsWith("$canonicalBase${File.separator}")) {
            "Site directory must reside inside websites root"
        }
        require(targetDir.exists() && targetDir.isDirectory) {
            "Site folder '$cleanName' does not exist"
        }
        activeWebsiteFolder = cleanName
        writeDefaultConfigs(overwriteConf = true)
    }

    fun configurePhpIntegration(enabled: Boolean, socketFile: File): Result<Unit> = runCatching {
        phpEnabledForActiveSite = enabled
        phpSocketFile = socketFile
        storageManager.ensureDirectoryLayout().getOrThrow()
        writeDefaultConfigs(overwriteConf = true)
    }

    override suspend fun install(): Result<Unit> = mutex.withLock {
        withContext(Dispatchers.IO) {
            currentState = EngineState.INSTALLING
            lastError = null
            runCatching {
                storageManager.ensureDirectoryLayout().getOrThrow()

                val bin = binaryFile
                if (!bin.exists() || !bin.canExecute()) {
                    error("Native Nginx binary (liba10_nginx.so) is not present or executable in ${storageManager.nativeLibraryDir.absolutePath}")
                }

                if (!NativeProcessSupervisor.isNativeLibraryLoaded()) {
                    error("JNI core library liba10_core.so failed to load: ${NativeProcessSupervisor.getLoadError()}")
                }

                writeDefaultConfigs(overwriteConf = !confFile.exists())

                val versionResult = NativeProcessSupervisor.nativeExecSync(
                    executablePath = bin.absolutePath,
                    args = arrayOf("-V"),
                    envVars = emptyArray(),
                    workingDir = storageManager.nginxRuntimeDir.absolutePath
                )
                val combined = (versionResult.stdout + "\n" + versionResult.stderr).trim()
                currentVersion = combined.lineSequence()
                    .firstOrNull { it.contains("nginx version", ignoreCase = true) }
                    ?.substringAfter("nginx version:", "")
                    ?.trim()
                    ?.ifEmpty { null }

                val testResult = runConfigTestInternal()
                if (testResult.isFailure) {
                    throw testResult.exceptionOrNull()!!
                }

                currentState = EngineState.STOPPED
                logger.info("nginx", "Nginx runtime verified (${currentVersion ?: "unknown version"}) at ${bin.absolutePath}")
            }.onFailure { err ->
                currentState = if (!binaryFile.exists()) EngineState.NOT_INSTALLED else EngineState.ERROR
                lastError = err.message
                logger.error("nginx", "Install/verification failed: ${err.message}")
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
                    "Native Nginx binary missing from ${bin.absolutePath}"
                }

                if (!confFile.exists() || !mimeFile.exists()) {
                    writeDefaultConfigs(overwriteConf = true)
                }

                if (!PortChecker.isPortAvailable(currentBindHost, currentPort)) {
                    error("Port $currentPort is already in use on $currentBindHost")
                }

                runConfigTestInternal().getOrThrow()

                if (pidFile.exists()) pidFile.delete()

                val stdoutLog = File(storageManager.getLogDir("nginx"), "stdout.log")
                val stderrLog = File(storageManager.getLogDir("nginx"), "stderr.log")

                val spawnedPid = NativeProcessSupervisor.nativeSpawnDaemon(
                    executablePath = bin.absolutePath,
                    args = arrayOf(
                        "-p", storageManager.nginxRuntimeDir.absolutePath,
                        "-e", errorLogFile.absolutePath,
                        "-c", confFile.absolutePath
                    ),
                    envVars = emptyArray(),
                    workingDir = storageManager.nginxRuntimeDir.absolutePath,
                    stdoutLogPath = stdoutLog.absolutePath,
                    stderrLogPath = stderrLog.absolutePath
                )

                if (spawnedPid <= 0) {
                    error("Failed to spawn Nginx process (errno=${-spawnedPid})")
                }

                currentPid = spawnedPid
                delay(350)

                if (!NativeProcessSupervisor.nativeIsProcessAlive(spawnedPid)) {
                    currentPid = null
                    val errDetail = stderrLog.takeIf { it.exists() }?.readText()?.takeLast(500).orEmpty()
                    error("Nginx exited immediately after launch. ${errDetail.ifBlank { "Check error.log for details." }}")
                }

                currentState = EngineState.RUNNING
                logger.info("nginx", "Nginx started (PID=$spawnedPid) on http://$currentBindHost:$currentPort")
            }.onFailure { err ->
                currentPid = null
                currentState = EngineState.ERROR
                lastError = err.message
                logger.error("nginx", "Start failed: ${err.message}")
            }
        }
    }

    override suspend fun stop(): Result<Unit> = mutex.withLock {
        withContext(Dispatchers.IO) {
            currentState = EngineState.STOPPING
            runCatching {
                val pid = resolveActivePid()
                if (pid != null && pid > 0) {
                    val rc = NativeProcessSupervisor.nativeTerminateProcess(pid, 3000)
                    if (rc != 0) {
                        error("Failed to terminate Nginx PID=$pid (rc=$rc)")
                    }
                }
                if (pidFile.exists()) pidFile.delete()
                currentPid = null
                currentState = if (binaryFile.exists()) EngineState.STOPPED else EngineState.NOT_INSTALLED
                lastError = null
                logger.info("nginx", "Nginx stopped")
            }.onFailure { err ->
                currentState = EngineState.ERROR
                lastError = err.message
                logger.error("nginx", "Stop failed: ${err.message}")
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
                lastError = "Nginx process terminated unexpectedly"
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
            "Native Nginx binary missing from ${bin.absolutePath}"
        }
        require(confFile.exists()) {
            "nginx.conf missing at ${confFile.absolutePath}"
        }
        val res = NativeProcessSupervisor.nativeExecSync(
            executablePath = bin.absolutePath,
            args = arrayOf(
                "-t",
                "-p", storageManager.nginxRuntimeDir.absolutePath,
                "-e", errorLogFile.absolutePath,
                "-c", confFile.absolutePath
            ),
            envVars = emptyArray(),
            workingDir = storageManager.nginxRuntimeDir.absolutePath
        )
        if (res.exitCode != 0) {
            error("nginx -t failed (code=${res.exitCode}): ${(res.stderr + "\n" + res.stdout).trim()}")
        }
    }

    private fun writeDefaultConfigs(overwriteConf: Boolean) {
        if (!mimeFile.exists()) {
            mimeFile.writeText(NginxConfigGenerator.generateMimeTypes())
        }
        if (!fastcgiParamsFile.exists()) {
            fastcgiParamsFile.writeText(NginxConfigGenerator.generateFastCgiParams())
        }
        val defaultIndex = File(storageManager.defaultWebsiteDir, "index.html")
        if (!defaultIndex.exists()) {
            defaultIndex.writeText(NginxConfigGenerator.generateDefaultIndexHtml())
        }
        if (overwriteConf || !confFile.exists()) {
            val activeDocRoot = File(storageManager.websitesDir, activeWebsiteFolder).let { candidate ->
                if (candidate.exists() && candidate.isDirectory) candidate else storageManager.defaultWebsiteDir
            }
            val usePhp = phpEnabledForActiveSite && phpSocketFile != null
            confFile.writeText(
                NginxConfigGenerator.generateNginxConf(
                    listenHost = currentBindHost,
                    port = currentPort,
                    documentRoot = activeDocRoot,
                    mimeTypesFile = mimeFile,
                    pidFile = pidFile,
                    accessLogFile = accessLogFile,
                    errorLogFile = errorLogFile,
                    tempRoot = storageManager.nginxTempDir,
                    phpFpmSocket = if (usePhp) phpSocketFile else null,
                    fastcgiParamsFile = if (usePhp) fastcgiParamsFile else null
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

    private fun isAliveInternal(): Boolean {
        if (!NativeProcessSupervisor.isNativeLibraryLoaded()) return false
        val pid = resolveActivePid() ?: return false
        return NativeProcessSupervisor.nativeIsProcessAlive(pid)
    }
}

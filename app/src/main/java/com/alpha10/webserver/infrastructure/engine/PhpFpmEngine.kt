package com.alpha10.webserver.infrastructure.engine

import com.alpha10.webserver.domain.engine.ServerEngine
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.domain.model.PhpIniSettings
import com.alpha10.webserver.infrastructure.logging.A10Logger
import com.alpha10.webserver.infrastructure.nativebridge.NativeProcessSupervisor
import com.alpha10.webserver.infrastructure.storage.A10StorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class PhpFpmEngine(
    private val storageManager: A10StorageManager,
    private val logger: A10Logger
) : ServerEngine {

    override val engineType: EngineType = EngineType.PHP_FPM

    private val mutex = Mutex()
    private var currentSettings = PhpIniSettings()
    private var currentVersion: String? = null
    private var currentPid: Int? = null
    private var lastError: String? = null
    private var currentState: EngineState = EngineState.NOT_INSTALLED

    private val binaryFile: File
        get() = storageManager.getNativeLibraryFile("liba10_php_fpm.so")

    val iniFile: File
        get() = File(storageManager.phpConfigDir, "php.ini")

    val fpmConfFile: File
        get() = File(storageManager.phpConfigDir, "php-fpm.conf")

    val socketFile: File
        get() = File(storageManager.phpTempDir, "php-fpm.sock")

    private val pidFile: File
        get() = File(storageManager.phpTempDir, "php-fpm.pid")

    private val fpmErrorLogFile: File
        get() = File(storageManager.getLogDir("php"), "php-fpm-error.log")

    private val poolErrorLogFile: File
        get() = File(storageManager.getLogDir("php"), "php-error.log")

    private val opcacheSoFile: File
        get() = storageManager.getNativeLibraryFile("liba10_opcache.so")

    fun updateIniSettings(settings: PhpIniSettings) {
        currentSettings = settings
        if (storageManager.phpConfigDir.exists()) {
            writeConfigs(overwrite = true)
        }
    }

    override suspend fun install(): Result<Unit> = mutex.withLock {
        withContext(Dispatchers.IO) {
            currentState = EngineState.INSTALLING
            lastError = null
            runCatching {
                storageManager.ensureDirectoryLayout().getOrThrow()

                val bin = binaryFile
                if (!bin.exists() || !bin.canExecute()) {
                    error("Native PHP-FPM binary (liba10_php_fpm.so) is not present in ${storageManager.nativeLibraryDir.absolutePath}")
                }
                if (!NativeProcessSupervisor.isNativeLibraryLoaded()) {
                    error("JNI core library liba10_core.so failed to load: ${NativeProcessSupervisor.getLoadError()}")
                }
                require(socketFile.absolutePath.toByteArray().size < 104) {
                    "Unix socket path exceeds Android 104-byte sun_path limit: ${socketFile.absolutePath}"
                }

                writeConfigs(overwrite = !iniFile.exists() || !fpmConfFile.exists())

                val verRes = NativeProcessSupervisor.nativeExecSync(
                    executablePath = bin.absolutePath,
                    args = arrayOf("-v"),
                    envVars = buildEnvVars(),
                    workingDir = storageManager.phpRuntimeDir.absolutePath
                )
                currentVersion = verRes.stdout.lineSequence()
                    .firstOrNull { it.startsWith("PHP ", ignoreCase = true) }
                    ?.removePrefix("PHP ")
                    ?.substringBefore(" (")
                    ?.trim()
                    ?.ifEmpty { null }

                runConfigTestInternal().getOrThrow()
                currentState = if (isAliveInternal()) EngineState.RUNNING else EngineState.STOPPED
                logger.info("php", "PHP-FPM verified (v${currentVersion ?: "unknown"}) socket=${socketFile.absolutePath}")
            }.onFailure { err ->
                currentState = if (!binaryFile.exists()) EngineState.NOT_INSTALLED else EngineState.ERROR
                lastError = err.message
                logger.error("php", "PHP-FPM verification failed: ${err.message}")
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
                    "Native PHP-FPM binary missing from ${bin.absolutePath}"
                }

                writeConfigs(overwrite = !iniFile.exists() || !fpmConfFile.exists())
                runConfigTestInternal().getOrThrow()

                if (socketFile.exists()) socketFile.delete()
                if (pidFile.exists()) pidFile.delete()

                val stdoutLog = File(storageManager.getLogDir("php"), "fpm-stdout.log")
                val stderrLog = File(storageManager.getLogDir("php"), "fpm-stderr.log")

                val spawnedPid = NativeProcessSupervisor.nativeSpawnDaemon(
                    executablePath = bin.absolutePath,
                    args = arrayOf(
                        "-F",
                        "-y", fpmConfFile.absolutePath,
                        "-c", iniFile.absolutePath
                    ),
                    envVars = buildEnvVars(),
                    workingDir = storageManager.phpRuntimeDir.absolutePath,
                    stdoutLogPath = stdoutLog.absolutePath,
                    stderrLogPath = stderrLog.absolutePath
                )

                if (spawnedPid <= 0) {
                    error("Failed to spawn PHP-FPM daemon (errno=${-spawnedPid})")
                }

                currentPid = spawnedPid
                var waitedMs = 0
                while (waitedMs < 1500 && !socketFile.exists()) {
                    delay(100)
                    waitedMs += 100
                    if (!NativeProcessSupervisor.nativeIsProcessAlive(spawnedPid)) {
                        break
                    }
                }

                if (!NativeProcessSupervisor.nativeIsProcessAlive(spawnedPid)) {
                    currentPid = null
                    val errDetail = stderrLog.takeIf { it.exists() }?.readText()?.takeLast(500).orEmpty()
                    error("PHP-FPM exited immediately after launch. ${errDetail.ifBlank { "Check php-fpm-error.log." }}")
                }

                currentState = EngineState.RUNNING
                logger.info("php", "PHP-FPM started (PID=$spawnedPid) at unix:${socketFile.absolutePath}")
            }.onFailure { err ->
                currentPid = null
                currentState = EngineState.ERROR
                lastError = err.message
                logger.error("php", "PHP-FPM start failed: ${err.message}")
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
                        error("Failed to terminate PHP-FPM PID=$pid (rc=$rc)")
                    }
                }
                if (pidFile.exists()) pidFile.delete()
                if (socketFile.exists()) socketFile.delete()
                currentPid = null
                currentState = if (binaryFile.exists()) EngineState.STOPPED else EngineState.NOT_INSTALLED
                lastError = null
                logger.info("php", "PHP-FPM stopped")
            }.onFailure { err ->
                currentState = EngineState.ERROR
                lastError = err.message
                logger.error("php", "PHP-FPM stop failed: ${err.message}")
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
                lastError = "PHP-FPM process terminated unexpectedly"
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
            port = null,
            version = currentVersion,
            bindAddress = "unix:${socketFile.name}",
            isSupportedInCurrentBuild = binExists,
            errorMessage = lastError
        )
    }

    private fun runConfigTestInternal(): Result<Unit> = runCatching {
        val bin = binaryFile
        require(bin.exists() && bin.canExecute()) {
            "Native PHP-FPM binary missing from ${bin.absolutePath}"
        }
        if (!iniFile.exists() || !fpmConfFile.exists()) {
            writeConfigs(overwrite = true)
        }
        val res = NativeProcessSupervisor.nativeExecSync(
            executablePath = bin.absolutePath,
            args = arrayOf(
                "-t",
                "-y", fpmConfFile.absolutePath,
                "-c", iniFile.absolutePath
            ),
            envVars = buildEnvVars(),
            workingDir = storageManager.phpRuntimeDir.absolutePath
        )
        if (res.exitCode != 0) {
            error("php-fpm -t failed (code=${res.exitCode}): ${(res.stderr + "\n" + res.stdout).trim()}")
        }
    }

    private fun writeConfigs(overwrite: Boolean) {
        if (overwrite || !iniFile.exists()) {
            iniFile.writeText(
                PhpConfigGenerator.generatePhpIni(
                    settings = currentSettings,
                    tempDir = storageManager.phpTempDir,
                    sessionDir = storageManager.phpSessionDir,
                    opcacheDir = storageManager.phpOpcacheDir,
                    errorLogFile = poolErrorLogFile,
                    opcacheSoFile = opcacheSoFile
                )
            )
        }
        if (overwrite || !fpmConfFile.exists()) {
            fpmConfFile.writeText(
                PhpConfigGenerator.generatePhpFpmConf(
                    pidFile = pidFile,
                    errorLogFile = fpmErrorLogFile,
                    socketFile = socketFile,
                    poolErrorLogFile = poolErrorLogFile
                )
            )
        }
    }

    private fun buildEnvVars(): Array<String> = arrayOf(
        "TMPDIR=${storageManager.phpTempDir.absolutePath}",
        "TEMP=${storageManager.phpTempDir.absolutePath}",
        "PHPRC=${storageManager.phpConfigDir.absolutePath}"
    )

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

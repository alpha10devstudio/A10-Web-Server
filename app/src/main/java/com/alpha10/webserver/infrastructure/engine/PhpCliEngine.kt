package com.alpha10.webserver.infrastructure.engine

import com.alpha10.webserver.domain.engine.ServerEngine
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.domain.model.PhpIniSettings
import com.alpha10.webserver.infrastructure.logging.A10Logger
import com.alpha10.webserver.infrastructure.nativebridge.NativeExecResult
import com.alpha10.webserver.infrastructure.nativebridge.NativeProcessSupervisor
import com.alpha10.webserver.infrastructure.storage.A10StorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class PhpCliEngine(
    private val storageManager: A10StorageManager,
    private val logger: A10Logger
) : ServerEngine {

    override val engineType: EngineType = EngineType.PHP_CLI

    private val mutex = Mutex()
    private var currentSettings = PhpIniSettings()
    private var currentVersion: String? = null
    private var loadedExtensions: List<String> = emptyList()
    private var lastError: String? = null
    private var currentState: EngineState = EngineState.NOT_INSTALLED

    private val binaryFile: File
        get() = storageManager.getNativeLibraryFile("liba10_php_cli.so")

    private val iniFile: File
        get() = File(storageManager.phpConfigDir, "php-cli.ini")

    private val errorLogFile: File
        get() = File(storageManager.getLogDir("php"), "php-cli-error.log")

    private val opcacheSoFile: File
        get() = storageManager.getNativeLibraryFile("liba10_opcache.so")

    fun getLoadedExtensions(): List<String> = loadedExtensions

    fun updateIniSettings(settings: PhpIniSettings) {
        currentSettings = settings
        if (storageManager.phpConfigDir.exists()) {
            writeIni(overwrite = true)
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
                    error("Native PHP CLI binary (liba10_php_cli.so) is not present in ${storageManager.nativeLibraryDir.absolutePath}")
                }
                if (!NativeProcessSupervisor.isNativeLibraryLoaded()) {
                    error("JNI core library liba10_core.so failed to load: ${NativeProcessSupervisor.getLoadError()}")
                }

                writeIni(overwrite = !iniFile.exists())

                val verRes = execCliInternal(arrayOf("-c", iniFile.absolutePath, "-v"))
                if (verRes.exitCode != 0) {
                    error("php -v failed (code=${verRes.exitCode}): ${(verRes.stderr + "\n" + verRes.stdout).trim()}")
                }
                currentVersion = verRes.stdout.lineSequence()
                    .firstOrNull { it.startsWith("PHP ", ignoreCase = true) }
                    ?.removePrefix("PHP ")
                    ?.substringBefore(" (")
                    ?.trim()
                    ?.ifEmpty { null }

                val modRes = execCliInternal(arrayOf("-c", iniFile.absolutePath, "-m"))
                if (modRes.exitCode == 0) {
                    loadedExtensions = modRes.stdout.lineSequence()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() && !it.startsWith("[") }
                        .distinct()
                        .sorted()
                        .toList()
                }

                currentState = EngineState.STOPPED
                logger.info("php", "PHP CLI verified (v${currentVersion ?: "unknown"}, ${loadedExtensions.size} extensions)")
            }.onFailure { err ->
                currentState = if (!binaryFile.exists()) EngineState.NOT_INSTALLED else EngineState.ERROR
                lastError = err.message
                logger.error("php", "PHP CLI verification failed: ${err.message}")
            }
        }
    }

    override suspend fun start(): Result<Unit> = install()

    override suspend fun stop(): Result<Unit> = mutex.withLock {
        currentState = if (binaryFile.exists()) EngineState.STOPPED else EngineState.NOT_INSTALLED
        Result.success(Unit)
    }

    override suspend fun restart(): Result<Unit> = install()

    override suspend fun validate(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val bin = binaryFile
            require(bin.exists() && bin.canExecute()) { "liba10_php_cli.so missing" }
            val res = execCliInternal(arrayOf("-c", iniFile.absolutePath, "-v"))
            if (res.exitCode != 0) {
                error("PHP CLI check failed: ${(res.stderr + "\n" + res.stdout).trim()}")
            }
        }
    }

    suspend fun runCliCommand(userArgs: Array<String>): Result<NativeExecResult> = withContext(Dispatchers.IO) {
        runCatching {
            val bin = binaryFile
            require(bin.exists() && bin.canExecute()) { "PHP CLI binary is not installed" }
            if (!iniFile.exists()) writeIni(overwrite = true)
            execCliInternal(arrayOf("-c", iniFile.absolutePath) + userArgs)
        }
    }

    override suspend fun getStatus(): EngineStatus = mutex.withLock {
        val binExists = binaryFile.exists() && binaryFile.canExecute()
        val computed = when {
            !binExists -> EngineState.NOT_INSTALLED
            currentState == EngineState.NOT_INSTALLED -> EngineState.STOPPED
            else -> currentState
        }
        currentState = computed
        EngineStatus(
            type = engineType,
            state = computed,
            pid = null,
            port = null,
            version = currentVersion,
            bindAddress = "cli",
            isSupportedInCurrentBuild = binExists,
            errorMessage = lastError
        )
    }

    private fun writeIni(overwrite: Boolean) {
        if (overwrite || !iniFile.exists()) {
            iniFile.writeText(
                PhpConfigGenerator.generatePhpIni(
                    settings = currentSettings,
                    tempDir = storageManager.phpTempDir,
                    sessionDir = storageManager.phpSessionDir,
                    opcacheDir = storageManager.phpOpcacheDir,
                    errorLogFile = errorLogFile,
                    opcacheSoFile = opcacheSoFile
                )
            )
        }
    }

    private fun execCliInternal(args: Array<String>): NativeExecResult {
        val env = arrayOf(
            "TMPDIR=${storageManager.phpTempDir.absolutePath}",
            "TEMP=${storageManager.phpTempDir.absolutePath}",
            "PHPRC=${storageManager.phpConfigDir.absolutePath}"
        )
        return NativeProcessSupervisor.nativeExecSync(
            executablePath = binaryFile.absolutePath,
            args = args,
            envVars = env,
            workingDir = storageManager.websitesDir.absolutePath
        )
    }
}

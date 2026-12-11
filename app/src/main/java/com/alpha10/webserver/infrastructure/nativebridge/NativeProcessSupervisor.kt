package com.alpha10.webserver.infrastructure.nativebridge

data class NativeExecResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
)

object NativeProcessSupervisor {

    private var libraryLoaded = false
    private var loadError: String? = null

    init {
        try {
            System.loadLibrary("a10_core")
            libraryLoaded = true
        } catch (t: UnsatisfiedLinkError) {
            libraryLoaded = false
            loadError = t.message
        }
    }

    fun isNativeLibraryLoaded(): Boolean = libraryLoaded
    fun getLoadError(): String? = loadError

    external fun nativeSpawnDaemon(
        executablePath: String,
        args: Array<String>,
        envVars: Array<String>,
        workingDir: String,
        stdoutLogPath: String,
        stderrLogPath: String
    ): Int

    external fun nativeIsProcessAlive(pid: Int): Boolean

    external fun nativeTerminateProcess(pid: Int, timeoutMs: Int): Int

    external fun nativeExecSync(
        executablePath: String,
        args: Array<String>,
        envVars: Array<String>,
        workingDir: String
    ): NativeExecResult

    external fun nativeExecWithIo(
        executablePath: String,
        args: Array<String>,
        envVars: Array<String>,
        workingDir: String,
        stdinFilePath: String?,
        stdoutFilePath: String?
    ): NativeExecResult

    external fun nativeChmod(path: String, mode: Int): Int

    external fun nativeIsPortAvailable(host: String, port: Int): Boolean
}

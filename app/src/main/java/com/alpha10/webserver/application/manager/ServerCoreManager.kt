package com.alpha10.webserver.application.manager

import android.content.Context
import android.content.Intent
import android.os.Build
import com.alpha10.webserver.application.installer.RuntimeInstallResult
import com.alpha10.webserver.application.installer.RuntimePackageInstaller
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.infrastructure.engine.NginxEngine
import com.alpha10.webserver.infrastructure.logging.A10Logger
import com.alpha10.webserver.infrastructure.network.PortChecker
import com.alpha10.webserver.infrastructure.storage.A10StorageManager
import com.alpha10.webserver.service.A10ServerForegroundService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.InputStream

class ServerCoreManager(
    private val context: Context,
    val storageManager: A10StorageManager,
    val logger: A10Logger,
    private val nginxEngine: NginxEngine,
    private val packageInstaller: RuntimePackageInstaller
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _engineStatuses = MutableStateFlow<Map<EngineType, EngineStatus>>(emptyMap())
    val engineStatuses: StateFlow<Map<EngineType, EngineStatus>> = _engineStatuses.asStateFlow()

    private val _nginxPort = MutableStateFlow(8080)
    val nginxPort: StateFlow<Int> = _nginxPort.asStateFlow()

    private val _allowLanAccess = MutableStateFlow(false)
    val allowLanAccess: StateFlow<Boolean> = _allowLanAccess.asStateFlow()

    private val _lanAddresses = MutableStateFlow<List<String>>(emptyList())
    val lanAddresses: StateFlow<List<String>> = _lanAddresses.asStateFlow()

    init {
        scope.launch {
            initializeAndRefresh()
        }
    }

    suspend fun initializeAndRefresh() {
        storageManager.ensureDirectoryLayout()
        nginxEngine.install()
        refreshStatuses()
    }

    suspend fun refreshStatuses() {
        val nginxStatus = nginxEngine.getStatus()
        val plannedEngines = listOf(
            EngineType.APACHE,
            EngineType.PHP_CLI,
            EngineType.PHP_FPM,
            EngineType.MARIADB,
            EngineType.MYSQL
        ).associateWith { type ->
            EngineStatus(
                type = type,
                state = EngineState.NOT_INSTALLED,
                port = type.defaultPort,
                isSupportedInCurrentBuild = false,
                errorMessage = null
            )
        }

        _engineStatuses.value = plannedEngines + (EngineType.NGINX to nginxStatus)
        _lanAddresses.value = PortChecker.getLocalLanIpv4Addresses()
    }

    suspend fun startNginx(): Result<Unit> {
        val res = nginxEngine.start()
        refreshStatuses()
        if (res.isSuccess) {
            startForegroundService()
        }
        return res
    }

    suspend fun stopNginx(): Result<Unit> {
        val res = nginxEngine.stop()
        refreshStatuses()
        stopForegroundServiceIfIdle()
        return res
    }

    suspend fun restartNginx(): Result<Unit> {
        val res = nginxEngine.restart()
        refreshStatuses()
        if (res.isSuccess) {
            startForegroundService()
        }
        return res
    }

    suspend fun validateNginxConfig(): Result<Unit> {
        val res = nginxEngine.validate()
        if (res.isSuccess) {
            logger.info("nginx", "Configuration validation (nginx -t) passed")
        } else {
            logger.error("nginx", "Configuration validation failed: ${res.exceptionOrNull()?.message}")
        }
        return res
    }

    suspend fun installOrResetNginxConfig(): Result<Unit> {
        val res = nginxEngine.install()
        refreshStatuses()
        return res
    }

    suspend fun updateNginxNetworkConfig(port: Int, allowLan: Boolean): Result<Unit> {
        val current = nginxEngine.getStatus()
        if (current.state == EngineState.RUNNING) {
            return Result.failure(IllegalStateException("Stop Nginx before changing port or LAN binding"))
        }
        val res = nginxEngine.configureEndpoint(port, allowLan)
        if (res.isSuccess) {
            _nginxPort.value = port
            _allowLanAccess.value = allowLan
            logger.info("app", "Updated Nginx endpoint to ${if (allowLan) "0.0.0.0" else "127.0.0.1"}:$port")
        }
        refreshStatuses()
        return res
    }

    suspend fun importOfflineRuntimePackage(inputStream: InputStream): Result<RuntimeInstallResult> {
        val result = packageInstaller.installFromZipStream(inputStream)
        refreshStatuses()
        return result
    }

    suspend fun stopAllEngines() {
        nginxEngine.stop()
        refreshStatuses()
        context.stopService(Intent(context, A10ServerForegroundService::class.java))
    }

    private fun startForegroundService() {
        val intent = Intent(context, A10ServerForegroundService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    private fun stopForegroundServiceIfIdle() {
        val anyRunning = _engineStatuses.value.values.any { it.state == EngineState.RUNNING }
        if (!anyRunning) {
            context.stopService(Intent(context, A10ServerForegroundService::class.java))
        }
    }
}

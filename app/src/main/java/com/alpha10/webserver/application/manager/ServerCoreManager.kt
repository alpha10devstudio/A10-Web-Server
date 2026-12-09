package com.alpha10.webserver.application.manager

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.StatFs
import com.alpha10.webserver.application.installer.RuntimeInstallResult
import com.alpha10.webserver.application.installer.RuntimePackageInstaller
import com.alpha10.webserver.domain.model.DeviceMetrics
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.domain.model.LocalWebsite
import com.alpha10.webserver.infrastructure.engine.NginxConfigGenerator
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
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.Locale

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

    private val _websites = MutableStateFlow<List<LocalWebsite>>(emptyList())
    val websites: StateFlow<List<LocalWebsite>> = _websites.asStateFlow()

    private val _activeWebsiteFolder = MutableStateFlow("default")
    val activeWebsiteFolder: StateFlow<String> = _activeWebsiteFolder.asStateFlow()

    private val _deviceMetrics = MutableStateFlow(DeviceMetrics())
    val deviceMetrics: StateFlow<DeviceMetrics> = _deviceMetrics.asStateFlow()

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
        refreshWebsitesAndMetrics()
    }

    suspend fun createWebsite(displayName: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = displayName.trim()
            require(trimmed.isNotEmpty()) { "Site name cannot be empty" }
            val slug = trimmed
                .lowercase(Locale.US)
                .replace(Regex("[^a-z0-9]+"), "-")
                .trim('-')
            require(slug.isNotEmpty()) { "Site name must contain letters or numbers" }
            require(slug != "default" && !File(storageManager.websitesDir, slug).exists()) {
                "Site folder '$slug' already exists"
            }

            val siteDir = File(storageManager.websitesDir, slug)
            if (!siteDir.mkdirs()) {
                error("Failed to create folder: ${siteDir.absolutePath}")
            }
            val indexFile = File(siteDir, "index.html")
            indexFile.writeText(NginxConfigGenerator.generateProjectIndexHtml(trimmed, slug))
            logger.info("app", "Created local website '$trimmed' at ${siteDir.absolutePath}")
            refreshWebsitesAndMetrics()
        }
    }

    suspend fun activateWebsite(folderName: String): Result<Unit> {
        val currentStatus = nginxEngine.getStatus()
        val configRes = withContext(Dispatchers.IO) {
            nginxEngine.configureDocumentRoot(folderName)
        }
        if (configRes.isFailure) return configRes

        _activeWebsiteFolder.value = nginxEngine.getActiveWebsiteFolder()
        logger.info("nginx", "Switched active document root to websites/$folderName")

        val finalResult = if (currentStatus.state == EngineState.RUNNING) {
            nginxEngine.restart()
        } else {
            nginxEngine.validate()
        }
        refreshStatuses()
        return finalResult
    }

    private fun refreshWebsitesAndMetrics() {
        val activeFolder = nginxEngine.getActiveWebsiteFolder()
        _activeWebsiteFolder.value = activeFolder

        val dirs = storageManager.websitesDir.listFiles()
            ?.filter { it.isDirectory }
            ?.sortedWith(compareBy<File> { it.name != "default" }.thenBy { it.name })
            .orEmpty()

        _websites.value = dirs.map { dir ->
            val files = dir.listFiles()?.sortedBy { it.name }.orEmpty()
            val title = if (dir.name == "default") {
                "Default Site"
            } else {
                dir.name.split('-').joinToString(" ") { part ->
                    part.replaceFirstChar { ch -> ch.titlecase(Locale.US) }
                }
            }
            LocalWebsite(
                name = title,
                folderName = dir.name,
                directory = dir,
                fileCount = files.size,
                fileNamesPreview = files.take(15).map { it.name },
                isActiveRoot = dir.name == activeFolder
            )
        }

        _deviceMetrics.value = collectDeviceMetrics()
    }

    private fun collectDeviceMetrics(): DeviceMetrics {
        val storageText = runCatching {
            val stat = StatFs(storageManager.rootDir.absolutePath)
            formatBytes(stat.availableBytes)
        }.getOrDefault("--")

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        var availRam = "--"
        var totalRam = "--"
        if (am != null) {
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            availRam = formatBytes(info.availMem)
            totalRam = formatBytes(info.totalMem)
        }

        return DeviceMetrics(
            availableStorageText = storageText,
            availableRamText = availRam,
            totalRamText = totalRam,
            abiText = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"
        )
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val gb = bytes / (1024.0 * 1024.0 * 1024.0)
        if (gb >= 1.0) return String.format(Locale.US, "%.1f GB", gb)
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.0f MB", mb)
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

package com.alpha10.webserver.application.manager

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.StatFs
import com.alpha10.webserver.application.installer.RuntimeInstallResult
import com.alpha10.webserver.application.installer.RuntimePackageInstaller
import com.alpha10.webserver.domain.model.AppLanguage
import com.alpha10.webserver.domain.model.AppThemeMode
import com.alpha10.webserver.domain.model.DeviceMetrics
import com.alpha10.webserver.domain.model.DiagnosticCheckResult
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.domain.model.LocalFileEntry
import com.alpha10.webserver.domain.model.LocalWebsite
import com.alpha10.webserver.domain.model.PhpIniSettings
import com.alpha10.webserver.infrastructure.engine.NginxConfigGenerator
import com.alpha10.webserver.infrastructure.engine.NginxEngine
import com.alpha10.webserver.infrastructure.engine.PhpCliEngine
import com.alpha10.webserver.infrastructure.engine.PhpConfigGenerator
import com.alpha10.webserver.infrastructure.engine.PhpFpmEngine
import com.alpha10.webserver.infrastructure.logging.A10Logger
import com.alpha10.webserver.infrastructure.nativebridge.NativeProcessSupervisor
import com.alpha10.webserver.infrastructure.network.PortChecker
import com.alpha10.webserver.infrastructure.storage.A10StorageManager
import com.alpha10.webserver.infrastructure.storage.AppUserSettings
import com.alpha10.webserver.infrastructure.storage.PersistedWebsiteRecord
import com.alpha10.webserver.infrastructure.storage.SafProjectSyncManager
import com.alpha10.webserver.infrastructure.storage.WebsiteRegistryRepository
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
import java.io.OutputStream
import java.util.Locale

class ServerCoreManager(
    private val context: Context,
    val storageManager: A10StorageManager,
    val logger: A10Logger,
    private val nginxEngine: NginxEngine,
    private val phpCliEngine: PhpCliEngine,
    private val phpFpmEngine: PhpFpmEngine,
    private val packageInstaller: RuntimePackageInstaller,
    private val websiteRegistry: WebsiteRegistryRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _engineStatuses = MutableStateFlow<Map<EngineType, EngineStatus>>(emptyMap())
    val engineStatuses: StateFlow<Map<EngineType, EngineStatus>> = _engineStatuses.asStateFlow()

    private val _userSettings = MutableStateFlow(AppUserSettings())
    val userSettings: StateFlow<AppUserSettings> = _userSettings.asStateFlow()

    private val _phpIniSettings = MutableStateFlow(PhpIniSettings())
    val phpIniSettings: StateFlow<PhpIniSettings> = _phpIniSettings.asStateFlow()

    private val _phpExtensions = MutableStateFlow<List<String>>(emptyList())
    val phpExtensions: StateFlow<List<String>> = _phpExtensions.asStateFlow()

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

    private val _diagnostics = MutableStateFlow<List<DiagnosticCheckResult>>(emptyList())
    val diagnostics: StateFlow<List<DiagnosticCheckResult>> = _diagnostics.asStateFlow()

    init {
        scope.launch {
            initializeAndRefresh()
        }
    }

    suspend fun initializeAndRefresh() {
        storageManager.ensureDirectoryLayout()
        val loadedSettings = websiteRegistry.loadSettings()
        val loadedPhpIni = websiteRegistry.loadPhpIniSettings()
        val records = websiteRegistry.loadWebsiteRecords()
        val activeRecord = records.firstOrNull { it.folderName == loadedSettings.activeSiteFolder }

        _userSettings.value = loadedSettings
        _phpIniSettings.value = loadedPhpIni
        _nginxPort.value = loadedSettings.nginxPort
        _allowLanAccess.value = loadedSettings.allowLan
        _activeWebsiteFolder.value = loadedSettings.activeSiteFolder

        phpCliEngine.updateIniSettings(loadedPhpIni)
        phpFpmEngine.updateIniSettings(loadedPhpIni)

        nginxEngine.configureEndpoint(loadedSettings.nginxPort, loadedSettings.allowLan)
        nginxEngine.configurePhpIntegration(
            enabled = activeRecord?.phpEnabled == true,
            socketFile = phpFpmEngine.socketFile
        )
        if (File(storageManager.websitesDir, loadedSettings.activeSiteFolder).isDirectory) {
            nginxEngine.configureDocumentRoot(loadedSettings.activeSiteFolder)
        }
        nginxEngine.install()
        phpCliEngine.install()
        phpFpmEngine.install()
        _phpExtensions.value = phpCliEngine.getLoadedExtensions()
        refreshStatuses()
    }

    suspend fun refreshStatuses() {
        val nginxStatus = nginxEngine.getStatus()
        val phpCliStatus = phpCliEngine.getStatus()
        val phpFpmStatus = phpFpmEngine.getStatus()
        val plannedEngines = listOf(
            EngineType.APACHE,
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

        _engineStatuses.value = plannedEngines + mapOf(
            EngineType.NGINX to nginxStatus,
            EngineType.PHP_CLI to phpCliStatus,
            EngineType.PHP_FPM to phpFpmStatus
        )
        _phpExtensions.value = phpCliEngine.getLoadedExtensions()
        _lanAddresses.value = PortChecker.getLocalLanIpv4Addresses()
        refreshWebsitesAndMetrics()
    }

    suspend fun createWebsite(
        displayName: String,
        safTreeUri: Uri? = null,
        phpEnabled: Boolean = false
    ): Result<LocalWebsite> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = displayName.trim()
            require(trimmed.isNotEmpty()) { "Site name cannot be empty" }
            val baseSlug = trimmed
                .lowercase(Locale.US)
                .replace(Regex("[^a-z0-9]+"), "-")
                .trim('-')
            require(baseSlug.isNotEmpty()) { "Site name must contain letters or numbers" }
            require(baseSlug != "default") { "Name 'default' is reserved for the built-in site" }

            val records = websiteRegistry.loadWebsiteRecords().toMutableList()
            var candidateSlug = baseSlug
            var suffix = 2
            while (records.any { it.folderName == candidateSlug } || File(storageManager.websitesDir, candidateSlug).exists()) {
                candidateSlug = "$baseSlug-$suffix"
                suffix++
            }

            val siteDir = File(storageManager.websitesDir, candidateSlug)
            if (!siteDir.mkdirs()) {
                error("Failed to create folder: ${siteDir.absolutePath}")
            }

            var syncedTime: Long? = null
            var displayPath: String? = null
            var safUriString: String? = null

            if (safTreeUri != null) {
                SafProjectSyncManager.persistTreePermission(context, safTreeUri).getOrThrow()
                val copied = SafProjectSyncManager.syncTreeToLocalDirectory(
                    contentResolver = context.contentResolver,
                    treeUri = safTreeUri,
                    targetDir = siteDir
                ).getOrThrow()
                safUriString = safTreeUri.toString()
                displayPath = SafProjectSyncManager.formatTreeDisplayPath(safTreeUri)
                syncedTime = System.currentTimeMillis()
                logger.info("app", "Linked SAF folder ($displayPath) -> websites/$candidateSlug ($copied files synced)")
            } else {
                File(siteDir, "index.html").writeText(
                    NginxConfigGenerator.generateProjectIndexHtml(trimmed, candidateSlug)
                )
                if (phpEnabled) {
                    File(siteDir, "info.php").writeText(PhpConfigGenerator.generateSampleInfoPhp())
                }
                logger.info("app", "Created local website '$trimmed' (phpEnabled=$phpEnabled) at ${siteDir.absolutePath}")
            }

            val newRecord = PersistedWebsiteRecord(
                id = candidateSlug,
                name = trimmed,
                folderName = candidateSlug,
                safTreeUri = safUriString,
                safDisplayPath = displayPath,
                port = _nginxPort.value,
                engine = EngineType.NGINX,
                phpEnabled = phpEnabled,
                lastSyncedAt = syncedTime
            )
            records.add(newRecord)
            websiteRegistry.saveWebsiteRecords(records)
            refreshWebsitesAndMetrics()
            _websites.value.first { it.folderName == candidateSlug }
        }
    }

    suspend fun setWebsitePhpEnabled(siteId: String, enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        val updateResult = runCatching {
            val records = websiteRegistry.loadWebsiteRecords().toMutableList()
            val idx = records.indexOfFirst { it.id == siteId }
            require(idx >= 0) { "Website '$siteId' not found" }
            val updated = records[idx].copy(phpEnabled = enabled)
            records[idx] = updated
            websiteRegistry.saveWebsiteRecords(records)
            logger.info("php", "PHP-FPM ${if (enabled) "enabled" else "disabled"} for '${updated.name}'")
            updated
        }
        val updatedRecord = updateResult.getOrElse { return@withContext Result.failure(it) }

        val finalRes = if (_activeWebsiteFolder.value == updatedRecord.folderName) {
            nginxEngine.configurePhpIntegration(enabled, phpFpmEngine.socketFile).onSuccess {
                if (enabled) {
                    val fpmStatus = phpFpmEngine.getStatus()
                    if (fpmStatus.isSupportedInCurrentBuild && fpmStatus.state != EngineState.RUNNING) {
                        phpFpmEngine.start()
                    }
                }
            }
            val nginxState = nginxEngine.getStatus().state
            if (nginxState == EngineState.RUNNING) {
                nginxEngine.restart()
            } else {
                nginxEngine.validate()
            }
        } else {
            Result.success(Unit)
        }
        refreshStatuses()
        finalRes
    }

    suspend fun createSampleInfoPhp(siteId: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val records = websiteRegistry.loadWebsiteRecords()
            val record = records.firstOrNull { it.id == siteId }
                ?: error("Website '$siteId' not found")
            val siteDir = File(storageManager.websitesDir, record.folderName)
            require(siteDir.exists() && siteDir.isDirectory) { "Website directory missing" }
            val infoFile = File(siteDir, "info.php")
            infoFile.writeText(PhpConfigGenerator.generateSampleInfoPhp())
            logger.info("php", "Created info.php in websites/${record.folderName}/info.php")
            refreshWebsitesAndMetrics()
            infoFile
        }
    }

    suspend fun syncWebsiteFromSaf(siteId: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val records = websiteRegistry.loadWebsiteRecords().toMutableList()
            val idx = records.indexOfFirst { it.id == siteId }
            require(idx >= 0) { "Website '$siteId' not found" }
            val record = records[idx]
            val treeUriStr = record.safTreeUri
                ?: error("This website does not have a linked SAF folder")
            val siteDir = File(storageManager.websitesDir, record.folderName)
            val copied = SafProjectSyncManager.syncTreeToLocalDirectory(
                contentResolver = context.contentResolver,
                treeUri = Uri.parse(treeUriStr),
                targetDir = siteDir
            ).getOrThrow()
            records[idx] = record.copy(lastSyncedAt = System.currentTimeMillis())
            websiteRegistry.saveWebsiteRecords(records)
            logger.info("app", "Synced $copied files from SAF folder for '${record.name}'")
            refreshWebsitesAndMetrics()
            copied
        }
    }

    suspend fun relinkWebsiteSafFolder(siteId: String, treeUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            SafProjectSyncManager.persistTreePermission(context, treeUri).getOrThrow()
            val records = websiteRegistry.loadWebsiteRecords().toMutableList()
            val idx = records.indexOfFirst { it.id == siteId }
            require(idx >= 0) { "Website '$siteId' not found" }
            val record = records[idx]
            val siteDir = File(storageManager.websitesDir, record.folderName)
            val copied = SafProjectSyncManager.syncTreeToLocalDirectory(
                contentResolver = context.contentResolver,
                treeUri = treeUri,
                targetDir = siteDir
            ).getOrThrow()
            val displayPath = SafProjectSyncManager.formatTreeDisplayPath(treeUri)
            records[idx] = record.copy(
                safTreeUri = treeUri.toString(),
                safDisplayPath = displayPath,
                lastSyncedAt = System.currentTimeMillis()
            )
            websiteRegistry.saveWebsiteRecords(records)
            logger.info("app", "Updated SAF root folder for '${record.name}' -> $displayPath ($copied files)")
            refreshWebsitesAndMetrics()
            copied
        }
    }

    suspend fun renameWebsite(siteId: String, newName: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = newName.trim()
            require(clean.isNotEmpty()) { "Website name cannot be empty" }
            val records = websiteRegistry.loadWebsiteRecords().toMutableList()
            val idx = records.indexOfFirst { it.id == siteId }
            require(idx >= 0) { "Website '$siteId' not found" }
            records[idx] = records[idx].copy(name = clean)
            websiteRegistry.saveWebsiteRecords(records)
            refreshWebsitesAndMetrics()
        }
    }

    suspend fun removeWebsiteFromApp(siteId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(siteId != "default") { "Cannot remove the built-in default site" }
            val records = websiteRegistry.loadWebsiteRecords().toMutableList()
            val target = records.firstOrNull { it.id == siteId }
                ?: error("Website '$siteId' not found")
            records.removeAll { it.id == siteId }
            websiteRegistry.saveWebsiteRecords(records)
            if (_activeWebsiteFolder.value == target.folderName) {
                activateWebsite("default").getOrThrow()
            } else {
                refreshWebsitesAndMetrics()
            }
            logger.info("app", "Removed '${target.name}' from app registry (project files preserved)")
        }
    }

    suspend fun deleteWebsiteAndFiles(siteId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(siteId != "default") { "Cannot delete the built-in default site" }
            val records = websiteRegistry.loadWebsiteRecords().toMutableList()
            val target = records.firstOrNull { it.id == siteId }
                ?: error("Website '$siteId' not found")
            records.removeAll { it.id == siteId }
            websiteRegistry.saveWebsiteRecords(records)

            if (_activeWebsiteFolder.value == target.folderName) {
                activateWebsite("default").getOrThrow()
            }
            val dir = File(storageManager.websitesDir, target.folderName)
            if (dir.exists()) {
                websiteRegistry.deleteEntry(dir).getOrThrow()
            }
            refreshWebsitesAndMetrics()
            logger.warning("app", "Deleted website '${target.name}' and its local sandbox files")
        }
    }

    suspend fun activateWebsite(folderName: String): Result<Unit> {
        val records = websiteRegistry.loadWebsiteRecords()
        val matchingRecord = records.firstOrNull { it.folderName == folderName }
        if (matchingRecord?.safTreeUri != null) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val uri = Uri.parse(matchingRecord.safTreeUri)
                    val targetDir = File(storageManager.websitesDir, matchingRecord.folderName)
                    SafProjectSyncManager.syncTreeToLocalDirectory(context.contentResolver, uri, targetDir)
                }
            }
        }

        val currentStatus = nginxEngine.getStatus()
        val phpEnabled = matchingRecord?.phpEnabled == true
        val configRes = withContext(Dispatchers.IO) {
            nginxEngine.configurePhpIntegration(phpEnabled, phpFpmEngine.socketFile)
                .flatMap { nginxEngine.configureDocumentRoot(folderName) }
        }
        if (configRes.isFailure) return configRes

        val updatedSettings = _userSettings.value.copy(activeSiteFolder = folderName)
        websiteRegistry.saveSettings(updatedSettings)
        _userSettings.value = updatedSettings
        _activeWebsiteFolder.value = nginxEngine.getActiveWebsiteFolder()
        logger.info("nginx", "Switched active document root to websites/$folderName (phpEnabled=$phpEnabled)")

        val finalResult = if (currentStatus.state == EngineState.RUNNING) {
            if (phpEnabled && phpFpmEngine.getStatus().let { it.isSupportedInCurrentBuild && it.state != EngineState.RUNNING }) {
                phpFpmEngine.start()
            }
            nginxEngine.restart()
        } else {
            nginxEngine.validate()
        }
        refreshStatuses()
        return finalResult
    }

    suspend fun listDirectory(dir: File): Result<List<LocalFileEntry>> = withContext(Dispatchers.IO) {
        websiteRegistry.listDirectory(dir)
    }

    suspend fun createFile(parentDir: File, fileName: String): Result<File> = withContext(Dispatchers.IO) {
        val res = websiteRegistry.createFile(parentDir, fileName)
        if (res.isSuccess) refreshWebsitesAndMetrics()
        res
    }

    suspend fun createFolder(parentDir: File, folderName: String): Result<File> = withContext(Dispatchers.IO) {
        val res = websiteRegistry.createFolder(parentDir, folderName)
        if (res.isSuccess) refreshWebsitesAndMetrics()
        res
    }

    suspend fun renameFileEntry(target: File, newName: String): Result<File> = withContext(Dispatchers.IO) {
        val res = websiteRegistry.renameEntry(target, newName)
        if (res.isSuccess) refreshWebsitesAndMetrics()
        res
    }

    suspend fun deleteFileEntry(target: File): Result<Unit> = withContext(Dispatchers.IO) {
        val res = websiteRegistry.deleteEntry(target)
        if (res.isSuccess) refreshWebsitesAndMetrics()
        res
    }

    suspend fun readEditableTextFile(file: File): Result<String> = withContext(Dispatchers.IO) {
        websiteRegistry.readTextFile(file)
    }

    suspend fun saveEditableTextFile(file: File, content: String): Result<Unit> = withContext(Dispatchers.IO) {
        val res = websiteRegistry.writeTextFile(file, content)
        if (res.isSuccess && file.name == "nginx.conf") {
            nginxEngine.validate()
        }
        res
    }

    fun getNginxConfFile(): File = File(storageManager.nginxConfigDir, "nginx.conf")

    suspend fun readNginxLogFile(logName: String): String = withContext(Dispatchers.IO) {
        val file = File(storageManager.getLogDir("nginx"), logName)
        if (!file.exists()) return@withContext ""
        runCatching { file.readLines().takeLast(120).joinToString("\n") }.getOrDefault("")
    }

    suspend fun readPhpLogFile(logName: String): String = withContext(Dispatchers.IO) {
        val file = File(storageManager.getLogDir("php"), logName)
        if (!file.exists()) return@withContext ""
        runCatching { file.readLines().takeLast(120).joinToString("\n") }.getOrDefault("")
    }

    suspend fun startNginx(): Result<Unit> {
        val activePhp = _websites.value.firstOrNull { it.folderName == _activeWebsiteFolder.value }?.phpEnabled == true
        if (activePhp && phpFpmEngine.getStatus().let { it.isSupportedInCurrentBuild && it.state != EngineState.RUNNING }) {
            phpFpmEngine.start()
        }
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

    suspend fun startPhpFpm(): Result<Unit> {
        val res = phpFpmEngine.start()
        refreshStatuses()
        if (res.isSuccess) {
            startForegroundService()
        }
        return res
    }

    suspend fun stopPhpFpm(): Result<Unit> {
        val res = phpFpmEngine.stop()
        refreshStatuses()
        stopForegroundServiceIfIdle()
        return res
    }

    suspend fun restartPhpFpm(): Result<Unit> {
        val res = phpFpmEngine.restart()
        refreshStatuses()
        if (res.isSuccess) {
            startForegroundService()
        }
        return res
    }

    suspend fun startAllServices(): Result<Unit> {
        val fpmStatus = phpFpmEngine.getStatus()
        val fpmRes = if (fpmStatus.isSupportedInCurrentBuild) phpFpmEngine.start() else Result.success(Unit)
        val nginxRes = nginxEngine.start()
        refreshStatuses()
        if (nginxRes.isSuccess || (fpmStatus.isSupportedInCurrentBuild && fpmRes.isSuccess)) {
            startForegroundService()
        }
        return when {
            nginxRes.isFailure -> nginxRes
            fpmRes.isFailure -> fpmRes
            else -> Result.success(Unit)
        }
    }

    suspend fun stopAllServices(): Result<Unit> {
        val nginxRes = nginxEngine.stop()
        val fpmRes = phpFpmEngine.stop()
        refreshStatuses()
        stopForegroundServiceIfIdle()
        return when {
            nginxRes.isFailure -> nginxRes
            fpmRes.isFailure -> fpmRes
            else -> Result.success(Unit)
        }
    }

    suspend fun restartAllServices(): Result<Unit> {
        stopAllServices()
        return startAllServices()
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

    suspend fun verifyPhpRuntimes(): Result<Unit> {
        val cliRes = phpCliEngine.install()
        val fpmRes = phpFpmEngine.install()
        _phpExtensions.value = phpCliEngine.getLoadedExtensions()
        refreshStatuses()
        return when {
            cliRes.isFailure -> cliRes
            fpmRes.isFailure -> fpmRes
            else -> Result.success(Unit)
        }
    }

    suspend fun updatePhpIniSettings(settings: PhpIniSettings): Result<Unit> = withContext(Dispatchers.IO) {
        val sanitized = settings.copy(
            memoryLimit = settings.memoryLimit.trim().ifBlank { "128M" },
            uploadMaxFilesize = settings.uploadMaxFilesize.trim().ifBlank { "32M" },
            postMaxSize = settings.postMaxSize.trim().ifBlank { "32M" },
            maxExecutionTime = settings.maxExecutionTime.coerceIn(5, 3600),
            maxInputTime = settings.maxInputTime.coerceIn(5, 3600),
            errorReporting = settings.errorReporting.trim().ifBlank { "E_ALL" },
            timezone = settings.timezone.trim().ifBlank { "UTC" }
        )
        websiteRegistry.savePhpIniSettings(sanitized)
        _phpIniSettings.value = sanitized
        phpCliEngine.updateIniSettings(sanitized)
        phpFpmEngine.updateIniSettings(sanitized)

        val wasFpmRunning = phpFpmEngine.getStatus().state == EngineState.RUNNING
        val validation = phpFpmEngine.validate()
        val finalRes = if (validation.isSuccess && wasFpmRunning) {
            phpFpmEngine.restart()
        } else {
            validation
        }
        if (finalRes.isSuccess) {
            logger.info("php", "Saved and applied php.ini configuration (memory=${sanitized.memoryLimit}, upload=${sanitized.uploadMaxFilesize})")
        } else {
            logger.error("php", "php.ini validation failed: ${finalRes.exceptionOrNull()?.message}")
        }
        refreshStatuses()
        finalRes
    }

    suspend fun runPhpCliCommand(commandLine: String): Result<String> {
        val tokens = tokenizeCommandArgs(commandLine)
        val args = if (tokens.firstOrNull()?.equals("php", ignoreCase = true) == true) {
            tokens.drop(1).toTypedArray()
        } else {
            tokens.toTypedArray()
        }
        val finalArgs = if (args.isEmpty()) arrayOf("-v") else args
        val res = phpCliEngine.runCliCommand(finalArgs)
        return res.map { execRes ->
            val combined = buildString {
                if (execRes.stdout.isNotBlank()) append(execRes.stdout.trimEnd())
                if (execRes.stderr.isNotBlank()) {
                    if (isNotEmpty()) append('\n')
                    append(execRes.stderr.trimEnd())
                }
                if (isEmpty()) {
                    append("(exit code ${execRes.exitCode})")
                }
            }
            logger.info("php", "PHP CLI: php ${finalArgs.joinToString(" ")} -> exit=${execRes.exitCode}")
            combined
        }.onFailure { err ->
            logger.error("php", "PHP CLI execution failed: ${err.message}")
        }
    }

    suspend fun updateNginxNetworkConfig(port: Int, allowLan: Boolean): Result<Unit> {
        val current = nginxEngine.getStatus()
        if (current.state == EngineState.RUNNING) {
            return Result.failure(IllegalStateException("Stop Nginx before changing port or LAN binding"))
        }
        val res = nginxEngine.configureEndpoint(port, allowLan)
        if (res.isSuccess) {
            val updated = _userSettings.value.copy(nginxPort = port, allowLan = allowLan)
            websiteRegistry.saveSettings(updated)
            _userSettings.value = updated
            _nginxPort.value = port
            _allowLanAccess.value = allowLan
            logger.info("app", "Updated Nginx endpoint to ${if (allowLan) "0.0.0.0" else "127.0.0.1"}:$port")
        }
        refreshStatuses()
        return res
    }

    suspend fun updateAppearance(themeMode: AppThemeMode, language: AppLanguage): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val updated = _userSettings.value.copy(themeMode = themeMode, language = language)
            websiteRegistry.saveSettings(updated)
            _userSettings.value = updated
        }
    }

    suspend fun updateSecurityAndLogging(confirmDestructive: Boolean, debugLogging: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val updated = _userSettings.value.copy(
                confirmDestructiveActions = confirmDestructive,
                debugLogging = debugLogging
            )
            websiteRegistry.saveSettings(updated)
            _userSettings.value = updated
        }
    }

    suspend fun exportOfflineBackup(outputStream: OutputStream): Result<Int> = withContext(Dispatchers.IO) {
        val res = websiteRegistry.exportBackupZip(outputStream)
        res.onSuccess { count ->
            logger.info("app", "Exported offline backup ZIP ($count files)")
        }.onFailure { err ->
            logger.error("app", "Backup export failed: ${err.message}")
        }
        res
    }

    suspend fun clearTempCache(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            storageManager.nginxTempDir.walkTopDown()
                .filter { it.isFile && it.name != "nginx.pid" }
                .forEach { it.delete() }
            storageManager.phpTempDir.walkTopDown()
                .filter { it.isFile && it.name != "php-fpm.pid" && it.name != "php-fpm.sock" }
                .forEach { it.delete() }
            storageManager.phpOpcacheDir.walkTopDown()
                .filter { it.isFile }
                .forEach { it.delete() }
            logger.info("app", "Cleared temporary runtime and OPcache files")
            refreshWebsitesAndMetrics()
        }
    }

    suspend fun resetAppSettingsOnly(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val defaults = websiteRegistry.resetAppSettingsOnly()
            _userSettings.value = defaults
            _nginxPort.value = defaults.nginxPort
            _allowLanAccess.value = defaults.allowLan
            logger.info("app", "Reset app settings to defaults (websites and files preserved)")
        }
    }

    suspend fun runDiagnosticsSuite(): List<DiagnosticCheckResult> = withContext(Dispatchers.IO) {
        val results = mutableListOf<DiagnosticCheckResult>()

        // 1. Storage Access Test
        val storageOk = storageManager.rootDir.exists() && storageManager.rootDir.canWrite()
        results.add(
            DiagnosticCheckResult(
                name = "Storage Access Test",
                passed = storageOk,
                detail = if (storageOk) "Writable: ${storageManager.rootDir.absolutePath}" else "App internal directory not writable",
                suggestion = if (storageOk) null else "Re-verify app storage layout in Settings."
            )
        )

        // 2. JNI Native Supervisor Test
        val jniLoaded = NativeProcessSupervisor.isNativeLibraryLoaded()
        results.add(
            DiagnosticCheckResult(
                name = "JNI Native Core (liba10_core.so)",
                passed = jniLoaded,
                detail = if (jniLoaded) "Loaded successfully" else "Load failed: ${NativeProcessSupervisor.getLoadError()}",
                suggestion = if (jniLoaded) null else "Ensure arm64-v8a APK is installed on compatible device."
            )
        )

        // 3. Nginx Binary & Config Test
        val nginxBin = storageManager.getNativeLibraryFile("liba10_nginx.so")
        val nginxConfOk = nginxEngine.validate().isSuccess
        results.add(
            DiagnosticCheckResult(
                name = "Web Server & Configuration (nginx -t)",
                passed = nginxBin.exists() && nginxBin.canExecute() && nginxConfOk,
                detail = if (nginxBin.exists() && nginxConfOk) {
                    "liba10_nginx.so executable & nginx.conf valid"
                } else {
                    "Binary exists=${nginxBin.exists()}, configValid=$nginxConfOk"
                },
                suggestion = if (nginxConfOk) null else "Open Dashboard -> Verify Runtime or fix nginx.conf."
            )
        )

        // 4. Port Availability / Active Binding Test
        val nginxStatus = nginxEngine.getStatus()
        val port = _nginxPort.value
        val host = if (_allowLanAccess.value) "0.0.0.0" else "127.0.0.1"
        val portOk = if (nginxStatus.state == EngineState.RUNNING) {
            true
        } else {
            PortChecker.isPortAvailable(host, port)
        }
        results.add(
            DiagnosticCheckResult(
                name = "Port Availability ($host:$port)",
                passed = portOk,
                detail = when {
                    nginxStatus.state == EngineState.RUNNING -> "Actively bound by A10 Nginx (PID ${nginxStatus.pid})"
                    portOk -> "Port $port is free and ready to bind"
                    else -> "Port $port is occupied by another process"
                },
                suggestion = if (portOk) null else "Change HTTP port in Settings -> Network & Access."
            )
        )

        // 5. Network Interfaces Test
        val lanIps = PortChecker.getLocalLanIpv4Addresses()
        results.add(
            DiagnosticCheckResult(
                name = "Network Interfaces",
                passed = true,
                detail = if (lanIps.isEmpty()) "Loopback 127.0.0.1 ready (Offline / Airplane Mode)" else "Loopback + LAN IP(s): ${lanIps.joinToString()}"
            )
        )

        // 6. PHP CLI & PHP-FPM Runtime Test
        val phpCliBin = storageManager.getNativeLibraryFile("liba10_php_cli.so")
        val phpFpmBin = storageManager.getNativeLibraryFile("liba10_php_fpm.so")
        val phpCliOk = phpCliBin.exists() && phpCliBin.canExecute() && phpCliEngine.validate().isSuccess
        val phpFpmOk = phpFpmBin.exists() && phpFpmBin.canExecute() && phpFpmEngine.validate().isSuccess
        results.add(
            DiagnosticCheckResult(
                name = "PHP 8.3 CLI & PHP-FPM Runtime",
                passed = phpCliOk && phpFpmOk,
                detail = "CLI=${if (phpCliOk) "Ready" else "Missing/Error"}, FPM=${if (phpFpmOk) "Valid (php-fpm -t)" else "Missing/Error"}, socket=${phpFpmEngine.socketFile.absolutePath}",
                suggestion = if (phpCliOk && phpFpmOk) null else "Build/stage liba10_php_cli.so & liba10_php_fpm.so via CI or Settings -> Verify PHP Runtime."
            )
        )

        _diagnostics.value = results
        logger.info("app", "Executed diagnostic suite (${results.count { it.passed }}/${results.size} checks passed)")
        results
    }

    suspend fun importOfflineRuntimePackage(inputStream: InputStream): Result<RuntimeInstallResult> {
        val result = packageInstaller.installFromZipStream(inputStream)
        refreshStatuses()
        return result
    }

    suspend fun stopAllEngines() {
        nginxEngine.stop()
        phpFpmEngine.stop()
        refreshStatuses()
        context.stopService(Intent(context, A10ServerForegroundService::class.java))
    }

    private fun refreshWebsitesAndMetrics() {
        val activeFolder = nginxEngine.getActiveWebsiteFolder()
        _activeWebsiteFolder.value = activeFolder

        val records = websiteRegistry.loadWebsiteRecords()
        val mapped = records.mapNotNull { rec ->
            val dir = File(storageManager.websitesDir, rec.folderName)
            if (!dir.exists()) return@mapNotNull null
            val files = dir.listFiles()?.sortedBy { it.name }.orEmpty()
            LocalWebsite(
                id = rec.id,
                name = rec.name,
                folderName = rec.folderName,
                directory = dir,
                safTreeUri = rec.safTreeUri,
                safDisplayPath = rec.safDisplayPath,
                port = _nginxPort.value,
                engine = rec.engine,
                phpEnabled = rec.phpEnabled,
                fileCount = files.size,
                fileNamesPreview = files.take(15).map { it.name },
                isActiveRoot = rec.folderName == activeFolder,
                lastSyncedAt = rec.lastSyncedAt
            )
        }.sortedWith(compareBy<LocalWebsite> { it.folderName != "default" }.thenBy { it.name.lowercase(Locale.US) })

        _websites.value = mapped
        _deviceMetrics.value = collectDeviceMetrics()
    }

    private fun collectDeviceMetrics(): DeviceMetrics {
        var availStorage = "--"
        var totalStorage = "--"
        runCatching {
            val stat = StatFs(storageManager.rootDir.absolutePath)
            availStorage = formatBytes(stat.availableBytes)
            totalStorage = formatBytes(stat.totalBytes)
        }
        val runtimeBytes = websiteRegistry.computeDirectorySizeBytes(storageManager.rootDir)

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
            availableStorageText = availStorage,
            totalStorageText = totalStorage,
            runtimeStorageText = formatBytes(runtimeBytes),
            availableRamText = availRam,
            totalRamText = totalRam,
            cpuCores = Runtime.getRuntime().availableProcessors(),
            abiText = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"
        )
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val gb = bytes / (1024.0 * 1024.0 * 1024.0)
        if (gb >= 1.0) return String.format(Locale.US, "%.1f GB", gb)
        val mb = bytes / (1024.0 * 1024.0)
        if (mb >= 1.0) return String.format(Locale.US, "%.1f MB", mb)
        val kb = bytes / 1024.0
        return String.format(Locale.US, "%.0f KB", kb)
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

    private fun tokenizeCommandArgs(raw: String): List<String> {
        val args = mutableListOf<String>()
        val current = StringBuilder()
        var quoteChar: Char? = null
        var escaped = false

        for (ch in raw.trim()) {
            when {
                escaped -> {
                    current.append(ch)
                    escaped = false
                }
                ch == '\\' && quoteChar != '\'' -> {
                    escaped = true
                }
                quoteChar != null -> {
                    if (ch == quoteChar) {
                        quoteChar = null
                    } else {
                        current.append(ch)
                    }
                }
                ch == '"' || ch == '\'' -> {
                    quoteChar = ch
                }
                ch.isWhitespace() -> {
                    if (current.isNotEmpty()) {
                        args.add(current.toString())
                        current.setLength(0)
                    }
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotEmpty()) {
            args.add(current.toString())
        }
        return args
    }
}

private inline fun <T, R> Result<T>.flatMap(transform: (T) -> Result<R>): Result<R> =
    fold(onSuccess = { transform(it) }, onFailure = { Result.failure(it) })

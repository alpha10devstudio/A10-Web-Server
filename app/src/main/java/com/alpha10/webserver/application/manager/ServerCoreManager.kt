package com.alpha10.webserver.application.manager

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.StatFs
import com.alpha10.webserver.application.installer.RuntimeInstallResult
import com.alpha10.webserver.application.installer.RuntimePackageInstaller
import com.alpha10.webserver.domain.model.ApacheConfigSettings
import com.alpha10.webserver.domain.model.AppLanguage
import com.alpha10.webserver.domain.model.AppThemeMode
import com.alpha10.webserver.domain.model.DatabasePrivilege
import com.alpha10.webserver.domain.model.DatabaseSchemaInfo
import com.alpha10.webserver.domain.model.DatabaseUserInfo
import com.alpha10.webserver.domain.model.DeviceMetrics
import com.alpha10.webserver.domain.model.DiagnosticCheckResult
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.domain.model.LocalFileEntry
import com.alpha10.webserver.domain.model.LocalWebsite
import com.alpha10.webserver.domain.model.MariaDbSettings
import com.alpha10.webserver.domain.model.MySqlSettings
import com.alpha10.webserver.domain.model.PhpIniSettings
import com.alpha10.webserver.domain.model.SqlExecutionResult
import com.alpha10.webserver.infrastructure.engine.ApacheConfigGenerator
import com.alpha10.webserver.infrastructure.engine.ApacheEngine
import com.alpha10.webserver.infrastructure.engine.MariaDbEngine
import com.alpha10.webserver.infrastructure.engine.MariaDbInputValidator
import com.alpha10.webserver.infrastructure.engine.MySqlEngine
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ServerCoreManager(
    private val context: Context,
    val storageManager: A10StorageManager,
    val logger: A10Logger,
    private val nginxEngine: NginxEngine,
    private val apacheEngine: ApacheEngine,
    private val phpCliEngine: PhpCliEngine,
    private val phpFpmEngine: PhpFpmEngine,
    private val mariaDbEngine: MariaDbEngine,
    private val mySqlEngine: MySqlEngine,
    private val packageInstaller: RuntimePackageInstaller,
    private val websiteRegistry: WebsiteRegistryRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _engineStatuses = MutableStateFlow<Map<EngineType, EngineStatus>>(emptyMap())
    val engineStatuses: StateFlow<Map<EngineType, EngineStatus>> = _engineStatuses.asStateFlow()

    private val _userSettings = MutableStateFlow(AppUserSettings())
    val userSettings: StateFlow<AppUserSettings> = _userSettings.asStateFlow()

    private val _activeWebEngine = MutableStateFlow(EngineType.NGINX)
    val activeWebEngine: StateFlow<EngineType> = _activeWebEngine.asStateFlow()

    private val _phpIniSettings = MutableStateFlow(PhpIniSettings())
    val phpIniSettings: StateFlow<PhpIniSettings> = _phpIniSettings.asStateFlow()

    private val _apacheSettings = MutableStateFlow(ApacheConfigSettings())
    val apacheSettings: StateFlow<ApacheConfigSettings> = _apacheSettings.asStateFlow()

    private val _apacheModules = MutableStateFlow<List<String>>(emptyList())
    val apacheModules: StateFlow<List<String>> = _apacheModules.asStateFlow()

    private val _apacheSslReady = MutableStateFlow(false)
    val apacheSslReady: StateFlow<Boolean> = _apacheSslReady.asStateFlow()

    private val _mariadbSettings = MutableStateFlow(MariaDbSettings())
    val mariadbSettings: StateFlow<MariaDbSettings> = _mariadbSettings.asStateFlow()

    private val _mariadbDatabases = MutableStateFlow<List<DatabaseSchemaInfo>>(emptyList())
    val mariadbDatabases: StateFlow<List<DatabaseSchemaInfo>> = _mariadbDatabases.asStateFlow()

    private val _mariadbUsers = MutableStateFlow<List<DatabaseUserInfo>>(emptyList())
    val mariadbUsers: StateFlow<List<DatabaseUserInfo>> = _mariadbUsers.asStateFlow()

    private val _mariadbBackups = MutableStateFlow<List<File>>(emptyList())
    val mariadbBackups: StateFlow<List<File>> = _mariadbBackups.asStateFlow()

    private val _mysqlSettings = MutableStateFlow(MySqlSettings())
    val mysqlSettings: StateFlow<MySqlSettings> = _mysqlSettings.asStateFlow()

    private val _mysqlDatabases = MutableStateFlow<List<DatabaseSchemaInfo>>(emptyList())
    val mysqlDatabases: StateFlow<List<DatabaseSchemaInfo>> = _mysqlDatabases.asStateFlow()

    private val _mysqlUsers = MutableStateFlow<List<DatabaseUserInfo>>(emptyList())
    val mysqlUsers: StateFlow<List<DatabaseUserInfo>> = _mysqlUsers.asStateFlow()

    private val _mysqlBackups = MutableStateFlow<List<File>>(emptyList())
    val mysqlBackups: StateFlow<List<File>> = _mysqlBackups.asStateFlow()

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
        val loadedApacheSettings = websiteRegistry.loadApacheSettings()
        val loadedMariaDbSettings = websiteRegistry.loadMariaDbSettings()
        val loadedMySqlSettings = websiteRegistry.loadMySqlSettings()
        val records = websiteRegistry.loadWebsiteRecords()
        val activeRecord = records.firstOrNull { it.folderName == loadedSettings.activeSiteFolder }

        _userSettings.value = loadedSettings
        _activeWebEngine.value = loadedSettings.activeWebEngine
        _phpIniSettings.value = loadedPhpIni
        _apacheSettings.value = loadedApacheSettings
        _mariadbSettings.value = loadedMariaDbSettings
        _mysqlSettings.value = loadedMySqlSettings
        _nginxPort.value = loadedSettings.nginxPort
        _allowLanAccess.value = loadedSettings.allowLan
        _activeWebsiteFolder.value = loadedSettings.activeSiteFolder

        phpCliEngine.updateIniSettings(loadedPhpIni)
        phpFpmEngine.updateIniSettings(loadedPhpIni)
        mariaDbEngine.configureSettings(loadedMariaDbSettings)
        mySqlEngine.configureSettings(loadedMySqlSettings)

        nginxEngine.configureEndpoint(loadedSettings.nginxPort, loadedSettings.allowLan)
        nginxEngine.configurePhpIntegration(
            enabled = activeRecord?.phpEnabled == true,
            socketFile = phpFpmEngine.socketFile
        )
        if (File(storageManager.websitesDir, loadedSettings.activeSiteFolder).isDirectory) {
            nginxEngine.configureDocumentRoot(loadedSettings.activeSiteFolder)
        }

        val mappedWebsites = mapRecordsToLocalWebsites(records, loadedSettings.activeSiteFolder, loadedSettings.nginxPort)
        apacheEngine.configureEndpoint(loadedSettings.nginxPort, loadedSettings.allowLan)
        apacheEngine.configureSettings(loadedApacheSettings)
        apacheEngine.configureVirtualHosts(mappedWebsites, loadedSettings.activeSiteFolder, phpFpmEngine.socketFile)

        nginxEngine.install()
        apacheEngine.install()
        phpCliEngine.install()
        phpFpmEngine.install()
        mariaDbEngine.install()
        mySqlEngine.install()

        _phpExtensions.value = phpCliEngine.getLoadedExtensions()
        _apacheModules.value = apacheEngine.getLoadedModulesSnapshot()
        _apacheSslReady.value = apacheEngine.hasSslCertificate()
        refreshStatuses()
    }

    suspend fun refreshStatuses() {
        val nginxStatus = nginxEngine.getStatus()
        val apacheStatus = apacheEngine.getStatus()
        val phpCliStatus = phpCliEngine.getStatus()
        val phpFpmStatus = phpFpmEngine.getStatus()
        val mariadbStatus = mariaDbEngine.getStatus()
        val mysqlStatus = mySqlEngine.getStatus()

        _engineStatuses.value = mapOf(
            EngineType.NGINX to nginxStatus,
            EngineType.APACHE to apacheStatus,
            EngineType.PHP_CLI to phpCliStatus,
            EngineType.PHP_FPM to phpFpmStatus,
            EngineType.MARIADB to mariadbStatus,
            EngineType.MYSQL to mysqlStatus
        )
        _phpExtensions.value = phpCliEngine.getLoadedExtensions()
        _apacheModules.value = apacheEngine.getLoadedModulesSnapshot()
        _apacheSslReady.value = apacheEngine.hasSslCertificate()
        _mariadbBackups.value = mariaDbEngine.listBackupFiles()
        _mysqlBackups.value = mySqlEngine.listBackupFiles()
        if (mariadbStatus.state == EngineState.RUNNING) {
            refreshMariaDbMetadataInternal()
        } else {
            _mariadbDatabases.value = emptyList()
            _mariadbUsers.value = emptyList()
        }
        if (mysqlStatus.state == EngineState.RUNNING) {
            refreshMySqlMetadataInternal()
        } else {
            _mysqlDatabases.value = emptyList()
            _mysqlUsers.value = emptyList()
        }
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
                domainName = "$candidateSlug.localhost",
                safTreeUri = safUriString,
                safDisplayPath = displayPath,
                port = _nginxPort.value,
                engine = _activeWebEngine.value,
                phpEnabled = phpEnabled,
                lastSyncedAt = syncedTime
            )
            records.add(newRecord)
            websiteRegistry.saveWebsiteRecords(records)
            syncApacheVirtualHosts(records)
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
            syncApacheVirtualHosts(records)
            logger.info("php", "PHP-FPM ${if (enabled) "enabled" else "disabled"} for '${updated.name}'")
            updated
        }
        val updatedRecord = updateResult.getOrElse { return@withContext Result.failure(it) }

        if (enabled && (_activeWebsiteFolder.value == updatedRecord.folderName || _activeWebEngine.value == EngineType.APACHE)) {
            val fpmStatus = phpFpmEngine.getStatus()
            if (fpmStatus.isSupportedInCurrentBuild && fpmStatus.state != EngineState.RUNNING) {
                phpFpmEngine.start()
            }
        }

        val nginxRes = if (_activeWebsiteFolder.value == updatedRecord.folderName) {
            nginxEngine.configurePhpIntegration(enabled, phpFpmEngine.socketFile)
            val nginxState = nginxEngine.getStatus().state
            if (nginxState == EngineState.RUNNING) nginxEngine.restart() else nginxEngine.validate()
        } else {
            Result.success(Unit)
        }

        val apacheState = apacheEngine.getStatus().state
        val apacheRes = if (apacheState == EngineState.RUNNING) {
            apacheEngine.restart()
        } else if (apacheEngine.getStatus().isSupportedInCurrentBuild) {
            apacheEngine.validate()
        } else {
            Result.success(Unit)
        }

        refreshStatuses()
        when {
            _activeWebEngine.value == EngineType.APACHE && apacheRes.isFailure -> apacheRes
            nginxRes.isFailure -> nginxRes
            else -> Result.success(Unit)
        }
    }

    suspend fun updateWebsiteDomainName(siteId: String, rawDomain: String): Result<Unit> = withContext(Dispatchers.IO) {
        val updateResult = runCatching {
            val clean = rawDomain.trim().lowercase(Locale.US)
            require(clean.isNotEmpty() && Regex("^[a-z0-9.-]+$").matches(clean)) {
                "Enter a valid hostname (letters, numbers, dots, hyphens)"
            }
            val records = websiteRegistry.loadWebsiteRecords().toMutableList()
            val idx = records.indexOfFirst { it.id == siteId }
            require(idx >= 0) { "Website '$siteId' not found" }
            records[idx] = records[idx].copy(domainName = clean)
            websiteRegistry.saveWebsiteRecords(records)
            syncApacheVirtualHosts(records)
            logger.info("apache", "Updated VirtualHost ServerName for '${records[idx].name}' -> $clean")
        }
        if (updateResult.isFailure) return@withContext updateResult

        val apacheStatus = apacheEngine.getStatus()
        val finalRes = if (apacheStatus.state == EngineState.RUNNING) {
            apacheEngine.restart()
        } else if (apacheStatus.isSupportedInCurrentBuild) {
            apacheEngine.validate()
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
                syncApacheVirtualHosts(records)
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
            } else {
                syncApacheVirtualHosts(records)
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

        val nginxStatus = nginxEngine.getStatus()
        val apacheStatus = apacheEngine.getStatus()
        val phpEnabled = matchingRecord?.phpEnabled == true
        val configRes = withContext(Dispatchers.IO) {
            nginxEngine.configurePhpIntegration(phpEnabled, phpFpmEngine.socketFile)
                .flatMap { nginxEngine.configureDocumentRoot(folderName) }
                .flatMap {
                    apacheEngine.configureVirtualHosts(
                        mapRecordsToLocalWebsites(records, folderName, _nginxPort.value),
                        folderName,
                        phpFpmEngine.socketFile
                    )
                }
        }
        if (configRes.isFailure) return configRes

        val updatedSettings = _userSettings.value.copy(activeSiteFolder = folderName)
        websiteRegistry.saveSettings(updatedSettings)
        _userSettings.value = updatedSettings
        _activeWebsiteFolder.value = folderName
        logger.info("app", "Switched active document root to websites/$folderName (phpEnabled=$phpEnabled)")

        if ((nginxStatus.state == EngineState.RUNNING || apacheStatus.state == EngineState.RUNNING) &&
            phpEnabled &&
            phpFpmEngine.getStatus().let { it.isSupportedInCurrentBuild && it.state != EngineState.RUNNING }
        ) {
            phpFpmEngine.start()
        }

        val finalResult = when {
            apacheStatus.state == EngineState.RUNNING -> apacheEngine.restart()
            nginxStatus.state == EngineState.RUNNING -> nginxEngine.restart()
            _activeWebEngine.value == EngineType.APACHE && apacheStatus.isSupportedInCurrentBuild -> apacheEngine.validate()
            nginxStatus.isSupportedInCurrentBuild -> nginxEngine.validate()
            else -> Result.success(Unit)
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
        if (res.isSuccess) {
            val canonical = file.canonicalPath
            when {
                file.name == "nginx.conf" -> nginxEngine.validate()
                file.name == "httpd.conf" || file.parentFile?.name == "vhosts" -> apacheEngine.validate()
                canonical == mariaDbEngine.myCnfFile.canonicalPath -> mariaDbEngine.validate()
                canonical == mySqlEngine.myCnfFile.canonicalPath -> mySqlEngine.validate()
            }
        }
        res
    }

    fun getNginxConfFile(): File = File(storageManager.nginxConfigDir, "nginx.conf")

    fun getApacheConfFile(): File = apacheEngine.confFile

    fun getMariaDbConfFile(): File = mariaDbEngine.myCnfFile

    fun getMySqlConfFile(): File = mySqlEngine.myCnfFile

    fun getWebsiteVhostFile(folderName: String): File = apacheEngine.getVhostFile(folderName)

    suspend fun readNginxLogFile(logName: String): String = withContext(Dispatchers.IO) {
        val file = File(storageManager.getLogDir("nginx"), logName)
        if (!file.exists()) return@withContext ""
        runCatching { file.readLines().takeLast(120).joinToString("\n") }.getOrDefault("")
    }

    suspend fun readApacheLogFile(logName: String): String = withContext(Dispatchers.IO) {
        val file = File(storageManager.getLogDir("apache"), logName)
        if (!file.exists()) return@withContext ""
        runCatching { file.readLines().takeLast(120).joinToString("\n") }.getOrDefault("")
    }

    suspend fun readPhpLogFile(logName: String): String = withContext(Dispatchers.IO) {
        val file = File(storageManager.getLogDir("php"), logName)
        if (!file.exists()) return@withContext ""
        runCatching { file.readLines().takeLast(120).joinToString("\n") }.getOrDefault("")
    }

    suspend fun readMariaDbErrorLog(): String = withContext(Dispatchers.IO) {
        mariaDbEngine.readErrorLogTail(140)
    }

    suspend fun readMySqlErrorLog(): String = withContext(Dispatchers.IO) {
        mySqlEngine.readErrorLogTail(140)
    }

    suspend fun selectWebServerEngine(target: EngineType): Result<Unit> {
        require(target == EngineType.NGINX || target == EngineType.APACHE) {
            "Only Nginx or Apache can be selected as the active web server"
        }
        val current = _activeWebEngine.value
        if (current == target) return Result.success(Unit)

        val nginxRunning = nginxEngine.getStatus().state == EngineState.RUNNING
        val apacheRunning = apacheEngine.getStatus().state == EngineState.RUNNING
        val wasAnyWebRunning = nginxRunning || apacheRunning

        if (nginxRunning) {
            val stopRes = nginxEngine.stop()
            if (stopRes.isFailure) {
                refreshStatuses()
                return stopRes
            }
        }
        if (apacheRunning) {
            val stopRes = apacheEngine.stop()
            if (stopRes.isFailure) {
                refreshStatuses()
                return stopRes
            }
        }

        val updatedSettings = _userSettings.value.copy(activeWebEngine = target)
        withContext(Dispatchers.IO) {
            websiteRegistry.saveSettings(updatedSettings)
            val records = websiteRegistry.loadWebsiteRecords()
            syncApacheVirtualHosts(records)
        }
        _userSettings.value = updatedSettings
        _activeWebEngine.value = target
        logger.info("app", "Active Web Server switched from ${current.displayName} to ${target.displayName}")

        val startRes = if (wasAnyWebRunning) {
            val targetSupported = if (target == EngineType.APACHE) {
                apacheEngine.getStatus().isSupportedInCurrentBuild
            } else {
                nginxEngine.getStatus().isSupportedInCurrentBuild
            }
            if (targetSupported) {
                if (target == EngineType.APACHE) startApache() else startNginx()
            } else {
                refreshStatuses()
                stopForegroundServiceIfIdle()
                Result.success(Unit)
            }
        } else {
            refreshStatuses()
            Result.success(Unit)
        }
        return startRes
    }

    suspend fun startActiveWebServer(): Result<Unit> =
        if (_activeWebEngine.value == EngineType.APACHE) startApache() else startNginx()

    suspend fun stopActiveWebServer(): Result<Unit> =
        if (_activeWebEngine.value == EngineType.APACHE) stopApache() else stopNginx()

    suspend fun restartActiveWebServer(): Result<Unit> =
        if (_activeWebEngine.value == EngineType.APACHE) restartApache() else restartNginx()

    suspend fun validateActiveWebServerConfig(): Result<Unit> =
        if (_activeWebEngine.value == EngineType.APACHE) validateApacheConfig() else validateNginxConfig()

    suspend fun verifyActiveWebServerRuntime(): Result<Unit> =
        if (_activeWebEngine.value == EngineType.APACHE) verifyApacheRuntime() else installOrResetNginxConfig()

    suspend fun startNginx(): Result<Unit> {
        if (apacheEngine.getStatus().state == EngineState.RUNNING) {
            return Result.failure(
                IllegalStateException("Apache HTTP Server is currently running on port ${_nginxPort.value}. Stop Apache or switch engine first.")
            )
        }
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
        if (apacheEngine.getStatus().state == EngineState.RUNNING) {
            return Result.failure(
                IllegalStateException("Apache HTTP Server is currently running on port ${_nginxPort.value}. Stop Apache first.")
            )
        }
        val res = nginxEngine.restart()
        refreshStatuses()
        if (res.isSuccess) {
            startForegroundService()
        }
        return res
    }

    suspend fun startApache(): Result<Unit> {
        if (nginxEngine.getStatus().state == EngineState.RUNNING) {
            return Result.failure(
                IllegalStateException("Nginx is currently running on port ${_nginxPort.value}. Stop Nginx or switch engine first.")
            )
        }
        val anyPhpSite = _websites.value.any { it.phpEnabled }
        if (anyPhpSite && phpFpmEngine.getStatus().let { it.isSupportedInCurrentBuild && it.state != EngineState.RUNNING }) {
            phpFpmEngine.start()
        }
        val res = apacheEngine.start()
        refreshStatuses()
        if (res.isSuccess) {
            startForegroundService()
        }
        return res
    }

    suspend fun stopApache(): Result<Unit> {
        val res = apacheEngine.stop()
        refreshStatuses()
        stopForegroundServiceIfIdle()
        return res
    }

    suspend fun restartApache(): Result<Unit> {
        if (nginxEngine.getStatus().state == EngineState.RUNNING) {
            return Result.failure(
                IllegalStateException("Nginx is currently running on port ${_nginxPort.value}. Stop Nginx first.")
            )
        }
        val res = apacheEngine.restart()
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

    suspend fun startMariaDb(): Result<Unit> {
        val res = mariaDbEngine.start()
        refreshStatuses()
        if (res.isSuccess) {
            startForegroundService()
        }
        return res
    }

    suspend fun stopMariaDb(): Result<Unit> {
        val res = mariaDbEngine.stop()
        refreshStatuses()
        stopForegroundServiceIfIdle()
        return res
    }

    suspend fun restartMariaDb(): Result<Unit> {
        val res = mariaDbEngine.restart()
        refreshStatuses()
        if (res.isSuccess) {
            startForegroundService()
        }
        return res
    }

    suspend fun validateMariaDbConfig(): Result<Unit> {
        val res = mariaDbEngine.validate()
        if (res.isSuccess) {
            logger.info("mariadb", "MariaDB configuration validation (--validate-config) passed")
        } else {
            logger.error("mariadb", "MariaDB config validation failed: ${res.exceptionOrNull()?.message}")
        }
        return res
    }

    suspend fun verifyMariaDbRuntime(): Result<Unit> {
        val res = mariaDbEngine.install()
        refreshStatuses()
        return res
    }

    suspend fun updateMariaDbSettings(settings: MariaDbSettings): Result<Unit> = withContext(Dispatchers.IO) {
        val sanitized = settings.copy(
            port = settings.port.coerceIn(1024, 65535),
            innodbBufferPoolSizeMb = settings.innodbBufferPoolSizeMb.coerceIn(16, 512),
            maxConnections = settings.maxConnections.coerceIn(10, 200)
        )
        val configRes = mariaDbEngine.configureSettings(sanitized)
        if (configRes.isFailure) return@withContext configRes

        websiteRegistry.saveMariaDbSettings(sanitized)
        _mariadbSettings.value = sanitized

        val status = mariaDbEngine.getStatus()
        val finalRes = when {
            status.state == EngineState.RUNNING -> mariaDbEngine.restart()
            status.isSupportedInCurrentBuild -> mariaDbEngine.validate()
            else -> Result.success(Unit)
        }
        if (finalRes.isSuccess) {
            logger.info("mariadb", "Saved my.cnf (${sanitized.bindAddress}:${sanitized.port}, buffer=${sanitized.innodbBufferPoolSizeMb}M)")
        }
        refreshStatuses()
        finalRes
    }

    suspend fun changeMariaDbRootPassword(newPassword: String): Result<Unit> {
        val res = mariaDbEngine.changeRootPassword(newPassword)
        if (res.isSuccess) {
            val updated = _mariadbSettings.value.copy(hasRootPassword = newPassword.isNotEmpty())
            websiteRegistry.saveMariaDbSettings(updated)
            _mariadbSettings.value = updated
        }
        refreshStatuses()
        return res
    }

    suspend fun refreshMariaDbMetadata(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            refreshMariaDbMetadataInternal()
        }
    }

    suspend fun createMariaDbDatabase(name: String, charset: String, collation: String): Result<Unit> {
        val res = mariaDbEngine.createDatabase(name, charset, collation)
        if (res.isSuccess) refreshStatuses()
        return res
    }

    suspend fun dropMariaDbDatabase(name: String): Result<Unit> {
        val res = mariaDbEngine.dropDatabase(name)
        if (res.isSuccess) refreshStatuses()
        return res
    }

    suspend fun listMariaDbTables(databaseName: String): Result<List<String>> =
        mariaDbEngine.listTables(databaseName)

    suspend fun createMariaDbUser(username: String, host: String, password: String): Result<Unit> {
        val res = mariaDbEngine.createUser(username, host, password)
        if (res.isSuccess) refreshStatuses()
        return res
    }

    suspend fun dropMariaDbUser(username: String, host: String): Result<Unit> {
        val res = mariaDbEngine.dropUser(username, host)
        if (res.isSuccess) refreshStatuses()
        return res
    }

    suspend fun grantMariaDbPrivileges(
        username: String,
        host: String,
        databaseName: String,
        privilege: DatabasePrivilege
    ): Result<Unit> {
        val res = mariaDbEngine.grantPrivileges(username, host, databaseName, privilege)
        if (res.isSuccess) refreshStatuses()
        return res
    }

    suspend fun revokeMariaDbPrivileges(username: String, host: String, databaseName: String): Result<Unit> {
        val res = mariaDbEngine.revokeAllPrivileges(username, host, databaseName)
        if (res.isSuccess) refreshStatuses()
        return res
    }

    suspend fun executeMariaDbSql(sql: String, databaseName: String?): Result<SqlExecutionResult> {
        val res = mariaDbEngine.executeSql(sql, databaseName)
        if (res.isSuccess) {
            withContext(Dispatchers.IO) { refreshMariaDbMetadataInternal() }
        }
        return res
    }

    suspend fun createLocalMariaDbBackup(databaseName: String?): Result<File> = withContext(Dispatchers.IO) {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val base = databaseName?.takeIf { it.isNotBlank() }?.let { MariaDbInputValidator.validateDatabaseName(it) } ?: "all_databases"
        val destFile = File(storageManager.mariadbBackupsDir, "${base}_$stamp.sql")
        val res = mariaDbEngine.exportDatabaseSql(databaseName, destFile)
        _mariadbBackups.value = mariaDbEngine.listBackupFiles()
        refreshWebsitesAndMetrics()
        res
    }

    suspend fun restoreLocalMariaDbBackup(backupFile: File, databaseName: String?): Result<Unit> {
        val res = mariaDbEngine.importSqlFile(backupFile, databaseName)
        if (res.isSuccess) refreshStatuses()
        return res
    }

    suspend fun deleteLocalMariaDbBackup(backupFile: File): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val canonicalTarget = backupFile.canonicalPath
            val backupsRoot = storageManager.mariadbBackupsDir.canonicalPath
            require(canonicalTarget.startsWith("$backupsRoot${File.separator}")) {
                "Backup path outside MariaDB backup sandbox blocked"
            }
            if (backupFile.exists() && !backupFile.delete()) {
                error("Unable to delete ${backupFile.name}")
            }
            _mariadbBackups.value = mariaDbEngine.listBackupFiles()
            refreshWebsitesAndMetrics()
        }
    }

    suspend fun exportMariaDbDumpToStream(databaseName: String?, outputStream: OutputStream): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val tempFile = File.createTempFile("a10_export_", ".sql", storageManager.mariadbTempDir)
                try {
                    mariaDbEngine.exportDatabaseSql(databaseName, tempFile).getOrThrow()
                    var bytesWritten = 0L
                    tempFile.inputStream().use { input ->
                        bytesWritten = input.copyTo(outputStream)
                    }
                    bytesWritten.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                } finally {
                    tempFile.delete()
                }
            }
        }

    suspend fun importMariaDbSqlFromStream(inputStream: InputStream, databaseName: String?): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val tempFile = File.createTempFile("a10_import_", ".sql", storageManager.mariadbTempDir)
                try {
                    tempFile.outputStream().use { out ->
                        inputStream.copyTo(out)
                    }
                    mariaDbEngine.importSqlFile(tempFile, databaseName).getOrThrow()
                } finally {
                    tempFile.delete()
                }
                refreshStatuses()
            }
        }

    suspend fun startMySql(): Result<Unit> {
        val res = mySqlEngine.start()
        refreshStatuses()
        if (res.isSuccess) {
            startForegroundService()
        }
        return res
    }

    suspend fun stopMySql(): Result<Unit> {
        val res = mySqlEngine.stop()
        refreshStatuses()
        stopForegroundServiceIfIdle()
        return res
    }

    suspend fun restartMySql(): Result<Unit> {
        val res = mySqlEngine.restart()
        refreshStatuses()
        if (res.isSuccess) {
            startForegroundService()
        }
        return res
    }

    suspend fun validateMySqlConfig(): Result<Unit> {
        val res = mySqlEngine.validate()
        if (res.isSuccess) {
            logger.info("mysql", "MySQL configuration validation (--validate-config) passed")
        } else {
            logger.error("mysql", "MySQL config validation failed: ${res.exceptionOrNull()?.message}")
        }
        return res
    }

    suspend fun verifyMySqlRuntime(): Result<Unit> {
        val res = mySqlEngine.install()
        refreshStatuses()
        return res
    }

    suspend fun updateMySqlSettings(settings: MySqlSettings): Result<Unit> = withContext(Dispatchers.IO) {
        val sanitized = settings.copy(
            port = settings.port.coerceIn(1024, 65535),
            innodbBufferPoolSizeMb = settings.innodbBufferPoolSizeMb.coerceIn(16, 512),
            maxConnections = settings.maxConnections.coerceIn(10, 200)
        )
        val configRes = mySqlEngine.configureSettings(sanitized)
        if (configRes.isFailure) return@withContext configRes

        websiteRegistry.saveMySqlSettings(sanitized)
        _mysqlSettings.value = sanitized

        val status = mySqlEngine.getStatus()
        val finalRes = when {
            status.state == EngineState.RUNNING -> mySqlEngine.restart()
            status.isSupportedInCurrentBuild -> mySqlEngine.validate()
            else -> Result.success(Unit)
        }
        if (finalRes.isSuccess) {
            logger.info("mysql", "Saved MySQL my.cnf (${sanitized.bindAddress}:${sanitized.port}, buffer=${sanitized.innodbBufferPoolSizeMb}M)")
        }
        refreshStatuses()
        finalRes
    }

    suspend fun changeMySqlRootPassword(newPassword: String): Result<Unit> {
        val res = mySqlEngine.changeRootPassword(newPassword)
        if (res.isSuccess) {
            val updated = _mysqlSettings.value.copy(hasRootPassword = newPassword.isNotEmpty())
            websiteRegistry.saveMySqlSettings(updated)
            _mysqlSettings.value = updated
        }
        refreshStatuses()
        return res
    }

    suspend fun refreshMySqlMetadata(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            refreshMySqlMetadataInternal()
        }
    }

    suspend fun createMySqlDatabase(name: String, charset: String, collation: String): Result<Unit> {
        val res = mySqlEngine.createDatabase(name, charset, collation)
        if (res.isSuccess) refreshStatuses()
        return res
    }

    suspend fun dropMySqlDatabase(name: String): Result<Unit> {
        val res = mySqlEngine.dropDatabase(name)
        if (res.isSuccess) refreshStatuses()
        return res
    }

    suspend fun listMySqlTables(databaseName: String): Result<List<String>> =
        mySqlEngine.listTables(databaseName)

    suspend fun createMySqlUser(username: String, host: String, password: String): Result<Unit> {
        val res = mySqlEngine.createUser(username, host, password)
        if (res.isSuccess) refreshStatuses()
        return res
    }

    suspend fun dropMySqlUser(username: String, host: String): Result<Unit> {
        val res = mySqlEngine.dropUser(username, host)
        if (res.isSuccess) refreshStatuses()
        return res
    }

    suspend fun grantMySqlPrivileges(
        username: String,
        host: String,
        databaseName: String,
        privilege: DatabasePrivilege
    ): Result<Unit> {
        val res = mySqlEngine.grantPrivileges(username, host, databaseName, privilege)
        if (res.isSuccess) refreshStatuses()
        return res
    }

    suspend fun revokeMySqlPrivileges(username: String, host: String, databaseName: String): Result<Unit> {
        val res = mySqlEngine.revokeAllPrivileges(username, host, databaseName)
        if (res.isSuccess) refreshStatuses()
        return res
    }

    suspend fun executeMySqlSql(sql: String, databaseName: String?): Result<SqlExecutionResult> {
        val res = mySqlEngine.executeSql(sql, databaseName)
        if (res.isSuccess) {
            withContext(Dispatchers.IO) { refreshMySqlMetadataInternal() }
        }
        return res
    }

    suspend fun createLocalMySqlBackup(databaseName: String?): Result<File> = withContext(Dispatchers.IO) {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val base = databaseName?.takeIf { it.isNotBlank() }?.let { MariaDbInputValidator.validateDatabaseName(it) } ?: "all_databases"
        val destFile = File(storageManager.mysqlBackupsDir, "${base}_$stamp.sql")
        val res = mySqlEngine.exportDatabaseSql(databaseName, destFile)
        _mysqlBackups.value = mySqlEngine.listBackupFiles()
        refreshWebsitesAndMetrics()
        res
    }

    suspend fun restoreLocalMySqlBackup(backupFile: File, databaseName: String?): Result<Unit> {
        val res = mySqlEngine.importSqlFile(backupFile, databaseName)
        if (res.isSuccess) refreshStatuses()
        return res
    }

    suspend fun deleteLocalMySqlBackup(backupFile: File): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val canonicalTarget = backupFile.canonicalPath
            val backupsRoot = storageManager.mysqlBackupsDir.canonicalPath
            require(canonicalTarget.startsWith("$backupsRoot${File.separator}")) {
                "Backup path outside MySQL backup sandbox blocked"
            }
            if (backupFile.exists() && !backupFile.delete()) {
                error("Unable to delete ${backupFile.name}")
            }
            _mysqlBackups.value = mySqlEngine.listBackupFiles()
            refreshWebsitesAndMetrics()
        }
    }

    suspend fun exportMySqlDumpToStream(databaseName: String?, outputStream: OutputStream): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val tempFile = File.createTempFile("a10_mysql_export_", ".sql", storageManager.mysqlTempDir)
                try {
                    mySqlEngine.exportDatabaseSql(databaseName, tempFile).getOrThrow()
                    var bytesWritten = 0L
                    tempFile.inputStream().use { input ->
                        bytesWritten = input.copyTo(outputStream)
                    }
                    bytesWritten.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                } finally {
                    tempFile.delete()
                }
            }
        }

    suspend fun importMySqlSqlFromStream(inputStream: InputStream, databaseName: String?): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val tempFile = File.createTempFile("a10_mysql_import_", ".sql", storageManager.mysqlTempDir)
                try {
                    tempFile.outputStream().use { out ->
                        inputStream.copyTo(out)
                    }
                    mySqlEngine.importSqlFile(tempFile, databaseName).getOrThrow()
                } finally {
                    tempFile.delete()
                }
                refreshStatuses()
            }
        }

    suspend fun startAllServices(): Result<Unit> {
        val fpmStatus = phpFpmEngine.getStatus()
        val fpmRes = if (fpmStatus.isSupportedInCurrentBuild) phpFpmEngine.start() else Result.success(Unit)
        val dbStatus = mariaDbEngine.getStatus()
        val dbRes = if (dbStatus.isSupportedInCurrentBuild) mariaDbEngine.start() else Result.success(Unit)
        val webRes = startActiveWebServer()
        refreshStatuses()
        if (webRes.isSuccess ||
            (fpmStatus.isSupportedInCurrentBuild && fpmRes.isSuccess) ||
            (dbStatus.isSupportedInCurrentBuild && dbRes.isSuccess)
        ) {
            startForegroundService()
        }
        return when {
            webRes.isFailure -> webRes
            fpmRes.isFailure -> fpmRes
            dbRes.isFailure -> dbRes
            else -> Result.success(Unit)
        }
    }

    suspend fun stopAllServices(): Result<Unit> {
        val nginxRes = nginxEngine.stop()
        val apacheRes = apacheEngine.stop()
        val fpmRes = phpFpmEngine.stop()
        val dbRes = mariaDbEngine.stop()
        val mysqlRes = mySqlEngine.stop()
        refreshStatuses()
        stopForegroundServiceIfIdle()
        return when {
            nginxRes.isFailure -> nginxRes
            apacheRes.isFailure -> apacheRes
            fpmRes.isFailure -> fpmRes
            dbRes.isFailure -> dbRes
            mysqlRes.isFailure -> mysqlRes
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

    suspend fun validateApacheConfig(): Result<Unit> {
        val res = apacheEngine.validate()
        if (res.isSuccess) {
            logger.info("apache", "Configuration validation (httpd -t) passed")
        } else {
            logger.error("apache", "Configuration validation failed: ${res.exceptionOrNull()?.message}")
        }
        return res
    }

    suspend fun installOrResetNginxConfig(): Result<Unit> {
        val res = nginxEngine.install()
        refreshStatuses()
        return res
    }

    suspend fun verifyApacheRuntime(): Result<Unit> {
        val res = apacheEngine.install()
        _apacheModules.value = apacheEngine.getLoadedModulesSnapshot()
        _apacheSslReady.value = apacheEngine.hasSslCertificate()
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

    suspend fun updateApacheSettings(settings: ApacheConfigSettings): Result<Unit> = withContext(Dispatchers.IO) {
        val sanitized = settings.copy(
            httpsPort = settings.httpsPort.coerceIn(1024, 65535),
            maxRequestWorkers = settings.maxRequestWorkers.coerceIn(4, 64)
        )
        val configRes = apacheEngine.configureSettings(sanitized)
        if (configRes.isFailure) return@withContext configRes

        websiteRegistry.saveApacheSettings(sanitized)
        _apacheSettings.value = sanitized
        val records = websiteRegistry.loadWebsiteRecords()
        syncApacheVirtualHosts(records)

        val wasApacheRunning = apacheEngine.getStatus().state == EngineState.RUNNING
        val apacheSupported = apacheEngine.getStatus().isSupportedInCurrentBuild
        val finalRes = when {
            wasApacheRunning -> apacheEngine.restart()
            apacheSupported -> apacheEngine.validate()
            else -> Result.success(Unit)
        }
        if (finalRes.isSuccess) {
            logger.info("apache", "Saved httpd.conf settings (https=${sanitized.httpsEnabled}, htaccess=${sanitized.allowHtaccess}, rewrite=${sanitized.enableRewrite})")
        } else {
            logger.error("apache", "Apache config apply failed: ${finalRes.exceptionOrNull()?.message}")
        }
        refreshStatuses()
        finalRes
    }

    suspend fun generateApacheSelfSignedCert(): Result<Unit> = withContext(Dispatchers.IO) {
        val res = runCatching {
            storageManager.ensureDirectoryLayout().getOrThrow()
            val phpStatus = phpCliEngine.getStatus()
            require(phpStatus.isSupportedInCurrentBuild) {
                "PHP CLI runtime is required to generate an offline RSA/X.509 SSL certificate."
            }
            val scriptFile = File(storageManager.phpTempDir, "gen_apache_ssl.php")
            scriptFile.writeText(
                ApacheConfigGenerator.generateSelfSignedCertPhpScript(
                    certFile = apacheEngine.sslCertFile,
                    keyFile = apacheEngine.sslKeyFile
                )
            )
            try {
                val execRes = phpCliEngine.runCliCommand(arrayOf(scriptFile.absolutePath)).getOrThrow()
                if (execRes.exitCode != 0 || !apacheEngine.hasSslCertificate()) {
                    error("Certificate generation failed: ${(execRes.stderr + "\n" + execRes.stdout).trim()}")
                }
            } finally {
                scriptFile.delete()
            }
            val records = websiteRegistry.loadWebsiteRecords()
            syncApacheVirtualHosts(records)
            logger.info("apache", "Generated offline self-signed SSL certificate at ${apacheEngine.sslCertFile.absolutePath}")
        }
        if (res.isSuccess && apacheEngine.getStatus().state == EngineState.RUNNING) {
            apacheEngine.restart()
        }
        refreshStatuses()
        res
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
        if (nginxEngine.getStatus().state == EngineState.RUNNING ||
            apacheEngine.getStatus().state == EngineState.RUNNING
        ) {
            return Result.failure(IllegalStateException("Stop running web server before changing port or LAN binding"))
        }
        val nginxRes = nginxEngine.configureEndpoint(port, allowLan)
        val apacheRes = apacheEngine.configureEndpoint(port, allowLan)
        if (nginxRes.isSuccess && apacheRes.isSuccess) {
            val updated = _userSettings.value.copy(nginxPort = port, allowLan = allowLan)
            websiteRegistry.saveSettings(updated)
            _userSettings.value = updated
            _nginxPort.value = port
            _allowLanAccess.value = allowLan
            logger.info("app", "Updated HTTP endpoint to ${if (allowLan) "0.0.0.0" else "127.0.0.1"}:$port")
        }
        refreshStatuses()
        return if (nginxRes.isFailure) nginxRes else apacheRes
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
            storageManager.apacheTempDir.walkTopDown()
                .filter { it.isFile && it.name != "httpd.pid" }
                .forEach { it.delete() }
            storageManager.phpTempDir.walkTopDown()
                .filter { it.isFile && it.name != "php-fpm.pid" && it.name != "php-fpm.sock" }
                .forEach { it.delete() }
            storageManager.mariadbTempDir.walkTopDown()
                .filter { it.isFile && it.name != "mysqld.pid" && it.name != "mysqld.sock" }
                .forEach { it.delete() }
            storageManager.mysqlTempDir.walkTopDown()
                .filter { it.isFile && it.name != "mysqld.pid" && it.name != "mysql.sock" }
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
        val apacheStatus = apacheEngine.getStatus()
        val port = _nginxPort.value
        val host = if (_allowLanAccess.value) "0.0.0.0" else "127.0.0.1"
        val portOk = if (nginxStatus.state == EngineState.RUNNING || apacheStatus.state == EngineState.RUNNING) {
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
                    apacheStatus.state == EngineState.RUNNING -> "Actively bound by A10 Apache (PID ${apacheStatus.pid})"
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

        // 7. Apache HTTP Server & Virtual Hosts Test
        val apacheBin = storageManager.getNativeLibraryFile("liba10_apache.so")
        val apacheConfOk = apacheEngine.validate().isSuccess
        results.add(
            DiagnosticCheckResult(
                name = "Apache HTTP Server & Virtual Hosts (httpd -t)",
                passed = apacheBin.exists() && apacheBin.canExecute() && apacheConfOk,
                detail = if (apacheBin.exists() && apacheConfOk) {
                    "liba10_apache.so executable & httpd.conf valid (${_apacheModules.value.size} static modules)"
                } else {
                    "Binary exists=${apacheBin.exists()}, configValid=$apacheConfOk"
                },
                suggestion = if (apacheConfOk) null else "Build/stage liba10_apache.so via CI or Settings -> Verify Apache."
            )
        )

        // 8. MariaDB 10.11 Runtime & Bootstrap Test
        val mariaBin = storageManager.getNativeLibraryFile("liba10_mariadbd.so")
        val mariaClientBin = storageManager.getNativeLibraryFile("liba10_mariadb.so")
        val mariaDumpBin = storageManager.getNativeLibraryFile("liba10_mariadb_dump.so")
        val mariaConfOk = mariaDbEngine.validate().isSuccess
        val errmsgOk = File(storageManager.mariadbShareDir, "english/errmsg.sys").exists()
        val mariaAllOk = mariaBin.exists() && mariaBin.canExecute() &&
            mariaClientBin.exists() && mariaDumpBin.exists() && errmsgOk && mariaConfOk
        results.add(
            DiagnosticCheckResult(
                name = "MariaDB 10.11 Server & Client Runtime",
                passed = mariaAllOk,
                detail = "mariadbd=${mariaBin.exists()}, client=${mariaClientBin.exists()}, dump=${mariaDumpBin.exists()}, errmsg=$errmsgOk, configValid=$mariaConfOk",
                suggestion = if (mariaAllOk) null else "Build/stage liba10_mariadb*.so + share assets via CI or Settings -> Verify MariaDB."
            )
        )

        // 9. MySQL 8.0 Experimental Runtime Test
        val mysqlBin = storageManager.getNativeLibraryFile("liba10_mysqld.so")
        val mysqlClientBin = storageManager.getNativeLibraryFile("liba10_mysql.so")
        val mysqlDumpBin = storageManager.getNativeLibraryFile("liba10_mysqldump.so")
        val mysqlConfOk = mySqlEngine.validate().isSuccess
        val mysqlErrmsgOk = File(storageManager.mysqlShareDir, "english/errmsg.sys").exists()
        val mysqlAllOk = mysqlBin.exists() && mysqlBin.canExecute() &&
            mysqlClientBin.exists() && mysqlDumpBin.exists() && mysqlErrmsgOk && mysqlConfOk
        results.add(
            DiagnosticCheckResult(
                name = "MySQL 8.0 Experimental Runtime (--validate-config)",
                passed = mysqlAllOk,
                detail = "mysqld=${mysqlBin.exists()}, client=${mysqlClientBin.exists()}, dump=${mysqlDumpBin.exists()}, errmsg=$mysqlErrmsgOk, configValid=$mysqlConfOk",
                suggestion = if (mysqlAllOk) null else "Build/stage liba10_mysqld*.so + mysql assets via CI or Settings -> Verify MySQL."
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
        apacheEngine.stop()
        phpFpmEngine.stop()
        mariaDbEngine.stop()
        mySqlEngine.stop()
        refreshStatuses()
        context.stopService(Intent(context, A10ServerForegroundService::class.java))
    }

    private suspend fun refreshMariaDbMetadataInternal() {
        mariaDbEngine.listDatabases().onSuccess { _mariadbDatabases.value = it }
        mariaDbEngine.listUsers().onSuccess { _mariadbUsers.value = it }
        _mariadbBackups.value = mariaDbEngine.listBackupFiles()
    }

    private suspend fun refreshMySqlMetadataInternal() {
        mySqlEngine.listDatabases().onSuccess { _mysqlDatabases.value = it }
        mySqlEngine.listUsers().onSuccess { _mysqlUsers.value = it }
        _mysqlBackups.value = mySqlEngine.listBackupFiles()
    }

    private fun syncApacheVirtualHosts(records: List<PersistedWebsiteRecord>) {
        val mapped = mapRecordsToLocalWebsites(records, _activeWebsiteFolder.value, _nginxPort.value)
        apacheEngine.configureVirtualHosts(mapped, _activeWebsiteFolder.value, phpFpmEngine.socketFile)
    }

    private fun mapRecordsToLocalWebsites(
        records: List<PersistedWebsiteRecord>,
        activeFolder: String,
        port: Int
    ): List<LocalWebsite> = records.mapNotNull { rec ->
        val dir = File(storageManager.websitesDir, rec.folderName)
        if (!dir.exists()) return@mapNotNull null
        val files = dir.listFiles()?.sortedBy { it.name }.orEmpty()
        LocalWebsite(
            id = rec.id,
            name = rec.name,
            folderName = rec.folderName,
            directory = dir,
            domainName = rec.domainName,
            safTreeUri = rec.safTreeUri,
            safDisplayPath = rec.safDisplayPath,
            port = port,
            engine = _activeWebEngine.value,
            phpEnabled = rec.phpEnabled,
            httpsEnabled = rec.httpsEnabled,
            fileCount = files.size,
            fileNamesPreview = files.take(15).map { it.name },
            isActiveRoot = rec.folderName == activeFolder,
            lastSyncedAt = rec.lastSyncedAt
        )
    }.sortedWith(compareBy<LocalWebsite> { it.folderName != "default" }.thenBy { it.name.lowercase(Locale.US) })

    private fun refreshWebsitesAndMetrics() {
        val activeFolder = _activeWebsiteFolder.value
        val records = websiteRegistry.loadWebsiteRecords()
        _websites.value = mapRecordsToLocalWebsites(records, activeFolder, _nginxPort.value)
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

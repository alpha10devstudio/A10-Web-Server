package com.alpha10.webserver.presentation.dashboard

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.alpha10.webserver.application.manager.ServerCoreManager
import com.alpha10.webserver.domain.model.ApacheConfigSettings
import com.alpha10.webserver.domain.model.AppLanguage
import com.alpha10.webserver.domain.model.AppThemeMode
import com.alpha10.webserver.domain.model.DatabasePrivilege
import com.alpha10.webserver.domain.model.DatabaseSchemaInfo
import com.alpha10.webserver.domain.model.DatabaseUserInfo
import com.alpha10.webserver.domain.model.DeviceMetrics
import com.alpha10.webserver.domain.model.DiagnosticCheckResult
import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.domain.model.LocalFileEntry
import com.alpha10.webserver.domain.model.LocalWebsite
import com.alpha10.webserver.domain.model.LogEntry
import com.alpha10.webserver.domain.model.MariaDbSettings
import com.alpha10.webserver.domain.model.MySqlSettings
import com.alpha10.webserver.domain.model.PhpIniSettings
import com.alpha10.webserver.domain.model.SqlExecutionResult
import com.alpha10.webserver.infrastructure.logging.A10LogExporter
import com.alpha10.webserver.infrastructure.nativebridge.NativeProcessSupervisor
import com.alpha10.webserver.infrastructure.storage.AppUserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream

data class DashboardUiState(
    val isBusy: Boolean = false,
    val bannerMessage: String? = null,
    val isBannerError: Boolean = false
)

class DashboardViewModel(
    private val coreManager: ServerCoreManager
) : ViewModel() {

    val engineStatuses: StateFlow<Map<EngineType, EngineStatus>> = coreManager.engineStatuses
    val userSettings: StateFlow<AppUserSettings> = coreManager.userSettings
    val activeWebEngine: StateFlow<EngineType> = coreManager.activeWebEngine
    val nginxPort: StateFlow<Int> = coreManager.nginxPort
    val allowLanAccess: StateFlow<Boolean> = coreManager.allowLanAccess
    val lanAddresses: StateFlow<List<String>> = coreManager.lanAddresses
    val logs: StateFlow<List<LogEntry>> = coreManager.logger.logs
    val websites: StateFlow<List<LocalWebsite>> = coreManager.websites
    val activeWebsiteFolder: StateFlow<String> = coreManager.activeWebsiteFolder
    val deviceMetrics: StateFlow<DeviceMetrics> = coreManager.deviceMetrics
    val diagnostics: StateFlow<List<DiagnosticCheckResult>> = coreManager.diagnostics
    val phpIniSettings: StateFlow<PhpIniSettings> = coreManager.phpIniSettings
    val phpExtensions: StateFlow<List<String>> = coreManager.phpExtensions
    val apacheSettings: StateFlow<ApacheConfigSettings> = coreManager.apacheSettings
    val apacheModules: StateFlow<List<String>> = coreManager.apacheModules
    val apacheSslReady: StateFlow<Boolean> = coreManager.apacheSslReady
    val mariadbSettings: StateFlow<MariaDbSettings> = coreManager.mariadbSettings
    val mariadbDatabases: StateFlow<List<DatabaseSchemaInfo>> = coreManager.mariadbDatabases
    val mariadbUsers: StateFlow<List<DatabaseUserInfo>> = coreManager.mariadbUsers
    val mariadbBackups: StateFlow<List<File>> = coreManager.mariadbBackups
    val mysqlSettings: StateFlow<MySqlSettings> = coreManager.mysqlSettings
    val mysqlDatabases: StateFlow<List<DatabaseSchemaInfo>> = coreManager.mysqlDatabases
    val mysqlUsers: StateFlow<List<DatabaseUserInfo>> = coreManager.mysqlUsers
    val mysqlBackups: StateFlow<List<File>> = coreManager.mysqlBackups

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    val isNativeBridgeLoaded: Boolean
        get() = NativeProcessSupervisor.isNativeLibraryLoaded()

    val nativeLibraryDirPath: String
        get() = coreManager.storageManager.nativeLibraryDir.absolutePath

    val appDataRootPath: String
        get() = coreManager.storageManager.rootDir.absolutePath

    val nginxConfFile: File
        get() = coreManager.getNginxConfFile()

    val apacheConfFile: File
        get() = coreManager.getApacheConfFile()

    val mariaDbConfFile: File
        get() = coreManager.getMariaDbConfFile()

    val mySqlConfFile: File
        get() = coreManager.getMySqlConfFile()

    fun getWebsiteVhostFile(folderName: String): File = coreManager.getWebsiteVhostFile(folderName)

    fun refresh() = launchAction("Refreshed server status") {
        coreManager.refreshStatuses()
        Result.success(Unit)
    }

    fun selectWebServerEngine(engineType: EngineType) =
        launchAction("Active web engine set to ${engineType.displayName}") {
            coreManager.selectWebServerEngine(engineType)
        }

    fun startActiveWebServer() = launchAction("Started ${activeWebEngine.value.displayName}") {
        coreManager.startActiveWebServer()
    }

    fun stopActiveWebServer() = launchAction("Stopped ${activeWebEngine.value.displayName}") {
        coreManager.stopActiveWebServer()
    }

    fun restartActiveWebServer() = launchAction("Restarted ${activeWebEngine.value.displayName}") {
        coreManager.restartActiveWebServer()
    }

    fun validateActiveWebServer() = launchAction(
        if (activeWebEngine.value == EngineType.APACHE) "httpd -t validation passed" else "nginx -t validation passed"
    ) {
        coreManager.validateActiveWebServerConfig()
    }

    fun verifyActiveWebServer() = launchAction("${activeWebEngine.value.displayName} runtime verified") {
        coreManager.verifyActiveWebServerRuntime()
    }

    fun startNginx() = launchAction("Nginx started") {
        coreManager.startNginx()
    }

    fun stopNginx() = launchAction("Nginx stopped") {
        coreManager.stopNginx()
    }

    fun restartNginx() = launchAction("Nginx restarted") {
        coreManager.restartNginx()
    }

    fun startApache() = launchAction("Apache HTTP Server started") {
        coreManager.startApache()
    }

    fun stopApache() = launchAction("Apache HTTP Server stopped") {
        coreManager.stopApache()
    }

    fun restartApache() = launchAction("Apache HTTP Server restarted") {
        coreManager.restartApache()
    }

    fun startPhpFpm() = launchAction("PHP-FPM started") {
        coreManager.startPhpFpm()
    }

    fun stopPhpFpm() = launchAction("PHP-FPM stopped") {
        coreManager.stopPhpFpm()
    }

    fun restartPhpFpm() = launchAction("PHP-FPM restarted") {
        coreManager.restartPhpFpm()
    }

    fun startMariaDb() = launchAction("MariaDB started") {
        coreManager.startMariaDb()
    }

    fun stopMariaDb() = launchAction("MariaDB stopped") {
        coreManager.stopMariaDb()
    }

    fun restartMariaDb() = launchAction("MariaDB restarted") {
        coreManager.restartMariaDb()
    }

    fun validateMariaDb() = launchAction("MariaDB my.cnf validation passed") {
        coreManager.validateMariaDbConfig()
    }

    fun verifyMariaDb() = launchAction("MariaDB 10.11 runtime verified") {
        coreManager.verifyMariaDbRuntime()
    }

    fun updateMariaDbSettings(settings: MariaDbSettings) = launchAction("Saved & applied MariaDB my.cnf") {
        coreManager.updateMariaDbSettings(settings)
    }

    fun changeMariaDbRootPassword(newPassword: String) = launchAction("Updated MariaDB root password") {
        coreManager.changeMariaDbRootPassword(newPassword)
    }

    fun createMariaDbDatabase(name: String, charset: String, collation: String) =
        launchAction("Created database '$name'") {
            coreManager.createMariaDbDatabase(name, charset, collation)
        }

    fun dropMariaDbDatabase(name: String) = launchAction("Dropped database '$name'") {
        coreManager.dropMariaDbDatabase(name)
    }

    suspend fun listMariaDbTables(databaseName: String): Result<List<String>> =
        coreManager.listMariaDbTables(databaseName)

    fun createMariaDbUser(username: String, host: String, password: String) =
        launchAction("Created user '$username'@'$host'") {
            coreManager.createMariaDbUser(username, host, password)
        }

    fun dropMariaDbUser(username: String, host: String) =
        launchAction("Removed user '$username'@'$host'") {
            coreManager.dropMariaDbUser(username, host)
        }

    fun grantMariaDbPrivileges(
        username: String,
        host: String,
        databaseName: String,
        privilege: DatabasePrivilege
    ) = launchAction("Granted privileges to '$username'@'$host'") {
        coreManager.grantMariaDbPrivileges(username, host, databaseName, privilege)
    }

    fun revokeMariaDbPrivileges(username: String, host: String, databaseName: String) =
        launchAction("Revoked privileges from '$username'@'$host'") {
            coreManager.revokeMariaDbPrivileges(username, host, databaseName)
        }

    suspend fun executeMariaDbSql(sql: String, databaseName: String?): Result<SqlExecutionResult> =
        coreManager.executeMariaDbSql(sql, databaseName)

    suspend fun readMariaDbErrorLog(): String = coreManager.readMariaDbErrorLog()

    fun createLocalMariaDbBackup(databaseName: String?) = launchAction("Created local SQL dump backup") {
        coreManager.createLocalMariaDbBackup(databaseName).map { }
    }

    fun restoreLocalMariaDbBackup(backupFile: File, databaseName: String?) =
        launchAction("Restored SQL backup ${backupFile.name}") {
            coreManager.restoreLocalMariaDbBackup(backupFile, databaseName)
        }

    fun deleteLocalMariaDbBackup(backupFile: File) =
        launchAction("Deleted backup ${backupFile.name}") {
            coreManager.deleteLocalMariaDbBackup(backupFile)
        }

    fun exportMariaDbDumpUri(
        databaseName: String?,
        streamOpener: (Uri) -> OutputStream?,
        uri: Uri
    ) {
        viewModelScope.launch {
            _uiState.value = DashboardUiState(isBusy = true)
            val stream = streamOpener(uri)
            if (stream == null) {
                _uiState.value = DashboardUiState(
                    isBusy = false,
                    bannerMessage = "Unable to open SQL export destination",
                    isBannerError = true
                )
                return@launch
            }
            val result = stream.use { coreManager.exportMariaDbDumpToStream(databaseName, it) }
            _uiState.value = result.fold(
                onSuccess = { bytes ->
                    DashboardUiState(
                        isBusy = false,
                        bannerMessage = "Exported SQL dump ($bytes bytes)",
                        isBannerError = false
                    )
                },
                onFailure = { err ->
                    DashboardUiState(
                        isBusy = false,
                        bannerMessage = err.message ?: "SQL export failed",
                        isBannerError = true
                    )
                }
            )
        }
    }

    fun importMariaDbSqlUri(
        databaseName: String?,
        streamOpener: (Uri) -> InputStream?,
        uri: Uri
    ) {
        viewModelScope.launch {
            _uiState.value = DashboardUiState(isBusy = true)
            val stream = streamOpener(uri)
            if (stream == null) {
                _uiState.value = DashboardUiState(
                    isBusy = false,
                    bannerMessage = "Unable to open selected .sql file",
                    isBannerError = true
                )
                return@launch
            }
            val result = stream.use { coreManager.importMariaDbSqlFromStream(it, databaseName) }
            _uiState.value = result.fold(
                onSuccess = {
                    DashboardUiState(
                        isBusy = false,
                        bannerMessage = "Imported SQL script${databaseName?.let { " into '$it'" } ?: ""}",
                        isBannerError = false
                    )
                },
                onFailure = { err ->
                    DashboardUiState(
                        isBusy = false,
                        bannerMessage = err.message ?: "SQL import failed",
                        isBannerError = true
                    )
                }
            )
        }
    }

    fun startMySql() = launchAction("MySQL (Experimental) started") {
        coreManager.startMySql()
    }

    fun stopMySql() = launchAction("MySQL stopped") {
        coreManager.stopMySql()
    }

    fun restartMySql() = launchAction("MySQL restarted") {
        coreManager.restartMySql()
    }

    fun validateMySql() = launchAction("MySQL my.cnf validation passed") {
        coreManager.validateMySqlConfig()
    }

    fun verifyMySql() = launchAction("MySQL 8.0 (Experimental) runtime verified") {
        coreManager.verifyMySqlRuntime()
    }

    fun updateMySqlSettings(settings: MySqlSettings) = launchAction("Saved & applied MySQL my.cnf") {
        coreManager.updateMySqlSettings(settings)
    }

    fun changeMySqlRootPassword(newPassword: String) = launchAction("Updated MySQL root password") {
        coreManager.changeMySqlRootPassword(newPassword)
    }

    fun createMySqlDatabase(name: String, charset: String, collation: String) =
        launchAction("Created MySQL database '$name'") {
            coreManager.createMySqlDatabase(name, charset, collation)
        }

    fun dropMySqlDatabase(name: String) = launchAction("Dropped MySQL database '$name'") {
        coreManager.dropMySqlDatabase(name)
    }

    suspend fun listMySqlTables(databaseName: String): Result<List<String>> =
        coreManager.listMySqlTables(databaseName)

    fun createMySqlUser(username: String, host: String, password: String) =
        launchAction("Created MySQL user '$username'@'$host'") {
            coreManager.createMySqlUser(username, host, password)
        }

    fun dropMySqlUser(username: String, host: String) =
        launchAction("Removed MySQL user '$username'@'$host'") {
            coreManager.dropMySqlUser(username, host)
        }

    fun grantMySqlPrivileges(
        username: String,
        host: String,
        databaseName: String,
        privilege: DatabasePrivilege
    ) = launchAction("Granted MySQL privileges to '$username'@'$host'") {
        coreManager.grantMySqlPrivileges(username, host, databaseName, privilege)
    }

    fun revokeMySqlPrivileges(username: String, host: String, databaseName: String) =
        launchAction("Revoked MySQL privileges from '$username'@'$host'") {
            coreManager.revokeMySqlPrivileges(username, host, databaseName)
        }

    suspend fun executeMySqlSql(sql: String, databaseName: String?): Result<SqlExecutionResult> =
        coreManager.executeMySqlSql(sql, databaseName)

    suspend fun readMySqlErrorLog(): String = coreManager.readMySqlErrorLog()

    fun createLocalMySqlBackup(databaseName: String?) = launchAction("Created local MySQL SQL dump backup") {
        coreManager.createLocalMySqlBackup(databaseName).map { }
    }

    fun restoreLocalMySqlBackup(backupFile: File, databaseName: String?) =
        launchAction("Restored MySQL backup ${backupFile.name}") {
            coreManager.restoreLocalMySqlBackup(backupFile, databaseName)
        }

    fun deleteLocalMySqlBackup(backupFile: File) =
        launchAction("Deleted MySQL backup ${backupFile.name}") {
            coreManager.deleteLocalMySqlBackup(backupFile)
        }

    fun exportMySqlDumpUri(
        databaseName: String?,
        streamOpener: (Uri) -> OutputStream?,
        uri: Uri
    ) {
        viewModelScope.launch {
            _uiState.value = DashboardUiState(isBusy = true)
            val stream = streamOpener(uri)
            if (stream == null) {
                _uiState.value = DashboardUiState(
                    isBusy = false,
                    bannerMessage = "Unable to open SQL export destination",
                    isBannerError = true
                )
                return@launch
            }
            val result = stream.use { coreManager.exportMySqlDumpToStream(databaseName, it) }
            _uiState.value = result.fold(
                onSuccess = { bytes ->
                    DashboardUiState(
                        isBusy = false,
                        bannerMessage = "Exported MySQL SQL dump ($bytes bytes)",
                        isBannerError = false
                    )
                },
                onFailure = { err ->
                    DashboardUiState(
                        isBusy = false,
                        bannerMessage = err.message ?: "MySQL SQL export failed",
                        isBannerError = true
                    )
                }
            )
        }
    }

    fun importMySqlSqlUri(
        databaseName: String?,
        streamOpener: (Uri) -> InputStream?,
        uri: Uri
    ) {
        viewModelScope.launch {
            _uiState.value = DashboardUiState(isBusy = true)
            val stream = streamOpener(uri)
            if (stream == null) {
                _uiState.value = DashboardUiState(
                    isBusy = false,
                    bannerMessage = "Unable to open selected .sql file",
                    isBannerError = true
                )
                return@launch
            }
            val result = stream.use { coreManager.importMySqlSqlFromStream(it, databaseName) }
            _uiState.value = result.fold(
                onSuccess = {
                    DashboardUiState(
                        isBusy = false,
                        bannerMessage = "Imported MySQL script${databaseName?.let { " into '$it'" } ?: ""}",
                        isBannerError = false
                    )
                },
                onFailure = { err ->
                    DashboardUiState(
                        isBusy = false,
                        bannerMessage = err.message ?: "MySQL SQL import failed",
                        isBannerError = true
                    )
                }
            )
        }
    }

    fun startAllServices() = launchAction("All active services started") {
        coreManager.startAllServices()
    }

    fun stopAllServices() = launchAction("All running services stopped") {
        coreManager.stopAllServices()
    }

    fun restartAllServices() = launchAction("All services restarted") {
        coreManager.restartAllServices()
    }

    fun validateNginx() = launchAction("nginx -t validation passed") {
        coreManager.validateNginxConfig()
    }

    fun validateApache() = launchAction("httpd -t validation passed") {
        coreManager.validateApacheConfig()
    }

    fun installOrVerifyNginx() = launchAction("Nginx runtime verified") {
        coreManager.installOrResetNginxConfig()
    }

    fun verifyApacheRuntime() = launchAction("Apache HTTP Server verified") {
        coreManager.verifyApacheRuntime()
    }

    fun verifyPhpRuntimes() = launchAction("PHP 8.3 CLI & FPM verified") {
        coreManager.verifyPhpRuntimes()
    }

    fun updateNginxEndpoint(port: Int, allowLan: Boolean) = launchAction("Updated HTTP network settings") {
        coreManager.updateNginxNetworkConfig(port, allowLan)
    }

    fun updateApacheSettings(settings: ApacheConfigSettings) = launchAction("Saved & applied httpd.conf settings") {
        coreManager.updateApacheSettings(settings)
    }

    fun generateApacheSelfSignedCert() = launchAction("Generated offline SSL certificate for Apache") {
        coreManager.generateApacheSelfSignedCert()
    }

    fun updatePhpIniSettings(settings: PhpIniSettings) = launchAction("Saved & applied php.ini settings") {
        coreManager.updatePhpIniSettings(settings)
    }

    fun createWebsite(name: String, safTreeUri: Uri? = null, phpEnabled: Boolean = false) = launchAction(
        if (safTreeUri != null) "Created & synced website from SAF folder" else "Created local website project"
    ) {
        coreManager.createWebsite(name, safTreeUri, phpEnabled).map { }
    }

    fun setWebsitePhpEnabled(siteId: String, enabled: Boolean) = launchAction(
        if (enabled) "PHP enabled for website" else "PHP disabled for website"
    ) {
        coreManager.setWebsitePhpEnabled(siteId, enabled)
    }

    fun updateWebsiteDomainName(siteId: String, domainName: String) = launchAction("Updated VirtualHost domain") {
        coreManager.updateWebsiteDomainName(siteId, domainName)
    }

    fun createSampleInfoPhp(siteId: String) = launchAction("Created info.php in website root") {
        coreManager.createSampleInfoPhp(siteId).map { }
    }

    fun activateWebsite(folderName: String) = launchAction("Active document root set to $folderName") {
        coreManager.activateWebsite(folderName)
    }

    fun syncWebsiteFromSaf(siteId: String) {
        viewModelScope.launch {
            _uiState.value = DashboardUiState(isBusy = true)
            val res = coreManager.syncWebsiteFromSaf(siteId)
            _uiState.value = res.fold(
                onSuccess = { count ->
                    DashboardUiState(
                        isBusy = false,
                        bannerMessage = "Synced $count file(s) from SAF project folder",
                        isBannerError = false
                    )
                },
                onFailure = { err ->
                    DashboardUiState(
                        isBusy = false,
                        bannerMessage = err.message ?: "SAF folder sync failed",
                        isBannerError = true
                    )
                }
            )
        }
    }

    fun relinkWebsiteSafFolder(siteId: String, treeUri: Uri) {
        viewModelScope.launch {
            _uiState.value = DashboardUiState(isBusy = true)
            val res = coreManager.relinkWebsiteSafFolder(siteId, treeUri)
            _uiState.value = res.fold(
                onSuccess = { count ->
                    DashboardUiState(
                        isBusy = false,
                        bannerMessage = "Updated SAF project folder ($count files synced)",
                        isBannerError = false
                    )
                },
                onFailure = { err ->
                    DashboardUiState(
                        isBusy = false,
                        bannerMessage = err.message ?: "Unable to link SAF folder",
                        isBannerError = true
                    )
                }
            )
        }
    }

    fun renameWebsite(siteId: String, newName: String) = launchAction("Website renamed") {
        coreManager.renameWebsite(siteId, newName)
    }

    fun removeWebsiteFromApp(siteId: String) = launchAction("Removed website from app (files preserved)") {
        coreManager.removeWebsiteFromApp(siteId)
    }

    fun deleteWebsiteAndFiles(siteId: String) = launchAction("Deleted website and its local files") {
        coreManager.deleteWebsiteAndFiles(siteId)
    }

    suspend fun listDirectory(dir: File): Result<List<LocalFileEntry>> = coreManager.listDirectory(dir)
    suspend fun createFile(parentDir: File, fileName: String): Result<File> = coreManager.createFile(parentDir, fileName)
    suspend fun createFolder(parentDir: File, folderName: String): Result<File> = coreManager.createFolder(parentDir, folderName)
    suspend fun renameFileEntry(target: File, newName: String): Result<File> = coreManager.renameFileEntry(target, newName)
    suspend fun deleteFileEntry(target: File): Result<Unit> = coreManager.deleteFileEntry(target)
    suspend fun readEditableTextFile(file: File): Result<String> = coreManager.readEditableTextFile(file)
    suspend fun saveEditableTextFile(file: File, content: String): Result<Unit> = coreManager.saveEditableTextFile(file, content)
    suspend fun readNginxLogFile(logName: String): String = coreManager.readNginxLogFile(logName)
    suspend fun readApacheLogFile(logName: String): String = coreManager.readApacheLogFile(logName)
    suspend fun readPhpLogFile(logName: String): String = coreManager.readPhpLogFile(logName)
    suspend fun runPhpCliCommand(commandLine: String): Result<String> = coreManager.runPhpCliCommand(commandLine)

    fun runDiagnostics() {
        viewModelScope.launch {
            _uiState.value = DashboardUiState(isBusy = true)
            val results = coreManager.runDiagnosticsSuite()
            val passed = results.count { it.passed }
            _uiState.value = DashboardUiState(
                isBusy = false,
                bannerMessage = "Diagnostics finished: $passed / ${results.size} checks passed",
                isBannerError = passed < results.size
            )
        }
    }

    fun updateAppearance(themeMode: AppThemeMode, language: AppLanguage) = launchAction("Updated appearance preferences") {
        coreManager.updateAppearance(themeMode, language)
    }

    fun updateSecurityAndLogging(confirmDestructive: Boolean, debugLogging: Boolean) = launchAction("Updated security preferences") {
        coreManager.updateSecurityAndLogging(confirmDestructive, debugLogging)
    }

    fun clearTempCache() = launchAction("Cleared temporary runtime files") {
        coreManager.clearTempCache()
    }

    fun resetAppSettingsOnly() = launchAction("App settings reset (websites preserved)") {
        coreManager.resetAppSettingsOnly()
    }

    fun exportBackupZip(streamOpener: (Uri) -> OutputStream?, uri: Uri) {
        viewModelScope.launch {
            _uiState.value = DashboardUiState(isBusy = true)
            val stream = streamOpener(uri)
            if (stream == null) {
                _uiState.value = DashboardUiState(
                    isBusy = false,
                    bannerMessage = "Unable to open backup destination",
                    isBannerError = true
                )
                return@launch
            }
            val result = stream.use { coreManager.exportOfflineBackup(it) }
            _uiState.value = result.fold(
                onSuccess = { count ->
                    DashboardUiState(
                        isBusy = false,
                        bannerMessage = "Backup ZIP saved ($count files archived)",
                        isBannerError = false
                    )
                },
                onFailure = { err ->
                    DashboardUiState(
                        isBusy = false,
                        bannerMessage = err.message ?: "Backup export failed",
                        isBannerError = true
                    )
                }
            )
        }
    }

    fun importRuntimeZip(streamOpener: (Uri) -> InputStream?, uri: Uri) {
        viewModelScope.launch {
            _uiState.value = DashboardUiState(isBusy = true)
            val stream = streamOpener(uri)
            if (stream == null) {
                _uiState.value = DashboardUiState(
                    isBusy = false,
                    bannerMessage = "Unable to open selected package file",
                    isBannerError = true
                )
                return@launch
            }
            val result = stream.use { coreManager.importOfflineRuntimePackage(it) }
            _uiState.value = result.fold(
                onSuccess = {
                    DashboardUiState(
                        isBusy = false,
                        bannerMessage = "Installed ${it.packageId} (${it.installedFilesCount} files verified)",
                        isBannerError = false
                    )
                },
                onFailure = {
                    DashboardUiState(
                        isBusy = false,
                        bannerMessage = it.message ?: "Offline package installation failed",
                        isBannerError = true
                    )
                }
            )
        }
    }

    fun notifyBanner(message: String, isError: Boolean = false) {
        _uiState.value = _uiState.value.copy(bannerMessage = message, isBannerError = isError)
    }

    fun clearLogs() {
        coreManager.logger.clearInMemory()
    }

    fun exportVisibleLogs(
        context: Context,
        title: String,
        entries: List<LogEntry>,
        toDownloads: Boolean
    ) {
        viewModelScope.launch {
            val fileName = A10LogExporter.timestampedFileName("a10_${title.lowercase().replace(' ', '_')}")
            val content = withContext(Dispatchers.IO) {
                A10LogExporter.formatLogEntries(title, entries)
            }
            deliverExport(context, fileName, content, "Share $title", toDownloads)
        }
    }

    fun exportServiceLogs(
        context: Context,
        serviceKey: String,
        toDownloads: Boolean
    ) {
        viewModelScope.launch {
            val fileName = A10LogExporter.timestampedFileName("a10_${serviceKey}_logs")
            val content = withContext(Dispatchers.IO) {
                A10LogExporter.collectServiceLogBundle(coreManager.storageManager, serviceKey)
            }
            deliverExport(context, fileName, content, "Share ${serviceKey.uppercase()} Logs", toDownloads)
        }
    }

    fun exportDiagnosticsReport(
        context: Context,
        toDownloads: Boolean
    ) {
        viewModelScope.launch {
            val fileName = A10LogExporter.timestampedFileName("a10_diagnostics")
            val content = withContext(Dispatchers.IO) {
                A10LogExporter.buildDiagnosticsReport(
                    storageManager = coreManager.storageManager,
                    statuses = engineStatuses.value,
                    activeWebEngine = activeWebEngine.value,
                    webPort = nginxPort.value,
                    allowLan = allowLanAccess.value,
                    isNativeCoreLoaded = isNativeBridgeLoaded,
                    diagnostics = diagnostics.value,
                    logs = logs.value
                )
            }
            deliverExport(context, fileName, content, "Share A10 Diagnostics", toDownloads)
        }
    }

    private suspend fun deliverExport(
        context: Context,
        fileName: String,
        content: String,
        chooserTitle: String,
        toDownloads: Boolean
    ) {
        if (toDownloads) {
            val res = withContext(Dispatchers.IO) {
                A10LogExporter.saveToDownloads(context.applicationContext, fileName, content)
            }
            res.onSuccess { location ->
                notifyBanner("Saved log to $location", false)
            }.onFailure { err ->
                notifyBanner("Export failed: ${err.message ?: "unable to save file"}", true)
            }
        } else {
            val res = withContext(Dispatchers.IO) {
                A10LogExporter.shareTextFile(context, fileName, content, chooserTitle)
            }
            res.onFailure { err ->
                notifyBanner("Share failed: ${err.message ?: "no app available"}", true)
            }
        }
    }

    fun dismissBanner() {
        _uiState.value = _uiState.value.copy(bannerMessage = null, isBannerError = false)
    }

    private fun launchAction(successMessage: String, block: suspend () -> Result<Unit>) {
        viewModelScope.launch {
            _uiState.value = DashboardUiState(isBusy = true)
            val result = block()
            _uiState.value = result.fold(
                onSuccess = {
                    DashboardUiState(
                        isBusy = false,
                        bannerMessage = successMessage,
                        isBannerError = false
                    )
                },
                onFailure = { err ->
                    DashboardUiState(
                        isBusy = false,
                        bannerMessage = err.message ?: "Operation failed",
                        isBannerError = true
                    )
                }
            )
        }
    }

    class Factory(private val coreManager: ServerCoreManager) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DashboardViewModel(coreManager) as T
        }
    }
}

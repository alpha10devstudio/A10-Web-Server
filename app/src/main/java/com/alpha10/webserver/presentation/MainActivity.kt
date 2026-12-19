package com.alpha10.webserver.presentation

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.alpha10.webserver.A10Application
import com.alpha10.webserver.R
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.presentation.console.ConsoleScreen
import com.alpha10.webserver.presentation.dashboard.DashboardScreen
import com.alpha10.webserver.presentation.dashboard.DashboardViewModel
import com.alpha10.webserver.presentation.database.DatabaseScreen
import com.alpha10.webserver.presentation.settings.SettingsScreen
import com.alpha10.webserver.presentation.sites.FileEditorScreen
import com.alpha10.webserver.presentation.sites.SitesScreen
import com.alpha10.webserver.presentation.sites.WebsiteDetailTab
import com.alpha10.webserver.presentation.sites.WebsiteDetailsScreen
import com.alpha10.webserver.presentation.theme.A10AccentBlue
import com.alpha10.webserver.presentation.theme.A10BgDeep
import com.alpha10.webserver.presentation.theme.A10NavActivePill
import com.alpha10.webserver.presentation.theme.A10NavContainer
import com.alpha10.webserver.presentation.theme.A10SurfaceBorder
import com.alpha10.webserver.presentation.theme.A10SurfaceSlate
import com.alpha10.webserver.presentation.theme.A10TextPrimary
import com.alpha10.webserver.presentation.theme.A10TextSecondary
import com.alpha10.webserver.presentation.theme.A10WebServerTheme
import java.io.File

class MainActivity : ComponentActivity() {

    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()

        val coreManager = (application as A10Application).appContainer.serverCoreManager

        setContent {
            val viewModel: DashboardViewModel = viewModel(
                factory = DashboardViewModel.Factory(coreManager)
            )
            val settings by viewModel.userSettings.collectAsStateWithLifecycle()
            A10WebServerTheme(themeMode = settings.themeMode) {
                A10MainScaffold(viewModel = viewModel)
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

private enum class A10Tab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    HOME("home", "Home", Icons.Outlined.GridView),
    SITES("sites", "Sites", Icons.Outlined.Language),
    DATABASE("database", "Database", Icons.Outlined.Storage),
    CONSOLE("console", "Console", Icons.Outlined.Terminal),
    SETTINGS("settings", "Settings", Icons.Outlined.Settings)
}

@Composable
private fun A10MainScaffold(viewModel: DashboardViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: A10Tab.HOME.route

    val statuses by viewModel.engineStatuses.collectAsStateWithLifecycle()
    val userSettings by viewModel.userSettings.collectAsStateWithLifecycle()
    val activeWebEngine by viewModel.activeWebEngine.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val nginxPort by viewModel.nginxPort.collectAsStateWithLifecycle()
    val allowLan by viewModel.allowLanAccess.collectAsStateWithLifecycle()
    val lanAddresses by viewModel.lanAddresses.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val websites by viewModel.websites.collectAsStateWithLifecycle()
    val activeWebsiteFolder by viewModel.activeWebsiteFolder.collectAsStateWithLifecycle()
    val deviceMetrics by viewModel.deviceMetrics.collectAsStateWithLifecycle()
    val diagnostics by viewModel.diagnostics.collectAsStateWithLifecycle()
    val phpIniSettings by viewModel.phpIniSettings.collectAsStateWithLifecycle()
    val phpExtensions by viewModel.phpExtensions.collectAsStateWithLifecycle()
    val apacheSettings by viewModel.apacheSettings.collectAsStateWithLifecycle()
    val apacheModules by viewModel.apacheModules.collectAsStateWithLifecycle()
    val apacheSslReady by viewModel.apacheSslReady.collectAsStateWithLifecycle()
    val mariadbSettings by viewModel.mariadbSettings.collectAsStateWithLifecycle()
    val mariadbDatabases by viewModel.mariadbDatabases.collectAsStateWithLifecycle()
    val mariadbUsers by viewModel.mariadbUsers.collectAsStateWithLifecycle()
    val mariadbBackups by viewModel.mariadbBackups.collectAsStateWithLifecycle()
    val mysqlSettings by viewModel.mysqlSettings.collectAsStateWithLifecycle()
    val mysqlDatabases by viewModel.mysqlDatabases.collectAsStateWithLifecycle()
    val mysqlUsers by viewModel.mysqlUsers.collectAsStateWithLifecycle()
    val mysqlBackups by viewModel.mysqlBackups.collectAsStateWithLifecycle()

    var pendingSafUriForNewSite by remember { mutableStateOf<Uri?>(null) }
    var pendingRelinkSiteId by remember { mutableStateOf<String?>(null) }
    var pendingSqlTargetEngine by remember { mutableStateOf(EngineType.MARIADB) }
    var pendingSqlTargetDb by remember { mutableStateOf<String?>(null) }
    var editingFilePath by remember { mutableStateOf<String?>(null) }
    var settingsInitialSection by remember { mutableStateOf("network") }
    var showNotificationsDialog by remember { mutableStateOf(false) }

    val context = androidx.compose.ui.platform.LocalContext.current

    val zipPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importRuntimeZip(
                streamOpener = { selected -> context.contentResolver.openInputStream(selected) },
                uri = uri
            )
        }
    }

    val backupCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackupZip(
                streamOpener = { dest -> context.contentResolver.openOutputStream(dest) },
                uri = uri
            )
        }
    }

    val sqlExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/sql")
    ) { uri ->
        val targetEngine = pendingSqlTargetEngine
        val targetDb = pendingSqlTargetDb
        pendingSqlTargetDb = null
        if (uri != null) {
            if (targetEngine == EngineType.MYSQL) {
                viewModel.exportMySqlDumpUri(
                    databaseName = targetDb,
                    streamOpener = { dest -> context.contentResolver.openOutputStream(dest) },
                    uri = uri
                )
            } else {
                viewModel.exportMariaDbDumpUri(
                    databaseName = targetDb,
                    streamOpener = { dest -> context.contentResolver.openOutputStream(dest) },
                    uri = uri
                )
            }
        }
    }

    val sqlImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val targetEngine = pendingSqlTargetEngine
        val targetDb = pendingSqlTargetDb
        pendingSqlTargetDb = null
        if (uri != null) {
            if (targetEngine == EngineType.MYSQL) {
                viewModel.importMySqlSqlUri(
                    databaseName = targetDb,
                    streamOpener = { src -> context.contentResolver.openInputStream(src) },
                    uri = uri
                )
            } else {
                viewModel.importMariaDbSqlUri(
                    databaseName = targetDb,
                    streamOpener = { src -> context.contentResolver.openInputStream(src) },
                    uri = uri
                )
            }
        }
    }

    val newSiteSafPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            pendingSafUriForNewSite = uri
        }
    }

    val relinkSiteSafPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        val siteId = pendingRelinkSiteId
        if (uri != null && siteId != null) {
            viewModel.relinkWebsiteSafFolder(siteId, uri)
        }
        pendingRelinkSiteId = null
    }

    val openZipPicker = {
        zipPickerLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
    }

    val navigateTab: (A10Tab) -> Unit = { tab ->
        navController.navigate(tab.route) {
            popUpTo(A10Tab.HOME.route) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val isNestedRoute = currentRoute.startsWith("site_details") || currentRoute == "file_editor"

    Scaffold(
        containerColor = A10BgDeep,
        topBar = {
            if (!isNestedRoute) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(A10BgDeep)
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.a10_web_home_header_logo),
                            contentDescription = "A10 Web Server Logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(9.dp))
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = A10TextPrimary, fontWeight = FontWeight.Bold)) {
                                    append("A10 ")
                                }
                                withStyle(SpanStyle(color = A10AccentBlue, fontWeight = FontWeight.Bold)) {
                                    append("Web Server")
                                }
                            },
                            fontSize = 19.sp
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = viewModel::refresh, enabled = !uiState.isBusy) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Refresh status",
                                tint = A10TextSecondary
                            )
                        }
                        IconButton(onClick = { showNotificationsDialog = true }) {
                            Icon(
                                imageVector = Icons.Outlined.Notifications,
                                contentDescription = "Recent Events",
                                tint = A10TextSecondary
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            if (!isNestedRoute) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Surface(
                        color = A10NavContainer,
                        border = BorderStroke(1.dp, A10SurfaceBorder),
                        shape = RoundedCornerShape(26.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            A10Tab.entries.forEach { tab ->
                                val selected = currentRoute == tab.route
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(if (selected) A10NavActivePill else Color.Transparent)
                                        .clickable { navigateTab(tab) }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(
                                            imageVector = tab.icon,
                                            contentDescription = tab.label,
                                            tint = if (selected) Color(0xFF0F172A) else A10TextSecondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = tab.label,
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) Color(0xFF0F172A) else A10TextSecondary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = A10Tab.HOME.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(A10Tab.HOME.route) {
                val activeSiteId = websites.firstOrNull { it.isActiveRoot }?.id ?: "default"
                DashboardScreen(
                    statuses = statuses,
                    activeWebEngine = activeWebEngine,
                    apacheSettings = apacheSettings,
                    apacheSslReady = apacheSslReady,
                    uiState = uiState,
                    nginxPort = nginxPort,
                    allowLan = allowLan,
                    lanAddresses = lanAddresses,
                    websiteCount = websites.size,
                    mariadbDatabasesCount = mariadbDatabases.count { !it.isSystemDatabase },
                    mysqlDatabasesCount = mysqlDatabases.count { !it.isSystemDatabase },
                    activeWebsiteFolder = activeWebsiteFolder,
                    deviceMetrics = deviceMetrics,
                    onSelectWebEngine = viewModel::selectWebServerEngine,
                    onStartActiveWebServer = viewModel::startActiveWebServer,
                    onStopActiveWebServer = viewModel::stopActiveWebServer,
                    onRestartActiveWebServer = viewModel::restartActiveWebServer,
                    onStartPhpFpm = viewModel::startPhpFpm,
                    onStopPhpFpm = viewModel::stopPhpFpm,
                    onStartAllServices = viewModel::startAllServices,
                    onStopAllServices = viewModel::stopAllServices,
                    onValidateActiveWebServer = viewModel::validateActiveWebServer,
                    onVerifyActiveWebServer = viewModel::verifyActiveWebServer,
                    onVerifyPhp = viewModel::verifyPhpRuntimes,
                    onImportOfflinePackage = openZipPicker,
                    onOpenSites = { navigateTab(A10Tab.SITES) },
                    onOpenActiveSiteFiles = {
                        navController.navigate("site_details/$activeSiteId/${WebsiteDetailTab.FILES.name}")
                    },
                    onOpenActiveSiteConfig = {
                        navController.navigate("site_details/$activeSiteId/${WebsiteDetailTab.CONFIG.name}")
                    },
                    onOpenApacheSettings = {
                        settingsInitialSection = "apache"
                        navigateTab(A10Tab.SETTINGS)
                    },
                    onOpenDatabase = { navigateTab(A10Tab.DATABASE) },
                    onOpenConsole = { navigateTab(A10Tab.CONSOLE) },
                    onNotify = viewModel::notifyBanner,
                    onDismissBanner = viewModel::dismissBanner
                )
            }

            composable(A10Tab.SITES.route) {
                val activeWebState = statuses[activeWebEngine]?.state ?: EngineState.NOT_INSTALLED
                SitesScreen(
                    websites = websites,
                    activeWebEngine = activeWebEngine,
                    activeWebState = activeWebState,
                    nginxPort = nginxPort,
                    pendingSafUriForNewSite = pendingSafUriForNewSite,
                    uiState = uiState,
                    onPickSafFolderForNewSite = { newSiteSafPicker.launch(null) },
                    onClearPendingSafUri = { pendingSafUriForNewSite = null },
                    onCreateSite = viewModel::createWebsite,
                    onActivateSite = viewModel::activateWebsite,
                    onSyncSafSite = viewModel::syncWebsiteFromSaf,
                    onOpenWebsiteDetails = { siteId, tab ->
                        navController.navigate("site_details/$siteId/${tab.name}")
                    },
                    onValidateActiveWebServer = viewModel::validateActiveWebServer,
                    onImportOfflinePackage = openZipPicker,
                    onDismissBanner = viewModel::dismissBanner
                )
            }

            composable(
                route = "site_details/{siteId}/{tabName}",
                arguments = listOf(
                    navArgument("siteId") { type = NavType.StringType },
                    navArgument("tabName") { type = NavType.StringType }
                )
            ) { entry ->
                val siteId = entry.arguments?.getString("siteId") ?: "default"
                val tabName = entry.arguments?.getString("tabName") ?: WebsiteDetailTab.OVERVIEW.name
                val initialTab = WebsiteDetailTab.entries.firstOrNull { it.name == tabName }
                    ?: WebsiteDetailTab.OVERVIEW
                val site = websites.firstOrNull { it.id == siteId } ?: websites.firstOrNull()
                val phpCliStatus = statuses[EngineType.PHP_CLI]
                val phpFpmStatus = statuses[EngineType.PHP_FPM]
                val activeWebState = statuses[activeWebEngine]?.state ?: EngineState.NOT_INSTALLED

                if (site != null) {
                    WebsiteDetailsScreen(
                        website = site,
                        initialTab = initialTab,
                        activeWebEngine = activeWebEngine,
                        activeWebState = activeWebState,
                        phpFpmState = phpFpmStatus?.state ?: EngineState.NOT_INSTALLED,
                        phpCliState = phpCliStatus?.state ?: EngineState.NOT_INSTALLED,
                        phpVersion = phpCliStatus?.version ?: phpFpmStatus?.version,
                        phpExtensions = phpExtensions,
                        apacheSettings = apacheSettings,
                        apacheModules = apacheModules,
                        apacheSslReady = apacheSslReady,
                        nginxPort = nginxPort,
                        allowLan = allowLan,
                        lanAddresses = lanAddresses,
                        nginxConfFile = viewModel.nginxConfFile,
                        apacheConfFile = viewModel.apacheConfFile,
                        websiteVhostFile = viewModel.getWebsiteVhostFile(site.folderName),
                        uiState = uiState,
                        onBack = { navController.popBackStack() },
                        onStartActiveWebServer = viewModel::startActiveWebServer,
                        onStopActiveWebServer = viewModel::stopActiveWebServer,
                        onRestartActiveWebServer = viewModel::restartActiveWebServer,
                        onStartPhpFpm = viewModel::startPhpFpm,
                        onStopPhpFpm = viewModel::stopPhpFpm,
                        onToggleWebsitePhp = viewModel::setWebsitePhpEnabled,
                        onUpdateDomainName = viewModel::updateWebsiteDomainName,
                        onCreateSampleInfoPhp = viewModel::createSampleInfoPhp,
                        onActivateSite = viewModel::activateWebsite,
                        onValidateActiveWebServer = viewModel::validateActiveWebServer,
                        onSyncFromSaf = viewModel::syncWebsiteFromSaf,
                        onPickSafRootForSite = { targetId ->
                            pendingRelinkSiteId = targetId
                            relinkSiteSafPicker.launch(null)
                        },
                        onRenameWebsite = viewModel::renameWebsite,
                        onRemoveWebsiteFromApp = viewModel::removeWebsiteFromApp,
                        onDeleteWebsiteAndFiles = viewModel::deleteWebsiteAndFiles,
                        onListDirectory = viewModel::listDirectory,
                        onCreateFile = viewModel::createFile,
                        onCreateFolder = viewModel::createFolder,
                        onRenameFile = viewModel::renameFileEntry,
                        onDeleteFile = viewModel::deleteFileEntry,
                        onReadNginxLog = viewModel::readNginxLogFile,
                        onReadApacheLog = viewModel::readApacheLogFile,
                        onReadPhpLog = viewModel::readPhpLogFile,
                        onOpenFileEditor = { targetFile ->
                            editingFilePath = targetFile.absolutePath
                            navController.navigate("file_editor")
                        },
                        onOpenGlobalPhpSettings = {
                            settingsInitialSection = "php"
                            navigateTab(A10Tab.SETTINGS)
                        },
                        onOpenGlobalApacheSettings = {
                            settingsInitialSection = "apache"
                            navigateTab(A10Tab.SETTINGS)
                        },
                        onNotify = viewModel::notifyBanner,
                        onDismissBanner = viewModel::dismissBanner
                    )
                }
            }

            composable("file_editor") {
                val path = editingFilePath
                if (path != null) {
                    FileEditorScreen(
                        file = File(path),
                        onReadFile = viewModel::readEditableTextFile,
                        onSaveFile = viewModel::saveEditableTextFile,
                        onBack = { navController.popBackStack() }
                    )
                }
            }

            composable(A10Tab.DATABASE.route) {
                DatabaseScreen(
                    statuses = statuses,
                    mariadbSettings = mariadbSettings,
                    databases = mariadbDatabases,
                    users = mariadbUsers,
                    backups = mariadbBackups,
                    mariaDbConfFile = viewModel.mariaDbConfFile,
                    mysqlSettings = mysqlSettings,
                    mysqlDatabases = mysqlDatabases,
                    mysqlUsers = mysqlUsers,
                    mysqlBackups = mysqlBackups,
                    mySqlConfFile = viewModel.mySqlConfFile,
                    confirmDestructive = userSettings.confirmDestructiveActions,
                    uiState = uiState,
                    onStartMariaDb = viewModel::startMariaDb,
                    onStopMariaDb = viewModel::stopMariaDb,
                    onRestartMariaDb = viewModel::restartMariaDb,
                    onValidateMariaDb = viewModel::validateMariaDb,
                    onVerifyMariaDb = viewModel::verifyMariaDb,
                    onSaveMariaDbSettings = viewModel::updateMariaDbSettings,
                    onChangeRootPassword = viewModel::changeMariaDbRootPassword,
                    onStartMySql = viewModel::startMySql,
                    onStopMySql = viewModel::stopMySql,
                    onRestartMySql = viewModel::restartMySql,
                    onValidateMySql = viewModel::validateMySql,
                    onVerifyMySql = viewModel::verifyMySql,
                    onSaveMySqlSettings = viewModel::updateMySqlSettings,
                    onChangeMySqlRootPassword = viewModel::changeMySqlRootPassword,
                    onOpenMyCnfEditor = { targetFile ->
                        editingFilePath = targetFile.absolutePath
                        navController.navigate("file_editor")
                    },
                    onCreateDatabase = { engine, name, charset, collation ->
                        if (engine == EngineType.MYSQL) viewModel.createMySqlDatabase(name, charset, collation)
                        else viewModel.createMariaDbDatabase(name, charset, collation)
                    },
                    onDropDatabase = { engine, name ->
                        if (engine == EngineType.MYSQL) viewModel.dropMySqlDatabase(name)
                        else viewModel.dropMariaDbDatabase(name)
                    },
                    onListTables = { engine, dbName ->
                        if (engine == EngineType.MYSQL) viewModel.listMySqlTables(dbName)
                        else viewModel.listMariaDbTables(dbName)
                    },
                    onCreateUser = { engine, username, host, password ->
                        if (engine == EngineType.MYSQL) viewModel.createMySqlUser(username, host, password)
                        else viewModel.createMariaDbUser(username, host, password)
                    },
                    onDropUser = { engine, username, host ->
                        if (engine == EngineType.MYSQL) viewModel.dropMySqlUser(username, host)
                        else viewModel.dropMariaDbUser(username, host)
                    },
                    onGrantPrivileges = { engine, username, host, dbName, privilege ->
                        if (engine == EngineType.MYSQL) viewModel.grantMySqlPrivileges(username, host, dbName, privilege)
                        else viewModel.grantMariaDbPrivileges(username, host, dbName, privilege)
                    },
                    onRevokePrivileges = { engine, username, host, dbName ->
                        if (engine == EngineType.MYSQL) viewModel.revokeMySqlPrivileges(username, host, dbName)
                        else viewModel.revokeMariaDbPrivileges(username, host, dbName)
                    },
                    onExecuteSql = { engine, sql, dbName ->
                        if (engine == EngineType.MYSQL) viewModel.executeMySqlSql(sql, dbName)
                        else viewModel.executeMariaDbSql(sql, dbName)
                    },
                    onReadErrorLog = { engine ->
                        if (engine == EngineType.MYSQL) viewModel.readMySqlErrorLog()
                        else viewModel.readMariaDbErrorLog()
                    },
                    onCreateLocalBackup = { engine, dbName ->
                        if (engine == EngineType.MYSQL) viewModel.createLocalMySqlBackup(dbName)
                        else viewModel.createLocalMariaDbBackup(dbName)
                    },
                    onRestoreLocalBackup = { engine, file, dbName ->
                        if (engine == EngineType.MYSQL) viewModel.restoreLocalMySqlBackup(file, dbName)
                        else viewModel.restoreLocalMariaDbBackup(file, dbName)
                    },
                    onDeleteLocalBackup = { engine, file ->
                        if (engine == EngineType.MYSQL) viewModel.deleteLocalMySqlBackup(file)
                        else viewModel.deleteLocalMariaDbBackup(file)
                    },
                    onExportSqlDumpSaf = { engine, dbName ->
                        pendingSqlTargetEngine = engine
                        pendingSqlTargetDb = dbName
                        val prefix = if (engine == EngineType.MYSQL) "mysql_" else ""
                        val suggested = "${prefix}${dbName ?: "all_databases"}_backup.sql"
                        sqlExportLauncher.launch(suggested)
                    },
                    onImportSqlSaf = { engine, dbName ->
                        pendingSqlTargetEngine = engine
                        pendingSqlTargetDb = dbName
                        sqlImportLauncher.launch(arrayOf("application/sql", "text/plain", "application/octet-stream"))
                    },
                    onDismissBanner = viewModel::dismissBanner
                )
            }

            composable(A10Tab.CONSOLE.route) {
                val consoleContext = LocalContext.current
                ConsoleScreen(
                    statuses = statuses,
                    activeWebEngine = activeWebEngine,
                    apacheModules = apacheModules,
                    logs = logs,
                    websites = websites,
                    diagnostics = diagnostics,
                    nginxPort = nginxPort,
                    allowLan = allowLan,
                    isNativeCoreLoaded = viewModel.isNativeBridgeLoaded,
                    nativeLibDir = viewModel.nativeLibraryDirPath,
                    appDataDir = viewModel.appDataRootPath,
                    onValidateNginx = viewModel::validateNginx,
                    onValidateApache = viewModel::validateApache,
                    onValidateMariaDb = viewModel::validateMariaDb,
                    onValidateMySql = viewModel::validateMySql,
                    onVerifyNginx = viewModel::installOrVerifyNginx,
                    onVerifyApache = viewModel::verifyApacheRuntime,
                    onVerifyMariaDb = viewModel::verifyMariaDb,
                    onVerifyMySql = viewModel::verifyMySql,
                    onRunPhpCli = viewModel::runPhpCliCommand,
                    onRunDiagnostics = viewModel::runDiagnostics,
                    onRefreshStatuses = viewModel::refresh,
                    onNotify = viewModel::notifyBanner,
                    onClearLogs = viewModel::clearLogs,
                    onExportVisibleLogs = { title, entries, toDownloads ->
                        viewModel.exportVisibleLogs(consoleContext, title, entries, toDownloads)
                    },
                    onExportServiceLogs = { serviceKey, toDownloads ->
                        viewModel.exportServiceLogs(consoleContext, serviceKey, toDownloads)
                    },
                    onExportDiagnostics = { toDownloads ->
                        viewModel.exportDiagnosticsReport(consoleContext, toDownloads)
                    }
                )
            }

            composable(A10Tab.SETTINGS.route) {
                val phpCliStatus = statuses[EngineType.PHP_CLI]
                val phpFpmStatus = statuses[EngineType.PHP_FPM]
                val apacheStatus = statuses[EngineType.APACHE]
                val mariadbStatus = statuses[EngineType.MARIADB]
                val mysqlStatus = statuses[EngineType.MYSQL]
                SettingsScreen(
                    userSettings = userSettings,
                    activeWebEngine = activeWebEngine,
                    apacheStatus = apacheStatus,
                    apacheSettings = apacheSettings,
                    apacheSslReady = apacheSslReady,
                    mariadbStatus = mariadbStatus,
                    mariadbSettings = mariadbSettings,
                    mysqlStatus = mysqlStatus,
                    mysqlSettings = mysqlSettings,
                    phpIniSettings = phpIniSettings,
                    phpCliState = phpCliStatus?.state ?: EngineState.NOT_INSTALLED,
                    phpFpmState = phpFpmStatus?.state ?: EngineState.NOT_INSTALLED,
                    phpVersion = phpCliStatus?.version ?: phpFpmStatus?.version,
                    lanAddresses = lanAddresses,
                    deviceMetrics = deviceMetrics,
                    isNativeCoreLoaded = viewModel.isNativeBridgeLoaded,
                    nativeLibDir = viewModel.nativeLibraryDirPath,
                    appDataDir = viewModel.appDataRootPath,
                    uiState = uiState,
                    initialSection = settingsInitialSection,
                    onApplyNetworkConfig = viewModel::updateNginxEndpoint,
                    onSaveApacheSettings = viewModel::updateApacheSettings,
                    onGenerateApacheSslCert = viewModel::generateApacheSelfSignedCert,
                    onSaveMariaDbSettings = viewModel::updateMariaDbSettings,
                    onSaveMySqlSettings = viewModel::updateMySqlSettings,
                    onSavePhpIniSettings = viewModel::updatePhpIniSettings,
                    onUpdateAppearance = viewModel::updateAppearance,
                    onUpdateSecurityAndLogging = viewModel::updateSecurityAndLogging,
                    onVerifyNginx = viewModel::installOrVerifyNginx,
                    onVerifyApache = viewModel::verifyApacheRuntime,
                    onVerifyPhp = viewModel::verifyPhpRuntimes,
                    onVerifyMariaDb = viewModel::verifyMariaDb,
                    onVerifyMySql = viewModel::verifyMySql,
                    onImportOfflinePackage = openZipPicker,
                    onExportBackupZip = {
                        backupCreateLauncher.launch("a10-webserver-backup.zip")
                    },
                    onClearTempCache = viewModel::clearTempCache,
                    onResetAppSettings = viewModel::resetAppSettingsOnly,
                    onDismissBanner = viewModel::dismissBanner
                )
            }
        }
    }

    if (showNotificationsDialog) {
        val recent = logs.takeLast(6).asReversed()
        AlertDialog(
            onDismissRequest = { showNotificationsDialog = false },
            containerColor = A10SurfaceSlate,
            title = { Text("Recent Server Events", color = A10TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (recent.isEmpty()) {
                        Text("No events recorded yet.", color = A10TextSecondary, fontSize = 13.sp)
                    } else {
                        recent.forEach { item ->
                            Text(
                                text = "[${item.source.uppercase()}] ${item.message}",
                                color = A10TextPrimary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showNotificationsDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}

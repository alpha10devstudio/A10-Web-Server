package com.alpha10.webserver.presentation

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.alpha10.webserver.A10Application
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.presentation.console.ConsoleScreen
import com.alpha10.webserver.presentation.dashboard.DashboardScreen
import com.alpha10.webserver.presentation.dashboard.DashboardViewModel
import com.alpha10.webserver.presentation.database.DatabaseScreen
import com.alpha10.webserver.presentation.settings.SettingsScreen
import com.alpha10.webserver.presentation.sites.SitesScreen
import com.alpha10.webserver.presentation.theme.A10AccentBlue
import com.alpha10.webserver.presentation.theme.A10BgDeep
import com.alpha10.webserver.presentation.theme.A10NavActivePill
import com.alpha10.webserver.presentation.theme.A10NavContainer
import com.alpha10.webserver.presentation.theme.A10SurfaceBorder
import com.alpha10.webserver.presentation.theme.A10TextPrimary
import com.alpha10.webserver.presentation.theme.A10TextSecondary
import com.alpha10.webserver.presentation.theme.A10WebServerTheme

class MainActivity : ComponentActivity() {

    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()

        val coreManager = (application as A10Application).appContainer.serverCoreManager

        setContent {
            A10WebServerTheme {
                val viewModel: DashboardViewModel = viewModel(
                    factory = DashboardViewModel.Factory(coreManager)
                )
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
    HOME("home", "Home", Icons.Filled.GridView),
    SITES("sites", "Sites", Icons.Filled.Language),
    DATABASE("database", "Database", Icons.Filled.Storage),
    CONSOLE("console", "Console", Icons.Filled.Terminal),
    SETTINGS("settings", "Settings", Icons.Filled.Settings)
}

@Composable
private fun A10MainScaffold(viewModel: DashboardViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: A10Tab.HOME.route

    val statuses by viewModel.engineStatuses.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val nginxPort by viewModel.nginxPort.collectAsStateWithLifecycle()
    val allowLan by viewModel.allowLanAccess.collectAsStateWithLifecycle()
    val lanAddresses by viewModel.lanAddresses.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val websites by viewModel.websites.collectAsStateWithLifecycle()
    val activeWebsiteFolder by viewModel.activeWebsiteFolder.collectAsStateWithLifecycle()
    val deviceMetrics by viewModel.deviceMetrics.collectAsStateWithLifecycle()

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

    val openZipPicker = {
        zipPickerLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
    }

    Scaffold(
        containerColor = A10BgDeep,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(A10BgDeep)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = A10TextPrimary, fontWeight = FontWeight.Bold)) {
                            append("A10 ")
                        }
                        withStyle(SpanStyle(color = A10AccentBlue, fontWeight = FontWeight.Bold)) {
                            append("Web Server")
                        }
                    },
                    fontSize = 20.sp
                )
                IconButton(
                    onClick = viewModel::refresh,
                    enabled = !uiState.isBusy
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Refresh status",
                        tint = A10TextSecondary
                    )
                }
            }
        },
        bottomBar = {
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
                                    .clickable {
                                        navController.navigate(tab.route) {
                                            popUpTo(A10Tab.HOME.route) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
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
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = A10Tab.HOME.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(A10Tab.HOME.route) {
                DashboardScreen(
                    statuses = statuses,
                    uiState = uiState,
                    nginxPort = nginxPort,
                    allowLan = allowLan,
                    lanAddresses = lanAddresses,
                    websiteCount = websites.size,
                    activeWebsiteFolder = activeWebsiteFolder,
                    deviceMetrics = deviceMetrics,
                    onStartNginx = viewModel::startNginx,
                    onStopNginx = viewModel::stopNginx,
                    onRestartNginx = viewModel::restartNginx,
                    onValidateNginx = viewModel::validateNginx,
                    onVerifyNginx = viewModel::installOrVerifyNginx,
                    onImportOfflinePackage = openZipPicker,
                    onDismissBanner = viewModel::dismissBanner
                )
            }
            composable(A10Tab.SITES.route) {
                SitesScreen(
                    websites = websites,
                    nginxState = statuses[EngineType.NGINX]?.state ?: EngineState.NOT_INSTALLED,
                    nginxPort = nginxPort,
                    uiState = uiState,
                    onCreateSite = viewModel::createWebsite,
                    onActivateSite = viewModel::activateWebsite,
                    onValidateNginx = viewModel::validateNginx,
                    onImportOfflinePackage = openZipPicker,
                    onDismissBanner = viewModel::dismissBanner
                )
            }
            composable(A10Tab.DATABASE.route) {
                DatabaseScreen(statuses = statuses)
            }
            composable(A10Tab.CONSOLE.route) {
                ConsoleScreen(
                    statuses = statuses,
                    logs = logs,
                    websites = websites,
                    nginxPort = nginxPort,
                    allowLan = allowLan,
                    isNativeCoreLoaded = viewModel.isNativeBridgeLoaded,
                    nativeLibDir = viewModel.nativeLibraryDirPath,
                    appDataDir = viewModel.appDataRootPath,
                    onValidateNginx = viewModel::validateNginx,
                    onVerifyNginx = viewModel::installOrVerifyNginx,
                    onClearLogs = viewModel::clearLogs
                )
            }
            composable(A10Tab.SETTINGS.route) {
                SettingsScreen(
                    currentPort = nginxPort,
                    allowLan = allowLan,
                    isNativeCoreLoaded = viewModel.isNativeBridgeLoaded,
                    nativeLibDir = viewModel.nativeLibraryDirPath,
                    appDataDir = viewModel.appDataRootPath,
                    uiState = uiState,
                    onApplyNetworkConfig = viewModel::updateNginxEndpoint,
                    onVerifyNginx = viewModel::installOrVerifyNginx,
                    onImportOfflinePackage = openZipPicker,
                    onDismissBanner = viewModel::dismissBanner
                )
            }
        }
    }
}

package com.alpha10.webserver.presentation

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.alpha10.webserver.A10Application
import com.alpha10.webserver.presentation.dashboard.DashboardScreen
import com.alpha10.webserver.presentation.dashboard.DashboardViewModel
import com.alpha10.webserver.presentation.logs.LogsScreen
import com.alpha10.webserver.presentation.settings.SettingsScreen
import com.alpha10.webserver.presentation.theme.A10SecondarySlate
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

@Composable
private fun A10MainScaffold(viewModel: DashboardViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: "dashboard"

    val statuses by viewModel.engineStatuses.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val nginxPort by viewModel.nginxPort.collectAsStateWithLifecycle()
    val allowLan by viewModel.allowLanAccess.collectAsStateWithLifecycle()
    val lanAddresses by viewModel.lanAddresses.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()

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

    Scaffold(
        containerColor = A10SecondarySlate,
        bottomBar = {
            NavigationBar(containerColor = ColorNavBackground) {
                NavigationBarItem(
                    selected = currentRoute == "dashboard",
                    onClick = {
                        navController.navigate("dashboard") {
                            launchSingleTop = true
                        }
                    },
                    icon = { Icon(Icons.Filled.Build, contentDescription = "Dashboard") },
                    label = { Text("Server") }
                )
                NavigationBarItem(
                    selected = currentRoute == "logs",
                    onClick = {
                        navController.navigate("logs") {
                            launchSingleTop = true
                        }
                    },
                    icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Logs") },
                    label = { Text("Logs") }
                )
                NavigationBarItem(
                    selected = currentRoute == "settings",
                    onClick = {
                        navController.navigate("settings") {
                            launchSingleTop = true
                        }
                    },
                    icon = { Icon(Icons.Filled.Settings, contentDescription = "Settings") },
                    label = { Text("Settings") }
                )
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "dashboard",
            modifier = Modifier.padding(innerPadding)
        ) {
            composable("dashboard") {
                DashboardScreen(
                    statuses = statuses,
                    uiState = uiState,
                    nginxPort = nginxPort,
                    allowLan = allowLan,
                    lanAddresses = lanAddresses,
                    onStartNginx = viewModel::startNginx,
                    onStopNginx = viewModel::stopNginx,
                    onRestartNginx = viewModel::restartNginx,
                    onValidateNginx = viewModel::validateNginx,
                    onVerifyNginx = viewModel::installOrVerifyNginx,
                    onImportOfflinePackage = {
                        zipPickerLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                    },
                    onRefresh = viewModel::refresh
                )
            }
            composable("logs") {
                LogsScreen(
                    logs = logs,
                    onClearLogs = viewModel::clearLogs
                )
            }
            composable("settings") {
                SettingsScreen(
                    currentPort = nginxPort,
                    allowLan = allowLan,
                    isNativeCoreLoaded = viewModel.isNativeBridgeLoaded,
                    nativeLibDir = viewModel.nativeLibraryDirPath,
                    appDataDir = viewModel.appDataRootPath,
                    onApplyNetworkConfig = viewModel::updateNginxEndpoint
                )
            }
        }
    }
}

private val ColorNavBackground = androidx.compose.ui.graphics.Color(0xFF131D33)

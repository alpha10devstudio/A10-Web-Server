package com.alpha10.webserver.presentation.dashboard

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.alpha10.webserver.application.manager.ServerCoreManager
import com.alpha10.webserver.domain.model.DeviceMetrics
import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.domain.model.LocalWebsite
import com.alpha10.webserver.domain.model.LogEntry
import com.alpha10.webserver.infrastructure.nativebridge.NativeProcessSupervisor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.InputStream

data class DashboardUiState(
    val isBusy: Boolean = false,
    val bannerMessage: String? = null,
    val isBannerError: Boolean = false
)

class DashboardViewModel(
    private val coreManager: ServerCoreManager
) : ViewModel() {

    val engineStatuses: StateFlow<Map<EngineType, EngineStatus>> = coreManager.engineStatuses
    val nginxPort: StateFlow<Int> = coreManager.nginxPort
    val allowLanAccess: StateFlow<Boolean> = coreManager.allowLanAccess
    val lanAddresses: StateFlow<List<String>> = coreManager.lanAddresses
    val logs: StateFlow<List<LogEntry>> = coreManager.logger.logs
    val websites: StateFlow<List<LocalWebsite>> = coreManager.websites
    val activeWebsiteFolder: StateFlow<String> = coreManager.activeWebsiteFolder
    val deviceMetrics: StateFlow<DeviceMetrics> = coreManager.deviceMetrics

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    val isNativeBridgeLoaded: Boolean
        get() = NativeProcessSupervisor.isNativeLibraryLoaded()

    val nativeLibraryDirPath: String
        get() = coreManager.storageManager.nativeLibraryDir.absolutePath

    val appDataRootPath: String
        get() = coreManager.storageManager.rootDir.absolutePath

    fun refresh() = launchAction("Refreshed status") {
        coreManager.refreshStatuses()
        Result.success(Unit)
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

    fun validateNginx() = launchAction("nginx -t validation passed") {
        coreManager.validateNginxConfig()
    }

    fun installOrVerifyNginx() = launchAction("Nginx runtime verified") {
        coreManager.installOrResetNginxConfig()
    }

    fun updateNginxEndpoint(port: Int, allowLan: Boolean) = launchAction("Updated Nginx network settings") {
        coreManager.updateNginxNetworkConfig(port, allowLan)
    }

    fun createWebsite(name: String) = launchAction("Created local website project") {
        coreManager.createWebsite(name)
    }

    fun activateWebsite(folderName: String) = launchAction("Active document root set to $folderName") {
        coreManager.activateWebsite(folderName)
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

    fun clearLogs() {
        coreManager.logger.clearInMemory()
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

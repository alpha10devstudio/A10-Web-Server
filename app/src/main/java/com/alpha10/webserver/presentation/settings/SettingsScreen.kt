package com.alpha10.webserver.presentation.settings

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alpha10.webserver.BuildConfig
import com.alpha10.webserver.domain.model.ApacheConfigSettings
import com.alpha10.webserver.domain.model.AppLanguage
import com.alpha10.webserver.domain.model.AppThemeMode
import com.alpha10.webserver.domain.model.DeviceMetrics
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.domain.model.MariaDbSettings
import com.alpha10.webserver.domain.model.MySqlSettings
import com.alpha10.webserver.domain.model.PhpIniSettings
import com.alpha10.webserver.infrastructure.storage.AppUserSettings
import com.alpha10.webserver.presentation.components.A10FeedbackBanner
import com.alpha10.webserver.presentation.dashboard.DashboardUiState
import com.alpha10.webserver.presentation.theme.A10ErrorRed
import com.alpha10.webserver.presentation.theme.A10PrimaryBlue
import com.alpha10.webserver.presentation.theme.A10SuccessGreen
import com.alpha10.webserver.presentation.theme.A10SurfaceBorder
import com.alpha10.webserver.presentation.theme.A10SurfaceElevated
import com.alpha10.webserver.presentation.theme.A10SurfaceSlate
import com.alpha10.webserver.presentation.theme.A10TextPrimary
import com.alpha10.webserver.presentation.theme.A10TextSecondary

@Composable
fun SettingsScreen(
    userSettings: AppUserSettings,
    activeWebEngine: EngineType,
    apacheStatus: EngineStatus?,
    apacheSettings: ApacheConfigSettings,
    apacheSslReady: Boolean,
    mariadbStatus: EngineStatus?,
    mariadbSettings: MariaDbSettings,
    mysqlStatus: EngineStatus?,
    mysqlSettings: MySqlSettings,
    phpIniSettings: PhpIniSettings,
    phpCliState: EngineState,
    phpFpmState: EngineState,
    phpVersion: String?,
    lanAddresses: List<String>,
    deviceMetrics: DeviceMetrics,
    isNativeCoreLoaded: Boolean,
    nativeLibDir: String,
    appDataDir: String,
    uiState: DashboardUiState,
    initialSection: String = "network",
    onApplyNetworkConfig: (Int, Boolean) -> Unit,
    onSaveApacheSettings: (ApacheConfigSettings) -> Unit,
    onGenerateApacheSslCert: () -> Unit,
    onSaveMariaDbSettings: (MariaDbSettings) -> Unit,
    onSaveMySqlSettings: (MySqlSettings) -> Unit,
    onSavePhpIniSettings: (PhpIniSettings) -> Unit,
    onUpdateAppearance: (AppThemeMode, AppLanguage) -> Unit,
    onUpdateSecurityAndLogging: (Boolean, Boolean) -> Unit,
    onVerifyNginx: () -> Unit,
    onVerifyApache: () -> Unit,
    onVerifyPhp: () -> Unit,
    onVerifyMariaDb: () -> Unit,
    onVerifyMySql: () -> Unit,
    onImportOfflinePackage: () -> Unit,
    onExportBackupZip: () -> Unit,
    onClearTempCache: () -> Unit,
    onResetAppSettings: () -> Unit,
    onDismissBanner: () -> Unit
) {
    var portInput by remember(userSettings.nginxPort) { mutableStateOf(userSettings.nginxPort.toString()) }
    var lanToggle by remember(userSettings.allowLan) { mutableStateOf(userSettings.allowLan) }
    var expandedSection by remember(initialSection) { mutableStateOf(initialSection) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showClearCacheConfirm by remember { mutableStateOf(false) }

    var memoryLimitInput by remember(phpIniSettings) { mutableStateOf(phpIniSettings.memoryLimit) }
    var uploadMaxInput by remember(phpIniSettings) { mutableStateOf(phpIniSettings.uploadMaxFilesize) }
    var postMaxInput by remember(phpIniSettings) { mutableStateOf(phpIniSettings.postMaxSize) }
    var maxExecInput by remember(phpIniSettings) { mutableStateOf(phpIniSettings.maxExecutionTime.toString()) }
    var maxInputTimeInput by remember(phpIniSettings) { mutableStateOf(phpIniSettings.maxInputTime.toString()) }
    var errorReportingInput by remember(phpIniSettings) { mutableStateOf(phpIniSettings.errorReporting) }
    var timezoneInput by remember(phpIniSettings) { mutableStateOf(phpIniSettings.timezone) }
    var displayErrorsToggle by remember(phpIniSettings) { mutableStateOf(phpIniSettings.displayErrors) }
    var opcacheToggle by remember(phpIniSettings) { mutableStateOf(phpIniSettings.opcacheEnabled) }

    var apacheHttpsToggle by remember(apacheSettings) { mutableStateOf(apacheSettings.httpsEnabled) }
    var apacheHttpsPortInput by remember(apacheSettings) { mutableStateOf(apacheSettings.httpsPort.toString()) }
    var apacheListingToggle by remember(apacheSettings) { mutableStateOf(apacheSettings.directoryListing) }
    var apacheHtaccessToggle by remember(apacheSettings) { mutableStateOf(apacheSettings.allowHtaccess) }
    var apacheRewriteToggle by remember(apacheSettings) { mutableStateOf(apacheSettings.enableRewrite) }
    var apacheHeadersToggle by remember(apacheSettings) { mutableStateOf(apacheSettings.enableHeaders) }
    var apacheDeflateToggle by remember(apacheSettings) { mutableStateOf(apacheSettings.enableDeflate) }
    var apacheStatusToggle by remember(apacheSettings) { mutableStateOf(apacheSettings.enableStatus) }
    var apacheMaxWorkersInput by remember(apacheSettings) { mutableStateOf(apacheSettings.maxRequestWorkers.toString()) }

    var mariadbPortInput by remember(mariadbSettings) { mutableStateOf(mariadbSettings.port.toString()) }
    var mariadbAllowLanToggle by remember(mariadbSettings) { mutableStateOf(mariadbSettings.allowLan) }
    var mariadbBufferPoolInput by remember(mariadbSettings) { mutableStateOf(mariadbSettings.innodbBufferPoolSizeMb.toString()) }
    var mariadbMaxConnInput by remember(mariadbSettings) { mutableStateOf(mariadbSettings.maxConnections.toString()) }

    var mysqlPortInput by remember(mysqlSettings) { mutableStateOf(mysqlSettings.port.toString()) }
    var mysqlAllowLanToggle by remember(mysqlSettings) { mutableStateOf(mysqlSettings.allowLan) }
    var mysqlBufferPoolInput by remember(mysqlSettings) { mutableStateOf(mysqlSettings.innodbBufferPoolSizeMb.toString()) }
    var mysqlMaxConnInput by remember(mysqlSettings) { mutableStateOf(mysqlSettings.maxConnections.toString()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                border = BorderStroke(1.dp, A10SurfaceBorder),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(A10SurfaceElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "A10",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF60A5FA)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = "A10 Web Server",
                            style = MaterialTheme.typography.titleMedium,
                            color = A10TextPrimary
                        )
                        Text(
                            text = "Your Android. Your Server.",
                            fontSize = 13.sp,
                            color = A10TextSecondary
                        )
                        Text(
                            text = "Version ${BuildConfig.VERSION_NAME} \u2022 Offline-First",
                            fontSize = 12.sp,
                            color = A10SuccessGreen
                        )
                    }
                }
            }
        }

        uiState.bannerMessage?.let { msg ->
            item {
                A10FeedbackBanner(
                    message = msg,
                    isError = uiState.isBannerError,
                    onDismiss = onDismissBanner
                )
            }
        }

        item {
            Text(
                text = "GENERAL",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = A10TextSecondary,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        item {
            SettingsExpandableCard(
                icon = Icons.Outlined.Palette,
                title = "Appearance",
                subtitle = "${userSettings.themeMode.label} \u2022 ${userSettings.language.label}",
                expanded = expandedSection == "appearance",
                onToggle = { expandedSection = if (expandedSection == "appearance") "" else "appearance" }
            ) {
                Text("Theme", fontSize = 12.sp, color = A10TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = userSettings.themeMode == mode,
                            onClick = { onUpdateAppearance(mode, userSettings.language) },
                            label = { Text(mode.label, fontSize = 11.sp) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text("Language", fontSize = 12.sp, color = A10TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = userSettings.language == lang,
                            onClick = { onUpdateAppearance(userSettings.themeMode, lang) },
                            label = { Text(lang.label, fontSize = 12.sp) }
                        )
                    }
                }
            }
        }

        item {
            SettingsExpandableCard(
                icon = Icons.Outlined.Tune,
                title = "Server Defaults",
                subtitle = "Active: ${activeWebEngine.displayName} \u2022 HTTP ${userSettings.nginxPort} \u2022 HTTPS ${apacheSettings.httpsPort}",
                expanded = expandedSection == "defaults",
                onToggle = { expandedSection = if (expandedSection == "defaults") "" else "defaults" }
            ) {
                Text(
                    text = "Active Web Server: ${activeWebEngine.displayName} (Mutual Exclusion Mode)\nPrimary Engine: Nginx 1.26.2 (Phase 01)\nPHP Runtime: PHP 8.3 CLI + PHP-FPM FastCGI (Phase 02)\nSecondary Engine: Apache HTTP Server 2.4.62 (Phase 03, HTTPS :${apacheSettings.httpsPort})\nPrimary Database: MariaDB 10.11.10 (Phase 04, Port ${mariadbSettings.port}, ${mariadbSettings.bindAddress})\nExperimental DB: MySQL 8.0.40 (Phase 05, Port ${mysqlSettings.port}, ${mysqlSettings.bindAddress})\nForeground Service Notification: Enabled when active",
                    color = A10TextSecondary,
                    fontSize = 12.sp
                )
            }
        }

        item {
            SettingsExpandableCard(
                icon = Icons.Outlined.Code,
                title = "PHP Configuration (php.ini)",
                subtitle = "Memory ${phpIniSettings.memoryLimit} \u2022 Upload ${phpIniSettings.uploadMaxFilesize} \u2022 OPcache ${if (phpIniSettings.opcacheEnabled) "On" else "Off"}",
                expanded = expandedSection == "php",
                onToggle = { expandedSection = if (expandedSection == "php") "" else "php" }
            ) {
                Text(
                    text = "CLI: ${phpCliState.label} \u2022 PHP-FPM: ${phpFpmState.label} \u2022 Version: ${phpVersion ?: "8.3"}",
                    fontSize = 12.sp,
                    color = Color(0xFF93C5FD)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = memoryLimitInput,
                        onValueChange = { memoryLimitInput = it },
                        label = { Text("memory_limit") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = uploadMaxInput,
                        onValueChange = { uploadMaxInput = it },
                        label = { Text("upload_max_filesize") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = postMaxInput,
                        onValueChange = { postMaxInput = it },
                        label = { Text("post_max_size") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = maxExecInput,
                        onValueChange = { maxExecInput = it.filter(Char::isDigit) },
                        label = { Text("max_execution_time") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = maxInputTimeInput,
                        onValueChange = { maxInputTimeInput = it.filter(Char::isDigit) },
                        label = { Text("max_input_time") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = timezoneInput,
                        onValueChange = { timezoneInput = it },
                        label = { Text("date.timezone") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = errorReportingInput,
                    onValueChange = { errorReportingInput = it },
                    label = { Text("error_reporting") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("display_errors", color = A10TextPrimary, fontSize = 13.sp)
                    Switch(checked = displayErrorsToggle, onCheckedChange = { displayErrorsToggle = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("opcache.enable", color = A10TextPrimary, fontSize = 13.sp)
                        Text("JIT stays disabled for Android W^X compatibility", color = A10TextSecondary, fontSize = 11.sp)
                    }
                    Switch(checked = opcacheToggle, onCheckedChange = { opcacheToggle = it })
                }
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        onSavePhpIniSettings(
                            PhpIniSettings(
                                memoryLimit = memoryLimitInput,
                                uploadMaxFilesize = uploadMaxInput,
                                postMaxSize = postMaxInput,
                                maxExecutionTime = maxExecInput.toIntOrNull() ?: phpIniSettings.maxExecutionTime,
                                maxInputTime = maxInputTimeInput.toIntOrNull() ?: phpIniSettings.maxInputTime,
                                displayErrors = displayErrorsToggle,
                                errorReporting = errorReportingInput,
                                timezone = timezoneInput,
                                opcacheEnabled = opcacheToggle
                            )
                        )
                    },
                    enabled = !uiState.isBusy,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save & Apply php.ini", fontSize = 13.sp)
                }
            }
        }

        item {
            SettingsExpandableCard(
                icon = Icons.Outlined.Tune,
                title = "Apache Configuration (httpd.conf)",
                subtitle = "HTTPS ${if (apacheSettings.httpsEnabled) "On" else "Off"} \u2022 .htaccess ${if (apacheSettings.allowHtaccess) "All" else "None"} \u2022 Rewrite ${if (apacheSettings.enableRewrite) "On" else "Off"}",
                expanded = expandedSection == "apache",
                onToggle = { expandedSection = if (expandedSection == "apache") "" else "apache" }
            ) {
                Text(
                    text = "Status: ${apacheStatus?.state?.label ?: EngineState.NOT_INSTALLED.label} \u2022 Version: ${apacheStatus?.version ?: "2.4.62"} \u2022 SSL Cert: ${if (apacheSslReady) "Ready" else "Missing"}",
                    fontSize = 12.sp,
                    color = Color(0xFF93C5FD)
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onGenerateApacheSslCert,
                    enabled = !uiState.isBusy,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (apacheSslReady) "Regenerate Offline SSL Certificate" else "Generate Offline SSL Certificate",
                        fontSize = 12.sp
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("HTTPS VirtualHost (mod_ssl)", color = A10TextPrimary, fontSize = 13.sp)
                        Text("Serves HTTPS on port ${apacheHttpsPortInput.ifBlank { "8443" }} using self-signed cert", color = A10TextSecondary, fontSize = 11.sp)
                    }
                    Switch(checked = apacheHttpsToggle, onCheckedChange = { apacheHttpsToggle = it })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = apacheHttpsPortInput,
                        onValueChange = { apacheHttpsPortInput = it.filter(Char::isDigit) },
                        label = { Text("HTTPS Port") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = apacheMaxWorkersInput,
                        onValueChange = { apacheMaxWorkersInput = it.filter(Char::isDigit) },
                        label = { Text("MaxRequestWorkers") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Directory Listing (Options Indexes)", color = A10TextPrimary, fontSize = 13.sp)
                    Switch(checked = apacheListingToggle, onCheckedChange = { apacheListingToggle = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(".htaccess Overrides (AllowOverride All)", color = A10TextPrimary, fontSize = 13.sp)
                    Switch(checked = apacheHtaccessToggle, onCheckedChange = { apacheHtaccessToggle = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("URL Rewriting (mod_rewrite)", color = A10TextPrimary, fontSize = 13.sp)
                    Switch(checked = apacheRewriteToggle, onCheckedChange = { apacheRewriteToggle = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Custom Headers (mod_headers)", color = A10TextPrimary, fontSize = 13.sp)
                    Switch(checked = apacheHeadersToggle, onCheckedChange = { apacheHeadersToggle = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Gzip Compression (mod_deflate)", color = A10TextPrimary, fontSize = 13.sp)
                    Switch(checked = apacheDeflateToggle, onCheckedChange = { apacheDeflateToggle = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Local Status Endpoint (mod_status)", color = A10TextPrimary, fontSize = 13.sp)
                    Switch(checked = apacheStatusToggle, onCheckedChange = { apacheStatusToggle = it })
                }
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        onSaveApacheSettings(
                            ApacheConfigSettings(
                                httpsEnabled = apacheHttpsToggle,
                                httpsPort = apacheHttpsPortInput.toIntOrNull() ?: apacheSettings.httpsPort,
                                directoryListing = apacheListingToggle,
                                allowHtaccess = apacheHtaccessToggle,
                                enableRewrite = apacheRewriteToggle,
                                enableHeaders = apacheHeadersToggle,
                                enableDeflate = apacheDeflateToggle,
                                enableStatus = apacheStatusToggle,
                                maxRequestWorkers = apacheMaxWorkersInput.toIntOrNull() ?: apacheSettings.maxRequestWorkers
                            )
                        )
                    },
                    enabled = !uiState.isBusy,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save & Apply httpd.conf", fontSize = 13.sp)
                }
            }
        }

        item {
            SettingsExpandableCard(
                icon = Icons.Outlined.Tune,
                title = "MariaDB Configuration (my.cnf)",
                subtitle = "${mariadbSettings.bindAddress}:${mariadbSettings.port} \u2022 InnoDB ${mariadbSettings.innodbBufferPoolSizeMb}MB \u2022 ${mariadbStatus?.state?.label ?: EngineState.NOT_INSTALLED.label}",
                expanded = expandedSection == "mariadb",
                onToggle = { expandedSection = if (expandedSection == "mariadb") "" else "mariadb" }
            ) {
                Text(
                    text = "Status: ${mariadbStatus?.state?.label ?: EngineState.NOT_INSTALLED.label} \u2022 Version: ${mariadbStatus?.version ?: "10.11.10"} \u2022 Isolated data/config/logs under database/mariadb/",
                    fontSize = 12.sp,
                    color = Color(0xFF93C5FD)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = mariadbPortInput,
                        onValueChange = { mariadbPortInput = it.filter(Char::isDigit) },
                        label = { Text("MariaDB Port") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = mariadbBufferPoolInput,
                        onValueChange = { mariadbBufferPoolInput = it.filter(Char::isDigit) },
                        label = { Text("InnoDB Pool (MB)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = mariadbMaxConnInput,
                    onValueChange = { mariadbMaxConnInput = it.filter(Char::isDigit) },
                    label = { Text("Max Connections (10 - 200)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Allow LAN DB Access (0.0.0.0)", color = A10TextPrimary, fontSize = 13.sp)
                        Text("Keep disabled (127.0.0.1) unless remote LAN SQL tools are needed", color = A10TextSecondary, fontSize = 11.sp)
                    }
                    Switch(checked = mariadbAllowLanToggle, onCheckedChange = { mariadbAllowLanToggle = it })
                }
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        onSaveMariaDbSettings(
                            mariadbSettings.copy(
                                port = mariadbPortInput.toIntOrNull() ?: mariadbSettings.port,
                                allowLan = mariadbAllowLanToggle,
                                innodbBufferPoolSizeMb = mariadbBufferPoolInput.toIntOrNull() ?: mariadbSettings.innodbBufferPoolSizeMb,
                                maxConnections = mariadbMaxConnInput.toIntOrNull() ?: mariadbSettings.maxConnections
                            )
                        )
                    },
                    enabled = !uiState.isBusy,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save & Apply my.cnf", fontSize = 13.sp)
                }
            }
        }

        item {
            SettingsExpandableCard(
                icon = Icons.Outlined.Tune,
                title = "MySQL 8.0 (Experimental) Config",
                subtitle = "${mysqlSettings.bindAddress}:${mysqlSettings.port} \u2022 InnoDB ${mysqlSettings.innodbBufferPoolSizeMb}MB \u2022 ${mysqlStatus?.state?.label ?: EngineState.NOT_INSTALLED.label}",
                expanded = expandedSection == "mysql",
                onToggle = { expandedSection = if (expandedSection == "mysql") "" else "mysql" }
            ) {
                Text(
                    text = "Experimental Status: ${mysqlStatus?.state?.label ?: EngineState.NOT_INSTALLED.label} \u2022 Version: ${mysqlStatus?.version ?: "8.0.40"} \u2022 Isolated under database/mysql/",
                    fontSize = 12.sp,
                    color = Color(0xFF93C5FD)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = mysqlPortInput,
                        onValueChange = { mysqlPortInput = it.filter(Char::isDigit) },
                        label = { Text("MySQL Port (3307)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = mysqlBufferPoolInput,
                        onValueChange = { mysqlBufferPoolInput = it.filter(Char::isDigit) },
                        label = { Text("InnoDB Pool (MB)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = mysqlMaxConnInput,
                    onValueChange = { mysqlMaxConnInput = it.filter(Char::isDigit) },
                    label = { Text("Max Connections (10 - 200)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Allow LAN DB Access (0.0.0.0)", color = A10TextPrimary, fontSize = 13.sp)
                        Text("Keep disabled (127.0.0.1) unless remote LAN SQL access is needed", color = A10TextSecondary, fontSize = 11.sp)
                    }
                    Switch(checked = mysqlAllowLanToggle, onCheckedChange = { mysqlAllowLanToggle = it })
                }
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        onSaveMySqlSettings(
                            mysqlSettings.copy(
                                port = mysqlPortInput.toIntOrNull() ?: mysqlSettings.port,
                                allowLan = mysqlAllowLanToggle,
                                innodbBufferPoolSizeMb = mysqlBufferPoolInput.toIntOrNull() ?: mysqlSettings.innodbBufferPoolSizeMb,
                                maxConnections = mysqlMaxConnInput.toIntOrNull() ?: mysqlSettings.maxConnections
                            )
                        )
                    },
                    enabled = !uiState.isBusy,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save & Apply MySQL my.cnf", fontSize = 13.sp)
                }
            }
        }

        item {
            SettingsExpandableCard(
                icon = Icons.Outlined.Build,
                title = "Runtime Management",
                subtitle = "Nginx, Apache 2.4, PHP 8.3, MariaDB 10.11 & MySQL 8.0 (Exp.)",
                expanded = expandedSection == "runtime",
                onToggle = { expandedSection = if (expandedSection == "runtime") "" else "runtime" }
            ) {
                Text(
                    text = "Verify embedded arm64-v8a Nginx, Apache, PHP 8.3, MariaDB 10.11 & MySQL 8.0 (Experimental) binaries or import offline SHA-256 verified ZIP bundles.",
                    color = A10TextSecondary,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = onVerifyNginx,
                        enabled = !uiState.isBusy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Verify Nginx", fontSize = 12.sp)
                    }
                    Button(
                        onClick = onVerifyApache,
                        enabled = !uiState.isBusy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Verify Apache", fontSize = 12.sp)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = onVerifyPhp,
                        enabled = !uiState.isBusy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Verify PHP 8.3", fontSize = 12.sp)
                    }
                    Button(
                        onClick = onVerifyMariaDb,
                        enabled = !uiState.isBusy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Verify MariaDB", fontSize = 12.sp)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onVerifyMySql,
                    enabled = !uiState.isBusy,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Verify MySQL 8.0 (Experimental)", fontSize = 12.sp)
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onImportOfflinePackage,
                    enabled = !uiState.isBusy,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Import Offline Runtime ZIP", fontSize = 12.sp)
                }
            }
        }

        item {
            SettingsExpandableCard(
                icon = Icons.Outlined.Folder,
                title = "Storage & Files",
                subtitle = "Runtime: ${deviceMetrics.runtimeStorageText} \u2022 Free: ${deviceMetrics.availableStorageText}",
                expanded = expandedSection == "storage",
                onToggle = { expandedSection = if (expandedSection == "storage") "" else "storage" }
            ) {
                PathLine("Runtime Root", appDataDir)
                Spacer(modifier = Modifier.height(6.dp))
                PathLine("Websites Sandbox", "$appDataDir/websites")
                Spacer(modifier = Modifier.height(6.dp))
                PathLine("Native Lib Dir", nativeLibDir)
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { showClearCacheConfirm = true },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder)
                ) {
                    Text("Clear Temporary Runtime Files", fontSize = 12.sp)
                }
            }
        }

        item {
            SettingsExpandableCard(
                icon = Icons.Outlined.Lan,
                title = "Network & Access",
                subtitle = "Port ${userSettings.nginxPort} \u2022 ${if (userSettings.allowLan) "LAN enabled" else "Localhost only"}",
                expanded = expandedSection == "network",
                onToggle = { expandedSection = if (expandedSection == "network") "" else "network" }
            ) {
                OutlinedTextField(
                    value = portInput,
                    onValueChange = { portInput = it.filter(Char::isDigit) },
                    label = { Text("HTTP Port (1024 - 65535)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Allow LAN Access", color = A10TextPrimary, fontSize = 14.sp)
                        Text(
                            text = if (lanAddresses.isNotEmpty()) {
                                "Bind to 0.0.0.0 (Detected: ${lanAddresses.joinToString()})"
                            } else {
                                "Bind to 0.0.0.0 instead of 127.0.0.1"
                            },
                            color = A10TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Switch(checked = lanToggle, onCheckedChange = { lanToggle = it })
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        val parsed = portInput.toIntOrNull() ?: userSettings.nginxPort
                        onApplyNetworkConfig(parsed, lanToggle)
                    },
                    enabled = !uiState.isBusy,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue)
                ) {
                    Text("Apply Network Settings", fontSize = 13.sp)
                }
            }
        }

        item {
            SettingsExpandableCard(
                icon = Icons.Outlined.Security,
                title = "Security",
                subtitle = "Access control, SAF permissions & DB protection",
                expanded = expandedSection == "security",
                onToggle = { expandedSection = if (expandedSection == "security") "" else "security" }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Destructive Action Confirmations", color = A10TextPrimary, fontSize = 14.sp)
                        Text("Require confirmation before Delete, Reset, or Restore", color = A10TextSecondary, fontSize = 12.sp)
                    }
                    Switch(
                        checked = userSettings.confirmDestructiveActions,
                        onCheckedChange = { onUpdateSecurityAndLogging(it, userSettings.debugLogging) }
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                PathLine("Database Port Policy", "Localhost-only (127.0.0.1) by default (Rule 5)")
                Spacer(modifier = Modifier.height(4.dp))
                PathLine("Package Verification", "SHA-256 checksum & Zip-Slip path guard enabled")
            }
        }

        item {
            SettingsExpandableCard(
                icon = Icons.Outlined.Backup,
                title = "Backup & Restore",
                subtitle = "Export settings, websites & nginx configs offline",
                expanded = expandedSection == "backup",
                onToggle = { expandedSection = if (expandedSection == "backup") "" else "backup" }
            ) {
                Text(
                    text = "Creates an offline ZIP archive containing local websites, configurations, and website registry metadata.",
                    color = A10TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onExportBackupZip,
                    enabled = !uiState.isBusy,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue)
                ) {
                    Icon(Icons.Outlined.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export Offline Backup ZIP", fontSize = 12.sp)
                }
            }
        }

        item {
            SettingsExpandableCard(
                icon = Icons.Outlined.RestartAlt,
                title = "Advanced",
                subtitle = "Diagnostics, debug logging & reset app settings",
                expanded = expandedSection == "advanced",
                onToggle = { expandedSection = if (expandedSection == "advanced") "" else "advanced" }
            ) {
                PathLine("JNI Native Core", if (isNativeCoreLoaded) "Loaded (liba10_core.so)" else "Not Loaded")
                Spacer(modifier = Modifier.height(6.dp))
                PathLine("Android API / ABIs", "${Build.VERSION.SDK_INT} (${Build.SUPPORTED_ABIS.joinToString()})")
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Verbose Debug Logging", color = A10TextPrimary, fontSize = 14.sp)
                    Switch(
                        checked = userSettings.debugLogging,
                        onCheckedChange = { onUpdateSecurityAndLogging(userSettings.confirmDestructiveActions, it) }
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showResetConfirm = true },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, A10ErrorRed.copy(alpha = 0.6f))
                ) {
                    Text("Reset App Settings Only", color = A10ErrorRed, fontSize = 12.sp)
                }
            }
        }

        item {
            Text(
                text = "ABOUT",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = A10TextSecondary,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        item {
            SettingsExpandableCard(
                icon = Icons.Outlined.Info,
                title = "About & Licenses",
                subtitle = "Alpha 10 Dev Studio \u2022 Open-source notices",
                expanded = expandedSection == "about",
                onToggle = { expandedSection = if (expandedSection == "about") "" else "about" }
            ) {
                Text(
                    text = "A10 Web Server v${BuildConfig.VERSION_NAME}\nDeveloper: Alpha 10 Dev Studio\nTagline: Your Android. Your Server.\n\nBundled Open-Source Components:\n\u2022 Nginx 1.26.2 (BSD-2-Clause)\n\u2022 Apache HTTP Server 2.4.62 (Apache-2.0)\n\u2022 APR 1.7.5 & APR-util 1.6.3 (Apache-2.0)\n\u2022 PHP 8.3.14 CLI & PHP-FPM (PHP License 3.01)\n\u2022 MariaDB Server 10.11.10 (GPL-2.0)\n\u2022 MySQL 8.0.40 Community Server (GPL-2.0, Experimental)\n\u2022 OpenSSL 3.3.2 (Apache-2.0)\n\u2022 Expat 2.6.4, PCRE2 10.44 & Oniguruma 6.9.9 (MIT/BSD)\n\u2022 libxml2, libiconv, libpng, curl, libzip, ncurses, zlib",
                    color = A10TextSecondary,
                    fontSize = 12.sp
                )
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = A10SurfaceSlate,
            title = { Text("Reset App Settings?", color = A10TextPrimary) },
            text = {
                Text(
                    text = "Resets UI and network settings to defaults. Your website files and SAF folder links will NOT be deleted (Rule 14).",
                    color = A10TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        onResetAppSettings()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = A10ErrorRed)
                ) { Text("Reset Settings") }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showClearCacheConfirm) {
        AlertDialog(
            onDismissRequest = { showClearCacheConfirm = false },
            containerColor = A10SurfaceSlate,
            title = { Text("Clear Temp Files?", color = A10TextPrimary) },
            text = {
                Text(
                    text = "Clears temporary Nginx proxy/fastcgi/client_body temp files without affecting your websites.",
                    color = A10TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearCacheConfirm = false
                        onClearTempCache()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue)
                ) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { showClearCacheConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingsExpandableCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    Card(
        onClick = onToggle,
        colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
        border = BorderStroke(
            1.dp,
            if (expanded) A10PrimaryBlue.copy(alpha = 0.55f) else A10SurfaceBorder
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(A10SurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = Color(0xFF93C5FD),
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)
                    Text(subtitle, fontSize = 12.sp, color = A10TextSecondary)
                }
                Text(if (expanded) "\u2304" else "\u203a", fontSize = 18.sp, color = A10TextSecondary)
            }

            if (expanded) {
                Spacer(modifier = Modifier.height(12.dp))
                content()
            }
        }
    }
}

@Composable
private fun PathLine(label: String, value: String) {
    Column {
        Text(label, fontSize = 12.sp, color = A10TextSecondary)
        Text(value, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = A10TextPrimary)
    }
}

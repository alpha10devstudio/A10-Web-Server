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
import com.alpha10.webserver.domain.model.AppLanguage
import com.alpha10.webserver.domain.model.AppThemeMode
import com.alpha10.webserver.domain.model.DeviceMetrics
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
    lanAddresses: List<String>,
    deviceMetrics: DeviceMetrics,
    isNativeCoreLoaded: Boolean,
    nativeLibDir: String,
    appDataDir: String,
    uiState: DashboardUiState,
    onApplyNetworkConfig: (Int, Boolean) -> Unit,
    onUpdateAppearance: (AppThemeMode, AppLanguage) -> Unit,
    onUpdateSecurityAndLogging: (Boolean, Boolean) -> Unit,
    onVerifyNginx: () -> Unit,
    onImportOfflinePackage: () -> Unit,
    onExportBackupZip: () -> Unit,
    onClearTempCache: () -> Unit,
    onResetAppSettings: () -> Unit,
    onDismissBanner: () -> Unit
) {
    var portInput by remember(userSettings.nginxPort) { mutableStateOf(userSettings.nginxPort.toString()) }
    var lanToggle by remember(userSettings.allowLan) { mutableStateOf(userSettings.allowLan) }
    var expandedSection by remember { mutableStateOf("network") }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showClearCacheConfirm by remember { mutableStateOf(false) }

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
                subtitle = "Engine: Nginx \u2022 Default HTTP: ${userSettings.nginxPort}",
                expanded = expandedSection == "defaults",
                onToggle = { expandedSection = if (expandedSection == "defaults") "" else "defaults" }
            ) {
                Text(
                    text = "Primary Web Server: Nginx (Phase 01)\nSecondary Engine: Apache (Phase 03)\nMariaDB Default Port: 3306 (Phase 04)\nMySQL Port: 3307 (Phase 05)\nForeground Service Notification: Enabled when active",
                    color = A10TextSecondary,
                    fontSize = 12.sp
                )
            }
        }

        item {
            SettingsExpandableCard(
                icon = Icons.Outlined.Build,
                title = "Runtime Management",
                subtitle = "Nginx (Installed), PHP/Apache/DB (Phase 02–05)",
                expanded = expandedSection == "runtime",
                onToggle = { expandedSection = if (expandedSection == "runtime") "" else "runtime" }
            ) {
                Text(
                    text = "Verify the embedded arm64-v8a Nginx binary or import offline SHA-256 verified ZIP runtime bundles.",
                    color = A10TextSecondary,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onVerifyNginx,
                        enabled = !uiState.isBusy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue)
                    ) {
                        Text("Verify Nginx", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onImportOfflinePackage,
                        enabled = !uiState.isBusy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, A10SurfaceBorder)
                    ) {
                        Text("Import ZIP Package", fontSize = 12.sp)
                    }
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
                    text = "A10 Web Server v${BuildConfig.VERSION_NAME}\nDeveloper: Alpha 10 Dev Studio\nTagline: Your Android. Your Server.\n\nBundled Phase 01 Open-Source Components:\n\u2022 Nginx 1.26.2 (BSD-2-Clause)\n\u2022 OpenSSL 3.3.2 (Apache-2.0)\n\u2022 PCRE2 10.44 (BSD)\n\u2022 zlib 1.3.1 (zlib License)",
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

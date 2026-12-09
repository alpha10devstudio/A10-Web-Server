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
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import com.alpha10.webserver.presentation.components.A10FeedbackBanner
import com.alpha10.webserver.presentation.dashboard.DashboardUiState
import com.alpha10.webserver.presentation.theme.A10PrimaryBlue
import com.alpha10.webserver.presentation.theme.A10SuccessGreen
import com.alpha10.webserver.presentation.theme.A10SurfaceBorder
import com.alpha10.webserver.presentation.theme.A10SurfaceElevated
import com.alpha10.webserver.presentation.theme.A10SurfaceSlate
import com.alpha10.webserver.presentation.theme.A10TextPrimary
import com.alpha10.webserver.presentation.theme.A10TextSecondary

@Composable
fun SettingsScreen(
    currentPort: Int,
    allowLan: Boolean,
    isNativeCoreLoaded: Boolean,
    nativeLibDir: String,
    appDataDir: String,
    uiState: DashboardUiState,
    onApplyNetworkConfig: (Int, Boolean) -> Unit,
    onVerifyNginx: () -> Unit,
    onImportOfflinePackage: () -> Unit,
    onDismissBanner: () -> Unit
) {
    var portInput by remember(currentPort) { mutableStateOf(currentPort.toString()) }
    var lanToggle by remember(allowLan) { mutableStateOf(allowLan) }
    var expandedSection by remember { mutableStateOf("network") }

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
                            text = "Version ${BuildConfig.VERSION_NAME} \u2022 Phase 01 Offline-First",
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
                icon = Icons.Filled.Lan,
                title = "Network & Access",
                subtitle = "Port $currentPort \u2022 ${if (allowLan) "LAN enabled (0.0.0.0)" else "Localhost (127.0.0.1)"}",
                expanded = expandedSection == "network",
                onToggle = {
                    expandedSection = if (expandedSection == "network") "" else "network"
                }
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
                            text = "Bind Nginx to 0.0.0.0 instead of 127.0.0.1",
                            color = A10TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Switch(checked = lanToggle, onCheckedChange = { lanToggle = it })
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        val parsed = portInput.toIntOrNull() ?: currentPort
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
                icon = Icons.Filled.Build,
                title = "Runtime Management",
                subtitle = "Nginx (Installed), PHP/Apache/DB (Phase 02–05)",
                expanded = expandedSection == "runtime",
                onToggle = {
                    expandedSection = if (expandedSection == "runtime") "" else "runtime"
                }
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
                icon = Icons.Filled.Folder,
                title = "Storage & Files",
                subtitle = "Runtime root, project folders, native libs",
                expanded = expandedSection == "storage",
                onToggle = {
                    expandedSection = if (expandedSection == "storage") "" else "storage"
                }
            ) {
                PathLine("Runtime Root", appDataDir)
                Spacer(modifier = Modifier.height(6.dp))
                PathLine("Websites Root", "$appDataDir/websites")
                Spacer(modifier = Modifier.height(6.dp))
                PathLine("Native Lib Dir", nativeLibDir)
            }
        }

        item {
            SettingsExpandableCard(
                icon = Icons.Filled.Security,
                title = "Security & Diagnostics",
                subtitle = "JNI core status, ABI & sandbox isolation",
                expanded = expandedSection == "security",
                onToggle = {
                    expandedSection = if (expandedSection == "security") "" else "security"
                }
            ) {
                PathLine("JNI Native Core", if (isNativeCoreLoaded) "Loaded (liba10_core.so)" else "Not Loaded")
                Spacer(modifier = Modifier.height(6.dp))
                PathLine("Android API / ABIs", "${Build.VERSION.SDK_INT} (${Build.SUPPORTED_ABIS.joinToString()})")
                Spacer(modifier = Modifier.height(6.dp))
                PathLine("Package ZIP Verification", "SHA-256 manifest + Zip-Slip path guard active")
            }
        }

        item {
            SettingsExpandableCard(
                icon = Icons.Filled.Tune,
                title = "Server Defaults",
                subtitle = "Engine ports & foreground daemon service",
                expanded = expandedSection == "defaults",
                onToggle = {
                    expandedSection = if (expandedSection == "defaults") "" else "defaults"
                }
            ) {
                Text(
                    text = "Default HTTP Port: 8080\nMariaDB Port (Phase 04): 3306\nMySQL Port (Phase 05): 3307\nForeground Service: Enabled when running",
                    color = A10TextSecondary,
                    fontSize = 13.sp
                )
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
                icon = Icons.Filled.Info,
                title = "About & Licenses",
                subtitle = "Alpha 10 Dev Studio \u2022 Open-source components",
                expanded = expandedSection == "about",
                onToggle = {
                    expandedSection = if (expandedSection == "about") "" else "about"
                }
            ) {
                Text(
                    text = "A10 Web Server by Alpha 10 Dev Studio.\nCore phase 01 runtime bundles Nginx 1.26.2, OpenSSL 3.3.2, PCRE2 10.44, and zlib 1.3.1 compiled for Android arm64-v8a.",
                    color = A10TextSecondary,
                    fontSize = 13.sp
                )
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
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

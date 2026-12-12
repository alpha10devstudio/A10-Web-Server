package com.alpha10.webserver.presentation.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alpha10.webserver.domain.model.ApacheConfigSettings
import com.alpha10.webserver.domain.model.DeviceMetrics
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.presentation.components.A10FeedbackBanner
import com.alpha10.webserver.presentation.components.EngineStatusPill
import com.alpha10.webserver.presentation.theme.A10ErrorRed
import com.alpha10.webserver.presentation.theme.A10PrimaryBlue
import com.alpha10.webserver.presentation.theme.A10SuccessGreen
import com.alpha10.webserver.presentation.theme.A10SurfaceBorder
import com.alpha10.webserver.presentation.theme.A10SurfaceElevated
import com.alpha10.webserver.presentation.theme.A10SurfaceSlate
import com.alpha10.webserver.presentation.theme.A10TextPrimary
import com.alpha10.webserver.presentation.theme.A10TextSecondary
import com.alpha10.webserver.presentation.theme.A10WarningAmber
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    statuses: Map<EngineType, EngineStatus>,
    activeWebEngine: EngineType,
    apacheSettings: ApacheConfigSettings,
    apacheSslReady: Boolean,
    uiState: DashboardUiState,
    nginxPort: Int,
    allowLan: Boolean,
    lanAddresses: List<String>,
    websiteCount: Int,
    mariadbDatabasesCount: Int,
    mysqlDatabasesCount: Int,
    activeWebsiteFolder: String,
    deviceMetrics: DeviceMetrics,
    onSelectWebEngine: (EngineType) -> Unit,
    onStartActiveWebServer: () -> Unit,
    onStopActiveWebServer: () -> Unit,
    onRestartActiveWebServer: () -> Unit,
    onStartPhpFpm: () -> Unit,
    onStopPhpFpm: () -> Unit,
    onStartAllServices: () -> Unit,
    onStopAllServices: () -> Unit,
    onValidateActiveWebServer: () -> Unit,
    onVerifyActiveWebServer: () -> Unit,
    onVerifyPhp: () -> Unit,
    onImportOfflinePackage: () -> Unit,
    onOpenSites: () -> Unit,
    onOpenActiveSiteFiles: () -> Unit,
    onOpenActiveSiteConfig: () -> Unit,
    onOpenApacheSettings: () -> Unit,
    onOpenDatabase: () -> Unit,
    onOpenConsole: () -> Unit,
    onNotify: (String, Boolean) -> Unit,
    onDismissBanner: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current

    val nginxStatus = statuses[EngineType.NGINX] ?: EngineStatus(
        type = EngineType.NGINX,
        state = EngineState.NOT_INSTALLED
    )
    val apacheStatus = statuses[EngineType.APACHE] ?: EngineStatus(
        type = EngineType.APACHE,
        state = EngineState.NOT_INSTALLED
    )
    val activeWebStatus = if (activeWebEngine == EngineType.APACHE) apacheStatus else nginxStatus
    val phpFpmStatus = statuses[EngineType.PHP_FPM] ?: EngineStatus(
        type = EngineType.PHP_FPM,
        state = EngineState.NOT_INSTALLED
    )
    val phpCliStatus = statuses[EngineType.PHP_CLI] ?: EngineStatus(
        type = EngineType.PHP_CLI,
        state = EngineState.NOT_INSTALLED
    )
    val mariaDbStatus = statuses[EngineType.MARIADB] ?: EngineStatus(
        type = EngineType.MARIADB,
        state = EngineState.NOT_INSTALLED,
        port = 3306
    )
    val mysqlStatus = statuses[EngineType.MYSQL] ?: EngineStatus(
        type = EngineType.MYSQL,
        state = EngineState.NOT_INSTALLED,
        port = 3307
    )

    val isApacheSelected = activeWebEngine == EngineType.APACHE
    val isRunning = activeWebStatus.state == EngineState.RUNNING
    val isFpmRunning = phpFpmStatus.state == EngineState.RUNNING
    val isMariaRunning = mariaDbStatus.state == EngineState.RUNNING
    val isMySqlRunning = mysqlStatus.state == EngineState.RUNNING
    val localIpDisplay = "127.0.0.1:$nginxPort"
    val localIpUrl = "http://127.0.0.1:$nginxPort"
    val localhostUrl = "http://localhost:$nginxPort"
    val httpsUrl = if (isApacheSelected && apacheSettings.httpsEnabled && apacheSslReady) {
        "https://127.0.0.1:${apacheSettings.httpsPort}"
    } else null
    val lanUrl = if (allowLan && lanAddresses.isNotEmpty()) {
        "http://${lanAddresses.first()}:$nginxPort"
    } else null

    val runningWebsites = if (isRunning && websiteCount > 0) 1 else 0
    val stoppedWebsites = (websiteCount - runningWebsites).coerceAtLeast(0)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Dashboard",
                    style = MaterialTheme.typography.headlineSmall,
                    color = A10TextPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Your server at a glance",
                    style = MaterialTheme.typography.bodyMedium,
                    color = A10TextSecondary
                )
            }
        }

        if (uiState.isBusy) {
            item {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = A10PrimaryBlue
                )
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

        // 1.2 + 1.3 + 1.4 Server Overview & Controls Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                border = BorderStroke(1.dp, A10SurfaceBorder),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Web Server",
                                style = MaterialTheme.typography.titleMedium,
                                color = A10TextPrimary
                            )
                            val engineLabel = if (isApacheSelected) "Apache HTTP Server" else "Nginx"
                            Text(
                                text = activeWebStatus.version?.let { "$engineLabel $it (${deviceMetrics.abiText})" }
                                    ?: "$engineLabel (${deviceMetrics.abiText})",
                                fontSize = 12.sp,
                                color = A10TextSecondary
                            )
                        }
                        EngineStatusPill(state = activeWebStatus.state)
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Mutual-exclusion HTTP engine selector (Nginx Only vs Apache Only)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(
                            EngineType.NGINX to "Nginx Only",
                            EngineType.APACHE to "Apache Only"
                        ).forEach { (engine, label) ->
                            val selected = activeWebEngine == engine
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    if (!uiState.isBusy && !selected) {
                                        onSelectWebEngine(engine)
                                    }
                                },
                                enabled = !uiState.isBusy,
                                label = {
                                    Text(
                                        text = label,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = A10PrimaryBlue,
                                    selectedLabelColor = Color.White,
                                    containerColor = A10SurfaceElevated,
                                    labelColor = A10TextSecondary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = A10SurfaceBorder
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Clickable 127.0.0.1:port address
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = isRunning) {
                                runCatching { uriHandler.openUri(localIpUrl) }
                            },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = localIpDisplay,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold,
                                color = A10TextPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (isRunning) {
                                    "Serving via ${if (isApacheSelected) "Apache" else "Nginx"} \u2022 Tap to open"
                                } else {
                                    "Start ${if (isApacheSelected) "Apache" else "Nginx"} to launch browser links"
                                },
                                fontSize = 12.sp,
                                color = if (isRunning) Color(0xFF93C5FD) else A10TextSecondary
                            )
                        }
                        if (isRunning) {
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(localIpUrl))
                                    onNotify("Copied $localIpUrl", false)
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = "Copy address",
                                    tint = A10TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Clickable localhost:<port>, HTTPS:<port> & LAN IP:<port> chips/rows
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ClickableEndpointChipRow(
                            prefix = "localhost",
                            url = localhostUrl,
                            enabled = isRunning,
                            onOpen = { runCatching { uriHandler.openUri(localhostUrl) } },
                            onCopy = {
                                clipboard.setText(AnnotatedString(localhostUrl))
                                onNotify("Copied $localhostUrl", false)
                            }
                        )
                        if (httpsUrl != null) {
                            ClickableEndpointChipRow(
                                prefix = "HTTPS",
                                url = httpsUrl,
                                enabled = isRunning,
                                onOpen = { runCatching { uriHandler.openUri(httpsUrl) } },
                                onCopy = {
                                    clipboard.setText(AnnotatedString(httpsUrl))
                                    onNotify("Copied $httpsUrl", false)
                                }
                            )
                        }
                        if (lanUrl != null) {
                            ClickableEndpointChipRow(
                                prefix = "LAN",
                                url = lanUrl,
                                enabled = isRunning,
                                onOpen = { runCatching { uriHandler.openUri(lanUrl) } },
                                onCopy = {
                                    clipboard.setText(AnnotatedString(lanUrl))
                                    onNotify("Copied $lanUrl", false)
                                }
                            )
                        } else {
                            Text(
                                text = if (allowLan) {
                                    "LAN \u00b7 No active Wi-Fi/LAN IP detected"
                                } else {
                                    "LAN \u00b7 Disabled (Localhost only)"
                                },
                                fontSize = 12.sp,
                                color = A10TextSecondary
                            )
                        }
                    }

                    activeWebStatus.errorMessage?.let { err ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = err,
                            fontSize = 13.sp,
                            color = A10ErrorRed
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val canStart = activeWebStatus.isSupportedInCurrentBuild && !isRunning && !uiState.isBusy
                        Button(
                            onClick = if (isRunning) onStopActiveWebServer else onStartActiveWebServer,
                            enabled = if (isRunning) !uiState.isBusy else canStart,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = A10PrimaryBlue,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                        ) {
                            Icon(
                                imageVector = if (isRunning) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isRunning) "STOP SERVER" else "START SERVER",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }

                        Button(
                            onClick = onRestartActiveWebServer,
                            enabled = activeWebStatus.isSupportedInCurrentBuild && isRunning && !uiState.isBusy,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = A10SurfaceElevated,
                                contentColor = A10TextPrimary
                            ),
                            border = BorderStroke(1.dp, A10SurfaceBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "RESTART",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = if (isRunning || isFpmRunning || isMariaRunning) onStopAllServices else onStartAllServices,
                            enabled = activeWebStatus.isSupportedInCurrentBuild && !uiState.isBusy,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, A10SurfaceBorder)
                        ) {
                            Text(if (isRunning || isFpmRunning || isMariaRunning) "Stop All" else "Start All", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = onOpenActiveSiteConfig,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, A10SurfaceBorder)
                        ) {
                            Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Open Config", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = onValidateActiveWebServer,
                            enabled = activeWebStatus.isSupportedInCurrentBuild && !uiState.isBusy,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, A10SurfaceBorder)
                        ) {
                            Text(if (isApacheSelected) "Test (httpd -t)" else "Test (nginx -t)", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = onVerifyActiveWebServer,
                            enabled = !uiState.isBusy,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, A10SurfaceBorder)
                        ) {
                            Text("Verify Runtime", fontSize = 12.sp)
                        }
                        if (isApacheSelected) {
                            OutlinedButton(
                                onClick = onOpenApacheSettings,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, A10SurfaceBorder)
                            ) {
                                Text("Apache & SSL", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // PHP 8.3 Runtime Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                border = BorderStroke(1.dp, A10SurfaceBorder),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "PHP 8.3 Runtime",
                                style = MaterialTheme.typography.titleMedium,
                                color = A10TextPrimary
                            )
                            Text(
                                text = phpCliStatus.version?.let { "PHP $it • CLI & FastCGI (php-fpm.sock)" }
                                    ?: phpFpmStatus.version?.let { "PHP $it • FastCGI" }
                                    ?: "Native CLI & PHP-FPM Unix Socket",
                                fontSize = 12.sp,
                                color = A10TextSecondary
                            )
                        }
                        EngineStatusPill(state = phpFpmStatus.state)
                    }

                    phpFpmStatus.errorMessage?.let { err ->
                        Text(err, fontSize = 12.sp, color = A10ErrorRed)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = if (isFpmRunning) onStopPhpFpm else onStartPhpFpm,
                            enabled = if (isFpmRunning) !uiState.isBusy else (phpFpmStatus.isSupportedInCurrentBuild && !uiState.isBusy),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isFpmRunning) A10ErrorRed else A10PrimaryBlue,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (isFpmRunning) "Stop PHP-FPM" else "Start PHP-FPM", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = onVerifyPhp,
                            enabled = !uiState.isBusy,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, A10SurfaceBorder),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Verify PHP", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // 1.5 + 1.6 + 1.8 Summary Grid (Websites, PHP Status, Database Status, Resource Monitor)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DashboardStatCard(
                    title = "WEBSITES",
                    value = String.format(Locale.US, "%02d", websiteCount),
                    subtitle = "$runningWebsites running \u2022 $stoppedWebsites stopped ($activeWebsiteFolder)",
                    valueColor = A10TextPrimary,
                    onClick = onOpenSites,
                    modifier = Modifier.weight(1f)
                )
                val phpValueText = when {
                    isFpmRunning -> "Running"
                    phpFpmStatus.isSupportedInCurrentBuild || phpCliStatus.isSupportedInCurrentBuild ->
                        "PHP ${phpCliStatus.version ?: phpFpmStatus.version ?: "8.3"}"
                    else -> "Not Installed"
                }
                val phpSubtitleText = when {
                    isFpmRunning -> "PHP-FPM PID ${phpFpmStatus.pid ?: "-"} • Socket"
                    phpFpmStatus.isSupportedInCurrentBuild -> "CLI & FPM Ready (Stopped)"
                    else -> "Build native PHP arm64-v8a"
                }
                val phpColor = when {
                    isFpmRunning -> A10SuccessGreen
                    phpFpmStatus.isSupportedInCurrentBuild -> Color(0xFF93C5FD)
                    else -> A10WarningAmber
                }
                DashboardStatCard(
                    title = "PHP STATUS",
                    value = phpValueText,
                    subtitle = phpSubtitleText,
                    valueColor = phpColor,
                    onClick = onOpenActiveSiteConfig,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val runningDbCount = listOf(isMariaRunning, isMySqlRunning).count { it }
                val anyDbInstalled = mariaDbStatus.isSupportedInCurrentBuild || mysqlStatus.isSupportedInCurrentBuild
                val dbValueText = when {
                    runningDbCount > 0 -> String.format(Locale.US, "%02d Running", runningDbCount)
                    anyDbInstalled -> "Ready (Stopped)"
                    else -> "Not Installed"
                }
                val mariaPort = mariaDbStatus.port ?: 3306
                val mysqlPort = mysqlStatus.port ?: 3307
                val dbSubtitleText = when {
                    isMariaRunning && isMySqlRunning ->
                        "Maria :$mariaPort ($mariadbDatabasesCount) • MySQL :$mysqlPort ($mysqlDatabasesCount)"
                    isMariaRunning ->
                        "MariaDB :$mariaPort \u2022 $mariadbDatabasesCount DB(s)"
                    isMySqlRunning ->
                        "MySQL :$mysqlPort (Exp.) \u2022 $mysqlDatabasesCount DB(s)"
                    anyDbInstalled ->
                        "Maria :$mariaPort • MySQL :$mysqlPort (Exp.)"
                    else ->
                        "MariaDB 10.11 & MySQL 8.0 (Exp.)"
                }
                val dbValueColor = when {
                    runningDbCount > 0 -> A10SuccessGreen
                    anyDbInstalled -> Color(0xFF93C5FD)
                    else -> A10WarningAmber
                }
                DashboardStatCard(
                    title = "DATABASE",
                    value = dbValueText,
                    subtitle = dbSubtitleText,
                    valueColor = dbValueColor,
                    onClick = onOpenDatabase,
                    modifier = Modifier.weight(1f)
                )
                DashboardStatCard(
                    title = "CPU / RAM",
                    value = "${deviceMetrics.cpuCores} Cores",
                    subtitle = "${deviceMetrics.availableRamText} / ${deviceMetrics.totalRamText} free",
                    valueColor = Color(0xFF93C5FD),
                    onClick = null,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DashboardStatCard(
                    title = "STORAGE FREE",
                    value = deviceMetrics.availableStorageText,
                    subtitle = "of ${deviceMetrics.totalStorageText} device",
                    valueColor = A10SuccessGreen,
                    onClick = null,
                    modifier = Modifier.weight(1f)
                )
                DashboardStatCard(
                    title = "RUNTIME DATA",
                    value = deviceMetrics.runtimeStorageText,
                    subtitle = "App sandbox (files/a10)",
                    valueColor = A10TextPrimary,
                    onClick = null,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 1.9 Quick Actions
        item {
            Text(
                text = "QUICK ACTIONS",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = A10TextSecondary
            )
        }

        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                QuickActionPill(Icons.Outlined.Add, "Add Website", onOpenSites)
                QuickActionPill(Icons.Outlined.Folder, "File Manager", onOpenActiveSiteFiles)
                QuickActionPill(Icons.Outlined.Storage, "Databases", onOpenDatabase)
                QuickActionPill(Icons.Outlined.Terminal, "Console", onOpenConsole)
                QuickActionPill(Icons.Outlined.Language, "Import ZIP", onImportOfflinePackage)
            }
        }

        // 1.10 Active Services
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                border = BorderStroke(1.dp, A10SurfaceBorder),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Active & Planned Services",
                        style = MaterialTheme.typography.titleMedium,
                        color = A10TextPrimary
                    )
                    ServiceRow(
                        name = if (activeWebEngine == EngineType.NGINX) "Nginx HTTP Server (Active)" else "Nginx HTTP Server",
                        meta = nginxStatus.version?.let { "v$it \u2022 Port $nginxPort" } ?: "Port $nginxPort",
                        state = nginxStatus.state
                    )
                    ServiceRow(
                        name = if (activeWebEngine == EngineType.APACHE) "Apache HTTP Server (Active)" else "Apache HTTP Server",
                        meta = buildString {
                            append(apacheStatus.version?.let { "v$it \u2022 " } ?: "")
                            append("Port $nginxPort")
                            if (apacheSettings.httpsEnabled && apacheSslReady) {
                                append(" / HTTPS ${apacheSettings.httpsPort}")
                            }
                        },
                        state = apacheStatus.state
                    )
                    ServiceRow(
                        "PHP-FPM (FastCGI)",
                        phpFpmStatus.version?.let { "PHP $it \u2022 ${phpFpmStatus.bindAddress ?: "unix socket"}" } ?: "Unix Domain Socket",
                        phpFpmStatus.state
                    )
                    ServiceRow(
                        "PHP CLI",
                        phpCliStatus.version?.let { "PHP $it \u2022 Console & Scripts" } ?: "PHP 8.3 CLI",
                        phpCliStatus.state
                    )
                    ServiceRow(
                        name = "MariaDB Server",
                        meta = buildString {
                            append(mariaDbStatus.version?.let { "v$it \u2022 " } ?: "")
                            append("${mariaDbStatus.bindAddress ?: "127.0.0.1"}:${mariaDbStatus.port ?: 3306}")
                        },
                        state = mariaDbStatus.state
                    )
                    ServiceRow(
                        name = "MySQL 8.0 (Experimental)",
                        meta = buildString {
                            append(mysqlStatus.version?.let { "v$it \u2022 " } ?: "")
                            append("${mysqlStatus.bindAddress ?: "127.0.0.1"}:${mysqlStatus.port ?: 3307}")
                        },
                        state = mysqlStatus.state
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

@Composable
private fun ClickableEndpointChipRow(
    prefix: String,
    url: String,
    enabled: Boolean,
    onOpen: () -> Unit,
    onCopy: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(A10SurfaceElevated)
            .clickable(enabled = enabled) { onOpen() }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Text(
                text = "$prefix \u00b7 ",
                fontSize = 12.sp,
                color = A10TextSecondary
            )
            Text(
                text = url,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                color = if (enabled) Color(0xFF93C5FD) else A10TextSecondary
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(
                imageVector = Icons.Outlined.ContentCopy,
                contentDescription = "Copy $url",
                tint = A10TextSecondary,
                modifier = Modifier
                    .size(16.dp)
                    .clickable { onCopy() }
            )
            if (enabled) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = "Open $url",
                    tint = Color(0xFF93C5FD),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun DashboardStatCard(
    title: String,
    value: String,
    subtitle: String,
    valueColor: Color,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = if (onClick != null) modifier.clickable { onClick() } else modifier,
        colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
        border = BorderStroke(1.dp, A10SurfaceBorder),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = A10TextSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = valueColor
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = A10TextSecondary
            )
        }
    }
}

@Composable
private fun QuickActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, A10SurfaceBorder),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Icon(icon, contentDescription = null, tint = Color(0xFF93C5FD), modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, fontSize = 12.sp, color = A10TextPrimary)
    }
}

@Composable
private fun ServiceRow(name: String, meta: String, state: EngineState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(name, fontSize = 13.sp, color = A10TextPrimary, fontWeight = FontWeight.Medium)
            Text(meta, fontSize = 11.sp, color = A10TextSecondary)
        }
        EngineStatusPill(state = state)
    }
}

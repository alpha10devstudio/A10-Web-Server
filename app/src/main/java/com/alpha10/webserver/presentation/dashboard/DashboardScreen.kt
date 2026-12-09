package com.alpha10.webserver.presentation.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    uiState: DashboardUiState,
    nginxPort: Int,
    allowLan: Boolean,
    lanAddresses: List<String>,
    websiteCount: Int,
    activeWebsiteFolder: String,
    deviceMetrics: DeviceMetrics,
    onStartNginx: () -> Unit,
    onStopNginx: () -> Unit,
    onRestartNginx: () -> Unit,
    onValidateNginx: () -> Unit,
    onVerifyNginx: () -> Unit,
    onImportOfflinePackage: () -> Unit,
    onDismissBanner: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val nginxStatus = statuses[EngineType.NGINX] ?: EngineStatus(
        type = EngineType.NGINX,
        state = EngineState.NOT_INSTALLED
    )
    val isRunning = nginxStatus.state == EngineState.RUNNING
    val localEndpoint = "127.0.0.1:$nginxPort"
    val localUrl = "http://$localEndpoint"
    val lanText = if (allowLan && lanAddresses.isNotEmpty()) {
        "LAN \u00b7 ${lanAddresses.first()}:$nginxPort"
    } else if (allowLan) {
        "LAN \u00b7 0.0.0.0:$nginxPort"
    } else {
        "LAN disabled \u00b7 Localhost only ($activeWebsiteFolder)"
    }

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
                        Column {
                            Text(
                                text = "Web Server",
                                style = MaterialTheme.typography.titleMedium,
                                color = A10TextPrimary
                            )
                            Text(
                                text = nginxStatus.version?.let { "Nginx $it" }
                                    ?: "Nginx (${deviceMetrics.abiText})",
                                fontSize = 12.sp,
                                color = A10TextSecondary
                            )
                        }
                        EngineStatusPill(state = nginxStatus.state)
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = localEndpoint,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = A10TextPrimary,
                        modifier = if (isRunning) {
                            Modifier.clickable {
                                runCatching { uriHandler.openUri(localUrl) }
                            }
                        } else {
                            Modifier
                        }
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (isRunning) {
                            "Tap address to open browser"
                        } else {
                            "Start server to serve local files"
                        },
                        fontSize = 13.sp,
                        color = if (isRunning) Color(0xFF93C5FD) else A10TextSecondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = lanText,
                        fontSize = 13.sp,
                        color = A10TextSecondary
                    )

                    nginxStatus.errorMessage?.let { err ->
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
                        val canStart = nginxStatus.isSupportedInCurrentBuild && !isRunning && !uiState.isBusy
                        Button(
                            onClick = if (isRunning) onStopNginx else onStartNginx,
                            enabled = if (isRunning) !uiState.isBusy else canStart,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isRunning) A10PrimaryBlue else A10PrimaryBlue,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                        ) {
                            Text(
                                text = if (isRunning) "STOP SERVER" else "START SERVER",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }

                        Button(
                            onClick = onRestartNginx,
                            enabled = nginxStatus.isSupportedInCurrentBuild && isRunning && !uiState.isBusy,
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
                            onClick = onValidateNginx,
                            enabled = nginxStatus.isSupportedInCurrentBuild && !uiState.isBusy,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, A10SurfaceBorder)
                        ) {
                            Text("Test Config", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = onVerifyNginx,
                            enabled = !uiState.isBusy,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, A10SurfaceBorder)
                        ) {
                            Text("Verify Runtime", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = onImportOfflinePackage,
                            enabled = !uiState.isBusy,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, A10SurfaceBorder)
                        ) {
                            Text("Import ZIP", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DashboardStatCard(
                    title = "WEBSITES",
                    value = String.format(Locale.US, "%02d", websiteCount),
                    subtitle = "Root: $activeWebsiteFolder",
                    valueColor = A10TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                DashboardStatCard(
                    title = "PHP STATUS",
                    value = "Not Installed",
                    subtitle = "Phase 02 (v0.2.0)",
                    valueColor = A10WarningAmber,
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
                    subtitle = "App sandbox (${deviceMetrics.abiText})",
                    valueColor = A10SuccessGreen,
                    modifier = Modifier.weight(1f)
                )
                DashboardStatCard(
                    title = "MEMORY FREE",
                    value = deviceMetrics.availableRamText,
                    subtitle = "of ${deviceMetrics.totalRamText} RAM",
                    valueColor = Color(0xFF93C5FD),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                border = BorderStroke(1.dp, A10SurfaceBorder),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Module Roadmap",
                        style = MaterialTheme.typography.titleMedium,
                        color = A10TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    RoadmapRow("Phase 01 \u2022 Nginx HTTP Server", if (nginxStatus.isSupportedInCurrentBuild) "Installed" else "Checking", if (nginxStatus.isSupportedInCurrentBuild) A10SuccessGreen else A10WarningAmber)
                    RoadmapRow("Phase 02 \u2022 PHP CLI & PHP-FPM", "Scheduled", A10TextSecondary)
                    RoadmapRow("Phase 03 \u2022 Apache HTTP Server", "Scheduled", A10TextSecondary)
                    RoadmapRow("Phase 04 \u2022 MariaDB & phpMyAdmin", "Scheduled", A10TextSecondary)
                    RoadmapRow("Phase 05 \u2022 MySQL (Experimental)", "Scheduled", A10TextSecondary)
                }
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

@Composable
private fun DashboardStatCard(
    title: String,
    value: String,
    subtitle: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
        border = BorderStroke(1.dp, A10SurfaceBorder),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = A10TextSecondary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = value,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = valueColor
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = A10TextSecondary
            )
        }
    }
}

@Composable
private fun RoadmapRow(label: String, status: String, statusColor: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, fontSize = 13.sp, color = A10TextPrimary)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = status,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = statusColor
        )
    }
}

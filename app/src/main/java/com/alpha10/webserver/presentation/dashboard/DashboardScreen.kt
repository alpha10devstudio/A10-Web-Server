package com.alpha10.webserver.presentation.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.presentation.theme.A10ErrorRed
import com.alpha10.webserver.presentation.theme.A10PrimaryBlue
import com.alpha10.webserver.presentation.theme.A10SuccessGreen
import com.alpha10.webserver.presentation.theme.A10SurfaceBorder
import com.alpha10.webserver.presentation.theme.A10SurfaceSlate
import com.alpha10.webserver.presentation.theme.A10TextSecondary
import com.alpha10.webserver.presentation.theme.A10WarningAmber

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    statuses: Map<EngineType, EngineStatus>,
    uiState: DashboardUiState,
    nginxPort: Int,
    allowLan: Boolean,
    lanAddresses: List<String>,
    onStartNginx: () -> Unit,
    onStopNginx: () -> Unit,
    onRestartNginx: () -> Unit,
    onValidateNginx: () -> Unit,
    onVerifyNginx: () -> Unit,
    onImportOfflinePackage: () -> Unit,
    onRefresh: () -> Unit
) {
    val nginxStatus = statuses[EngineType.NGINX] ?: EngineStatus(
        type = EngineType.NGINX,
        state = EngineState.NOT_INSTALLED
    )
    val otherEngines = listOf(
        EngineType.APACHE,
        EngineType.PHP_CLI,
        EngineType.PHP_FPM,
        EngineType.MARIADB,
        EngineType.MYSQL
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("A10 Web Server", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Your Android. Your Server. \u2022 Offline-First",
                        style = MaterialTheme.typography.bodyMedium,
                        color = A10TextSecondary
                    )
                }
                OutlinedButton(onClick = onRefresh, enabled = !uiState.isBusy) {
                    Text("Refresh")
                }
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
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (uiState.isBannerError) {
                            A10ErrorRed.copy(alpha = 0.16f)
                        } else {
                            A10PrimaryBlue.copy(alpha = 0.18f)
                        }
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (uiState.isBannerError) A10ErrorRed else A10PrimaryBlue
                    )
                ) {
                    Text(
                        text = msg,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                border = BorderStroke(1.dp, A10SurfaceBorder),
                shape = RoundedCornerShape(10.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Nginx HTTP Server", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = nginxStatus.version?.let { "v$it" } ?: "arm64-v8a Primary Engine",
                                style = MaterialTheme.typography.bodyMedium,
                                color = A10TextSecondary
                            )
                        }
                        StateTag(state = nginxStatus.state)
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    val endpoint = if (allowLan && lanAddresses.isNotEmpty()) {
                        "http://${lanAddresses.first()}:$nginxPort"
                    } else {
                        "http://127.0.0.1:$nginxPort"
                    }

                    Text(
                        text = "Endpoint: $endpoint" + (nginxStatus.pid?.let { "  (PID $it)" } ?: ""),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF93C5FD)
                    )

                    nginxStatus.errorMessage?.let { err ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodyMedium,
                            color = A10ErrorRed
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val isRunning = nginxStatus.state == EngineState.RUNNING
                        val canStart = nginxStatus.isSupportedInCurrentBuild && !isRunning && !uiState.isBusy

                        Button(
                            onClick = if (isRunning) onStopNginx else onStartNginx,
                            enabled = if (isRunning) !uiState.isBusy else canStart,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isRunning) A10ErrorRed else A10PrimaryBlue
                            )
                        ) {
                            Text(if (isRunning) "Stop" else "Start")
                        }

                        OutlinedButton(
                            onClick = onRestartNginx,
                            enabled = nginxStatus.isSupportedInCurrentBuild && isRunning && !uiState.isBusy
                        ) {
                            Text("Restart")
                        }

                        OutlinedButton(
                            onClick = onValidateNginx,
                            enabled = nginxStatus.isSupportedInCurrentBuild && !uiState.isBusy
                        ) {
                            Text("Test Config")
                        }

                        OutlinedButton(
                            onClick = onVerifyNginx,
                            enabled = !uiState.isBusy
                        ) {
                            Text("Verify Runtime")
                        }
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                border = BorderStroke(1.dp, A10SurfaceBorder),
                shape = RoundedCornerShape(10.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Offline Runtime Package", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "Import signed/SHA-256 verified ZIP config or static web runtime bundles without Internet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = A10TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(onClick = onImportOfflinePackage, enabled = !uiState.isBusy) {
                        Text("Import Offline ZIP Package")
                    }
                }
            }
        }

        item {
            Text(
                "Engine Roadmap Status (Phase 02–05)",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        items(otherEngines) { type ->
            val st = statuses[type]
            Card(
                colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                border = BorderStroke(1.dp, A10SurfaceBorder),
                shape = RoundedCornerShape(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(type.displayName, style = MaterialTheme.typography.titleMedium)
                        Text(
                            type.phaseNote,
                            style = MaterialTheme.typography.bodyMedium,
                            color = A10TextSecondary
                        )
                    }
                    StateTag(state = st?.state ?: EngineState.NOT_INSTALLED)
                }
            }
        }
    }
}

@Composable
private fun StateTag(state: EngineState) {
    val color = when (state) {
        EngineState.RUNNING -> A10SuccessGreen
        EngineState.STOPPED -> Color(0xFF60A5FA)
        EngineState.STARTING, EngineState.STOPPING, EngineState.INSTALLING, EngineState.UPDATING -> A10WarningAmber
        EngineState.ERROR -> A10ErrorRed
        EngineState.NOT_INSTALLED -> A10TextSecondary
    }
    Surface(
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = state.name,
            color = color,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

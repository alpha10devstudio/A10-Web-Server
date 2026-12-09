package com.alpha10.webserver.presentation.database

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.presentation.components.A10SummaryTile
import com.alpha10.webserver.presentation.components.EngineStatusPill
import com.alpha10.webserver.presentation.theme.A10SuccessGreen
import com.alpha10.webserver.presentation.theme.A10SurfaceBorder
import com.alpha10.webserver.presentation.theme.A10SurfaceElevated
import com.alpha10.webserver.presentation.theme.A10SurfaceSlate
import com.alpha10.webserver.presentation.theme.A10TextPrimary
import com.alpha10.webserver.presentation.theme.A10TextSecondary
import java.util.Locale

private data class DbQuickAction(
    val title: String,
    val subtitle: String,
    val phaseNote: String,
    val icon: ImageVector
)

@Composable
fun DatabaseScreen(
    statuses: Map<EngineType, EngineStatus>
) {
    val mariadbStatus = statuses[EngineType.MARIADB] ?: EngineStatus(
        type = EngineType.MARIADB,
        state = EngineState.NOT_INSTALLED,
        port = 3306
    )
    val mysqlStatus = statuses[EngineType.MYSQL] ?: EngineStatus(
        type = EngineType.MYSQL,
        state = EngineState.NOT_INSTALLED,
        port = 3307
    )

    val runningDbCount = listOf(mariadbStatus, mysqlStatus).count { it.state == EngineState.RUNNING }
    var infoDialogMessage by remember { mutableStateOf<Pair<String, String>?>(null) }

    val quickActions = remember {
        listOf(
            DbQuickAction("Databases", "Create and manage local schemas", "Phase 04", Icons.Filled.Storage),
            DbQuickAction("Database Users", "Users, passwords and permissions", "Phase 04", Icons.Filled.Group),
            DbQuickAction("phpMyAdmin", "Visual database management", "Phase 04", Icons.AutoMirrored.Filled.OpenInNew),
            DbQuickAction("Backup & Restore", "Export and restore SQL dumps offline", "Phase 04", Icons.Filled.Backup),
            DbQuickAction("Connection Details", "Local socket, ports and host bindings", "Phase 04", Icons.Filled.Link),
            DbQuickAction("Database Logs", "Errors and query engine logs", "Phase 04", Icons.AutoMirrored.Filled.ReceiptLong)
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Database",
                    style = MaterialTheme.typography.headlineSmall,
                    color = A10TextPrimary
                )
                Text(
                    text = "Manage your database engines and data",
                    style = MaterialTheme.typography.bodyMedium,
                    color = A10TextSecondary
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                A10SummaryTile(
                    value = "02",
                    label = "Engines",
                    valueColor = A10TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                A10SummaryTile(
                    value = String.format(Locale.US, "%02d", runningDbCount),
                    label = "Running",
                    valueColor = A10SuccessGreen,
                    modifier = Modifier.weight(1f)
                )
                A10SummaryTile(
                    value = "00",
                    label = "Databases",
                    valueColor = A10TextPrimary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Text(
                text = "Database Engines",
                style = MaterialTheme.typography.titleMedium,
                color = A10TextPrimary,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        item {
            DatabaseEngineCard(
                badgeLetter = "M",
                title = "MariaDB",
                subtitle = "Primary Database Engine \u2022 Phase 04 (v0.4.0)",
                port = mariadbStatus.port ?: 3306,
                storageNote = "files/a10/database/mariadb",
                status = mariadbStatus,
                onInfoClick = {
                    infoDialogMessage = "MariaDB (Phase 04)" to
                        "MariaDB native binary & initialization (mariadb-install-db / mariadbd) are scheduled for Phase 04 (v0.4.0) after Phase 02 (PHP) and Phase 03 (Apache)."
                }
            )
        }

        item {
            DatabaseEngineCard(
                badgeLetter = "My",
                title = "MySQL",
                subtitle = "Separate Experimental Engine \u2022 Phase 05 (v0.5.0)",
                port = mysqlStatus.port ?: 3307,
                storageNote = "files/a10/database/mysql",
                status = mysqlStatus,
                onInfoClick = {
                    infoDialogMessage = "MySQL Experimental (Phase 05)" to
                        "MySQL runs isolated on port 3307 with separate data/config directories and is scheduled for Phase 05 (v0.5.0)."
                }
            )
        }

        item {
            Text(
                text = "Quick Actions",
                style = MaterialTheme.typography.titleMedium,
                color = A10TextPrimary,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        items(quickActions) { action ->
            Card(
                onClick = {
                    infoDialogMessage = action.title to
                        "${action.subtitle}. This feature becomes active in ${action.phaseNote} once MariaDB is installed."
                },
                colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                border = BorderStroke(1.dp, A10SurfaceBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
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
                            imageVector = action.icon,
                            contentDescription = null,
                            tint = Color(0xFF93C5FD),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(action.title, style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)
                        Text("${action.subtitle} \u2022 ${action.phaseNote}", fontSize = 12.sp, color = A10TextSecondary)
                    }
                    Text("\u203a", fontSize = 20.sp, color = A10TextSecondary)
                }
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }

    infoDialogMessage?.let { (title, body) ->
        AlertDialog(
            onDismissRequest = { infoDialogMessage = null },
            containerColor = A10SurfaceSlate,
            title = { Text(title, color = A10TextPrimary) },
            text = { Text(body, color = A10TextSecondary, fontSize = 14.sp) },
            confirmButton = {
                TextButton(onClick = { infoDialogMessage = null }) {
                    Text("OK")
                }
            }
        )
    }
}

@Composable
private fun DatabaseEngineCard(
    badgeLetter: String,
    title: String,
    subtitle: String,
    port: Int,
    storageNote: String,
    status: EngineStatus,
    onInfoClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
        border = BorderStroke(1.dp, A10SurfaceBorder),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(A10SurfaceElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = badgeLetter,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = Color(0xFF93C5FD)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(title, style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)
                        Text(subtitle, fontSize = 12.sp, color = A10TextSecondary)
                    }
                }
                EngineStatusPill(state = status.state)
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Port: $port   \u2022   Storage: $storageNote",
                fontSize = 12.sp,
                color = A10TextSecondary
            )

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onInfoClick,
                    enabled = status.isSupportedInCurrentBuild,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        disabledContainerColor = A10SurfaceElevated,
                        disabledContentColor = A10TextSecondary
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (status.isSupportedInCurrentBuild) "Start" else "Not Installed",
                        fontSize = 12.sp
                    )
                }

                OutlinedButton(
                    onClick = onInfoClick,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Dns, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Roadmap", fontSize = 12.sp)
                }
            }
        }
    }
}

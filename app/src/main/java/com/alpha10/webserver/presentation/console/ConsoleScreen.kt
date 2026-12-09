package com.alpha10.webserver.presentation.console

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alpha10.webserver.BuildConfig
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.domain.model.LocalWebsite
import com.alpha10.webserver.domain.model.LogEntry
import com.alpha10.webserver.domain.model.LogSeverity
import com.alpha10.webserver.presentation.components.A10SummaryTile
import com.alpha10.webserver.presentation.components.StatusDotPill
import com.alpha10.webserver.presentation.theme.A10BgDeep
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

private enum class ConsoleTab(val label: String) {
    LIVE_LOGS("Live Logs"),
    ERROR_LOGS("Error Logs"),
    TERMINAL("Terminal"),
    DIAGNOSTICS("Diagnostics")
}

@Composable
fun ConsoleScreen(
    statuses: Map<EngineType, EngineStatus>,
    logs: List<LogEntry>,
    websites: List<LocalWebsite>,
    nginxPort: Int,
    allowLan: Boolean,
    isNativeCoreLoaded: Boolean,
    nativeLibDir: String,
    appDataDir: String,
    onValidateNginx: () -> Unit,
    onVerifyNginx: () -> Unit,
    onClearLogs: () -> Unit
) {
    var activeTab by remember { mutableStateOf(ConsoleTab.LIVE_LOGS) }
    var sourceFilter by remember { mutableStateOf("all") }
    var commandInput by remember { mutableStateOf("") }

    val terminalLines = remember {
        mutableStateListOf(
            "A10 Web Server Sandbox Inspector v${BuildConfig.VERSION_NAME}",
            "Type 'help' for supported local diagnostic commands."
        )
    }

    val runningEngines = statuses.values.count { it.state == EngineState.RUNNING }
    val warningCount = logs.count { it.severity == LogSeverity.WARNING }
    val errorCount = logs.count { it.severity == LogSeverity.ERROR || it.severity == LogSeverity.CRITICAL }

    val visibleLogs = remember(logs, activeTab, sourceFilter) {
        val base = if (activeTab == ConsoleTab.ERROR_LOGS) {
            logs.filter {
                it.severity == LogSeverity.WARNING ||
                    it.severity == LogSeverity.ERROR ||
                    it.severity == LogSeverity.CRITICAL
            }
        } else if (sourceFilter == "all") {
            logs
        } else {
            logs.filter { it.source.equals(sourceFilter, ignoreCase = true) }
        }
        base.asReversed()
    }

    fun executeInspectorCommand(raw: String) {
        val cmd = raw.trim()
        if (cmd.isEmpty()) return
        terminalLines.add("a10@android:~$ $cmd")
        when (cmd.lowercase(Locale.US)) {
            "help" -> {
                terminalLines.add("Supported local commands:")
                terminalLines.add("  status    - Show live Nginx & module status")
                terminalLines.add("  nginx -t  - Run native Nginx configuration validation")
                terminalLines.add("  verify    - Verify liba10_nginx.so & liba10_core.so")
                terminalLines.add("  sites     - List local folders under websites/")
                terminalLines.add("  paths     - Print nativeLibDir and appDataDir")
                terminalLines.add("  clear     - Clear terminal buffer")
            }
            "clear" -> terminalLines.clear()
            "status" -> {
                val nginx = statuses[EngineType.NGINX]
                terminalLines.add("Nginx: ${nginx?.state ?: EngineState.NOT_INSTALLED} (PID=${nginx?.pid ?: "-"}, port=$nginxPort, lan=$allowLan)")
                terminalLines.add("Version: ${nginx?.version ?: "unknown"} | JNI Core: ${if (isNativeCoreLoaded) "loaded" else "not loaded"}")
            }
            "nginx -t" -> {
                terminalLines.add("Triggering native nginx -t check (see Live Logs for output)...")
                onValidateNginx()
            }
            "verify" -> {
                terminalLines.add("Verifying native runtime libraries...")
                onVerifyNginx()
            }
            "sites" -> {
                if (websites.isEmpty()) {
                    terminalLines.add("No local website directories found.")
                } else {
                    websites.forEach { site ->
                        val mark = if (site.isActiveRoot) "*" else "-"
                        terminalLines.add("$mark ${site.folderName} (${site.fileCount} files)")
                    }
                }
            }
            "paths" -> {
                terminalLines.add("nativeLibDir: $nativeLibDir")
                terminalLines.add("appDataDir:   $appDataDir")
            }
            else -> {
                terminalLines.add("Unknown command '$cmd'. Arbitrary shell execution is disabled; type 'help'.")
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Console",
                        style = MaterialTheme.typography.headlineSmall,
                        color = A10TextPrimary
                    )
                    Text(
                        text = "Server monitoring & diagnostics",
                        style = MaterialTheme.typography.bodyMedium,
                        color = A10TextSecondary
                    )
                }
                StatusDotPill(
                    text = if (runningEngines > 0) "System active" else "System ready",
                    color = if (runningEngines > 0) A10SuccessGreen else Color(0xFF60A5FA)
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                A10SummaryTile(
                    value = String.format(Locale.US, "%02d", runningEngines),
                    label = "Running",
                    valueColor = A10SuccessGreen,
                    modifier = Modifier.weight(1f)
                )
                A10SummaryTile(
                    value = String.format(Locale.US, "%02d", warningCount),
                    label = "Warnings",
                    valueColor = A10WarningAmber,
                    modifier = Modifier.weight(1f)
                )
                A10SummaryTile(
                    value = String.format(Locale.US, "%02d", errorCount),
                    label = "Errors",
                    valueColor = if (errorCount > 0) A10ErrorRed else A10TextPrimary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ConsoleTab.entries.forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        label = { Text(tab.label, fontSize = 11.sp) },
                        shape = RoundedCornerShape(10.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = A10PrimaryBlue,
                            selectedLabelColor = Color.White,
                            containerColor = A10SurfaceSlate,
                            labelColor = A10TextSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = activeTab == tab,
                            borderColor = A10SurfaceBorder
                        )
                    )
                }
            }
        }

        when (activeTab) {
            ConsoleTab.LIVE_LOGS, ConsoleTab.ERROR_LOGS -> {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (activeTab == ConsoleTab.LIVE_LOGS) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("all", "nginx", "installer", "app").forEach { src ->
                                    FilterChip(
                                        selected = sourceFilter == src,
                                        onClick = { sourceFilter = src },
                                        label = { Text(src.uppercase(Locale.US), fontSize = 11.sp) },
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "Warnings & Errors",
                                style = MaterialTheme.typography.titleMedium,
                                color = A10TextPrimary
                            )
                        }
                        OutlinedButton(
                            onClick = onClearLogs,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, A10SurfaceBorder)
                        ) {
                            Text("Clear", fontSize = 12.sp)
                        }
                    }
                }

                if (visibleLogs.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                            border = BorderStroke(1.dp, A10SurfaceBorder),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (activeTab == ConsoleTab.ERROR_LOGS) {
                                    "No warnings or errors recorded."
                                } else {
                                    "No log entries recorded yet."
                                },
                                color = A10TextSecondary,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(visibleLogs, key = { it.id }) { entry ->
                        val sevColor = when (entry.severity) {
                            LogSeverity.DEBUG -> A10TextSecondary
                            LogSeverity.INFO -> A10SuccessGreen
                            LogSeverity.WARNING -> A10WarningAmber
                            LogSeverity.ERROR, LogSeverity.CRITICAL -> A10ErrorRed
                        }
                        Card(
                            colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                            border = BorderStroke(1.dp, A10SurfaceBorder),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "${entry.timestamp}  [${entry.severity.name}]  [${entry.source.uppercase(Locale.US)}]",
                                    color = sevColor,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = entry.message,
                                    color = A10TextPrimary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }

            ConsoleTab.TERMINAL -> {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                        border = BorderStroke(1.dp, A10SurfaceBorder),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Local Diagnostics Console",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = A10TextPrimary
                                )
                                OutlinedButton(
                                    onClick = { terminalLines.clear() },
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, A10SurfaceBorder)
                                ) {
                                    Text("Clear", fontSize = 11.sp)
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(A10BgDeep)
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                terminalLines.forEach { line ->
                                    Text(
                                        text = line,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = if (line.startsWith("a10@android")) {
                                            A10SuccessGreen
                                        } else {
                                            Color(0xFFCBD5E1)
                                        }
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = commandInput,
                                    onValueChange = { commandInput = it },
                                    placeholder = { Text("Type 'help', 'status', 'nginx -t'...", fontSize = 12.sp) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = A10SurfaceElevated,
                                        unfocusedContainerColor = A10SurfaceElevated,
                                        focusedBorderColor = A10PrimaryBlue,
                                        unfocusedBorderColor = A10SurfaceBorder
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = {
                                        executeInspectorCommand(commandInput)
                                        commandInput = ""
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue),
                                    modifier = Modifier.height(52.dp)
                                ) {
                                    Text("Run", fontWeight = FontWeight.SemiBold)
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Sandbox note: Built-in commands inspect app runtime state safely; unrestricted OS shell is intentionally disabled.",
                                fontSize = 11.sp,
                                color = A10TextSecondary
                            )
                        }
                    }
                }
            }

            ConsoleTab.DIAGNOSTICS -> {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                        border = BorderStroke(1.dp, A10SurfaceBorder),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Runtime Diagnostics", style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)
                            DiagnosticRow("App Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                            DiagnosticRow("Android SDK", "${Build.VERSION.SDK_INT} (${Build.SUPPORTED_ABIS.joinToString()})")
                            DiagnosticRow("JNI Supervisor", if (isNativeCoreLoaded) "Loaded (liba10_core.so)" else "Not Loaded")
                            DiagnosticRow("Native Lib Dir", nativeLibDir)
                            DiagnosticRow("Runtime Root", appDataDir)
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onVerifyNginx,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue)
                                ) {
                                    Text("Verify Runtime", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = onValidateNginx,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, A10SurfaceBorder)
                                ) {
                                    Text("Run nginx -t", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Column {
        Text(label, fontSize = 12.sp, color = A10TextSecondary)
        Text(value, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = A10TextPrimary)
    }
}

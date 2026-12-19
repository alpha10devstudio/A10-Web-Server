package com.alpha10.webserver.presentation.console

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alpha10.webserver.BuildConfig
import com.alpha10.webserver.domain.model.DiagnosticCheckResult
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.domain.model.LocalWebsite
import com.alpha10.webserver.domain.model.LogEntry
import com.alpha10.webserver.domain.model.LogSeverity
import com.alpha10.webserver.infrastructure.logging.A10LogExporter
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

enum class ConsoleTab(val label: String) {
    LIVE_LOGS("Live Logs"),
    ERROR_LOGS("Error Logs"),
    TERMINAL("Terminal"),
    DIAGNOSTICS("Diagnostics")
}

private enum class TerminalMode(val label: String) {
    APP_SHELL("App Shell"),
    PHP_CLI("PHP CLI")
}

@Composable
fun ConsoleScreen(
    statuses: Map<EngineType, EngineStatus>,
    activeWebEngine: EngineType,
    apacheModules: List<String>,
    logs: List<LogEntry>,
    websites: List<LocalWebsite>,
    diagnostics: List<DiagnosticCheckResult>,
    nginxPort: Int,
    allowLan: Boolean,
    isNativeCoreLoaded: Boolean,
    nativeLibDir: String,
    appDataDir: String,
    onValidateNginx: () -> Unit,
    onValidateApache: () -> Unit,
    onValidateMariaDb: () -> Unit,
    onValidateMySql: () -> Unit,
    onVerifyNginx: () -> Unit,
    onVerifyApache: () -> Unit,
    onVerifyMariaDb: () -> Unit,
    onVerifyMySql: () -> Unit,
    onRunPhpCli: suspend (String) -> Result<String>,
    onRunDiagnostics: () -> Unit,
    onRefreshStatuses: () -> Unit,
    onNotify: (String, Boolean) -> Unit,
    onClearLogs: () -> Unit,
    onExportVisibleLogs: (String, List<LogEntry>, Boolean) -> Unit,
    onExportServiceLogs: (String, Boolean) -> Unit,
    onExportDiagnostics: (Boolean) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(ConsoleTab.LIVE_LOGS) }
    var terminalMode by remember { mutableStateOf(TerminalMode.APP_SHELL) }
    var sourceFilter by remember { mutableStateOf("all") }
    var logsPaused by remember { mutableStateOf(false) }
    var frozenLogs by remember { mutableStateOf<List<LogEntry>>(emptyList()) }
    var errorSearchQuery by remember { mutableStateOf("") }
    var commandInput by remember { mutableStateOf("") }
    var showExportDialog by remember { mutableStateOf(false) }
    var showDiagnosticsExportDialog by remember { mutableStateOf(false) }
    var selectedExportService by remember { mutableStateOf("all") }
    val appShellHistory = remember {
        mutableStateListOf("help", "status", "nginx -t", "httpd -t", "mariadb --validate", "mysql --validate", "sites")
    }
    val phpCliHistory = remember {
        mutableStateListOf("-v", "-m", "--ini", "-r \"echo phpversion();\"")
    }

    val terminalLines = remember {
        mutableStateListOf(
            "A10 Web Server Console v${BuildConfig.VERSION_NAME}",
            "Switch between App Shell and PHP CLI above."
        )
    }

    val displayedLogsSource = if (logsPaused) frozenLogs else logs
    val runningEngines = statuses.values.count { it.state == EngineState.RUNNING }
    val warningCount = logs.count { it.severity == LogSeverity.WARNING }
    val errorCount = logs.count { it.severity == LogSeverity.ERROR || it.severity == LogSeverity.CRITICAL }

    val visibleLogs = remember(displayedLogsSource, activeTab, sourceFilter, errorSearchQuery) {
        val base = if (activeTab == ConsoleTab.ERROR_LOGS) {
            displayedLogsSource.filter {
                (it.severity == LogSeverity.WARNING ||
                    it.severity == LogSeverity.ERROR ||
                    it.severity == LogSeverity.CRITICAL) &&
                    (errorSearchQuery.isBlank() ||
                        it.message.contains(errorSearchQuery, ignoreCase = true) ||
                        it.source.contains(errorSearchQuery, ignoreCase = true))
            }
        } else if (sourceFilter == "all") {
            displayedLogsSource
        } else {
            displayedLogsSource.filter { it.source.equals(sourceFilter, ignoreCase = true) }
        }
        base.asReversed()
    }

    fun executeInspectorCommand(raw: String) {
        val cmd = raw.trim()
        if (cmd.isEmpty()) return

        if (terminalMode == TerminalMode.PHP_CLI) {
            if (!phpCliHistory.contains(cmd)) {
                phpCliHistory.add(0, cmd)
                if (phpCliHistory.size > 8) phpCliHistory.removeAt(phpCliHistory.lastIndex)
            }
            if (cmd.equals("clear", ignoreCase = true)) {
                terminalLines.clear()
                return
            }
            val displayCmd = if (cmd.startsWith("php ", ignoreCase = true)) cmd else "php $cmd"
            terminalLines.add("php@a10:~$ $displayCmd")
            scope.launch {
                onRunPhpCli(cmd).onSuccess { output ->
                    output.lineSequence().take(120).forEach { terminalLines.add(it) }
                }.onFailure { err ->
                    terminalLines.add("ERROR: ${err.message ?: "PHP CLI failed"}")
                }
            }
            return
        }

        if (!appShellHistory.contains(cmd)) {
            appShellHistory.add(0, cmd)
            if (appShellHistory.size > 8) appShellHistory.removeAt(appShellHistory.lastIndex)
        }
        terminalLines.add("a10@android:~$ $cmd")
        when (cmd.lowercase(Locale.US)) {
            "help" -> {
                terminalLines.add("Local inspection commands:")
                terminalLines.add("  status             - Live Nginx, Apache, PHP, MariaDB & MySQL summary")
                terminalLines.add("  nginx -t           - Validate nginx.conf syntax")
                terminalLines.add("  httpd -t           - Validate Apache httpd.conf syntax")
                terminalLines.add("  httpd -M           - List compiled Apache modules")
                terminalLines.add("  mariadb --validate - Validate MariaDB my.cnf syntax")
                terminalLines.add("  mysql --validate   - Validate MySQL my.cnf syntax")
                terminalLines.add("  verify             - Verify Nginx, Apache, MariaDB & MySQL binaries")
                terminalLines.add("  sites              - List registered local websites")
                terminalLines.add("  paths              - Print nativeLibDir & appDataDir")
                terminalLines.add("  diag               - Execute full diagnostics suite")
                terminalLines.add("  clear              - Clear terminal buffer")
            }
            "clear" -> terminalLines.clear()
            "status" -> {
                val nginx = statuses[EngineType.NGINX]
                val apache = statuses[EngineType.APACHE]
                val phpCli = statuses[EngineType.PHP_CLI]
                val phpFpm = statuses[EngineType.PHP_FPM]
                val maria = statuses[EngineType.MARIADB]
                val mysql = statuses[EngineType.MYSQL]
                terminalLines.add("Active Engine: ${activeWebEngine.displayName} (Mutual Exclusion)")
                terminalLines.add("Nginx:   ${nginx?.state ?: EngineState.NOT_INSTALLED} (PID=${nginx?.pid ?: "-"}, port=$nginxPort, lan=$allowLan)")
                terminalLines.add("Apache:  ${apache?.state ?: EngineState.NOT_INSTALLED} (v${apache?.version ?: "-"}, PID=${apache?.pid ?: "-"}, port=$nginxPort)")
                terminalLines.add("PHP CLI: ${phpCli?.state ?: EngineState.NOT_INSTALLED} (v${phpCli?.version ?: "not verified"})")
                terminalLines.add("PHP-FPM: ${phpFpm?.state ?: EngineState.NOT_INSTALLED} (PID=${phpFpm?.pid ?: "-"}, ${phpFpm?.bindAddress ?: "unix"})")
                terminalLines.add("MariaDB: ${maria?.state ?: EngineState.NOT_INSTALLED} (v${maria?.version ?: "-"}, PID=${maria?.pid ?: "-"}, ${maria?.bindAddress ?: "127.0.0.1"}:${maria?.port ?: 3306})")
                terminalLines.add("MySQL:   ${mysql?.state ?: EngineState.NOT_INSTALLED} (v${mysql?.version ?: "-"}, PID=${mysql?.pid ?: "-"}, ${mysql?.bindAddress ?: "127.0.0.1"}:${mysql?.port ?: 3307}, Experimental)")
                terminalLines.add("JNI Core: ${if (isNativeCoreLoaded) "loaded" else "not loaded"}")
            }
            "nginx -t" -> {
                terminalLines.add("Running native nginx -t validation (check Live Logs)...")
                onValidateNginx()
            }
            "httpd -t" -> {
                terminalLines.add("Running native httpd -t validation (check Live Logs)...")
                onValidateApache()
            }
            "mariadb --validate", "mariadbd --validate-config" -> {
                terminalLines.add("Running native mariadbd --verbose --help (check Live Logs)...")
                onValidateMariaDb()
            }
            "mysql --validate", "mysqld --validate-config" -> {
                terminalLines.add("Running native mysqld --validate-config (check Live Logs)...")
                onValidateMySql()
            }
            "httpd -M" -> {
                if (apacheModules.isEmpty()) {
                    terminalLines.add("Apache module list not loaded yet; verifying runtime...")
                    onVerifyApache()
                } else {
                    terminalLines.add("Loaded Apache Modules (${apacheModules.size}):")
                    apacheModules.forEach { terminalLines.add("  $it") }
                }
            }
            "verify" -> {
                terminalLines.add("Verifying native Nginx, Apache, MariaDB & MySQL runtime libraries...")
                onVerifyNginx()
                onVerifyApache()
                onVerifyMariaDb()
                onVerifyMySql()
            }
            "diag" -> {
                terminalLines.add("Running diagnostics suite...")
                onRunDiagnostics()
                activeTab = ConsoleTab.DIAGNOSTICS
            }
            "sites" -> {
                if (websites.isEmpty()) {
                    terminalLines.add("No local website directories found.")
                } else {
                    websites.forEach { site ->
                        val mark = if (site.isActiveRoot) "*" else "-"
                        val phpTag = if (site.phpEnabled) "PHP:ON" else "PHP:OFF"
                        val saf = site.safDisplayPath?.let { " [SAF: $it]" }.orEmpty()
                        terminalLines.add("$mark ${site.name} (/${site.folderName}, $phpTag, ${site.fileCount} files)$saf")
                    }
                }
            }
            "paths" -> {
                terminalLines.add("nativeLibDir: $nativeLibDir")
                terminalLines.add("appDataDir:   $appDataDir")
            }
            else -> {
                terminalLines.add("Unknown command '$cmd'. Switch to PHP CLI mode for PHP commands or type 'help'.")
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
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ConsoleTab.entries.forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        label = { Text(tab.label, fontSize = 12.sp) },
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
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (activeTab == ConsoleTab.ERROR_LOGS) {
                            OutlinedTextField(
                                value = errorSearchQuery,
                                onValueChange = { errorSearchQuery = it },
                                placeholder = { Text("Search warnings/errors...", fontSize = 12.sp) },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Search, contentDescription = null, tint = A10TextSecondary)
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = A10SurfaceSlate,
                                    unfocusedContainerColor = A10SurfaceSlate,
                                    focusedBorderColor = A10PrimaryBlue,
                                    unfocusedBorderColor = A10SurfaceBorder
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf("all", "nginx", "apache", "php", "mariadb", "mysql", "installer", "app").forEach { src ->
                                    FilterChip(
                                        selected = sourceFilter == src,
                                        onClick = { sourceFilter = src },
                                        label = { Text(src.uppercase(Locale.US), fontSize = 11.sp) },
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (!logsPaused) {
                                        frozenLogs = logs.toList()
                                    }
                                    logsPaused = !logsPaused
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, A10SurfaceBorder)
                            ) {
                                Icon(
                                    imageVector = if (logsPaused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (logsPaused) "Resume" else "Pause", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = onRefreshStatuses,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, A10SurfaceBorder)
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Refresh", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = { showExportDialog = true },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, A10PrimaryBlue.copy(alpha = 0.6f))
                            ) {
                                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Export", fontSize = 12.sp)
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
                                    text = if (terminalMode == TerminalMode.PHP_CLI) "PHP 8.3 CLI" else "App Shell Inspector",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = A10TextPrimary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(terminalLines.joinToString("\n")))
                                            onNotify("Copied terminal output", false)
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, A10SurfaceBorder)
                                    ) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                    }
                                    OutlinedButton(
                                        onClick = { terminalLines.clear() },
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, A10SurfaceBorder)
                                    ) {
                                        Text("Clear", fontSize = 11.sp)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TerminalMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = terminalMode == mode,
                                        onClick = { terminalMode = mode },
                                        label = { Text(mode.label, fontSize = 11.sp) }
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            val activePresets = if (terminalMode == TerminalMode.PHP_CLI) phpCliHistory else appShellHistory
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                activePresets.forEach { preset ->
                                    FilterChip(
                                        selected = false,
                                        onClick = { executeInspectorCommand(preset) },
                                        label = { Text(preset, fontSize = 11.sp, fontFamily = FontFamily.Monospace) }
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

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
                                        color = if (line.startsWith("a10@android") || line.startsWith("php@a10")) {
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
                                    placeholder = {
                                        Text(
                                            text = if (terminalMode == TerminalMode.PHP_CLI) {
                                                "Enter PHP args (e.g. -v, -m, -r \"echo 2+2;\")"
                                            } else {
                                                "Type 'help', 'status', 'nginx -t'..."
                                            },
                                            fontSize = 12.sp
                                        )
                                    },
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
                                text = "App Shell & PHP 8.3 CLI active. For MariaDB & MySQL SQL queries, dumps, and users, open Database -> SQL Runner.",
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
                            Text("System Diagnostics", style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)
                            DiagnosticRow("App Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                            DiagnosticRow("Android SDK", "${Build.VERSION.SDK_INT} (${Build.SUPPORTED_ABIS.joinToString()})")
                            DiagnosticRow("JNI Supervisor", if (isNativeCoreLoaded) "Loaded (liba10_core.so)" else "Not Loaded")
                            DiagnosticRow("Native Lib Dir", nativeLibDir)
                            DiagnosticRow("Runtime Root", appDataDir)
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onRunDiagnostics,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Run All Tests", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val report = buildString {
                                            appendLine("A10 Web Server Diagnostic Report v${BuildConfig.VERSION_NAME}")
                                            appendLine("SDK=${Build.VERSION.SDK_INT} ABI=${Build.SUPPORTED_ABIS.joinToString()}")
                                            appendLine("JNI=${isNativeCoreLoaded}")
                                            diagnostics.forEach { d ->
                                                appendLine("[${if (d.passed) "PASS" else "FAIL"}] ${d.name}: ${d.detail}")
                                            }
                                        }
                                        clipboard.setText(AnnotatedString(report))
                                        onNotify("Copied diagnostic report", false)
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, A10SurfaceBorder),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Copy Report", fontSize = 12.sp)
                                }
                            }
                            OutlinedButton(
                                onClick = { showDiagnosticsExportDialog = true },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, A10PrimaryBlue.copy(alpha = 0.6f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Export Diagnostics (.txt)", fontSize = 12.sp)
                            }
                        }
                    }
                }

                items(diagnostics) { check ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                        border = BorderStroke(
                            1.dp,
                            if (check.passed) A10SuccessGreen.copy(alpha = 0.4f) else A10ErrorRed.copy(alpha = 0.5f)
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = if (check.passed) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = if (check.passed) A10SuccessGreen else A10ErrorRed,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(check.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = A10TextPrimary)
                                Text(check.detail, fontSize = 12.sp, color = A10TextSecondary)
                                check.suggestion?.let { tip ->
                                    Text("Fix: $tip", fontSize = 11.sp, color = A10WarningAmber)
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }

    if (showExportDialog) {
        val currentTabLabel = if (activeTab == ConsoleTab.ERROR_LOGS) "Error Logs" else "Live Logs"
        val currentEntriesChrono = visibleLogs.asReversed()
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            containerColor = A10SurfaceSlate,
            title = { Text("Export Logs (.txt)", color = A10TextPrimary) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Current Tab: $currentTabLabel (${currentEntriesChrono.size} entries)",
                        color = A10TextSecondary,
                        fontSize = 12.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                showExportDialog = false
                                onExportVisibleLogs(currentTabLabel, currentEntriesChrono, true)
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Save", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                showExportDialog = false
                                onExportVisibleLogs(currentTabLabel, currentEntriesChrono, false)
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, A10SurfaceBorder),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Share", fontSize = 12.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Raw Engine Log Files",
                        color = A10TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        A10LogExporter.serviceOptions.forEach { option ->
                            FilterChip(
                                selected = selectedExportService == option.key,
                                onClick = { selectedExportService = option.key },
                                label = { Text(option.label, fontSize = 11.sp) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                showExportDialog = false
                                onExportServiceLogs(selectedExportService, true)
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Save File", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                showExportDialog = false
                                onExportServiceLogs(selectedExportService, false)
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, A10SurfaceBorder),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Share File", fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showExportDialog = false }) {
                    Text("Close", color = A10TextSecondary)
                }
            }
        )
    }

    if (showDiagnosticsExportDialog) {
        AlertDialog(
            onDismissRequest = { showDiagnosticsExportDialog = false },
            containerColor = A10SurfaceSlate,
            title = { Text("Export Diagnostics (.txt)", color = A10TextPrimary) },
            text = {
                Text(
                    text = "Includes service status, versions, ports, config file paths, diagnostic checks, last 200 log entries, and engine error log tails.",
                    color = A10TextSecondary,
                    fontSize = 12.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDiagnosticsExportDialog = false
                        onExportDiagnostics(true)
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue)
                ) {
                    Text("Save to Downloads", fontSize = 12.sp)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        showDiagnosticsExportDialog = false
                        onExportDiagnostics(false)
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder)
                ) {
                    Text("Share", fontSize = 12.sp)
                }
            }
        )
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Column {
        Text(label, fontSize = 12.sp, color = A10TextSecondary)
        Text(value, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = A10TextPrimary)
    }
}

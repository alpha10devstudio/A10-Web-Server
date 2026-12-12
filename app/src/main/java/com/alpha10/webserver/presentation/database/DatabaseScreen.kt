package com.alpha10.webserver.presentation.database

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alpha10.webserver.domain.model.DatabasePrivilege
import com.alpha10.webserver.domain.model.DatabaseSchemaInfo
import com.alpha10.webserver.domain.model.DatabaseUserInfo
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineStatus
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.domain.model.MariaDbSettings
import com.alpha10.webserver.domain.model.MySqlSettings
import com.alpha10.webserver.domain.model.SqlExecutionResult
import com.alpha10.webserver.presentation.components.A10FeedbackBanner
import com.alpha10.webserver.presentation.components.A10SummaryTile
import com.alpha10.webserver.presentation.components.EngineStatusPill
import com.alpha10.webserver.presentation.dashboard.DashboardUiState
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
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

private enum class DatabaseTab(val label: String) {
    ENGINES("Engines"),
    SCHEMAS("Databases"),
    USERS("Users"),
    SQL("SQL Runner"),
    BACKUPS("Backups & Logs")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DatabaseScreen(
    statuses: Map<EngineType, EngineStatus>,
    mariadbSettings: MariaDbSettings,
    databases: List<DatabaseSchemaInfo>,
    users: List<DatabaseUserInfo>,
    backups: List<File>,
    mariaDbConfFile: File,
    mysqlSettings: MySqlSettings,
    mysqlDatabases: List<DatabaseSchemaInfo>,
    mysqlUsers: List<DatabaseUserInfo>,
    mysqlBackups: List<File>,
    mySqlConfFile: File,
    confirmDestructive: Boolean,
    uiState: DashboardUiState,
    onStartMariaDb: () -> Unit,
    onStopMariaDb: () -> Unit,
    onRestartMariaDb: () -> Unit,
    onValidateMariaDb: () -> Unit,
    onVerifyMariaDb: () -> Unit,
    onSaveMariaDbSettings: (MariaDbSettings) -> Unit,
    onChangeRootPassword: (String) -> Unit,
    onStartMySql: () -> Unit,
    onStopMySql: () -> Unit,
    onRestartMySql: () -> Unit,
    onValidateMySql: () -> Unit,
    onVerifyMySql: () -> Unit,
    onSaveMySqlSettings: (MySqlSettings) -> Unit,
    onChangeMySqlRootPassword: (String) -> Unit,
    onOpenMyCnfEditor: (File) -> Unit,
    onCreateDatabase: (EngineType, String, String, String) -> Unit,
    onDropDatabase: (EngineType, String) -> Unit,
    onListTables: suspend (EngineType, String) -> Result<List<String>>,
    onCreateUser: (EngineType, String, String, String) -> Unit,
    onDropUser: (EngineType, String, String) -> Unit,
    onGrantPrivileges: (EngineType, String, String, String, DatabasePrivilege) -> Unit,
    onRevokePrivileges: (EngineType, String, String, String) -> Unit,
    onExecuteSql: suspend (EngineType, String, String?) -> Result<SqlExecutionResult>,
    onReadErrorLog: suspend (EngineType) -> String,
    onCreateLocalBackup: (EngineType, String?) -> Unit,
    onRestoreLocalBackup: (EngineType, File, String?) -> Unit,
    onDeleteLocalBackup: (EngineType, File) -> Unit,
    onExportSqlDumpSaf: (EngineType, String?) -> Unit,
    onImportSqlSaf: (EngineType, String?) -> Unit,
    onDismissBanner: () -> Unit
) {
    val scope = rememberCoroutineScope()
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

    var targetEngine by remember { mutableStateOf(EngineType.MARIADB) }
    val isMySqlTarget = targetEngine == EngineType.MYSQL
    val activeEngineStatus = if (isMySqlTarget) mysqlStatus else mariadbStatus
    val isMariaRunning = mariadbStatus.state == EngineState.RUNNING
    val isMySqlRunning = mysqlStatus.state == EngineState.RUNNING
    val isTargetRunning = activeEngineStatus.state == EngineState.RUNNING
    val targetLabel = if (isMySqlTarget) "MySQL (Exp.)" else "MariaDB"

    val activeDatabases = if (isMySqlTarget) mysqlDatabases else databases
    val activeUsers = if (isMySqlTarget) mysqlUsers else users
    val activeBackups = if (isMySqlTarget) mysqlBackups else backups
    val userDatabases = remember(activeDatabases) { activeDatabases.filter { !it.isSystemDatabase } }
    val totalUserDatabases = remember(databases, mysqlDatabases) {
        databases.count { !it.isSystemDatabase } + mysqlDatabases.count { !it.isSystemDatabase }
    }
    val runningDbCount = listOf(mariadbStatus, mysqlStatus).count { it.state == EngineState.RUNNING }

    var activeTab by remember { mutableStateOf(DatabaseTab.ENGINES) }

    // Engine Settings & Root password dialogs
    var rootPasswordTargetEngine by remember { mutableStateOf<EngineType?>(null) }
    var newRootPwInput by remember { mutableStateOf("") }
    var configDialogTargetEngine by remember { mutableStateOf<EngineType?>(null) }
    var portInput by remember { mutableStateOf(mariadbSettings.port.toString()) }
    var allowLanToggle by remember { mutableStateOf(mariadbSettings.allowLan) }
    var bufferPoolInput by remember { mutableStateOf(mariadbSettings.innodbBufferPoolSizeMb.toString()) }
    var maxConnInput by remember { mutableStateOf(mariadbSettings.maxConnections.toString()) }

    // Schema state
    var showSystemSchemas by remember { mutableStateOf(false) }
    var showCreateDbDialog by remember { mutableStateOf(false) }
    var newDbName by remember { mutableStateOf("") }
    var newDbCharset by remember { mutableStateOf(mariadbSettings.charset) }
    var newDbCollation by remember { mutableStateOf(mariadbSettings.collation) }
    var pendingDropDb by remember { mutableStateOf<String?>(null) }
    var inspectedDbTables by remember { mutableStateOf<Pair<String, List<String>>?>(null) }

    // User & Privileges state
    var showCreateUserDialog by remember { mutableStateOf(false) }
    var newUsername by remember { mutableStateOf("") }
    var newUserHost by remember { mutableStateOf("localhost") }
    var newUserPassword by remember { mutableStateOf("") }
    var pendingDropUser by remember { mutableStateOf<DatabaseUserInfo?>(null) }
    var grantTargetUser by remember { mutableStateOf<DatabaseUserInfo?>(null) }
    var grantDbName by remember { mutableStateOf("*") }
    var grantPrivilege by remember { mutableStateOf(DatabasePrivilege.ALL_PRIVILEGES) }

    // SQL Runner state
    var selectedSqlDb by remember { mutableStateOf<String?>(null) }
    var sqlQueryInput by remember { mutableStateOf("SHOW DATABASES;") }
    var sqlResult by remember { mutableStateOf<SqlExecutionResult?>(null) }
    var sqlError by remember { mutableStateOf<String?>(null) }
    var sqlRunning by remember { mutableStateOf(false) }

    // Backups & Logs state
    var errorLogText by remember { mutableStateOf("") }
    var pendingRestoreBackup by remember { mutableStateOf<File?>(null) }
    var restoreTargetDb by remember { mutableStateOf<String?>(null) }
    var pendingDeleteBackup by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(activeTab, targetEngine, mariadbStatus.state, mysqlStatus.state) {
        if (activeTab == DatabaseTab.BACKUPS) {
            errorLogText = onReadErrorLog(targetEngine)
        }
    }

    LaunchedEffect(targetEngine) {
        selectedSqlDb = null
        sqlResult = null
        sqlError = null
        inspectedDbTables = null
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
                    text = "MariaDB 10.11 & MySQL 8.0 (Experimental) isolated engines",
                    style = MaterialTheme.typography.bodyMedium,
                    color = A10TextSecondary
                )
            }
        }

        if (uiState.isBusy || sqlRunning) {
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
                    value = String.format(Locale.US, "%02d", totalUserDatabases),
                    label = "User DBs",
                    valueColor = Color(0xFF93C5FD),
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
                DatabaseTab.entries.forEach { tab ->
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

        if (activeTab != DatabaseTab.ENGINES) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Engine:", fontSize = 12.sp, color = A10TextSecondary)
                    FilterChip(
                        selected = targetEngine == EngineType.MARIADB,
                        onClick = { targetEngine = EngineType.MARIADB },
                        label = {
                            Text(
                                text = "MariaDB :${mariadbSettings.port}" + if (isMariaRunning) " (On)" else "",
                                fontSize = 11.sp
                            )
                        },
                        shape = RoundedCornerShape(8.dp)
                    )
                    FilterChip(
                        selected = targetEngine == EngineType.MYSQL,
                        onClick = { targetEngine = EngineType.MYSQL },
                        label = {
                            Text(
                                text = "MySQL :${mysqlSettings.port} Exp." + if (isMySqlRunning) " (On)" else "",
                                fontSize = 11.sp
                            )
                        },
                        shape = RoundedCornerShape(8.dp)
                    )
                }
            }
        }

        when (activeTab) {
            DatabaseTab.ENGINES -> {
                item {
                    MariaDbEngineCard(
                        status = mariadbStatus,
                        settings = mariadbSettings,
                        isBusy = uiState.isBusy,
                        onStart = onStartMariaDb,
                        onStop = onStopMariaDb,
                        onRestart = onRestartMariaDb,
                        onValidate = onValidateMariaDb,
                        onVerify = onVerifyMariaDb,
                        onConfigure = {
                            portInput = mariadbSettings.port.toString()
                            allowLanToggle = mariadbSettings.allowLan
                            bufferPoolInput = mariadbSettings.innodbBufferPoolSizeMb.toString()
                            maxConnInput = mariadbSettings.maxConnections.toString()
                            configDialogTargetEngine = EngineType.MARIADB
                        },
                        onOpenMyCnf = { onOpenMyCnfEditor(mariaDbConfFile) },
                        onChangeRootPassword = {
                            newRootPwInput = ""
                            rootPasswordTargetEngine = EngineType.MARIADB
                        }
                    )
                }

                item {
                    MySqlEngineCard(
                        status = mysqlStatus,
                        settings = mysqlSettings,
                        isBusy = uiState.isBusy,
                        onStart = onStartMySql,
                        onStop = onStopMySql,
                        onRestart = onRestartMySql,
                        onValidate = onValidateMySql,
                        onVerify = onVerifyMySql,
                        onConfigure = {
                            portInput = mysqlSettings.port.toString()
                            allowLanToggle = mysqlSettings.allowLan
                            bufferPoolInput = mysqlSettings.innodbBufferPoolSizeMb.toString()
                            maxConnInput = mysqlSettings.maxConnections.toString()
                            configDialogTargetEngine = EngineType.MYSQL
                        },
                        onOpenMyCnf = { onOpenMyCnfEditor(mySqlConfFile) },
                        onChangeRootPassword = {
                            newRootPwInput = ""
                            rootPasswordTargetEngine = EngineType.MYSQL
                        }
                    )
                }
            }

            DatabaseTab.SCHEMAS -> {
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
                                    Text("$targetLabel Databases", style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)
                                    Text(
                                        text = if (isTargetRunning) "${userDatabases.size} user database(s) active" else "Start $targetLabel to manage databases",
                                        fontSize = 12.sp,
                                        color = A10TextSecondary
                                    )
                                }
                                Button(
                                    onClick = {
                                        newDbName = ""
                                        newDbCharset = if (isMySqlTarget) mysqlSettings.charset else mariadbSettings.charset
                                        newDbCollation = if (isMySqlTarget) mysqlSettings.collation else mariadbSettings.collation
                                        showCreateDbDialog = true
                                    },
                                    enabled = isTargetRunning && !uiState.isBusy,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue)
                                ) {
                                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("New DB", fontSize = 12.sp)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Show system schemas (mysql, information_schema)", fontSize = 12.sp, color = A10TextSecondary)
                                Switch(checked = showSystemSchemas, onCheckedChange = { showSystemSchemas = it })
                            }
                        }
                    }
                }

                val shownSchemas = activeDatabases.filter { showSystemSchemas || !it.isSystemDatabase }
                if (!isTargetRunning) {
                    item {
                        EmptyStateCard("$targetLabel is currently stopped. Start $targetLabel on the Engines tab to view or create schemas.")
                    }
                } else if (shownSchemas.isEmpty()) {
                    item {
                        EmptyStateCard("No user databases created yet in $targetLabel. Tap 'New DB' above to create your first schema.")
                    }
                } else {
                    items(shownSchemas, key = { "${targetEngine.name}_${it.name}" }) { db ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                            border = BorderStroke(1.dp, A10SurfaceBorder),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Outlined.Storage, contentDescription = null, tint = Color(0xFF93C5FD), modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column {
                                            Text(db.name, style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)
                                            Text(
                                                "${db.tablesCount} tables • ${formatByteSize(db.sizeBytes)} • ${db.charset}/${db.collation}",
                                                fontSize = 11.sp,
                                                color = A10TextSecondary
                                            )
                                        }
                                    }
                                    if (db.isSystemDatabase) {
                                        Text(
                                            text = "SYSTEM",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = A10WarningAmber
                                        )
                                    }
                                }

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            scope.launch {
                                                onListTables(targetEngine, db.name).onSuccess { tables ->
                                                    inspectedDbTables = db.name to tables
                                                }
                                            }
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, A10SurfaceBorder)
                                    ) {
                                        Icon(Icons.Outlined.TableChart, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Tables", fontSize = 11.sp)
                                    }

                                    if (!db.isSystemDatabase) {
                                        OutlinedButton(
                                            onClick = { onCreateLocalBackup(targetEngine, db.name) },
                                            enabled = !uiState.isBusy,
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(1.dp, A10SurfaceBorder)
                                        ) {
                                            Icon(Icons.Outlined.Backup, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Backup", fontSize = 11.sp)
                                        }
                                        OutlinedButton(
                                            onClick = { onExportSqlDumpSaf(targetEngine, db.name) },
                                            enabled = !uiState.isBusy,
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(1.dp, A10SurfaceBorder)
                                        ) {
                                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Export .sql", fontSize = 11.sp)
                                        }
                                        OutlinedButton(
                                            onClick = { onImportSqlSaf(targetEngine, db.name) },
                                            enabled = !uiState.isBusy,
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(1.dp, A10SurfaceBorder)
                                        ) {
                                            Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Import .sql", fontSize = 11.sp)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                if (confirmDestructive) {
                                                    pendingDropDb = db.name
                                                } else {
                                                    onDropDatabase(targetEngine, db.name)
                                                }
                                            },
                                            enabled = !uiState.isBusy,
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(1.dp, A10ErrorRed.copy(alpha = 0.6f))
                                        ) {
                                            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = A10ErrorRed, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Drop", fontSize = 11.sp, color = A10ErrorRed)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            DatabaseTab.USERS -> {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                        border = BorderStroke(1.dp, A10SurfaceBorder),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("$targetLabel Users & Privileges", style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)
                                Text(
                                    text = "Manage local DB accounts & per-database grants",
                                    fontSize = 12.sp,
                                    color = A10TextSecondary
                                )
                            }
                            Button(
                                onClick = {
                                    newUsername = ""
                                    newUserHost = "localhost"
                                    newUserPassword = ""
                                    showCreateUserDialog = true
                                },
                                enabled = isTargetRunning && !uiState.isBusy,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue)
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("New User", fontSize = 12.sp)
                            }
                        }
                    }
                }

                if (!isTargetRunning) {
                    item {
                        EmptyStateCard("Start $targetLabel on the Engines tab to view or create database users.")
                    }
                } else {
                    items(activeUsers, key = { "${targetEngine.name}_${it.username}@${it.host}" }) { account ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                            border = BorderStroke(1.dp, A10SurfaceBorder),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "'${account.username}'@'${account.host}'",
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            color = A10TextPrimary
                                        )
                                        Text(account.privilegesSummary, fontSize = 11.sp, color = A10TextSecondary)
                                    }
                                    if (account.isProtectedAccount) {
                                        Text("PROTECTED", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = A10WarningAmber)
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            grantDbName = userDatabases.firstOrNull()?.name ?: "*"
                                            grantPrivilege = DatabasePrivilege.ALL_PRIVILEGES
                                            grantTargetUser = account
                                        },
                                        enabled = !uiState.isBusy,
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, A10SurfaceBorder),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Grant Privileges", fontSize = 11.sp)
                                    }
                                    if (!account.isProtectedAccount) {
                                        OutlinedButton(
                                            onClick = {
                                                if (confirmDestructive) {
                                                    pendingDropUser = account
                                                } else {
                                                    onDropUser(targetEngine, account.username, account.host)
                                                }
                                            },
                                            enabled = !uiState.isBusy,
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(1.dp, A10ErrorRed.copy(alpha = 0.6f))
                                        ) {
                                            Text("Delete", fontSize = 11.sp, color = A10ErrorRed)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            DatabaseTab.SQL -> {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                        border = BorderStroke(1.dp, A10SurfaceBorder),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("SQL Query Runner", style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)

                            Text("Target Database:", fontSize = 12.sp, color = A10TextSecondary)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = selectedSqlDb == null,
                                    onClick = { selectedSqlDb = null },
                                    label = { Text("Server (None)", fontSize = 11.sp) }
                                )
                                userDatabases.forEach { db ->
                                    FilterChip(
                                        selected = selectedSqlDb == db.name,
                                        onClick = { selectedSqlDb = db.name },
                                        label = { Text(db.name, fontSize = 11.sp) }
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    "SHOW DATABASES;",
                                    "SELECT VERSION();",
                                    "SHOW TABLES;",
                                    "SHOW PROCESSLIST;"
                                ).forEach { snippet ->
                                    FilterChip(
                                        selected = false,
                                        onClick = { sqlQueryInput = snippet },
                                        label = { Text(snippet, fontSize = 11.sp, fontFamily = FontFamily.Monospace) }
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = sqlQueryInput,
                                onValueChange = { sqlQueryInput = it },
                                label = { Text("SQL Statement(s)") },
                                minLines = 4,
                                maxLines = 8,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = A10BgDeep,
                                    unfocusedContainerColor = A10BgDeep,
                                    focusedBorderColor = A10PrimaryBlue,
                                    unfocusedBorderColor = A10SurfaceBorder
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        sqlError = null
                                        sqlRunning = true
                                        scope.launch {
                                            onExecuteSql(targetEngine, sqlQueryInput, selectedSqlDb).fold(
                                                onSuccess = { sqlResult = it },
                                                onFailure = { err ->
                                                    sqlResult = null
                                                    sqlError = err.message ?: "SQL execution failed"
                                                }
                                            )
                                            sqlRunning = false
                                        }
                                    },
                                    enabled = isTargetRunning && !sqlRunning && sqlQueryInput.isNotBlank(),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Execute SQL ($targetLabel)", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = {
                                        sqlQueryInput = ""
                                        sqlResult = null
                                        sqlError = null
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, A10SurfaceBorder)
                                ) {
                                    Text("Clear", fontSize = 12.sp)
                                }
                            }

                            sqlError?.let { err ->
                                Text(err, color = A10ErrorRed, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }

                sqlResult?.let { result ->
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                            border = BorderStroke(1.dp, A10SurfaceBorder),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = if (result.columns.isNotEmpty()) {
                                        "Result Set (${result.rows.size} rows, ${result.executionTimeMs} ms)"
                                    } else {
                                        result.rawOutput
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = A10SuccessGreen
                                )
                                if (result.columns.isNotEmpty()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(A10BgDeep)
                                            .horizontalScroll(rememberScrollState())
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = result.columns.joinToString("  |  "),
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = Color(0xFF93C5FD)
                                        )
                                        result.rows.take(150).forEach { row ->
                                            Text(
                                                text = row.joinToString("  |  "),
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                color = A10TextPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            DatabaseTab.BACKUPS -> {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                        border = BorderStroke(1.dp, A10SurfaceBorder),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("$targetLabel Backup & Logical SQL Export", style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)
                            Text(
                                text = if (isMySqlTarget) {
                                    "Uses mysqldump logical SQL exports (--set-gtid-purged=OFF) in files/a10/backups/mysql/."
                                } else {
                                    "Uses engine-safe mariadb-dump logical SQL exports instead of raw live data-directory copies."
                                },
                                fontSize = 12.sp,
                                color = A10TextSecondary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { onCreateLocalBackup(targetEngine, null) },
                                    enabled = isTargetRunning && !uiState.isBusy,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue)
                                ) {
                                    Icon(Icons.Outlined.Backup, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Backup All DBs Locally", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = { onExportSqlDumpSaf(targetEngine, null) },
                                    enabled = isTargetRunning && !uiState.isBusy,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, A10SurfaceBorder)
                                ) {
                                    Text("Export All (.sql)", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = { onImportSqlSaf(targetEngine, null) },
                                    enabled = isTargetRunning && !uiState.isBusy,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, A10SurfaceBorder)
                                ) {
                                    Text("Import .sql File", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }

                if (activeBackups.isNotEmpty()) {
                    items(activeBackups, key = { it.absolutePath }) { backup ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                            border = BorderStroke(1.dp, A10SurfaceBorder),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(backup.name, fontSize = 13.sp, color = A10TextPrimary, fontFamily = FontFamily.Monospace)
                                    Text(formatByteSize(backup.length()), fontSize = 11.sp, color = A10TextSecondary)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            restoreTargetDb = null
                                            pendingRestoreBackup = backup
                                        },
                                        enabled = isTargetRunning && !uiState.isBusy,
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, A10SurfaceBorder)
                                    ) {
                                        Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text("Restore", fontSize = 11.sp)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            if (confirmDestructive) {
                                                pendingDeleteBackup = backup
                                            } else {
                                                onDeleteLocalBackup(targetEngine, backup)
                                            }
                                        },
                                        enabled = !uiState.isBusy,
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, A10ErrorRed.copy(alpha = 0.6f))
                                    ) {
                                        Text("Del", fontSize = 11.sp, color = A10ErrorRed)
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                        border = BorderStroke(1.dp, A10SurfaceBorder),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("$targetLabel Error Log", style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)
                                OutlinedButton(
                                    onClick = { scope.launch { errorLogText = onReadErrorLog(targetEngine) } },
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, A10SurfaceBorder)
                                ) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Refresh", fontSize = 11.sp)
                                }
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(A10BgDeep)
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = errorLogText.ifBlank {
                                        if (isMySqlTarget) {
                                            "No entries in database/mysql/logs/mysql-error.log yet."
                                        } else {
                                            "No entries in database/mariadb/logs/mariadb-error.log yet."
                                        }
                                    },
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = A10TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }

    // Dialogs
    configDialogTargetEngine?.let { cfgEngine ->
        val isMySqlCfg = cfgEngine == EngineType.MYSQL
        AlertDialog(
            onDismissRequest = { configDialogTargetEngine = null },
            containerColor = A10SurfaceSlate,
            title = {
                Text(
                    text = if (isMySqlCfg) "MySQL (Exp.) Settings (my.cnf)" else "MariaDB Settings (my.cnf)",
                    color = A10TextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = portInput,
                        onValueChange = { portInput = it.filter(Char::isDigit) },
                        label = { Text(if (isMySqlCfg) "TCP Port (default 3307)" else "TCP Port (default 3306)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = bufferPoolInput,
                        onValueChange = { bufferPoolInput = it.filter(Char::isDigit) },
                        label = { Text("InnoDB Buffer Pool (MB, 16-512)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = maxConnInput,
                        onValueChange = { maxConnInput = it.filter(Char::isDigit) },
                        label = { Text("Max Connections (10-200)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Allow LAN DB Access (0.0.0.0)", fontSize = 13.sp, color = A10TextPrimary)
                            Text(
                                text = "Localhost 127.0.0.1 is strongly recommended by default",
                                fontSize = 11.sp,
                                color = if (allowLanToggle) A10WarningAmber else A10TextSecondary
                            )
                        }
                        Switch(checked = allowLanToggle, onCheckedChange = { allowLanToggle = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        configDialogTargetEngine = null
                        if (isMySqlCfg) {
                            onSaveMySqlSettings(
                                mysqlSettings.copy(
                                    port = portInput.toIntOrNull() ?: mysqlSettings.port,
                                    allowLan = allowLanToggle,
                                    innodbBufferPoolSizeMb = bufferPoolInput.toIntOrNull() ?: mysqlSettings.innodbBufferPoolSizeMb,
                                    maxConnections = maxConnInput.toIntOrNull() ?: mysqlSettings.maxConnections
                                )
                            )
                        } else {
                            onSaveMariaDbSettings(
                                mariadbSettings.copy(
                                    port = portInput.toIntOrNull() ?: mariadbSettings.port,
                                    allowLan = allowLanToggle,
                                    innodbBufferPoolSizeMb = bufferPoolInput.toIntOrNull() ?: mariadbSettings.innodbBufferPoolSizeMb,
                                    maxConnections = maxConnInput.toIntOrNull() ?: mariadbSettings.maxConnections
                                )
                            )
                        }
                    }
                ) { Text("Save & Apply") }
            },
            dismissButton = {
                TextButton(onClick = { configDialogTargetEngine = null }) { Text("Cancel") }
            }
        )
    }

    rootPasswordTargetEngine?.let { pwEngine ->
        val isMySqlPw = pwEngine == EngineType.MYSQL
        AlertDialog(
            onDismissRequest = { rootPasswordTargetEngine = null },
            containerColor = A10SurfaceSlate,
            title = {
                Text(
                    text = if (isMySqlPw) "Set MySQL Root Password" else "Set MariaDB Root Password",
                    color = A10TextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isMySqlPw) {
                            "Applies to 'root'@'localhost' and 'root'@'127.0.0.1' via ALTER USER. Client tools use protected .a10_mysql_client.cnf (0600)."
                        } else {
                            "Applies to 'root'@'localhost' and 'root'@'127.0.0.1'. Client tools authenticate automatically via protected .a10_client.cnf (0600)."
                        },
                        fontSize = 12.sp,
                        color = A10TextSecondary
                    )
                    OutlinedTextField(
                        value = newRootPwInput,
                        onValueChange = { newRootPwInput = it },
                        label = { Text("New root password (leave blank to clear)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        rootPasswordTargetEngine = null
                        if (isMySqlPw) {
                            onChangeMySqlRootPassword(newRootPwInput)
                        } else {
                            onChangeRootPassword(newRootPwInput)
                        }
                    }
                ) { Text("Update Password") }
            },
            dismissButton = {
                TextButton(onClick = { rootPasswordTargetEngine = null }) { Text("Cancel") }
            }
        )
    }

    if (showCreateDbDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDbDialog = false },
            containerColor = A10SurfaceSlate,
            title = { Text("Create $targetLabel Database", color = A10TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newDbName,
                        onValueChange = { newDbName = it },
                        label = { Text("Database name (e.g. app_db)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newDbCharset,
                        onValueChange = { newDbCharset = it },
                        label = { Text("Charset") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newDbCollation,
                        onValueChange = { newDbCollation = it },
                        label = { Text("Collation") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreateDbDialog = false
                        onCreateDatabase(targetEngine, newDbName, newDbCharset, newDbCollation)
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDbDialog = false }) { Text("Cancel") }
            }
        )
    }

    pendingDropDb?.let { dbName ->
        AlertDialog(
            onDismissRequest = { pendingDropDb = null },
            containerColor = A10SurfaceSlate,
            title = { Text("Drop $targetLabel Database?", color = A10TextPrimary) },
            text = {
                Text(
                    "Permanently delete database '$dbName' and all of its tables? This cannot be undone.",
                    color = A10TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDropDb = null
                        onDropDatabase(targetEngine, dbName)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = A10ErrorRed)
                ) { Text("Drop Database") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDropDb = null }) { Text("Cancel") }
            }
        )
    }

    inspectedDbTables?.let { (dbName, tables) ->
        AlertDialog(
            onDismissRequest = { inspectedDbTables = null },
            containerColor = A10SurfaceSlate,
            title = { Text("Tables in $dbName", color = A10TextPrimary) },
            text = {
                if (tables.isEmpty()) {
                    Text("No tables found in '$dbName'.", color = A10TextSecondary, fontSize = 13.sp)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        tables.take(40).forEach { tbl ->
                            Text("• $tbl", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = A10TextPrimary)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectedDbTables = null }) { Text("Close") }
            }
        )
    }

    if (showCreateUserDialog) {
        AlertDialog(
            onDismissRequest = { showCreateUserDialog = false },
            containerColor = A10SurfaceSlate,
            title = { Text("Create $targetLabel User", color = A10TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newUsername,
                        onValueChange = { newUsername = it },
                        label = { Text("Username") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Host:", fontSize = 12.sp, color = A10TextSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("localhost", "127.0.0.1", "%").forEach { hostOption ->
                            FilterChip(
                                selected = newUserHost == hostOption,
                                onClick = { newUserHost = hostOption },
                                label = { Text(hostOption, fontSize = 11.sp) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = newUserPassword,
                        onValueChange = { newUserPassword = it },
                        label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreateUserDialog = false
                        onCreateUser(targetEngine, newUsername, newUserHost, newUserPassword)
                    }
                ) { Text("Create User") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateUserDialog = false }) { Text("Cancel") }
            }
        )
    }

    grantTargetUser?.let { account ->
        AlertDialog(
            onDismissRequest = { grantTargetUser = null },
            containerColor = A10SurfaceSlate,
            title = { Text("Privileges for '${account.username}'@'${account.host}'", color = A10TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Target Database ($targetLabel):", fontSize = 12.sp, color = A10TextSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = grantDbName == "*",
                            onClick = { grantDbName = "*" },
                            label = { Text("* (All)", fontSize = 11.sp) }
                        )
                        userDatabases.forEach { db ->
                            FilterChip(
                                selected = grantDbName == db.name,
                                onClick = { grantDbName = db.name },
                                label = { Text(db.name, fontSize = 11.sp) }
                            )
                        }
                    }
                    Text("Permission Set:", fontSize = 12.sp, color = A10TextSecondary)
                    DatabasePrivilege.entries.forEach { priv ->
                        FilterChip(
                            selected = grantPrivilege == priv,
                            onClick = { grantPrivilege = priv },
                            label = { Text(priv.label, fontSize = 11.sp) }
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val user = account
                        grantTargetUser = null
                        onGrantPrivileges(targetEngine, user.username, user.host, grantDbName, grantPrivilege)
                    }
                ) { Text("Grant") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!account.isProtectedAccount) {
                        TextButton(
                            onClick = {
                                val user = account
                                grantTargetUser = null
                                onRevokePrivileges(targetEngine, user.username, user.host, grantDbName)
                            }
                        ) { Text("Revoke", color = A10WarningAmber) }
                    }
                    TextButton(onClick = { grantTargetUser = null }) { Text("Cancel") }
                }
            }
        )
    }

    pendingDropUser?.let { account ->
        AlertDialog(
            onDismissRequest = { pendingDropUser = null },
            containerColor = A10SurfaceSlate,
            title = { Text("Delete $targetLabel User?", color = A10TextPrimary) },
            text = {
                Text(
                    "Remove user '${account.username}'@'${account.host}' and revoke all grants?",
                    color = A10TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDropUser = null
                        onDropUser(targetEngine, account.username, account.host)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = A10ErrorRed)
                ) { Text("Delete User") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDropUser = null }) { Text("Cancel") }
            }
        )
    }

    pendingRestoreBackup?.let { file ->
        AlertDialog(
            onDismissRequest = { pendingRestoreBackup = null },
            containerColor = A10SurfaceSlate,
            title = { Text("Restore SQL Backup?", color = A10TextPrimary) },
            text = {
                Text(
                    "Import '${file.name}' into $targetLabel? Existing tables inside matching schemas may be overwritten.",
                    color = A10TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRestoreBackup = null
                        onRestoreLocalBackup(targetEngine, file, restoreTargetDb)
                    }
                ) { Text("Restore Now") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreBackup = null }) { Text("Cancel") }
            }
        )
    }

    pendingDeleteBackup?.let { file ->
        AlertDialog(
            onDismissRequest = { pendingDeleteBackup = null },
            containerColor = A10SurfaceSlate,
            title = { Text("Delete Backup File?", color = A10TextPrimary) },
            text = {
                Text(
                    "Delete '${file.name}' from ${if (isMySqlTarget) "backups/mysql/" else "backups/mariadb/"}?",
                    color = A10TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteBackup = null
                        onDeleteLocalBackup(targetEngine, file)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = A10ErrorRed)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteBackup = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MariaDbEngineCard(
    status: EngineStatus,
    settings: MariaDbSettings,
    isBusy: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRestart: () -> Unit,
    onValidate: () -> Unit,
    onVerify: () -> Unit,
    onConfigure: () -> Unit,
    onOpenMyCnf: () -> Unit,
    onChangeRootPassword: () -> Unit
) {
    val isRunning = status.state == EngineState.RUNNING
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
                        Text("M", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF93C5FD))
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text("MariaDB", style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)
                        Text(
                            text = status.version?.let { "v$it • InnoDB • Isolated Storage" }
                                ?: "Primary Database Engine • Localhost default",
                            fontSize = 12.sp,
                            color = A10TextSecondary
                        )
                    }
                }
                EngineStatusPill(state = status.state)
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Endpoint: ${settings.bindAddress}:${settings.port} • Buffer ${settings.innodbBufferPoolSizeMb}MB • Root Password: ${if (settings.hasRootPassword) "Set" else "Local Default"}",
                fontSize = 12.sp,
                color = A10TextSecondary
            )
            Text(
                text = "Storage: files/a10/database/mariadb/ (Isolated from MySQL)",
                fontSize = 11.sp,
                color = Color(0xFF93C5FD)
            )
            status.errorMessage?.let { err ->
                Spacer(modifier = Modifier.height(6.dp))
                Text(err, fontSize = 12.sp, color = A10ErrorRed)
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = if (isRunning) onStop else onStart,
                    enabled = if (isRunning) !isBusy else (status.isSupportedInCurrentBuild && !isBusy),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRunning) A10ErrorRed else A10PrimaryBlue,
                        contentColor = Color.White,
                        disabledContainerColor = A10SurfaceElevated,
                        disabledContentColor = A10TextSecondary
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (isRunning) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isRunning) "Stop" else if (status.isSupportedInCurrentBuild) "Start" else "Not Installed", fontSize = 12.sp)
                }

                OutlinedButton(
                    onClick = onRestart,
                    enabled = isRunning && !isBusy,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Restart", fontSize = 12.sp)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onConfigure,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder)
                ) {
                    Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Settings", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onChangeRootPassword,
                    enabled = isRunning && !isBusy,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder)
                ) {
                    Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Root Password", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onOpenMyCnf,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder)
                ) {
                    Text("Edit my.cnf", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onValidate,
                    enabled = status.isSupportedInCurrentBuild && !isBusy,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder)
                ) {
                    Text("Validate", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onVerify,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder)
                ) {
                    Text("Verify", fontSize = 11.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MySqlEngineCard(
    status: EngineStatus,
    settings: MySqlSettings,
    isBusy: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRestart: () -> Unit,
    onValidate: () -> Unit,
    onVerify: () -> Unit,
    onConfigure: () -> Unit,
    onOpenMyCnf: () -> Unit,
    onChangeRootPassword: () -> Unit
) {
    val isRunning = status.state == EngineState.RUNNING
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
                        Text("My", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF93C5FD))
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text("MySQL (Experimental)", style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)
                        Text(
                            text = status.version?.let { "v$it • Experimental Bionic ARM64 Build" }
                                ?: "MySQL 8.0 (Experimental) • Isolated from MariaDB",
                            fontSize = 12.sp,
                            color = A10TextSecondary
                        )
                    }
                }
                EngineStatusPill(state = status.state)
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Endpoint: ${settings.bindAddress}:${settings.port} • Buffer ${settings.innodbBufferPoolSizeMb}MB • Root Password: ${if (settings.hasRootPassword) "Set" else "Local Default"}",
                fontSize = 12.sp,
                color = A10TextSecondary
            )
            Text(
                text = "Experimental Notice: Separate database/mysql/ storage & port ${settings.port} (never shares MariaDB data).",
                fontSize = 11.sp,
                color = A10WarningAmber
            )
            status.errorMessage?.let { err ->
                Spacer(modifier = Modifier.height(6.dp))
                Text(err, fontSize = 12.sp, color = A10ErrorRed)
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = if (isRunning) onStop else onStart,
                    enabled = if (isRunning) !isBusy else (status.isSupportedInCurrentBuild && !isBusy),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRunning) A10ErrorRed else A10PrimaryBlue,
                        contentColor = Color.White,
                        disabledContainerColor = A10SurfaceElevated,
                        disabledContentColor = A10TextSecondary
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (isRunning) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isRunning) "Stop" else if (status.isSupportedInCurrentBuild) "Start" else "Not Installed", fontSize = 12.sp)
                }

                OutlinedButton(
                    onClick = onRestart,
                    enabled = isRunning && !isBusy,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Restart", fontSize = 12.sp)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onConfigure,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder)
                ) {
                    Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Settings", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onChangeRootPassword,
                    enabled = isRunning && !isBusy,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder)
                ) {
                    Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Root Password", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onOpenMyCnf,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder)
                ) {
                    Text("Edit my.cnf", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onValidate,
                    enabled = status.isSupportedInCurrentBuild && !isBusy,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder)
                ) {
                    Text("Validate", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onVerify,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder)
                ) {
                    Text("Verify", fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun EmptyStateCard(message: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
        border = BorderStroke(1.dp, A10SurfaceBorder),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            color = A10TextSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(16.dp)
        )
    }
}

private fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val mb = bytes / (1024.0 * 1024.0)
    if (mb >= 1.0) return String.format(Locale.US, "%.1f MB", mb)
    val kb = bytes / 1024.0
    return String.format(Locale.US, "%.0f KB", kb)
}

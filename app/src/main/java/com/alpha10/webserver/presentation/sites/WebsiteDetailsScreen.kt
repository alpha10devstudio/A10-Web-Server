package com.alpha10.webserver.presentation.sites

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alpha10.webserver.domain.model.ApacheConfigSettings
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.domain.model.LocalFileEntry
import com.alpha10.webserver.domain.model.LocalWebsite
import com.alpha10.webserver.presentation.components.A10FeedbackBanner
import com.alpha10.webserver.presentation.components.StatusDotPill
import com.alpha10.webserver.presentation.dashboard.DashboardUiState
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

enum class WebsiteDetailTab(val label: String) {
    OVERVIEW("Overview"),
    FILES("File Manager"),
    CONFIG("Server Config"),
    PHP("PHP"),
    LOGS("Logs"),
    MANAGE("Manage")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebsiteDetailsScreen(
    website: LocalWebsite,
    initialTab: WebsiteDetailTab,
    activeWebEngine: EngineType,
    activeWebState: EngineState,
    phpFpmState: EngineState,
    phpCliState: EngineState,
    phpVersion: String?,
    phpExtensions: List<String>,
    apacheSettings: ApacheConfigSettings,
    apacheModules: List<String>,
    apacheSslReady: Boolean,
    nginxPort: Int,
    allowLan: Boolean,
    lanAddresses: List<String>,
    nginxConfFile: File,
    apacheConfFile: File,
    websiteVhostFile: File,
    uiState: DashboardUiState,
    onBack: () -> Unit,
    onStartActiveWebServer: () -> Unit,
    onStopActiveWebServer: () -> Unit,
    onRestartActiveWebServer: () -> Unit,
    onStartPhpFpm: () -> Unit,
    onStopPhpFpm: () -> Unit,
    onToggleWebsitePhp: (String, Boolean) -> Unit,
    onUpdateDomainName: (String, String) -> Unit,
    onCreateSampleInfoPhp: (String) -> Unit,
    onActivateSite: (String) -> Unit,
    onValidateActiveWebServer: () -> Unit,
    onSyncFromSaf: (String) -> Unit,
    onPickSafRootForSite: (String) -> Unit,
    onRenameWebsite: (String, String) -> Unit,
    onRemoveWebsiteFromApp: (String) -> Unit,
    onDeleteWebsiteAndFiles: (String) -> Unit,
    onListDirectory: suspend (File) -> Result<List<LocalFileEntry>>,
    onCreateFile: suspend (File, String) -> Result<File>,
    onCreateFolder: suspend (File, String) -> Result<File>,
    onRenameFile: suspend (File, String) -> Result<File>,
    onDeleteFile: suspend (File) -> Result<Unit>,
    onReadNginxLog: suspend (String) -> String,
    onReadApacheLog: suspend (String) -> String,
    onReadPhpLog: suspend (String) -> String,
    onOpenFileEditor: (File) -> Unit,
    onOpenGlobalPhpSettings: () -> Unit,
    onOpenGlobalApacheSettings: () -> Unit,
    onNotify: (String, Boolean) -> Unit,
    onDismissBanner: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var selectedTab by remember(website.id, initialTab) { mutableStateOf(initialTab) }
    var currentDir by remember(website.id) { mutableStateOf(website.directory) }
    var dirEntries by remember { mutableStateOf<List<LocalFileEntry>>(emptyList()) }
    var accessLogText by remember { mutableStateOf("") }
    var errorLogText by remember { mutableStateOf("") }
    var apacheAccessLogText by remember { mutableStateOf("") }
    var apacheErrorLogText by remember { mutableStateOf("") }
    var fpmErrorLogText by remember { mutableStateOf("") }
    var phpErrorLogText by remember { mutableStateOf("") }
    var selectedLogKind by remember(activeWebEngine) {
        mutableStateOf(if (activeWebEngine == EngineType.APACHE) "apache_access" else "access")
    }

    var showNewFileDialog by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var renameTargetEntry by remember { mutableStateOf<LocalFileEntry?>(null) }
    var deleteTargetEntry by remember { mutableStateOf<LocalFileEntry?>(null) }
    var showRenameSiteDialog by remember { mutableStateOf(false) }
    var showEditDomainDialog by remember { mutableStateOf(false) }
    var showRemoveSiteDialog by remember { mutableStateOf(false) }
    var showDeleteFilesDialog by remember { mutableStateOf(false) }
    var dialogTextInput by remember { mutableStateOf("") }

    fun reloadCurrentDirectory() {
        scope.launch {
            onListDirectory(currentDir).onSuccess { list ->
                dirEntries = list
            }.onFailure { err ->
                onNotify(err.message ?: "Unable to read directory", true)
            }
        }
    }

    LaunchedEffect(selectedTab, currentDir.absolutePath) {
        if (selectedTab == WebsiteDetailTab.FILES) {
            reloadCurrentDirectory()
        } else if (selectedTab == WebsiteDetailTab.LOGS) {
            accessLogText = onReadNginxLog("access.log")
            errorLogText = onReadNginxLog("error.log")
            apacheAccessLogText = onReadApacheLog("access.log")
            apacheErrorLogText = onReadApacheLog("error.log")
            fpmErrorLogText = onReadPhpLog("php-fpm-error.log")
            phpErrorLogText = onReadPhpLog("php-error.log")
        }
    }

    val isApache = activeWebEngine == EngineType.APACHE
    val isServingThisSite = activeWebState == EngineState.RUNNING && website.isActiveRoot
    val localIpUrl = "http://127.0.0.1:$nginxPort"
    val localhostUrl = "http://${website.domainName}:$nginxPort"
    val httpsUrl = if (isApache && apacheSettings.httpsEnabled && apacheSslReady) {
        "https://127.0.0.1:${apacheSettings.httpsPort}"
    } else null
    val lanUrl = if (allowLan && lanAddresses.isNotEmpty()) {
        "http://${lanAddresses.first()}:$nginxPort"
    } else null

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = A10TextPrimary
                        )
                    }
                    Column {
                        Text(
                            text = website.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = A10TextPrimary
                        )
                        Text(
                            text = website.safDisplayPath ?: "/websites/${website.folderName}",
                            fontSize = 12.sp,
                            color = A10TextSecondary
                        )
                    }
                }
                StatusDotPill(
                    text = when {
                        isServingThisSite -> "Running"
                        website.isActiveRoot -> "Active Root"
                        else -> "Stopped"
                    },
                    color = when {
                        isServingThisSite -> A10SuccessGreen
                        website.isActiveRoot -> Color(0xFF60A5FA)
                        else -> A10ErrorRed
                    }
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
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                WebsiteDetailTab.entries.forEach { tab ->
                    FilterChip(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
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
                            selected = selectedTab == tab,
                            borderColor = A10SurfaceBorder
                        )
                    )
                }
            }
        }

        when (selectedTab) {
            WebsiteDetailTab.OVERVIEW -> {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                        border = BorderStroke(1.dp, A10SurfaceBorder),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Server Endpoint (${activeWebEngine.displayName})", style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)

                            ClickableAddressLine(
                                label = "Local IP",
                                url = localIpUrl,
                                enabled = isServingThisSite,
                                onOpen = { runCatching { uriHandler.openUri(localIpUrl) } },
                                onCopy = {
                                    clipboard.setText(AnnotatedString(localIpUrl))
                                    onNotify("Copied $localIpUrl", false)
                                }
                            )

                            ClickableAddressLine(
                                label = "VirtualHost Domain",
                                url = localhostUrl,
                                enabled = isServingThisSite,
                                onOpen = { runCatching { uriHandler.openUri(localhostUrl) } },
                                onCopy = {
                                    clipboard.setText(AnnotatedString(localhostUrl))
                                    onNotify("Copied $localhostUrl", false)
                                }
                            )

                            if (httpsUrl != null) {
                                ClickableAddressLine(
                                    label = "Apache HTTPS (Self-Signed)",
                                    url = httpsUrl,
                                    enabled = isServingThisSite,
                                    onOpen = { runCatching { uriHandler.openUri(httpsUrl) } },
                                    onCopy = {
                                        clipboard.setText(AnnotatedString(httpsUrl))
                                        onNotify("Copied $httpsUrl", false)
                                    }
                                )
                            }

                            if (lanUrl != null) {
                                ClickableAddressLine(
                                    label = "LAN Address",
                                    url = lanUrl,
                                    enabled = isServingThisSite,
                                    onOpen = { runCatching { uriHandler.openUri(lanUrl) } },
                                    onCopy = {
                                        clipboard.setText(AnnotatedString(lanUrl))
                                        onNotify("Copied $lanUrl", false)
                                    }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (!website.isActiveRoot) {
                                    Button(
                                        onClick = { onActivateSite(website.folderName) },
                                        enabled = !uiState.isBusy,
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Activate Site Root", fontSize = 12.sp)
                                    }
                                } else {
                                    Button(
                                        onClick = if (isServingThisSite) onStopActiveWebServer else onStartActiveWebServer,
                                        enabled = !uiState.isBusy,
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (isServingThisSite) A10ErrorRed else A10PrimaryBlue
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = if (isServingThisSite) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (isServingThisSite) "Stop Website" else "Start Website", fontSize = 12.sp)
                                    }
                                    OutlinedButton(
                                        onClick = onRestartActiveWebServer,
                                        enabled = isServingThisSite && !uiState.isBusy,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, A10SurfaceBorder),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Restart", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                if (website.safTreeUri != null) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                            border = BorderStroke(1.dp, A10SurfaceBorder),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("SAF Project Root Linked", style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)
                                Text(
                                    text = website.safDisplayPath ?: website.safTreeUri,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = Color(0xFF93C5FD)
                                )
                                Text(
                                    text = "Folder permission is persisted via Storage Access Framework. Sync after editing files in Acode.",
                                    fontSize = 12.sp,
                                    color = A10TextSecondary
                                )
                                Button(
                                    onClick = { onSyncFromSaf(website.id) },
                                    enabled = !uiState.isBusy,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue)
                                ) {
                                    Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Sync Files From SAF Folder", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            WebsiteDetailTab.FILES -> {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                        border = BorderStroke(1.dp, A10SurfaceBorder),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = currentDir.absolutePath,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFF93C5FD)
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (currentDir.canonicalPath != website.directory.canonicalPath) {
                                    OutlinedButton(
                                        onClick = {
                                            currentDir.parentFile?.let { parent -> currentDir = parent }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, A10SurfaceBorder)
                                    ) {
                                        Text("Up", fontSize = 12.sp)
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        dialogTextInput = ""
                                        showNewFileDialog = true
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, A10SurfaceBorder)
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.NoteAdd, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("New File", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = {
                                        dialogTextInput = ""
                                        showNewFolderDialog = true
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, A10SurfaceBorder)
                                ) {
                                    Icon(Icons.Outlined.CreateNewFolder, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("New Folder", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = { reloadCurrentDirectory() },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, A10SurfaceBorder)
                                ) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Refresh", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }

                if (dirEntries.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                            border = BorderStroke(1.dp, A10SurfaceBorder),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "This folder is empty.",
                                color = A10TextSecondary,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(dirEntries, key = { it.absolutePath }) { entry ->
                        Card(
                            onClick = {
                                val target = File(entry.absolutePath)
                                if (entry.isDirectory) {
                                    currentDir = target
                                } else {
                                    onOpenFileEditor(target)
                                }
                            },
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
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(A10SurfaceElevated),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (entry.isDirectory) Icons.Outlined.Folder else Icons.Outlined.Description,
                                            contentDescription = null,
                                            tint = if (entry.isDirectory) Color(0xFF60A5FA) else A10TextSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(entry.name, color = A10TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                        Text(
                                            text = if (entry.isDirectory) "Folder" else "${entry.sizeBytes} bytes",
                                            color = A10TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                                Row {
                                    IconButton(onClick = {
                                        dialogTextInput = entry.name
                                        renameTargetEntry = entry
                                    }) {
                                        Icon(Icons.Outlined.Edit, contentDescription = "Rename", tint = A10TextSecondary, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { deleteTargetEntry = entry }) {
                                        Icon(Icons.Outlined.Delete, contentDescription = "Delete", tint = A10ErrorRed, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            WebsiteDetailTab.CONFIG -> {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                        border = BorderStroke(1.dp, A10SurfaceBorder),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Web Server Configuration", style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)
                            ConfigRow(
                                "Active HTTP Engine",
                                if (isApache) "Apache HTTP Server 2.4.62 (mod_proxy_fcgi)" else "Nginx 1.26.2 (FastCGI)"
                            )
                            ConfigRow("HTTP Port", "$nginxPort")
                            if (isApache && apacheSettings.httpsEnabled) {
                                ConfigRow("HTTPS Port", "${apacheSettings.httpsPort} (${if (apacheSslReady) "Cert Ready" else "Cert Not Generated"})")
                            }
                            ConfigRow("VirtualHost Domain", website.domainName)
                            ConfigRow("Document Root", website.directory.absolutePath)
                            ConfigRow(
                                "Main Config File",
                                if (isApache) apacheConfFile.absolutePath else nginxConfFile.absolutePath
                            )
                            if (isApache) {
                                ConfigRow("VirtualHost File", websiteVhostFile.absolutePath)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onOpenFileEditor(if (isApache) apacheConfFile else nginxConfFile) },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isApache) "Edit httpd.conf" else "Edit nginx.conf", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = onValidateActiveWebServer,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, A10SurfaceBorder),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isApache) "Test (httpd -t)" else "Test (nginx -t)", fontSize = 12.sp)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        dialogTextInput = website.domainName
                                        showEditDomainDialog = true
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, A10SurfaceBorder),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Edit Domain", fontSize = 12.sp)
                                }
                                if (isApache) {
                                    OutlinedButton(
                                        onClick = { onOpenFileEditor(websiteVhostFile) },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, A10SurfaceBorder),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Edit VirtualHost", fontSize = 12.sp)
                                    }
                                }
                            }
                            if (isApache) {
                                OutlinedButton(
                                    onClick = onOpenGlobalApacheSettings,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, A10SurfaceBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Apache Settings (.htaccess, Rewrite, SSL)", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }

                if (isApache) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                            border = BorderStroke(1.dp, A10SurfaceBorder),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Compiled Apache Modules", style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)
                                if (apacheModules.isEmpty()) {
                                    Text(
                                        text = "No module list loaded yet. Verify Apache runtime in Settings or Console to run httpd -M.",
                                        fontSize = 12.sp,
                                        color = A10TextSecondary
                                    )
                                } else {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        apacheModules.forEach { mod ->
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(A10SurfaceElevated)
                                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Text(
                                                    text = mod,
                                                    fontSize = 11.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = Color(0xFF93C5FD)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            WebsiteDetailTab.PHP -> {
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
                                Text("PHP 8.3 FastCGI", style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)
                                StatusDotPill(
                                    text = phpFpmState.label,
                                    color = when (phpFpmState) {
                                        EngineState.RUNNING -> A10SuccessGreen
                                        EngineState.STOPPED -> Color(0xFF60A5FA)
                                        EngineState.ERROR -> A10ErrorRed
                                        else -> A10WarningAmber
                                    }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Enable PHP for '${website.name}'", color = A10TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    Text("Routes .php requests through ${activeWebEngine.displayName} -> PHP-FPM Unix socket", color = A10TextSecondary, fontSize = 11.sp)
                                }
                                Switch(
                                    checked = website.phpEnabled,
                                    enabled = !uiState.isBusy,
                                    onCheckedChange = { onToggleWebsitePhp(website.id, it) }
                                )
                            }

                            ConfigRow("PHP Version", phpVersion ?: "PHP 8.3 (${phpCliState.label})")
                            ConfigRow("PHP CLI Runtime", phpCliState.label)
                            ConfigRow("FastCGI Transport", "Unix Domain Socket (php-fpm.sock)")

                            val infoPhpExists = File(website.directory, "info.php").exists()
                            val infoUrl = "$localIpUrl/info.php"
                            if (website.phpEnabled && infoPhpExists) {
                                ClickableAddressLine(
                                    label = "Test PHP Page (info.php)",
                                    url = infoUrl,
                                    enabled = isServingThisSite && phpFpmState == EngineState.RUNNING,
                                    onOpen = { runCatching { uriHandler.openUri(infoUrl) } },
                                    onCopy = {
                                        clipboard.setText(AnnotatedString(infoUrl))
                                        onNotify("Copied $infoUrl", false)
                                    }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val fpmRunning = phpFpmState == EngineState.RUNNING
                                Button(
                                    onClick = if (fpmRunning) onStopPhpFpm else onStartPhpFpm,
                                    enabled = !uiState.isBusy && (fpmRunning || phpFpmState != EngineState.NOT_INSTALLED),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (fpmRunning) A10ErrorRed else A10PrimaryBlue
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (fpmRunning) "Stop PHP-FPM" else "Start PHP-FPM", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = { onCreateSampleInfoPhp(website.id) },
                                    enabled = !uiState.isBusy,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, A10SurfaceBorder),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (infoPhpExists) "Reset info.php" else "Create info.php", fontSize = 12.sp)
                                }
                            }

                            OutlinedButton(
                                onClick = onOpenGlobalPhpSettings,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, A10SurfaceBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Configure Global php.ini Settings", fontSize = 12.sp)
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
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Compiled PHP Extensions", style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)
                            if (phpExtensions.isEmpty()) {
                                Text(
                                    text = "No extension list loaded yet. Verify PHP 8.3 CLI in Console or Settings to inspect active modules.",
                                    fontSize = 12.sp,
                                    color = A10TextSecondary
                                )
                            } else {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    phpExtensions.forEach { ext ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(A10SurfaceElevated)
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = ext,
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = Color(0xFF93C5FD)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            WebsiteDetailTab.LOGS -> {
                item {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedLogKind == "access",
                            onClick = { selectedLogKind = "access" },
                            label = { Text("Nginx Access") }
                        )
                        FilterChip(
                            selected = selectedLogKind == "error",
                            onClick = { selectedLogKind = "error" },
                            label = { Text("Nginx Error") }
                        )
                        FilterChip(
                            selected = selectedLogKind == "apache_access",
                            onClick = { selectedLogKind = "apache_access" },
                            label = { Text("Apache Access") }
                        )
                        FilterChip(
                            selected = selectedLogKind == "apache_error",
                            onClick = { selectedLogKind = "apache_error" },
                            label = { Text("Apache Error") }
                        )
                        FilterChip(
                            selected = selectedLogKind == "php_fpm",
                            onClick = { selectedLogKind = "php_fpm" },
                            label = { Text("PHP-FPM Log") }
                        )
                        FilterChip(
                            selected = selectedLogKind == "php_err",
                            onClick = { selectedLogKind = "php_err" },
                            label = { Text("PHP Errors") }
                        )
                    }
                }
                item {
                    val body = when (selectedLogKind) {
                        "access" -> accessLogText
                        "error" -> errorLogText
                        "apache_access" -> apacheAccessLogText
                        "apache_error" -> apacheErrorLogText
                        "php_fpm" -> fpmErrorLogText
                        else -> phpErrorLogText
                    }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                        border = BorderStroke(1.dp, A10SurfaceBorder),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = body.ifBlank { "No $selectedLogKind log entries yet." },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = A10TextPrimary,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            WebsiteDetailTab.MANAGE -> {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                        border = BorderStroke(1.dp, A10SurfaceBorder),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Website Management", style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)

                            OutlinedButton(
                                onClick = {
                                    dialogTextInput = website.name
                                    showRenameSiteDialog = true
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, A10SurfaceBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Rename Website")
                            }

                            OutlinedButton(
                                onClick = {
                                    dialogTextInput = website.domainName
                                    showEditDomainDialog = true
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, A10SurfaceBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Edit VirtualHost Domain (${website.domainName})")
                            }

                            OutlinedButton(
                                onClick = { onPickSafRootForSite(website.id) },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, A10SurfaceBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Select / Change SAF Project Root Folder")
                            }

                            if (website.id != "default") {
                                OutlinedButton(
                                    onClick = { showRemoveSiteDialog = true },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, A10WarningAmber.copy(alpha = 0.6f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Remove Website from App (Keep Files)",
                                        color = A10WarningAmber
                                    )
                                }

                                Button(
                                    onClick = { showDeleteFilesDialog = true },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = A10ErrorRed),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Delete Website & Sandbox Files")
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }

    if (showNewFileDialog) {
        SingleTextPromptDialog(
            title = "Create File",
            label = "File name (e.g. about.html)",
            value = dialogTextInput,
            onValueChange = { dialogTextInput = it },
            confirmLabel = "Create",
            onConfirm = {
                val targetName = dialogTextInput.trim()
                showNewFileDialog = false
                scope.launch {
                    onCreateFile(currentDir, targetName).onSuccess { created ->
                        reloadCurrentDirectory()
                        onOpenFileEditor(created)
                    }.onFailure { err ->
                        onNotify(err.message ?: "Failed to create file", true)
                    }
                }
            },
            onDismiss = { showNewFileDialog = false }
        )
    }

    if (showNewFolderDialog) {
        SingleTextPromptDialog(
            title = "Create Folder",
            label = "Folder name",
            value = dialogTextInput,
            onValueChange = { dialogTextInput = it },
            confirmLabel = "Create",
            onConfirm = {
                val targetName = dialogTextInput.trim()
                showNewFolderDialog = false
                scope.launch {
                    onCreateFolder(currentDir, targetName).onSuccess {
                        reloadCurrentDirectory()
                    }.onFailure { err ->
                        onNotify(err.message ?: "Failed to create folder", true)
                    }
                }
            },
            onDismiss = { showNewFolderDialog = false }
        )
    }

    renameTargetEntry?.let { entry ->
        SingleTextPromptDialog(
            title = "Rename '${entry.name}'",
            label = "New name",
            value = dialogTextInput,
            onValueChange = { dialogTextInput = it },
            confirmLabel = "Rename",
            onConfirm = {
                val targetName = dialogTextInput.trim()
                renameTargetEntry = null
                scope.launch {
                    onRenameFile(File(entry.absolutePath), targetName).onSuccess {
                        reloadCurrentDirectory()
                    }.onFailure { err ->
                        onNotify(err.message ?: "Rename failed", true)
                    }
                }
            },
            onDismiss = { renameTargetEntry = null }
        )
    }

    deleteTargetEntry?.let { entry ->
        ConfirmActionDialog(
            title = "Delete '${entry.name}'?",
            message = "This permanently removes '${entry.name}' from this website's directory.",
            confirmLabel = "Delete",
            onConfirm = {
                deleteTargetEntry = null
                scope.launch {
                    onDeleteFile(File(entry.absolutePath)).onSuccess {
                        reloadCurrentDirectory()
                    }.onFailure { err ->
                        onNotify(err.message ?: "Delete failed", true)
                    }
                }
            },
            onDismiss = { deleteTargetEntry = null }
        )
    }

    if (showRenameSiteDialog) {
        SingleTextPromptDialog(
            title = "Rename Website",
            label = "Display name",
            value = dialogTextInput,
            onValueChange = { dialogTextInput = it },
            confirmLabel = "Save",
            onConfirm = {
                showRenameSiteDialog = false
                onRenameWebsite(website.id, dialogTextInput.trim())
            },
            onDismiss = { showRenameSiteDialog = false }
        )
    }

    if (showEditDomainDialog) {
        SingleTextPromptDialog(
            title = "VirtualHost ServerName",
            label = "Domain (e.g. mysite.localhost)",
            value = dialogTextInput,
            onValueChange = { dialogTextInput = it },
            confirmLabel = "Save",
            onConfirm = {
                showEditDomainDialog = false
                onUpdateDomainName(website.id, dialogTextInput.trim())
            },
            onDismiss = { showEditDomainDialog = false }
        )
    }

    if (showRemoveSiteDialog) {
        ConfirmActionDialog(
            title = "Remove from App?",
            message = "Removes '${website.name}' from the app list. Project files on disk and in any SAF folder will NOT be deleted.",
            confirmLabel = "Remove",
            onConfirm = {
                showRemoveSiteDialog = false
                onRemoveWebsiteFromApp(website.id)
                onBack()
            },
            onDismiss = { showRemoveSiteDialog = false }
        )
    }

    if (showDeleteFilesDialog) {
        ConfirmActionDialog(
            title = "Delete Website & Local Files?",
            message = "Permanently deletes the app's local sandbox copy at ${website.directory.absolutePath}. Your external SAF folder will stay untouched.",
            confirmLabel = "Delete Files",
            onConfirm = {
                showDeleteFilesDialog = false
                onDeleteWebsiteAndFiles(website.id)
                onBack()
            },
            onDismiss = { showDeleteFilesDialog = false }
        )
    }
}

@Composable
fun ClickableAddressLine(
    label: String,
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
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, fontSize = 11.sp, color = A10TextSecondary)
            Text(
                text = url,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) Color(0xFF93C5FD) else A10TextSecondary
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCopy) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy $url", tint = A10TextSecondary, modifier = Modifier.size(18.dp))
            }
            if (enabled) {
                IconButton(onClick = onOpen) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = "Open $url", tint = Color(0xFF93C5FD), modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun ConfigRow(label: String, value: String) {
    Column {
        Text(label, fontSize = 12.sp, color = A10TextSecondary)
        Text(value, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = A10TextPrimary)
    }
}

@Composable
private fun SingleTextPromptDialog(
    title: String,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = A10SurfaceSlate,
        title = { Text(title, color = A10TextPrimary) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = value.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue)
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ConfirmActionDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = A10SurfaceSlate,
        title = { Text(title, color = A10TextPrimary) },
        text = { Text(message, color = A10TextSecondary, fontSize = 13.sp) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = A10ErrorRed)
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

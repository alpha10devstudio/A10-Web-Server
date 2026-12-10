package com.alpha10.webserver.presentation.sites

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.EngineType
import com.alpha10.webserver.domain.model.LocalWebsite
import com.alpha10.webserver.infrastructure.storage.SafProjectSyncManager
import com.alpha10.webserver.presentation.components.A10FeedbackBanner
import com.alpha10.webserver.presentation.components.A10SummaryTile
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
import java.util.Locale

private enum class SiteFilter(val label: String) {
    ALL("All Sites"),
    RUNNING("Running"),
    STOPPED("Stopped")
}

@Composable
fun SitesScreen(
    websites: List<LocalWebsite>,
    activeWebEngine: EngineType,
    activeWebState: EngineState,
    nginxPort: Int,
    pendingSafUriForNewSite: Uri?,
    uiState: DashboardUiState,
    onPickSafFolderForNewSite: () -> Unit,
    onClearPendingSafUri: () -> Unit,
    onCreateSite: (String, Uri?, Boolean) -> Unit,
    onActivateSite: (String) -> Unit,
    onSyncSafSite: (String) -> Unit,
    onOpenWebsiteDetails: (String, WebsiteDetailTab) -> Unit,
    onValidateActiveWebServer: () -> Unit,
    onImportOfflinePackage: () -> Unit,
    onDismissBanner: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(SiteFilter.ALL) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var newSiteName by remember { mutableStateOf("") }
    var newSitePhpEnabled by remember { mutableStateOf(true) }

    val isWebServerRunning = activeWebState == EngineState.RUNNING
    val runningCount = if (isWebServerRunning) websites.count { it.isActiveRoot } else 0
    val stoppedCount = (websites.size - runningCount).coerceAtLeast(0)

    val filteredSites = remember(websites, searchQuery, selectedFilter, isWebServerRunning) {
        websites.filter { site ->
            val siteRunning = isWebServerRunning && site.isActiveRoot
            val matchesFilter = when (selectedFilter) {
                SiteFilter.ALL -> true
                SiteFilter.RUNNING -> siteRunning
                SiteFilter.STOPPED -> !siteRunning
            }
            val matchesSearch = searchQuery.isBlank() ||
                site.name.contains(searchQuery, ignoreCase = true) ||
                site.folderName.contains(searchQuery, ignoreCase = true) ||
                (site.safDisplayPath?.contains(searchQuery, ignoreCase = true) == true)
            matchesFilter && matchesSearch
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
                        text = "Websites",
                        style = MaterialTheme.typography.headlineSmall,
                        color = A10TextPrimary
                    )
                    Text(
                        text = "Manage your local projects",
                        style = MaterialTheme.typography.bodyMedium,
                        color = A10TextSecondary
                    )
                }
                Button(
                    onClick = { showCreateDialog = true },
                    enabled = !uiState.isBusy,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue)
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Site", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                A10SummaryTile(
                    value = String.format(Locale.US, "%02d", websites.size),
                    label = "Total Sites",
                    valueColor = A10TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                A10SummaryTile(
                    value = String.format(Locale.US, "%02d", runningCount),
                    label = "Running",
                    valueColor = A10SuccessGreen,
                    modifier = Modifier.weight(1f)
                )
                A10SummaryTile(
                    value = String.format(Locale.US, "%02d", stoppedCount),
                    label = "Stopped",
                    valueColor = A10ErrorRed,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search websites or project paths...", color = A10TextSecondary) },
                leadingIcon = {
                    Icon(Icons.Outlined.Search, contentDescription = null, tint = A10TextSecondary)
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = A10SurfaceSlate,
                    unfocusedContainerColor = A10SurfaceSlate,
                    focusedBorderColor = A10PrimaryBlue,
                    unfocusedBorderColor = A10SurfaceBorder
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SiteFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text(filter.label, fontSize = 12.sp) },
                        shape = RoundedCornerShape(999.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = A10PrimaryBlue,
                            selectedLabelColor = Color.White,
                            containerColor = A10SurfaceSlate,
                            labelColor = A10TextSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selectedFilter == filter,
                            borderColor = A10SurfaceBorder
                        )
                    )
                }
            }
        }

        if (filteredSites.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                    border = BorderStroke(1.dp, A10SurfaceBorder),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No matching local websites found.",
                        color = A10TextSecondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(filteredSites, key = { it.id }) { site ->
                val isSiteRunning = isWebServerRunning && site.isActiveRoot
                WebsiteItemCard(
                    site = site,
                    activeWebEngine = activeWebEngine,
                    isSiteRunning = isSiteRunning,
                    nginxPort = nginxPort,
                    isBusy = uiState.isBusy,
                    onOpenOrServe = {
                        if (isSiteRunning) {
                            runCatching { uriHandler.openUri("http://127.0.0.1:$nginxPort") }
                        } else {
                            onActivateSite(site.folderName)
                        }
                    },
                    onOpenFiles = { onOpenWebsiteDetails(site.id, WebsiteDetailTab.FILES) },
                    onManageSite = { onOpenWebsiteDetails(site.id, WebsiteDetailTab.OVERVIEW) },
                    onSyncSaf = { onSyncSafSite(site.id) }
                )
            }
        }

        item {
            Text(
                text = "QUICK TOOLS",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = A10TextSecondary,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        val activeSiteId = websites.firstOrNull { it.isActiveRoot }?.id ?: "default"

        item {
            QuickToolRow(
                icon = Icons.Outlined.Folder,
                title = "File Manager",
                subtitle = "Browse & edit files for active website",
                onClick = { onOpenWebsiteDetails(activeSiteId, WebsiteDetailTab.FILES) }
            )
        }

        item {
            QuickToolRow(
                icon = Icons.Outlined.Tune,
                title = "Server Configuration",
                subtitle = if (activeWebEngine == EngineType.APACHE) {
                    "Inspect httpd.conf & Apache VirtualHosts"
                } else {
                    "Inspect or validate nginx.conf"
                },
                onClick = { onOpenWebsiteDetails(activeSiteId, WebsiteDetailTab.CONFIG) }
            )
        }

        item {
            QuickToolRow(
                icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                title = "Website Logs",
                subtitle = "View ${activeWebEngine.displayName} & PHP logs",
                onClick = { onOpenWebsiteDetails(activeSiteId, WebsiteDetailTab.LOGS) }
            )
        }

        item {
            QuickToolRow(
                icon = Icons.Outlined.Sync,
                title = if (activeWebEngine == EngineType.APACHE) {
                    "Validate Apache Config (httpd -t)"
                } else {
                    "Validate Nginx Config (nginx -t)"
                },
                subtitle = "Verify syntax before starting server",
                onClick = onValidateActiveWebServer
            )
        }

        item {
            OutlinedButton(
                onClick = onImportOfflinePackage,
                enabled = !uiState.isBusy,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, A10SurfaceBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Import Offline Web Bundle (ZIP)", fontSize = 13.sp)
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = {
                showCreateDialog = false
                onClearPendingSafUri()
            },
            containerColor = A10SurfaceSlate,
            title = { Text("Add Website", color = A10TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newSiteName,
                        onValueChange = { newSiteName = it },
                        label = { Text("Website Name (e.g. Portfolio)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Project Root Folder (Android SAF)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = A10TextPrimary
                    )

                    OutlinedButton(
                        onClick = onPickSafFolderForNewSite,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, A10SurfaceBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (pendingSafUriForNewSite == null) {
                                "Select SAF Folder (Optional)"
                            } else {
                                "Change SAF Folder"
                            },
                            fontSize = 12.sp
                        )
                    }

                    Text(
                        text = pendingSafUriForNewSite?.let {
                            "Selected: ${SafProjectSyncManager.formatTreeDisplayPath(it)}"
                        } ?: "No external SAF folder selected (creates starter index.html in app sandbox).",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = if (pendingSafUriForNewSite != null) Color(0xFF93C5FD) else A10TextSecondary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable PHP 8.3 (FastCGI)", fontSize = 13.sp, color = A10TextPrimary, fontWeight = FontWeight.Medium)
                            Text("Process .php files via PHP-FPM", fontSize = 11.sp, color = A10TextSecondary)
                        }
                        Switch(checked = newSitePhpEnabled, onCheckedChange = { newSitePhpEnabled = it })
                    }

                    Text(
                        text = "Engine: ${activeWebEngine.displayName} (Port $nginxPort) \u2022 PHP: ${if (newSitePhpEnabled) "Enabled (FastCGI)" else "Disabled (Static)"}",
                        fontSize = 11.sp,
                        color = A10TextSecondary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newSiteName.trim()
                        if (trimmed.isNotEmpty()) {
                            onCreateSite(trimmed, pendingSafUriForNewSite, newSitePhpEnabled)
                            newSiteName = ""
                            newSitePhpEnabled = true
                            onClearPendingSafUri()
                            showCreateDialog = false
                        }
                    },
                    enabled = newSiteName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue)
                ) {
                    Text("Create Website")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCreateDialog = false
                    newSitePhpEnabled = true
                    onClearPendingSafUri()
                }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun WebsiteItemCard(
    site: LocalWebsite,
    activeWebEngine: EngineType,
    isSiteRunning: Boolean,
    nginxPort: Int,
    isBusy: Boolean,
    onOpenOrServe: () -> Unit,
    onOpenFiles: () -> Unit,
    onManageSite: () -> Unit,
    onSyncSaf: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val localUrl = "http://127.0.0.1:$nginxPort"

    Card(
        colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
        border = BorderStroke(
            1.dp,
            if (site.isActiveRoot) A10PrimaryBlue.copy(alpha = 0.55f) else A10SurfaceBorder
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(A10SurfaceElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (site.safTreeUri != null) Icons.Outlined.Folder else Icons.Outlined.Language,
                            contentDescription = null,
                            tint = Color(0xFF93C5FD),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = site.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = A10TextPrimary
                        )
                        Text(
                            text = site.safDisplayPath ?: "/websites/${site.folderName}",
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = A10TextSecondary
                        )
                    }
                }

                StatusDotPill(
                    text = when {
                        isSiteRunning -> "Running"
                        site.isActiveRoot -> "Active Root"
                        else -> "Stopped"
                    },
                    color = when {
                        isSiteRunning -> A10SuccessGreen
                        site.isActiveRoot -> Color(0xFF60A5FA)
                        else -> A10ErrorRed
                    }
                )
            }

            if (isSiteRunning) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = localUrl,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Color(0xFF93C5FD),
                    modifier = Modifier.clickable { runCatching { uriHandler.openUri(localUrl) } }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Host ${site.domainName}  \u2022  PHP: ${if (site.phpEnabled) "On" else "Off"}  \u2022  ${activeWebEngine.displayName}  \u2022  ${site.fileCount} files",
                    fontSize = 11.sp,
                    color = A10TextSecondary
                )
                if (site.safTreeUri != null) {
                    Text(
                        text = "Sync SAF",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF60A5FA),
                        modifier = Modifier.clickable(enabled = !isBusy) { onSyncSaf() }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpenOrServe,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (isSiteRunning) Icons.AutoMirrored.Outlined.OpenInNew else Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isSiteRunning) "Open" else "Serve",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                OutlinedButton(
                    onClick = onOpenFiles,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Files", fontSize = 12.sp)
                }

                OutlinedButton(
                    onClick = onManageSite,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Manage \u203a", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun QuickToolRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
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
                Icon(icon, contentDescription = null, tint = Color(0xFF93C5FD), modifier = Modifier.size(18.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = A10TextPrimary)
                Text(subtitle, fontSize = 12.sp, color = A10TextSecondary)
            }
            Text("\u203a", fontSize = 20.sp, color = A10TextSecondary)
        }
    }
}

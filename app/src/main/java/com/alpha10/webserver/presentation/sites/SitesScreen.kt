package com.alpha10.webserver.presentation.sites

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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alpha10.webserver.domain.model.EngineState
import com.alpha10.webserver.domain.model.LocalWebsite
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
    nginxState: EngineState,
    nginxPort: Int,
    uiState: DashboardUiState,
    onCreateSite: (String) -> Unit,
    onActivateSite: (String) -> Unit,
    onValidateNginx: () -> Unit,
    onImportOfflinePackage: () -> Unit,
    onDismissBanner: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(SiteFilter.ALL) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var newSiteName by remember { mutableStateOf("") }
    var inspectedSite by remember { mutableStateOf<LocalWebsite?>(null) }

    val isNginxRunning = nginxState == EngineState.RUNNING
    val runningCount = if (isNginxRunning) websites.count { it.isActiveRoot } else 0
    val stoppedCount = (websites.size - runningCount).coerceAtLeast(0)

    val filteredSites = remember(websites, searchQuery, selectedFilter, isNginxRunning) {
        websites.filter { site ->
            val siteRunning = isNginxRunning && site.isActiveRoot
            val matchesFilter = when (selectedFilter) {
                SiteFilter.ALL -> true
                SiteFilter.RUNNING -> siteRunning
                SiteFilter.STOPPED -> !siteRunning
            }
            val matchesSearch = searchQuery.isBlank() ||
                site.name.contains(searchQuery, ignoreCase = true) ||
                site.folderName.contains(searchQuery, ignoreCase = true)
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
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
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
                placeholder = { Text("Search websites...", color = A10TextSecondary) },
                leadingIcon = {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = A10TextSecondary)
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
            items(filteredSites, key = { it.folderName }) { site ->
                val isSiteRunning = isNginxRunning && site.isActiveRoot
                WebsiteItemCard(
                    site = site,
                    isSiteRunning = isSiteRunning,
                    nginxPort = nginxPort,
                    isBusy = uiState.isBusy,
                    onOpenOrActivate = {
                        if (isSiteRunning) {
                            runCatching { uriHandler.openUri("http://127.0.0.1:$nginxPort") }
                        } else {
                            onActivateSite(site.folderName)
                        }
                    },
                    onInspectFiles = { inspectedSite = site },
                    onSetActiveRoot = { onActivateSite(site.folderName) }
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

        item {
            QuickToolRow(
                icon = Icons.Filled.Folder,
                title = "Import Offline Web Bundle",
                subtitle = "Install SHA-256 verified ZIP site packages",
                onClick = onImportOfflinePackage
            )
        }

        item {
            QuickToolRow(
                icon = Icons.Filled.Tune,
                title = "Validate Nginx Configuration",
                subtitle = "Run nginx -t check on current site root",
                onClick = onValidateNginx
            )
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = A10SurfaceSlate,
            title = { Text("Create Local Website", color = A10TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Creates a real offline folder with an index.html inside files/a10/websites/.",
                        color = A10TextSecondary,
                        fontSize = 13.sp
                    )
                    OutlinedTextField(
                        value = newSiteName,
                        onValueChange = { newSiteName = it },
                        label = { Text("Project Name (e.g. Portfolio)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newSiteName.trim()
                        if (trimmed.isNotEmpty()) {
                            onCreateSite(trimmed)
                            newSiteName = ""
                            showCreateDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue)
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    inspectedSite?.let { site ->
        AlertDialog(
            onDismissRequest = { inspectedSite = null },
            containerColor = A10SurfaceSlate,
            title = { Text(site.name, color = A10TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Directory Path:",
                        fontSize = 12.sp,
                        color = A10TextSecondary
                    )
                    Text(
                        text = site.directory.absolutePath,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFF93C5FD)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Files (${site.fileCount}):",
                        fontSize = 12.sp,
                        color = A10TextSecondary
                    )
                    if (site.fileNamesPreview.isEmpty()) {
                        Text("Directory is empty", color = A10TextSecondary, fontSize = 13.sp)
                    } else {
                        site.fileNamesPreview.forEach { fileName ->
                            Text(
                                text = "\u2022 $fileName",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = A10TextPrimary
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectedSite = null }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun WebsiteItemCard(
    site: LocalWebsite,
    isSiteRunning: Boolean,
    nginxPort: Int,
    isBusy: Boolean,
    onOpenOrActivate: () -> Unit,
    onInspectFiles: () -> Unit,
    onSetActiveRoot: () -> Unit
) {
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
                            imageVector = Icons.Filled.Language,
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
                            text = "/websites/${site.folderName}",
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

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Port $nginxPort  \u2022  Nginx  \u2022  ${site.fileCount} files  \u2022  PHP: Phase 02",
                fontSize = 12.sp,
                color = A10TextSecondary
            )

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpenOrActivate,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (isSiteRunning) "Open" else if (site.isActiveRoot) "Active" else "Serve",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                OutlinedButton(
                    onClick = onInspectFiles,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Files", fontSize = 12.sp)
                }

                OutlinedButton(
                    onClick = onSetActiveRoot,
                    enabled = !isBusy && !site.isActiveRoot,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, A10SurfaceBorder),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (site.isActiveRoot) "In Use" else "Use Root",
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickToolRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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

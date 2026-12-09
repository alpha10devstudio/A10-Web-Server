package com.alpha10.webserver.presentation.sites

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alpha10.webserver.presentation.components.A10FeedbackBanner
import com.alpha10.webserver.presentation.theme.A10BgDeep
import com.alpha10.webserver.presentation.theme.A10PrimaryBlue
import com.alpha10.webserver.presentation.theme.A10SurfaceBorder
import com.alpha10.webserver.presentation.theme.A10SurfaceSlate
import com.alpha10.webserver.presentation.theme.A10TextPrimary
import com.alpha10.webserver.presentation.theme.A10TextSecondary
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun FileEditorScreen(
    file: File,
    onReadFile: suspend (File) -> Result<String>,
    onSaveFile: suspend (File, String) -> Result<Unit>,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var content by remember(file.absolutePath) { mutableStateOf("") }
    var originalContent by remember(file.absolutePath) { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var showFindReplace by remember { mutableStateOf(false) }
    var findText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }

    LaunchedEffect(file.absolutePath) {
        onReadFile(file).onSuccess { loaded ->
            content = loaded
            originalContent = loaded
        }.onFailure { err ->
            statusMessage = (err.message ?: "Unable to read file") to true
        }
    }

    val isDirty = content != originalContent

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(A10BgDeep)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = A10TextPrimary
                    )
                }
                Column {
                    Text(
                        text = file.name + if (isDirty) " *" else "",
                        style = MaterialTheme.typography.titleMedium,
                        color = A10TextPrimary
                    )
                    Text(
                        text = "UTF-8 \u2022 ${content.lines().size} lines",
                        fontSize = 11.sp,
                        color = A10TextSecondary
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton(onClick = { showFindReplace = !showFindReplace }) {
                    Icon(
                        imageVector = Icons.Outlined.FindReplace,
                        contentDescription = "Find & Replace",
                        tint = if (showFindReplace) Color(0xFF60A5FA) else A10TextSecondary
                    )
                }
                Button(
                    onClick = {
                        scope.launch {
                            onSaveFile(file, content).onSuccess {
                                originalContent = content
                                statusMessage = "Saved ${file.name}" to false
                            }.onFailure { err ->
                                statusMessage = (err.message ?: "Save failed") to true
                            }
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue)
                ) {
                    Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        statusMessage?.let { (msg, isError) ->
            A10FeedbackBanner(
                message = msg,
                isError = isError,
                onDismiss = { statusMessage = null }
            )
        }

        if (showFindReplace) {
            Card(
                colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
                border = BorderStroke(1.dp, A10SurfaceBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = findText,
                            onValueChange = { findText = it },
                            label = { Text("Find", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = replaceText,
                            onValueChange = { replaceText = it },
                            label = { Text("Replace", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                if (findText.isNotEmpty() && content.contains(findText)) {
                                    content = content.replaceFirst(findText, replaceText)
                                }
                            },
                            border = BorderStroke(1.dp, A10SurfaceBorder)
                        ) {
                            Text("Replace Next", fontSize = 12.sp)
                        }
                        Button(
                            onClick = {
                                if (findText.isNotEmpty()) {
                                    val count = content.windowed(findText.length, 1).count { it == findText }
                                    content = content.replace(findText, replaceText)
                                    statusMessage = "Replaced $count occurrence(s)" to false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue)
                        ) {
                            Text("Replace All", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        OutlinedTextField(
            value = content,
            onValueChange = { content = it },
            textStyle = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                color = A10TextPrimary,
                lineHeight = 19.sp
            ),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = A10SurfaceSlate,
                unfocusedContainerColor = A10SurfaceSlate,
                focusedBorderColor = A10PrimaryBlue,
                unfocusedBorderColor = A10SurfaceBorder
            ),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
    }
}

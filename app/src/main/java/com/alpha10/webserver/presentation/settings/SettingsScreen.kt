package com.alpha10.webserver.presentation.settings

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.alpha10.webserver.BuildConfig
import com.alpha10.webserver.presentation.theme.A10PrimaryBlue
import com.alpha10.webserver.presentation.theme.A10SurfaceBorder
import com.alpha10.webserver.presentation.theme.A10SurfaceSlate
import com.alpha10.webserver.presentation.theme.A10TextSecondary

@Composable
fun SettingsScreen(
    currentPort: Int,
    allowLan: Boolean,
    isNativeCoreLoaded: Boolean,
    nativeLibDir: String,
    appDataDir: String,
    onApplyNetworkConfig: (Int, Boolean) -> Unit
) {
    var portInput by remember(currentPort) { mutableStateOf(currentPort.toString()) }
    var lanToggle by remember(allowLan) { mutableStateOf(allowLan) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Settings & Diagnostics", style = MaterialTheme.typography.headlineSmall)

        Card(
            colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
            border = BorderStroke(1.dp, A10SurfaceBorder),
            shape = RoundedCornerShape(10.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Network Configuration", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = portInput,
                    onValueChange = { portInput = it.filter(Char::isDigit) },
                    label = { Text("HTTP Port (1024 - 65535)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Allow LAN Access", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Bind to 0.0.0.0 instead of 127.0.0.1",
                            style = MaterialTheme.typography.bodyMedium,
                            color = A10TextSecondary
                        )
                    }
                    Switch(checked = lanToggle, onCheckedChange = { lanToggle = it })
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = {
                        val parsed = portInput.toIntOrNull() ?: currentPort
                        onApplyNetworkConfig(parsed, lanToggle)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = A10PrimaryBlue)
                ) {
                    Text("Apply Network Settings")
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = A10SurfaceSlate),
            border = BorderStroke(1.dp, A10SurfaceBorder),
            shape = RoundedCornerShape(10.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Environment Diagnostics", style = MaterialTheme.typography.titleMedium)
                DiagnosticLine("Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                DiagnosticLine("Android API", "${Build.VERSION.SDK_INT} (${Build.SUPPORTED_ABIS.joinToString()})")
                DiagnosticLine("JNI Native Core", if (isNativeCoreLoaded) "Loaded (liba10_core.so)" else "Not Loaded")
                DiagnosticLine("Native Lib Dir", nativeLibDir)
                DiagnosticLine("Runtime Root", appDataDir)
                DiagnosticLine("Publisher", "Alpha 10 Dev Studio")
            }
        }
    }
}

@Composable
private fun DiagnosticLine(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = A10TextSecondary)
        Text(value, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace)
    }
}

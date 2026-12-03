package com.haryanvifraud.guard.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.haryanvifraud.guard.repository.UserPreferences

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    prefs: UserPreferences,
    onPickDirectory: () -> Unit,
    onSaveBackend: (String, String) -> Unit,
    onSaveMonitoring: (Boolean, Int, Boolean, Boolean, Boolean) -> Unit,
    onSaveLimits: (Int, Int, String) -> Unit,
    onOpenDiagnostic: () -> Unit,
    onBack: () -> Unit
) {
    var backendUrl by remember(prefs.backendBaseUrl) { mutableStateOf(prefs.backendBaseUrl) }
    var apiToken by remember(prefs.liveApiToken) { mutableStateOf(prefs.liveApiToken) }
    var liveEnabled by remember(prefs.liveMonitoringEnabled) { mutableStateOf(prefs.liveMonitoringEnabled) }
    var intervalSec by remember(prefs.analysisIntervalSeconds) { mutableIntStateOf(prefs.analysisIntervalSeconds) }
    var notificationsEnabled by remember(prefs.notificationsEnabled) { mutableStateOf(prefs.notificationsEnabled) }
    var vibrationEnabled by remember(prefs.vibrationEnabled) { mutableStateOf(prefs.vibrationEnabled) }
    var consentGranted by remember(prefs.consentGranted) { mutableStateOf(prefs.consentGranted) }
    var maxSizeMb by remember(prefs.maxSnapshotSizeMb) { mutableStateOf(prefs.maxSnapshotSizeMb.toString()) }
    var maxDurSec by remember(prefs.maxSnapshotDurationSeconds) { mutableStateOf(prefs.maxSnapshotDurationSeconds.toString()) }
    var language by remember(prefs.preferredLanguage) { mutableStateOf(prefs.preferredLanguage) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Call Recording Folder", fontWeight = FontWeight.Bold)
                    Text(
                        text = prefs.recordingTreeUri.ifBlank { "No folder selected" },
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onPickDirectory) { Text("Change Folder") }
                        OutlinedButton(onClick = onOpenDiagnostic) { Text("Diagnostic Test") }
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Backend Configuration", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = backendUrl,
                        onValueChange = { backendUrl = it },
                        label = { Text("Backend URL (HTTPS in production)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = apiToken,
                        onValueChange = { apiToken = it },
                        label = { Text("API Bearer Token") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Analysis & Alerts", fontWeight = FontWeight.Bold)
                    Text("Analysis Interval", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 15).forEach { sec ->
                            FilterChip(
                                selected = intervalSec == sec,
                                onClick = { intervalSec = sec },
                                label = { Text("${sec}s") }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Live Fraud Monitoring")
                        Switch(checked = liveEnabled, onCheckedChange = { liveEnabled = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Warning Notifications")
                        Switch(checked = notificationsEnabled, onCheckedChange = { notificationsEnabled = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Vibration on High Risk")
                        Switch(checked = vibrationEnabled, onCheckedChange = { vibrationEnabled = it })
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Language, Snapshot Limits & Privacy", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = language,
                        onValueChange = { language = it },
                        label = { Text("Preferred Dialect / Language") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = maxSizeMb,
                            onValueChange = { maxSizeMb = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Max Snapshot MB") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = maxDurSec,
                            onValueChange = { maxDurSec = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Max Duration (s)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("AI Processing Consent Granted")
                        Switch(checked = consentGranted, onCheckedChange = { consentGranted = it })
                    }
                }
            }

            Button(
                onClick = {
                    onSaveBackend(backendUrl, apiToken)
                    onSaveMonitoring(liveEnabled, intervalSec, notificationsEnabled, vibrationEnabled, consentGranted)
                    onSaveLimits(
                        maxSizeMb.toIntOrNull() ?: 15,
                        maxDurSec.toIntOrNull() ?: 1800,
                        language
                    )
                    onBack()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save Settings")
            }
        }
    }
}

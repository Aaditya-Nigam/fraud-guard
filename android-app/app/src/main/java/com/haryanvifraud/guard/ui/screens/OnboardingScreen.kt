package com.haryanvifraud.guard.ui.screens

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.haryanvifraud.guard.repository.UserPreferences

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    prefs: UserPreferences,
    onPickDirectory: () -> Unit,
    onSaveBackend: (String, String) -> Unit,
    onSaveMonitoring: (Boolean, Int, Boolean, Boolean, Boolean) -> Unit,
    onComplete: () -> Unit,
    onOpenDiagnostic: () -> Unit
) {
    val context = LocalContext.current
    var backendUrl by remember(prefs.backendBaseUrl) { mutableStateOf(prefs.backendBaseUrl) }
    var apiToken by remember(prefs.liveApiToken) { mutableStateOf(prefs.liveApiToken) }
    var liveEnabled by remember(prefs.liveMonitoringEnabled) { mutableStateOf(prefs.liveMonitoringEnabled) }
    var intervalSec by remember(prefs.analysisIntervalSeconds) { mutableIntStateOf(prefs.analysisIntervalSeconds) }
    var notificationsEnabled by remember(prefs.notificationsEnabled) { mutableStateOf(prefs.notificationsEnabled) }
    var vibrationEnabled by remember(prefs.vibrationEnabled) { mutableStateOf(prefs.vibrationEnabled) }
    var consentChecked by remember(prefs.consentGranted) { mutableStateOf(prefs.consentGranted) }

    var permissionStatus by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        permissionStatus = result[Manifest.permission.READ_PHONE_STATE] ?: permissionStatus
    }

    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Setup Fraud Guard") })
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Configure real-time Haryanvi call fraud protection alongside your existing phone dialer.",
                style = MaterialTheme.typography.bodyMedium
            )

            // Step 1: Permissions
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("1. Android Permissions", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Phone state permission detects call start/end. Notification permission displays live protection status and fraud alerts.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val perms = buildList {
                                add(Manifest.permission.READ_PHONE_STATE)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    add(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }.toTypedArray()
                            permissionsLauncher.launch(perms)
                        }) {
                            Text(if (permissionStatus) "Permissions Granted" else "Grant Permissions")
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            OutlinedButton(onClick = {
                                val rm = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager
                                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                                    roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
                                }
                            }) {
                                Text("Call Screening Role")
                            }
                        }
                    }
                    OutlinedButton(onClick = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                        context.startActivity(intent)
                    }) {
                        Text(
                            if (Settings.canDrawOverlays(context)) {
                                "Overlay Permission Granted"
                            } else {
                                "Grant Display Over Other Apps (Overlay)"
                            }
                        )
                    }
                }
            }

            // Step 2: Recording Directory (SAF)
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("2. Call Recording Folder (SAF)", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Select the folder where your built-in dialer saves call recordings. Persistent read-only access is stored via Storage Access Framework.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = if (prefs.recordingTreeUri.isBlank()) "No folder selected" else "Selected: ${prefs.recordingTreeUri}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onPickDirectory) {
                            Text("Select Recording Folder")
                        }
                        OutlinedButton(
                            onClick = onOpenDiagnostic,
                            enabled = prefs.recordingTreeUri.isNotBlank()
                        ) {
                            Text("Run Feasibility Test")
                        }
                    }
                }
            }

            // Step 3: Backend URL & Token
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("3. FastAPI Backend Server", fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = backendUrl,
                        onValueChange = { backendUrl = it },
                        label = { Text("Backend Server URL") },
                        placeholder = { Text("http://192.168.1.50:8000 or https://...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = apiToken,
                        onValueChange = { apiToken = it },
                        label = { Text("Optional API Bearer Token (LIVE_API_TOKEN)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Step 4: Interval & Alerts
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("4. Monitoring & Alert Preferences", fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Enable Live Fraud Monitoring")
                        Switch(checked = liveEnabled, onCheckedChange = { liveEnabled = it })
                    }
                    Text("Analysis Interval (seconds)", style = MaterialTheme.typography.labelMedium)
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
                        Text("Warning Notifications")
                        Switch(checked = notificationsEnabled, onCheckedChange = { notificationsEnabled = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Vibrate on HIGH Risk")
                        Switch(checked = vibrationEnabled, onCheckedChange = { vibrationEnabled = it })
                    }
                }
            }

            // Step 5: Consent Disclosure
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("5. Privacy & Participant Consent", fontWeight = FontWeight.SemiBold)
                    Text(
                        "When active, snapshots of the authorized call recording are transmitted to your configured backend and external AI services (Bhashini / Google Gemini) for transcription, translation, and fraud risk analysis. Audio is not permanently stored by default. Ensure all applicable call participant consent requirements are met.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = consentChecked, onCheckedChange = { consentChecked = it })
                        Text(
                            "I understand and consent to AI audio processing during live monitoring.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = {
                    onSaveBackend(backendUrl, apiToken)
                    onSaveMonitoring(liveEnabled, intervalSec, notificationsEnabled, vibrationEnabled, consentChecked)
                    onComplete()
                },
                enabled = consentChecked,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save & Continue to Dashboard")
            }
        }
    }
}

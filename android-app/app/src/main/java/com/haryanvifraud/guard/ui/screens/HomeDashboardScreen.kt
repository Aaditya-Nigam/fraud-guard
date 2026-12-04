package com.haryanvifraud.guard.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.haryanvifraud.guard.models.LiveMonitoringUiState
import com.haryanvifraud.guard.models.PostCallReport
import com.haryanvifraud.guard.models.RiskLevel
import com.haryanvifraud.guard.repository.UserPreferences
import com.haryanvifraud.guard.ui.theme.RiskHighRed
import com.haryanvifraud.guard.ui.theme.RiskLowGreen
import com.haryanvifraud.guard.ui.theme.RiskMediumAmber
import com.haryanvifraud.guard.ui.theme.RiskUnknownSlate
import com.haryanvifraud.guard.viewmodel.BackendConnectivityState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeDashboardScreen(
    prefs: UserPreferences,
    connectivity: BackendConnectivityState,
    liveState: LiveMonitoringUiState,
    recentReports: List<PostCallReport>,
    onToggleMonitoring: (Boolean) -> Unit,
    onRefreshConnectivity: () -> Unit,
    onStartManualMonitoring: () -> Unit,
    onStartDevTestMode: () -> Unit,
    onOpenLiveScreen: () -> Unit,
    onOpenIncomingCall: () -> Unit,
    onOpenDiagnostic: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenReport: (PostCallReport) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Haryanvi Fraud Guard") },
                actions = {
                    IconButton(onClick = onOpenDiagnostic) {
                        Icon(Icons.Default.Build, contentDescription = "Diagnostics")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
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
            // Protection Status Card
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Shield,
                                contentDescription = null,
                                tint = if (prefs.liveMonitoringEnabled && prefs.consentGranted) RiskLowGreen else RiskUnknownSlate
                            )
                            Column {
                                Text("Auto Call Protection", fontWeight = FontWeight.Bold)
                                Text(
                                    text = when {
                                        !prefs.consentGranted -> "Consent required in Settings"
                                        prefs.liveMonitoringEnabled -> "Enabled (${prefs.analysisIntervalSeconds}s interval)"
                                        else -> "Disabled"
                                    },
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        Switch(
                            checked = prefs.liveMonitoringEnabled && prefs.consentGranted,
                            onCheckedChange = { onToggleMonitoring(it) }
                        )
                    }
                }
            }

            // Backend & Directory Status
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Backend Connectivity", fontWeight = FontWeight.SemiBold)
                            Text(
                                text = if (connectivity.reachable) {
                                    "Connected (${connectivity.modeLabel}) • ${prefs.backendBaseUrl}"
                                } else {
                                    "Offline: ${connectivity.error ?: "Unreachable"}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (connectivity.reachable && connectivity.aiReady) RiskLowGreen else RiskMediumAmber
                            )
                        }
                        IconButton(onClick = onRefreshConnectivity) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh Connectivity")
                        }
                    }

                    Text("Recording Directory", fontWeight = FontWeight.SemiBold)
                    Text(
                        text = if (prefs.recordingTreeUri.isBlank()) {
                            "Not configured — tap Settings to select call recording folder."
                        } else {
                            "Authorized SAF URI configured"
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            // Live Monitoring Controls
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Live Monitoring Controls", fontWeight = FontWeight.SemiBold)
                    if (liveState.isMonitoring) {
                        Button(onClick = onOpenLiveScreen, modifier = Modifier.fillMaxWidth()) {
                            Text("View Active Call Analysis (${liveState.displayRiskLevel.name})")
                        }
                    } else {
                        Button(
                            onClick = onStartManualMonitoring,
                            enabled = prefs.consentGranted && prefs.recordingTreeUri.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Text(" Start Live Monitoring Manually")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = onOpenIncomingCall, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Call, contentDescription = null)
                            Text(" Call Status")
                        }
                        OutlinedButton(onClick = onOpenDiagnostic, modifier = Modifier.weight(1f)) {
                            Text("Feasibility Test")
                        }
                    }
                    OutlinedButton(
                        onClick = onStartDevTestMode,
                        enabled = prefs.consentGranted && !liveState.isMonitoring,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("DEV TEST MODE: Run Synthetic Growing Audio")
                    }
                }
            }

            // Recent Analysis History
            Text("Recent Call Reports (${recentReports.size})", fontWeight = FontWeight.Bold)
            if (recentReports.isEmpty()) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Text(
                        "No completed call reports in this session yet.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            } else {
                recentReports.forEach { report ->
                    val riskColor = when (report.finalRiskLevel) {
                        RiskLevel.HIGH -> RiskHighRed
                        RiskLevel.MEDIUM -> RiskMediumAmber
                        RiskLevel.LOW -> RiskLowGreen
                        RiskLevel.UNKNOWN -> RiskUnknownSlate
                    }
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenReport(report) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${report.timestampLabel}${if (report.isTestMode) " [DEV TEST]" else ""}",
                                    fontWeight = FontWeight.SemiBold
                                )
                                AssistChip(
                                    onClick = { onOpenReport(report) },
                                    label = { Text(report.finalRiskLevel.name, color = riskColor) }
                                )
                            }
                            Text(report.summary, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                        }
                    }
                }
            }
        }
    }
}

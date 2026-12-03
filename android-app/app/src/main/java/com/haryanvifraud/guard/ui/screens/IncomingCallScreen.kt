package com.haryanvifraud.guard.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.haryanvifraud.guard.models.LiveMonitoringUiState
import com.haryanvifraud.guard.repository.UserPreferences
import com.haryanvifraud.guard.services.CallEventSnapshot

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IncomingCallScreen(
    callEvent: CallEventSnapshot,
    prefs: UserPreferences,
    liveState: LiveMonitoringUiState,
    onConsentChange: (Boolean) -> Unit,
    onStartMonitoring: () -> Unit,
    onStopMonitoring: () -> Unit,
    onOpenLiveAnalysis: () -> Unit,
    onBack: () -> Unit
) {
    var consentChecked by remember(prefs.consentGranted) { mutableStateOf(prefs.consentGranted) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Incoming / Active Call") },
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.PhoneInTalk, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Call Lifecycle Status", fontWeight = FontWeight.Bold)
                    }
                    Text("State: ${callEvent.state.name}")
                    Text("Direction: ${callEvent.direction}")
                    Text("Caller: ${callEvent.callerLabel}")
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("AI Fraud Monitoring Control", fontWeight = FontWeight.Bold)
                    Text(
                        text = if (liveState.isMonitoring) {
                            "AI monitoring is ACTIVE (${liveState.currentRiskLevel.name})."
                        } else {
                            "AI monitoring is currently IDLE."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = consentChecked,
                            onCheckedChange = {
                                consentChecked = it
                                onConsentChange(it)
                            }
                        )
                        Text(
                            "Participant consent confirmed for AI call recording analysis.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    if (liveState.isMonitoring) {
                        Button(onClick = onOpenLiveAnalysis, modifier = Modifier.fillMaxWidth()) {
                            Text("Open Live Call Analysis")
                        }
                        OutlinedButton(onClick = onStopMonitoring, modifier = Modifier.fillMaxWidth()) {
                            Text("Stop Monitoring")
                        }
                    } else {
                        Button(
                            onClick = onStartMonitoring,
                            enabled = consentChecked && prefs.recordingTreeUri.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Start Live Monitoring")
                        }
                    }
                }
            }

            Text(
                "Note: This app never disconnects or blocks your call. You always remain in full control of the conversation.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

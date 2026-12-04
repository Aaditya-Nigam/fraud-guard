package com.haryanvifraud.guard.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.haryanvifraud.guard.models.LiveMonitoringUiState
import com.haryanvifraud.guard.models.RecordingCandidate
import com.haryanvifraud.guard.models.RiskLevel
import com.haryanvifraud.guard.ui.theme.RiskHighRed
import com.haryanvifraud.guard.ui.theme.RiskLowGreen
import com.haryanvifraud.guard.ui.theme.RiskMediumAmber
import com.haryanvifraud.guard.ui.theme.RiskUnknownSlate

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LiveCallAnalysisScreen(
    state: LiveMonitoringUiState,
    onSelectCandidate: (RecordingCandidate) -> Unit,
    onSpeakText: (String) -> Unit,
    onStopMonitoring: () -> Unit,
    onWithdrawConsent: () -> Unit,
    onBack: () -> Unit
) {
    val displayRisk = state.displayRiskLevel
    val riskColor = when (displayRisk) {
        RiskLevel.HIGH -> RiskHighRed
        RiskLevel.MEDIUM -> RiskMediumAmber
        RiskLevel.LOW -> RiskLowGreen
        RiskLevel.UNKNOWN -> RiskUnknownSlate
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(if (state.isTestMode) "Live Analysis [DEV TEST]" else "Live Call Analysis")
                },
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
            // Visible Monitoring Status & Telemetry
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Duration: ${formatDuration(state.callDurationSeconds)}", fontWeight = FontWeight.Bold)
                        Text("File: ${state.activeRecordingSizeBytes / 1024} KB", fontWeight = FontWeight.Medium)
                    }
                    Text("Recording Status: ${state.recordingStatus}", style = MaterialTheme.typography.bodySmall)
                    if (state.activeRecordingName != null) {
                        Text("Active File: ${state.activeRecordingName}", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Last Analysis: ${state.lastAnalysisTimeLabel}", style = MaterialTheme.typography.labelSmall)
                        Text(
                            text = if (state.isMonitoring) "Next Check: ${state.nextAnalysisCountdownSec}s" else "Stopped",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    if (state.apiRequestCount > 0) {
                        Text(
                            "Metrics: ${"%.0f".format(state.latencyMs)} ms • ${state.apiRequestCount} requests • ${state.totalBytesUploaded / 1024} KB uploaded",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            // Multiple candidate disambiguation if needed
            if (state.pendingDisambiguationCandidates.isNotEmpty()) {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBEB))) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Multiple Active Recordings Found", fontWeight = FontWeight.Bold, color = RiskMediumAmber)
                        Text(
                            "Select the recording corresponding to your ongoing call:",
                            style = MaterialTheme.typography.bodySmall
                        )
                        state.pendingDisambiguationCandidates.forEach { cand ->
                            OutlinedButton(
                                onClick = { onSelectCandidate(cand) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("${cand.displayName} (${cand.sizeBytes / 1024} KB)")
                            }
                        }
                    }
                }
            }

            // Error / Status Banner
            if (!state.errorMessage.isNullOrBlank()) {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF2F2))) {
                    Text(
                        text = state.errorMessage,
                        color = RiskHighRed,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            // Live Risk Level Banner
            Card(colors = CardDefaults.cardColors(containerColor = riskColor.copy(alpha = 0.12f))) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "RISK LEVEL: ${displayRisk.name}",
                        color = riskColor,
                        fontWeight = FontWeight.ExtraBold,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(state.assessmentSummary, style = MaterialTheme.typography.bodyMedium)
                }
            }

            // Warning & Actionable Safe Response
            if (state.warningMessage.isNotBlank() || state.suggestedResponse.isNotBlank()) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.warningMessage.isNotBlank()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Warning, contentDescription = null, tint = riskColor)
                                    Text(state.warningMessage, fontWeight = FontWeight.Bold, color = riskColor)
                                }
                                IconButton(onClick = { onSpeakText(state.warningMessage) }) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.VolumeUp,
                                        contentDescription = "Read warning aloud",
                                        tint = riskColor
                                    )
                                }
                            }
                        }
                        if (state.suggestedResponse.isNotBlank()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Recommended Safe Response (Haryanvi):", fontWeight = FontWeight.SemiBold)
                                IconButton(onClick = { onSpeakText(state.suggestedResponse) }) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.VolumeUp,
                                        contentDescription = "Speak safe response",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Text(
                                text = state.suggestedResponse,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(10.dp),
                                fontWeight = FontWeight.Medium
                            )
                        }
                        if (state.recommendedAction.isNotBlank()) {
                            Text("Recommended Action: ${state.recommendedAction}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            // Suggested Follow-up Questions
            if (state.suggestedQuestions.isNotEmpty()) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Suggested Follow-up Questions", fontWeight = FontWeight.SemiBold)
                        state.suggestedQuestions.forEachIndexed { idx, q ->
                            Text("${idx + 1}. $q", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            // Fraud Indicators
            if (state.fraudIndicators.isNotEmpty()) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Detected Fraud Indicators", fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            state.fraudIndicators.forEach { ind ->
                                AssistChip(onClick = {}, label = { Text(ind) })
                            }
                        }
                    }
                }
            }

            // Transcripts
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Haryanvi Transcript", fontWeight = FontWeight.SemiBold)
                    Text(
                        text = state.haryanviTranscript.ifBlank { "Waiting for speech transcription..." },
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text("English Translation", fontWeight = FontWeight.SemiBold)
                    Text(
                        text = state.englishTranslation.ifBlank { "Waiting for translation..." },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            // Stop Controls
            if (state.isMonitoring) {
                Button(
                    onClick = onStopMonitoring,
                    colors = ButtonDefaults.buttonColors(containerColor = RiskHighRed),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null)
                    Text(" Stop Monitoring")
                }
                OutlinedButton(
                    onClick = onWithdrawConsent,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Withdraw Consent & Delete Session Data")
                }
            }
        }
    }
}

private fun formatDuration(totalSec: Long): String {
    val mins = totalSec / 60
    val secs = totalSec % 60
    return "%02d:%02d".format(mins, secs)
}

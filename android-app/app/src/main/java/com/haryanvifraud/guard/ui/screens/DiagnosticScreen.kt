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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.haryanvifraud.guard.models.DiagnosticStepResult
import com.haryanvifraud.guard.ui.theme.RiskHighRed
import com.haryanvifraud.guard.ui.theme.RiskLowGreen
import com.haryanvifraud.guard.ui.theme.RiskMediumAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticScreen(
    isRunning: Boolean,
    steps: List<DiagnosticStepResult>,
    onRunDiagnostic: () -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Recording Access Diagnostic") },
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
            Text(
                "This diagnostic verifies SAF folder permissions, live file visibility, byte-size growth during an active call, concurrent read access, temporary snapshot copying, independent MediaExtractor decodability (WAV/MP3/AMR/AAC/M4A/MP4), and backend pipeline acceptance.",
                style = MaterialTheme.typography.bodySmall
            )

            Button(
                onClick = onRunDiagnostic,
                enabled = !isRunning,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isRunning) {
                    CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp), strokeWidth = 2.dp)
                    Text("Running Feasibility Checks...")
                } else {
                    Text("Run Feasibility Test")
                }
            }

            if (steps.isEmpty() && !isRunning) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Text(
                        "Tip: Start a brief test call with your device's built-in recorder active, then tap 'Run Feasibility Test' to verify live growth and container decodability.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            steps.forEach { step ->
                val tint = when {
                    step.passed -> RiskLowGreen
                    step.isWarning -> RiskMediumAmber
                    else -> RiskHighRed
                }
                val icon = when {
                    step.passed -> Icons.Default.CheckCircle
                    step.isWarning -> Icons.Default.Warning
                    else -> Icons.Default.Error
                }

                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(icon, contentDescription = null, tint = tint)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(step.title, fontWeight = FontWeight.SemiBold)
                            Text(step.detail, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

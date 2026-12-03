package com.haryanvifraud.guard.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.haryanvifraud.guard.models.PostCallReport
import com.haryanvifraud.guard.models.RiskLevel
import com.haryanvifraud.guard.ui.theme.RiskHighRed
import com.haryanvifraud.guard.ui.theme.RiskLowGreen
import com.haryanvifraud.guard.ui.theme.RiskMediumAmber
import com.haryanvifraud.guard.ui.theme.RiskUnknownSlate

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PostCallReportScreen(
    report: PostCallReport?,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Post-Call Fraud Report") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        if (report == null) {
            Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                Text("No report selected.")
            }
            return@Scaffold
        }

        val riskColor = when (report.finalRiskLevel) {
            RiskLevel.HIGH -> RiskHighRed
            RiskLevel.MEDIUM -> RiskMediumAmber
            RiskLevel.LOW -> RiskLowGreen
            RiskLevel.UNKNOWN -> RiskUnknownSlate
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = riskColor.copy(alpha = 0.12f))) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "FINAL RISK: ${report.finalRiskLevel.name}",
                        color = riskColor,
                        fontWeight = FontWeight.ExtraBold,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text("Call Duration: ${report.callDurationSeconds}s • ${report.timestampLabel}")
                    Text(report.summary, style = MaterialTheme.typography.bodyMedium)
                }
            }

            if (report.fraudIndicators.isNotEmpty()) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Fraud Indicators", fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            report.fraudIndicators.forEach { ind ->
                                AssistChip(onClick = {}, label = { Text(ind) })
                            }
                        }
                    }
                }
            }

            if (report.flaggedStatements.isNotEmpty()) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Flagged Statements", fontWeight = FontWeight.Bold)
                        report.flaggedStatements.forEach { item ->
                            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                Text("${item.statement} (${item.severity})", fontWeight = FontWeight.SemiBold)
                                Text("Evidence: \"${item.evidence}\"", style = MaterialTheme.typography.bodySmall)
                                Text(item.explanation, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            if (report.timeline.isNotEmpty()) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Risk Progression Timeline", fontWeight = FontWeight.Bold)
                        report.timeline.forEach { entry ->
                            Text(
                                text = "#${entry.sequenceNumber} [${entry.riskLevel}] ${entry.timestamp} — ${entry.summary}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            if (report.recommendedPrecautions.isNotEmpty()) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Recommended Precautions", fontWeight = FontWeight.Bold)
                        report.recommendedPrecautions.forEach { p ->
                            Text("• $p", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

package com.haryanvifraud.guard.ui.overlay

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haryanvifraud.guard.models.LiveMonitoringUiState
import com.haryanvifraud.guard.models.OverlayStage
import com.haryanvifraud.guard.models.RecordingCandidate
import com.haryanvifraud.guard.models.RiskLevel
import com.haryanvifraud.guard.tts.FraudVoiceAlertManager
import com.haryanvifraud.guard.ui.theme.BrandPurple
import com.haryanvifraud.guard.ui.theme.FraudGuardTheme
import com.haryanvifraud.guard.ui.theme.RiskHighRed
import com.haryanvifraud.guard.ui.theme.RiskLowGreen
import com.haryanvifraud.guard.ui.theme.RiskMediumAmber
import com.haryanvifraud.guard.ui.theme.RiskUnknownSlate

@Composable
fun HorizontalCallOverlay(
    state: LiveMonitoringUiState,
    isExpanded: Boolean,
    voiceWarningsEnabled: Boolean,
    onToggleExpand: () -> Unit,
    onVerticalDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onStartProtection: () -> Unit,
    onNotNow: () -> Unit,
    onStopProtection: () -> Unit,
    onWithdrawConsent: () -> Unit,
    onRetry: () -> Unit,
    onSpeakText: (String) -> Unit,
    onSelectCandidate: (RecordingCandidate) -> Unit
) {
    FraudGuardTheme {
        val isDark = isSystemInDarkTheme()
        val displayRisk = state.displayRiskLevel

        val accentColor by animateColorAsState(
            targetValue = when {
                state.overlayStage == OverlayStage.CONSENT_PROMPT -> BrandPurple
                state.overlayStage == OverlayStage.WAITING_FOR_RECORDING -> BrandPurple
                state.overlayStage == OverlayStage.PROTECTION_UNAVAILABLE -> RiskUnknownSlate
                displayRisk == RiskHighRedRisk() -> RiskHighRed
                displayRisk == RiskLevel.MEDIUM -> RiskMediumAmber
                displayRisk == RiskLevel.LOW -> RiskLowGreen
                else -> RiskUnknownSlate
            },
            label = "overlay_accent"
        )

        val cardBg by animateColorAsState(
            targetValue = when {
                state.overlayStage == OverlayStage.MONITORING_ACTIVE && displayRisk == RiskLevel.HIGH ->
                    if (isDark) Color(0xFF2B1114) else Color(0xFFFEF2F2)
                state.overlayStage == OverlayStage.MONITORING_ACTIVE && displayRisk == RiskLevel.MEDIUM ->
                    if (isDark) Color(0xFF291D0B) else Color(0xFFFFFBEB)
                else -> MaterialTheme.colorScheme.surface
            },
            label = "overlay_bg"
        )

        val maxExpandedHeight = (LocalConfiguration.current.screenHeightDp * 0.44f)
            .coerceIn(240f, 380f).dp

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(),
            shape = RoundedCornerShape(16.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
            border = BorderStroke(1.5.dp, accentColor.copy(alpha = 0.65f)),
            colors = CardDefaults.cardColors(containerColor = cardBg)
        ) {
            if (!isExpanded) {
                CollapsedStatusBar(
                    state = state,
                    displayRisk = displayRisk,
                    accentColor = accentColor,
                    onExpand = onToggleExpand,
                    onVerticalDrag = onVerticalDrag,
                    onDragEnd = onDragEnd
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxExpandedHeight)
                ) {
                    // Draggable Header Bar
                    OverlayHeaderBar(
                        state = state,
                        accentColor = accentColor,
                        onCollapse = onToggleExpand,
                        onVerticalDrag = onVerticalDrag,
                        onDragEnd = onDragEnd
                    )

                    HorizontalDivider(color = accentColor.copy(alpha = 0.18f))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when (state.overlayStage) {
                            OverlayStage.CONSENT_PROMPT -> {
                                ConsentStageContent(
                                    callerDisplay = state.callerDisplay,
                                    callDirection = state.callDirection,
                                    onStartProtection = onStartProtection,
                                    onNotNow = onNotNow
                                )
                            }
                            OverlayStage.WAITING_FOR_RECORDING -> {
                                WaitingStageContent(
                                    state = state,
                                    onStopProtection = onStopProtection,
                                    onSelectCandidate = onSelectCandidate
                                )
                            }
                            OverlayStage.PROTECTION_UNAVAILABLE -> {
                                UnavailableStageContent(
                                    errorMessage = state.errorMessage ?: "Unable to connect to the server.",
                                    onRetry = onRetry,
                                    onStopProtection = onStopProtection
                                )
                            }
                            OverlayStage.MONITORING_ACTIVE -> {
                                MonitoringStageContent(
                                    state = state,
                                    displayRisk = displayRisk,
                                    accentColor = accentColor,
                                    voiceWarningsEnabled = voiceWarningsEnabled,
                                    onSpeakText = onSpeakText,
                                    onStopProtection = onStopProtection,
                                    onWithdrawConsent = onWithdrawConsent
                                )
                            }
                            OverlayStage.HIDDEN -> Unit
                        }
                    }
                }
            }
        }
    }
}

private fun RiskHighRedRisk() = RiskLevel.HIGH

@Composable
private fun CollapsedStatusBar(
    state: LiveMonitoringUiState,
    displayRisk: RiskLevel,
    accentColor: Color,
    onExpand: () -> Unit,
    onVerticalDrag: (Float) -> Unit,
    onDragEnd: () -> Unit
) {
    val label = when (state.overlayStage) {
        OverlayStage.CONSENT_PROMPT -> "Protect this call from fraud? · Tap to review"
        OverlayStage.WAITING_FOR_RECORDING -> "Protection Active · Waiting for recording"
        OverlayStage.PROTECTION_UNAVAILABLE -> "Protection Unavailable · Risk Unknown"
        OverlayStage.MONITORING_ACTIVE -> when (displayRisk) {
            RiskLevel.HIGH -> {
                val topInd = state.fraudIndicators.firstOrNull() ?: "Fraud Alert"
                "HIGH RISK · $topInd"
            }
            RiskLevel.MEDIUM -> "Suspicious Conversation · Medium Risk"
            RiskLevel.LOW -> "Protection Active · Low Risk"
            RiskLevel.UNKNOWN -> "Analysing conversation..."
        }
        OverlayStage.HIDDEN -> ""
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp, max = 56.dp)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() },
                    onVerticalDrag = { _, dragAmount -> onVerticalDrag(dragAmount) }
                )
            }
            .clickable(onClick = onExpand)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(accentColor)
            )
            Icon(
                imageVector = if (displayRisk == RiskLevel.HIGH || displayRisk == RiskLevel.MEDIUM) {
                    Icons.Default.Warning
                } else {
                    Icons.Default.Shield
                },
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                fontWeight = if (displayRisk == RiskLevel.HIGH) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Icon(
            imageVector = Icons.Default.ExpandMore,
            contentDescription = "Expand overlay",
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun OverlayHeaderBar(
    state: LiveMonitoringUiState,
    accentColor: Color,
    onCollapse: () -> Unit,
    onVerticalDrag: (Float) -> Unit,
    onDragEnd: () -> Unit
) {
    val headerTitle = when (state.overlayStage) {
        OverlayStage.WAITING_FOR_RECORDING -> "Protection Enabled"
        OverlayStage.PROTECTION_UNAVAILABLE -> "Protection Unavailable"
        else -> "Haryanvi Fraud Guard"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() },
                    onVerticalDrag = { _, dragAmount -> onVerticalDrag(dragAmount) }
                )
            }
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = headerTitle,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Icon(
                imageVector = Icons.Default.DragHandle,
                contentDescription = "Drag vertically",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(16.dp)
            )
        }

        IconButton(
            onClick = onCollapse,
            modifier = Modifier.size(36.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Remove,
                contentDescription = "Minimize overlay",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ConsentStageContent(
    callerDisplay: String,
    callDirection: String,
    onStartProtection: () -> Unit,
    onNotNow: () -> Unit
) {
    Text(
        text = "Protect this call from fraud?",
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        color = MaterialTheme.colorScheme.onSurface
    )
    Text(
        text = "इस कॉल की सुरक्षा चालू करें?",
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        color = BrandPurple
    )
    Text(
        text = "$callDirection ($callerDisplay) · Reads your authorized call recording folder and sends snapshots to your AI backend for real-time fraud detection.",
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = onStartProtection,
            colors = ButtonDefaults.buttonColors(containerColor = BrandPurple),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            modifier = Modifier.weight(1.2f)
        ) {
            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Start Protection", fontSize = 13.sp, maxLines = 1)
        }
        OutlinedButton(
            onClick = onNotNow,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            modifier = Modifier.weight(0.8f)
        ) {
            Text("Not Now", fontSize = 13.sp, maxLines = 1)
        }
    }
}

@Composable
private fun WaitingStageContent(
    state: LiveMonitoringUiState,
    onStopProtection: () -> Unit,
    onSelectCandidate: (RecordingCandidate) -> Unit
) {
    Text(
        text = state.recordingStatus,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        color = MaterialTheme.colorScheme.onSurface
    )
    Text(
        text = "◉ Preparing live fraud analysis · Duration: ${formatTime(state.callDurationSeconds)}",
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    if (state.pendingDisambiguationCandidates.isNotEmpty()) {
        Text(
            text = "Multiple recordings found — tap active call file:",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = RiskMediumAmber
        )
        state.pendingDisambiguationCandidates.take(3).forEach { cand ->
            OutlinedButton(
                onClick = { onSelectCandidate(cand) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("${cand.displayName} (${cand.sizeBytes / 1024} KB)", fontSize = 12.sp, maxLines = 1)
            }
        }
    }

    OutlinedButton(
        onClick = onStopProtection,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Stop Protection", color = RiskHighRed)
    }
}

@Composable
private fun UnavailableStageContent(
    errorMessage: String,
    onRetry: () -> Unit,
    onStopProtection: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = RiskUnknownSlate)
        Column {
            Text(
                text = errorMessage,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Current call risk is unknown.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = onRetry,
            colors = ButtonDefaults.buttonColors(containerColor = BrandPurple),
            modifier = Modifier.weight(1f)
        ) {
            Text("Retry")
        }
        OutlinedButton(
            onClick = onStopProtection,
            modifier = Modifier.weight(1f)
        ) {
            Text("Stop Protection")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonitoringStageContent(
    state: LiveMonitoringUiState,
    displayRisk: RiskLevel,
    accentColor: Color,
    voiceWarningsEnabled: Boolean,
    onSpeakText: (String) -> Unit,
    onStopProtection: () -> Unit,
    onWithdrawConsent: () -> Unit
) {
    var showQuestions by remember { mutableStateOf(false) }
    var showMoreDetails by remember { mutableStateOf(false) }

    // Risk badge + Monitoring status
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val riskLabel = when (displayRisk) {
                RiskLevel.HIGH -> "HIGH RISK — FRAUD ALERT"
                RiskLevel.MEDIUM -> "MEDIUM RISK"
                RiskLevel.LOW -> "LOW RISK"
                RiskLevel.UNKNOWN -> if (state.isAnalysisStale) "RISK UNKNOWN (STALE)" else "ANALYSING (UNKNOWN)"
            }
            Icon(
                imageVector = when (displayRisk) {
                    RiskLevel.HIGH, RiskLevel.MEDIUM -> Icons.Default.Warning
                    RiskLevel.LOW -> Icons.Default.CheckCircle
                    RiskLevel.UNKNOWN -> Icons.Default.Shield
                },
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = riskLabel,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 13.sp,
                color = accentColor
            )
        }
        Text(
            text = "● Monitoring",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (state.recordingAvailable || state.isTestMode) RiskLowGreen else RiskUnknownSlate
        )
    }

    // Actual Audio Activity Bars (only active when real recording bytes grew)
    RealAudioActivityBar(
        activityLevel = state.audioActivityLevel,
        accentColor = accentColor
    )

    // Stage-specific headline / warning
    if (displayRisk == RiskLevel.HIGH) {
        Text(
            text = "⚠ सावधान! धोखाधड़ी हो सकती है।",
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            color = RiskHighRed
        )
        if (state.warningMessage.isNotBlank()) {
            Text(
                text = state.warningMessage,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    } else if (displayRisk == RiskLevel.MEDIUM) {
        Text(
            text = "⚠ ${state.warningMessage.ifBlank { "Suspicious conversation detected." }}",
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
    } else {
        Text(
            text = state.assessmentSummary.ifBlank { "No fraud indicators detected yet." },
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
    }

    // Compact Fraud Indicator Chips
    if (state.fraudIndicators.isNotEmpty() && displayRisk != RiskLevel.LOW) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            state.fraudIndicators.take(4).forEach { indicator ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = accentColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = indicator,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }

    // Suggested safe response in Haryanvi + Speaker TTS button
    if (state.suggestedResponse.isNotBlank() && (displayRisk == RiskLevel.MEDIUM || displayRisk == RiskLevel.HIGH)) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Recommended safe response:",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = state.suggestedResponse,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (voiceWarningsEnabled) {
                    IconButton(
                        onClick = {
                            val toSpeak = if (displayRisk == RiskLevel.HIGH) {
                                "${FraudVoiceAlertManager.DEFAULT_CRITICAL_HARYANVI_ALERT} ${state.suggestedResponse}"
                            } else {
                                state.suggestedResponse
                            }
                            onSpeakText(toSpeak)
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Read warning aloud",
                            tint = accentColor
                        )
                    }
                }
            }
        }
    }

    // Recommended Action (High / Medium)
    if (state.recommendedAction.isNotBlank() && (displayRisk == RiskLevel.HIGH || displayRisk == RiskLevel.MEDIUM)) {
        Text(
            text = "Action: ${state.recommendedAction}",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = accentColor
        )
    }

    // Timing & Telemetry Line
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "Next: ${state.nextAnalysisCountdownSec}s · Last: ${state.lastAnalysisTimeLabel}",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "Duration: ${formatTime(state.callDurationSeconds)}",
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    // Expandable Follow-up Questions
    if (state.suggestedQuestions.isNotEmpty()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { showQuestions = !showQuestions }
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Follow-up Questions (${state.suggestedQuestions.size})",
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = BrandPurple
            )
            Icon(
                imageVector = if (showQuestions) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = BrandPurple,
                modifier = Modifier.size(18.dp)
            )
        }
        if (showQuestions) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                state.suggestedQuestions.forEachIndexed { idx, q ->
                    Text("${idx + 1}. $q", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                }
                if (voiceWarningsEnabled) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        IconButton(
                            onClick = { onSpeakText(state.suggestedQuestions.joinToString(". ")) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = "Speak follow-up questions",
                                tint = BrandPurple,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    // Expandable Details & Privacy Actions
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { showMoreDetails = !showMoreDetails }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (showMoreDetails) "Hide Details" else "View Details",
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Icon(
            imageVector = if (showMoreDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }

    if (showMoreDetails) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Recording: ${state.activeRecordingName ?: "Searching..."} (${state.activeRecordingSizeBytes / 1024} KB)",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (state.haryanviTranscript.isNotBlank()) {
                Text("Haryanvi: ${state.haryanviTranscript}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
            }
            if (state.englishTranslation.isNotBlank()) {
                Text("English: ${state.englishTranslation}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onStopProtection,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Stop Protection", fontSize = 11.sp, color = RiskHighRed)
                }
                TextButton(
                    onClick = onWithdrawConsent,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Withdraw & Delete", fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun RealAudioActivityBar(
    activityLevel: Float,
    accentColor: Color
) {
    val barMultipliers = remember {
        listOf(0.35f, 0.7f, 0.5f, 0.95f, 0.45f, 0.8f, 1.0f, 0.55f, 0.85f, 0.4f, 0.75f, 0.5f, 0.9f, 0.6f)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(16.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        barMultipliers.forEach { factor ->
            val heightFraction = if (activityLevel <= 0.01f) {
                0.2f
            } else {
                (0.25f + activityLevel * factor * 0.75f).coerceIn(0.2f, 1.0f)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height((14f * heightFraction).dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(
                        if (activityLevel > 0.01f) accentColor.copy(alpha = 0.75f)
                        else RiskUnknownSlate.copy(alpha = 0.25f)
                    )
            )
        }
    }
}

private fun formatTime(totalSec: Long): String {
    val mins = totalSec / 60
    val secs = totalSec % 60
    return "%02d:%02d".format(mins, secs)
}

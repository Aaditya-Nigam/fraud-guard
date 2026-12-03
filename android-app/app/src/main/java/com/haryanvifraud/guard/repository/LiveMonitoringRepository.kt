package com.haryanvifraud.guard.repository

import com.haryanvifraud.guard.models.LiveMonitoringUiState
import com.haryanvifraud.guard.models.PostCallReport
import com.haryanvifraud.guard.models.RecordingCandidate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * In-memory reactive state store connecting LiveMonitoringForegroundService with Compose UI.
 */
class LiveMonitoringRepository {

    private val _liveState = MutableStateFlow(LiveMonitoringUiState())
    val liveState: StateFlow<LiveMonitoringUiState> = _liveState.asStateFlow()

    private val _recentReports = MutableStateFlow<List<PostCallReport>>(emptyList())
    val recentReports: StateFlow<List<PostCallReport>> = _recentReports.asStateFlow()

    private val _selectedCandidateOverride = MutableStateFlow<RecordingCandidate?>(null)
    val selectedCandidateOverride: StateFlow<RecordingCandidate?> = _selectedCandidateOverride.asStateFlow()

    fun updateLiveState(transform: (LiveMonitoringUiState) -> LiveMonitoringUiState) {
        _liveState.update(transform)
    }

    fun selectDisambiguatedCandidate(candidate: RecordingCandidate) {
        _selectedCandidateOverride.value = candidate
        _liveState.update {
            it.copy(
                pendingDisambiguationCandidates = emptyList(),
                activeRecordingName = candidate.displayName,
                recordingStatus = "Selected recording: ${candidate.displayName}"
            )
        }
    }

    fun clearCandidateOverride() {
        _selectedCandidateOverride.value = null
    }

    fun addPostCallReport(report: PostCallReport) {
        _recentReports.update { current ->
            listOf(report) + current.take(19)
        }
    }

    fun resetLiveState() {
        _selectedCandidateOverride.value = null
        _liveState.value = LiveMonitoringUiState()
    }
}

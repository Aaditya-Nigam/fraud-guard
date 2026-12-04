package com.haryanvifraud.guard

import com.haryanvifraud.guard.models.CallLifecycleState
import com.haryanvifraud.guard.models.LiveMonitoringUiState
import com.haryanvifraud.guard.models.RiskLevel
import com.haryanvifraud.guard.services.CallConsentStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CallConsentStateMachineTest {

    @Test
    fun `incoming call start protection before answer waits then activates on offhook`() {
        val sm = CallConsentStateMachine()

        val ringAction = sm.onCallEvent(
            state = CallLifecycleState.INCOMING_RINGING,
            direction = "INCOMING",
            callerLabel = "+919876543210",
            floatingOverlayEnabled = true,
            liveMonitoringEnabled = true,
            askBeforeEachCall = true,
            consentGranted = true,
            isMonitoringAlreadyActive = false
        )
        assertTrue(ringAction is CallConsentStateMachine.Action.ShowConsentOverlay)

        // Duplicate ringing callback must not re-prompt
        val dupRing = sm.onCallEvent(
            state = CallLifecycleState.INCOMING_RINGING,
            direction = "INCOMING",
            callerLabel = "+919876543210",
            floatingOverlayEnabled = true,
            liveMonitoringEnabled = true,
            askBeforeEachCall = true,
            consentGranted = true,
            isMonitoringAlreadyActive = false
        )
        assertTrue(dupRing is CallConsentStateMachine.Action.NoOp)

        // User taps Start Protection while still ringing
        val acceptAction = sm.onUserAccepted(CallLifecycleState.INCOMING_RINGING, "INCOMING", "+919876543210")
        assertTrue(acceptAction is CallConsentStateMachine.Action.WaitForCallAnswer)

        // Call is answered -> starts protection immediately
        val activeAction = sm.onCallEvent(
            state = CallLifecycleState.CALL_ACTIVE,
            direction = "INCOMING",
            callerLabel = "+919876543210",
            floatingOverlayEnabled = true,
            liveMonitoringEnabled = true,
            askBeforeEachCall = true,
            consentGranted = true,
            isMonitoringAlreadyActive = false
        )
        assertTrue(activeAction is CallConsentStateMachine.Action.StartProtectionNow)

        // Call disconnects -> stops and hides overlay
        val endAction = sm.onCallEvent(
            state = CallLifecycleState.DISCONNECTED,
            direction = "INCOMING",
            callerLabel = "+919876543210",
            floatingOverlayEnabled = true,
            liveMonitoringEnabled = true,
            askBeforeEachCall = true,
            consentGranted = true,
            isMonitoringAlreadyActive = true
        )
        assertTrue(endAction is CallConsentStateMachine.Action.StopProtectionAndHideOverlay)
    }

    @Test
    fun `not now dismisses for current call only and resets for next consecutive call`() {
        val sm = CallConsentStateMachine()

        assertTrue(
            sm.onCallEvent(
                CallLifecycleState.INCOMING_RINGING, "INCOMING", "Caller 1",
                floatingOverlayEnabled = true, liveMonitoringEnabled = true,
                askBeforeEachCall = true, consentGranted = true, isMonitoringAlreadyActive = false
            ) is CallConsentStateMachine.Action.ShowConsentOverlay
        )

        sm.onUserDismissed()

        // Answering the same call does NOT re-ask consent
        assertTrue(
            sm.onCallEvent(
                CallLifecycleState.CALL_ACTIVE, "INCOMING", "Caller 1",
                floatingOverlayEnabled = true, liveMonitoringEnabled = true,
                askBeforeEachCall = true, consentGranted = true, isMonitoringAlreadyActive = false
            ) is CallConsentStateMachine.Action.NoOp
        )

        // Call ends
        assertTrue(
            sm.onCallEvent(
                CallLifecycleState.DISCONNECTED, "INCOMING", "Caller 1",
                floatingOverlayEnabled = true, liveMonitoringEnabled = true,
                askBeforeEachCall = true, consentGranted = true, isMonitoringAlreadyActive = false
            ) is CallConsentStateMachine.Action.HideOverlayOnly
        )

        // Next consecutive call prompts again
        assertTrue(
            sm.onCallEvent(
                CallLifecycleState.INCOMING_RINGING, "INCOMING", "Caller 2",
                floatingOverlayEnabled = true, liveMonitoringEnabled = true,
                askBeforeEachCall = true, consentGranted = true, isMonitoringAlreadyActive = false
            ) is CallConsentStateMachine.Action.ShowConsentOverlay
        )
    }

    @Test
    fun `declined or missed incoming call hides overlay immediately`() {
        val sm = CallConsentStateMachine()

        sm.onCallEvent(
            CallLifecycleState.INCOMING_RINGING, "INCOMING", "Caller",
            floatingOverlayEnabled = true, liveMonitoringEnabled = true,
            askBeforeEachCall = true, consentGranted = true, isMonitoringAlreadyActive = false
        )

        val missed = sm.onCallEvent(
            CallLifecycleState.DISCONNECTED, "INCOMING", "Caller",
            floatingOverlayEnabled = true, liveMonitoringEnabled = true,
            askBeforeEachCall = true, consentGranted = true, isMonitoringAlreadyActive = false
        )
        assertTrue(missed is CallConsentStateMachine.Action.HideOverlayOnly)
    }

    @Test
    fun `outgoing call prompts when active if askBeforeEachCall enabled or starts directly otherwise`() {
        val smAsk = CallConsentStateMachine()
        assertTrue(
            smAsk.onCallEvent(
                CallLifecycleState.OUTGOING_DIALING, "OUTGOING", "Number",
                floatingOverlayEnabled = true, liveMonitoringEnabled = true,
                askBeforeEachCall = true, consentGranted = true, isMonitoringAlreadyActive = false
            ) is CallConsentStateMachine.Action.NoOp
        )
        assertTrue(
            smAsk.onCallEvent(
                CallLifecycleState.CALL_ACTIVE, "OUTGOING", "Number",
                floatingOverlayEnabled = true, liveMonitoringEnabled = true,
                askBeforeEachCall = true, consentGranted = true, isMonitoringAlreadyActive = false
            ) is CallConsentStateMachine.Action.ShowConsentOverlay
        )

        val smAuto = CallConsentStateMachine()
        assertTrue(
            smAuto.onCallEvent(
                CallLifecycleState.CALL_ACTIVE, "OUTGOING", "Number",
                floatingOverlayEnabled = true, liveMonitoringEnabled = true,
                askBeforeEachCall = false, consentGranted = true, isMonitoringAlreadyActive = false
            ) is CallConsentStateMachine.Action.StartProtectionNow
        )
    }

    @Test
    fun `displayRiskLevel never reports LOW when unavailable pending or stale`() {
        val baseLow = LiveMonitoringUiState(
            currentRiskLevel = RiskLevel.LOW,
            recordingAvailable = true,
            hasCompletedFirstAnalysis = true,
            errorMessage = null,
            isAnalysisStale = false
        )
        assertEquals(RiskLevel.LOW, baseLow.displayRiskLevel)
        assertEquals(RiskLevel.UNKNOWN, baseLow.copy(recordingAvailable = false).displayRiskLevel)
        assertEquals(RiskLevel.UNKNOWN, baseLow.copy(hasCompletedFirstAnalysis = false).displayRiskLevel)
        assertEquals(RiskLevel.UNKNOWN, baseLow.copy(errorMessage = "Offline").displayRiskLevel)
        assertEquals(RiskLevel.UNKNOWN, baseLow.copy(isAnalysisStale = true).displayRiskLevel)
    }
}

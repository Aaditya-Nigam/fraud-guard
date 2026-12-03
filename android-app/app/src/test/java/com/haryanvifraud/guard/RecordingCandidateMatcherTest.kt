package com.haryanvifraud.guard

import com.haryanvifraud.guard.models.RecordingCandidate
import com.haryanvifraud.guard.recording.DiscoveryResult
import com.haryanvifraud.guard.recording.RecordingCandidateMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingCandidateMatcherTest {

    @Test
    fun `ignores historical files and locks onto single growing file`() {
        val callStart = 1_000_000L
        val matcher = RecordingCandidateMatcher(callStartTimeMs = callStart)

        val historical = RecordingCandidate(
            uriString = "content://old.wav",
            displayName = "old_call.wav",
            sizeBytes = 500_000L,
            lastModifiedMs = callStart - 120_000L,
            mimeType = "audio/wav"
        )
        val currentPoll1 = RecordingCandidate(
            uriString = "content://new.wav",
            displayName = "call_123.wav",
            sizeBytes = 4096L,
            lastModifiedMs = callStart + 1000L,
            mimeType = "audio/wav"
        )

        val first = matcher.evaluate(listOf(historical, currentPoll1))
        assertTrue(first is DiscoveryResult.Waiting)

        // Second poll shows growth only on new.wav
        val currentPoll2 = currentPoll1.copy(sizeBytes = 20480L, lastModifiedMs = callStart + 3000L)
        val second = matcher.evaluate(listOf(historical, currentPoll2))
        assertTrue(second is DiscoveryResult.GrowingLocked)
        assertEquals("content://new.wav", (second as DiscoveryResult.GrowingLocked).candidate.uriString)
    }

    @Test
    fun `requires user disambiguation when two newly created files both grow`() {
        val callStart = 1_000_000L
        val matcher = RecordingCandidateMatcher(callStartTimeMs = callStart)

        val c1 = RecordingCandidate("content://a.wav", "a.wav", 1024L, callStart + 500L, "audio/wav")
        val c2 = RecordingCandidate("content://b.wav", "b.wav", 1024L, callStart + 600L, "audio/wav")

        matcher.evaluate(listOf(c1, c2))
        val second = matcher.evaluate(
            listOf(c1.copy(sizeBytes = 4096L), c2.copy(sizeBytes = 8192L))
        )
        assertTrue(second is DiscoveryResult.NeedsUserSelection)
        assertEquals(2, (second as DiscoveryResult.NeedsUserSelection).candidates.size)
    }

    @Test
    fun `stays locked onto selected recording even if another file appears later`() {
        val callStart = 1_000_000L
        val matcher = RecordingCandidateMatcher(callStartTimeMs = callStart)
        matcher.lockCandidate("content://locked.wav")

        val locked = RecordingCandidate("content://locked.wav", "locked.wav", 12000L, callStart + 2000L, "audio/wav")
        val newer = RecordingCandidate("content://other.wav", "other.wav", 50000L, callStart + 5000L, "audio/wav")

        val res = matcher.evaluate(listOf(locked, newer))
        assertTrue(res is DiscoveryResult.GrowingLocked)
        assertEquals("content://locked.wav", (res as DiscoveryResult.GrowingLocked).candidate.uriString)
    }
}

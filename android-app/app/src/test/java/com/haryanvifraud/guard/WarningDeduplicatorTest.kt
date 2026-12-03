package com.haryanvifraud.guard

import com.haryanvifraud.guard.models.RiskLevel
import com.haryanvifraud.guard.notifications.WarningDeduplicator
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WarningDeduplicatorTest {

    @Test
    fun `suppresses duplicate warnings and notifies on escalation or new indicator`() {
        val dedup = WarningDeduplicator()

        // UNKNOWN / LOW never notify
        assertFalse(dedup.shouldNotify(RiskLevel.UNKNOWN, "", emptyList(), false))
        assertFalse(dedup.shouldNotify(RiskLevel.LOW, "", emptyList(), false))

        // Escalation to MEDIUM notifies
        assertTrue(
            dedup.shouldNotify(
                RiskLevel.MEDIUM,
                "Caller creating urgency",
                listOf("Artificial urgency"),
                true
            )
        )

        // Same MEDIUM warning suppressed
        assertFalse(
            dedup.shouldNotify(
                RiskLevel.MEDIUM,
                "Caller creating urgency",
                listOf("Artificial urgency"),
                true
            )
        )

        // Escalation to HIGH notifies
        assertTrue(
            dedup.shouldNotify(
                RiskLevel.HIGH,
                "Do not share your OTP.",
                listOf("Artificial urgency", "OTP solicitation"),
                true
            )
        )

        // Same HIGH warning suppressed
        assertFalse(
            dedup.shouldNotify(
                RiskLevel.HIGH,
                "Do not share your OTP.",
                listOf("Artificial urgency", "OTP solicitation"),
                false
            )
        )
    }
}

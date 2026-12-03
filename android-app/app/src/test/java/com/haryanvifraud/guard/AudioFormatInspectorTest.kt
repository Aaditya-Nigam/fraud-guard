package com.haryanvifraud.guard

import com.haryanvifraud.guard.recording.AudioFormatInspector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFormatInspectorTest {

    @Test
    fun `valid wav header passes validation`() {
        val wav = "RIFF".toByteArray() + byteArrayOf(36, 0, 0, 0) + "WAVE".toByteArray() + ByteArray(32)
        val res = AudioFormatInspector.inspectHeaderBytes(wav, 44L, "call_01.wav")
        assertTrue(res.isValidContainer)
        assertTrue(res.isDecodable)
        assertEquals("wav", res.detectedFormat)
    }

    @Test
    fun `valid amr stream passes validation`() {
        val amr = "#!AMR\n".toByteArray() + ByteArray(32)
        val res = AudioFormatInspector.inspectHeaderBytes(amr, 38L, "call_01.amr")
        assertTrue(res.isValidContainer)
        assertTrue(res.isDecodable)
        assertEquals("amr", res.detectedFormat)
    }

    @Test
    fun `unfinalized m4a without moov or moof reports limitation clearly`() {
        val m4aHeader = byteArrayOf(0, 0, 0, 0x18) + "ftyp".toByteArray() + "M4A ".toByteArray() + ByteArray(20)
        val res = AudioFormatInspector.inspectHeaderBytes(
            sampleBytes = m4aHeader,
            totalSizeBytes = 4096L,
            fileName = "call_01.m4a",
            hasMoovOrMoofAtom = false
        )
        assertFalse(res.isValidContainer)
        assertFalse(res.isDecodable)
        assertEquals("m4a", res.detectedFormat)
        assertTrue(res.diagnosticMessage.contains("moov"))
    }

    @Test
    fun `empty snapshot is rejected`() {
        val res = AudioFormatInspector.inspectHeaderBytes(ByteArray(0), 0L, "empty.wav")
        assertFalse(res.isValidContainer)
        assertFalse(res.isDecodable)
    }
}

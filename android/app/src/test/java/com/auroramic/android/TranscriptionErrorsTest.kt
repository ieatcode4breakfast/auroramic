package com.auroramic.android

import org.junit.Assert.assertEquals
import org.junit.Test

class TranscriptionErrorsTest {

    @Test
    fun `auth failures map to API key rejected`() {
        assertEquals("API key rejected", TranscriptionErrors.forStatus(401))
        assertEquals("API key rejected", TranscriptionErrors.forStatus(403))
    }

    @Test
    fun `payload too large maps to audio too long`() {
        assertEquals("Audio too long", TranscriptionErrors.forStatus(413))
    }

    @Test
    fun `rate limiting maps to rate limited`() {
        assertEquals("Rate limited", TranscriptionErrors.forStatus(429))
    }

    @Test
    fun `other client errors keep the status code`() {
        assertEquals("API error (400)", TranscriptionErrors.forStatus(400))
        assertEquals("API error (418)", TranscriptionErrors.forStatus(418))
        assertEquals("API error (499)", TranscriptionErrors.forStatus(499))
    }

    @Test
    fun `server failures map to service error`() {
        assertEquals("Service error", TranscriptionErrors.forStatus(500))
        assertEquals("Service error", TranscriptionErrors.forStatus(503))
    }
}

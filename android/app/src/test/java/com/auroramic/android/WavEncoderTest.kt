package com.auroramic.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavEncoderTest {

    @Test
    fun `one second of pcm produces the exact 44 byte header`() {
        val pcm = ByteArray(WavEncoder.SAMPLE_RATE * 2)
        val wav = requireNotNull(WavEncoder.pcmToWav(pcm))

        assertEquals(WavEncoder.HEADER_BYTES + pcm.size, wav.size)
        assertEquals("RIFF", ascii(wav, 0, 4))
        assertEquals(36 + pcm.size, buffer(wav).getInt(4))
        assertEquals("WAVE", ascii(wav, 8, 4))
        assertEquals("fmt ", ascii(wav, 12, 4))
        assertEquals(16, buffer(wav).getInt(16))
        assertEquals(1.toShort(), buffer(wav).getShort(20)) // PCM
        assertEquals(1.toShort(), buffer(wav).getShort(22)) // mono
        assertEquals(16000, buffer(wav).getInt(24)) // sample rate
        assertEquals(32000, buffer(wav).getInt(28)) // byte rate
        assertEquals(2.toShort(), buffer(wav).getShort(32)) // block align
        assertEquals(16.toShort(), buffer(wav).getShort(34)) // bits per sample
        assertEquals("data", ascii(wav, 36, 4))
        assertEquals(pcm.size, buffer(wav).getInt(40))
    }

    @Test
    fun `100 ms clip is discarded before upload`() {
        val pcm = ByteArray((WavEncoder.SAMPLE_RATE * 2) / 10)
        assertNull(WavEncoder.pcmToWav(pcm))
    }

    @Test
    fun `empty pcm is discarded`() {
        assertNull(WavEncoder.pcmToWav(ByteArray(0)))
    }

    @Test
    fun `clip exactly at the minimum duration is kept`() {
        val pcm = ByteArray((WavEncoder.SAMPLE_RATE * 0.15).toInt() * 2)
        val wav = requireNotNull(WavEncoder.pcmToWav(pcm))
        assertEquals(WavEncoder.HEADER_BYTES + pcm.size, wav.size)
    }

    @Test
    fun `partial trailing frame is dropped from the data chunk`() {
        val pcm = ByteArray(WavEncoder.SAMPLE_RATE * 2 + 1)
        val wav = requireNotNull(WavEncoder.pcmToWav(pcm))
        assertEquals(WavEncoder.HEADER_BYTES + WavEncoder.SAMPLE_RATE * 2, wav.size)
        assertEquals(WavEncoder.SAMPLE_RATE * 2, buffer(wav).getInt(40))
    }

    private fun buffer(bytes: ByteArray): ByteBuffer =
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

    private fun ascii(bytes: ByteArray, offset: Int, length: Int): String =
        String(bytes, offset, length, Charsets.US_ASCII)
}

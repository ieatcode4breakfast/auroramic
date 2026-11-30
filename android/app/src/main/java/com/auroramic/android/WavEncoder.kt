package com.auroramic.android

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Builds the canonical 44-byte-header mono 16-bit WAV payload Groq expects. */
object WavEncoder {
    const val SAMPLE_RATE = 16000
    const val CHANNELS = 1
    const val BITS_PER_SAMPLE = 16
    const val HEADER_BYTES = 44
    const val MAX_SECONDS = 60

    private const val MIN_DURATION_SECONDS = 0.15

    /**
     * Wraps raw little-endian PCM in a RIFF/WAVE container.
     * Returns null for empty audio or clips shorter than 0.15 s (never uploaded).
     */
    fun pcmToWav(
        pcm: ByteArray,
        sampleRate: Int = SAMPLE_RATE,
        channels: Int = CHANNELS,
        bitsPerSample: Int = BITS_PER_SAMPLE,
    ): ByteArray? {
        val bytesPerSample = bitsPerSample / 8
        val blockAlign = channels * bytesPerSample
        if (pcm.isEmpty() || sampleRate <= 0 || channels <= 0 || blockAlign <= 0) return null

        val frames = pcm.size / blockAlign
        if (frames <= 0) return null
        if (frames.toDouble() / sampleRate < MIN_DURATION_SECONDS) return null

        val dataSize = frames * blockAlign
        val byteRate = sampleRate * blockAlign
        val out = ByteBuffer.allocate(HEADER_BYTES + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        out.put(ASCII_RIFF)
        out.putInt(36 + dataSize)
        out.put(ASCII_WAVE)
        out.put(ASCII_FMT)
        out.putInt(16)
        out.putShort(1) // WAVE_FORMAT_PCM
        out.putShort(channels.toShort())
        out.putInt(sampleRate)
        out.putInt(byteRate)
        out.putShort(blockAlign.toShort())
        out.putShort(bitsPerSample.toShort())
        out.put(ASCII_DATA)
        out.putInt(dataSize)
        out.put(pcm, 0, dataSize)
        return out.array()
    }

    private val ASCII_RIFF = "RIFF".toByteArray(Charsets.US_ASCII)
    private val ASCII_WAVE = "WAVE".toByteArray(Charsets.US_ASCII)
    private val ASCII_FMT = "fmt ".toByteArray(Charsets.US_ASCII)
    private val ASCII_DATA = "data".toByteArray(Charsets.US_ASCII)
}

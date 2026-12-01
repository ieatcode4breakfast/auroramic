package com.auroramic.android

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * In-memory 16 kHz mono PCM16 capture with the desktop RMS calibration.
 * Callers must hold RECORD_AUDIO before [start]; the service enforces that.
 */
object AudioCapture {
    private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
    private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
    private const val MAX_FRAMES = 60 * WavEncoder.SAMPLE_RATE
    private const val CHUNK_FRAMES = WavEncoder.SAMPLE_RATE / 10
    private const val BYTES_PER_SAMPLE = 2

    private val lock = Any()
    private var pcm = ByteArray(MAX_FRAMES * BYTES_PER_SAMPLE)
    private var pcmLength = 0
    private var record: AudioRecord? = null
    private var worker: Thread? = null

    @Volatile
    private var recording = false

    @Volatile
    private var level = 0f

    @Volatile
    var failure: String? = null
        private set

    val isRecording: Boolean get() = recording
    val currentLevel: Float get() = if (recording) level else 0f

    @SuppressLint("MissingPermission") // verified by RecorderService and DictationController
    fun start(): Boolean {
        synchronized(lock) {
            if (recording) return true
            pcmLength = 0
            level = 0f
            failure = null

            val minBuffer = AudioRecord.getMinBufferSize(
                WavEncoder.SAMPLE_RATE,
                CHANNEL_CONFIG,
                AUDIO_FORMAT,
            )
            if (minBuffer <= 0) {
                failure = "Mic unavailable"
                return false
            }
            val bufferBytes = maxOf(minBuffer, CHUNK_FRAMES * BYTES_PER_SAMPLE * 4)
            val recorder = try {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    WavEncoder.SAMPLE_RATE,
                    CHANNEL_CONFIG,
                    AUDIO_FORMAT,
                    bufferBytes,
                )
            } catch (t: Throwable) {
                failure = "Mic unavailable"
                return false
            }
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                failure = "Mic unavailable"
                return false
            }
            try {
                recorder.startRecording()
            } catch (e: SecurityException) {
                recorder.release()
                failure = "Mic permission needed"
                return false
            } catch (t: Throwable) {
                recorder.release()
                failure = "Mic unavailable"
                return false
            }

            record = recorder
            recording = true
            val thread = Thread({ captureLoop(recorder) }, "aurorawhisper-capture").apply {
                isDaemon = true
            }
            worker = thread
            thread.start()
            return true
        }
    }

    /** Stops capture and returns the raw PCM collected so far (may be empty). */
    fun stop(): ByteArray {
        var recorder: AudioRecord? = null
        var thread: Thread? = null
        synchronized(lock) {
            recorder = record
            thread = worker
            recording = false
        }

        try {
            recorder?.stop()
        } catch (t: Throwable) {
            // Not started or already released; nothing to do.
        }
        if (thread != null && thread !== Thread.currentThread()) {
            try {
                thread.join(1500)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }

        synchronized(lock) {
            try {
                recorder?.release()
            } catch (t: Throwable) {
                // Ignore release races.
            }
            record = null
            worker = null
            level = 0f
            val data = pcm.copyOf(pcmLength)
            pcmLength = 0
            return data
        }
    }

    /** Discards the captured audio (X cancel). */
    fun cancel() {
        stop()
    }

    private fun captureLoop(recorder: AudioRecord) {
        val samples = ShortArray(CHUNK_FRAMES)
        try {
            while (recording) {
                val read = recorder.read(samples, 0, samples.size)
                if (read <= 0) {
                    if (!recording) break
                    Thread.sleep(10)
                    continue
                }
                val chunkLevel = computeLevel(samples, read)
                synchronized(lock) {
                    if (!recording) break
                    val framesLeft = MAX_FRAMES - pcmLength / BYTES_PER_SAMPLE
                    val count = minOf(read, framesLeft)
                    for (i in 0 until count) {
                        val value = samples[i].toInt()
                        pcm[pcmLength++] = (value and 0xFF).toByte()
                        pcm[pcmLength++] = ((value shr 8) and 0xFF).toByte()
                    }
                    val alpha = if (chunkLevel > level) 0.45f else 0.22f
                    level = (alpha * chunkLevel + (1f - alpha) * level).coerceIn(0f, 1f)
                    if (pcmLength / BYTES_PER_SAMPLE >= MAX_FRAMES) recording = false
                }
            }
        } catch (t: Throwable) {
            failure = "Mic unavailable"
        }
    }

    private fun computeLevel(samples: ShortArray, count: Int): Float {
        if (count <= 0) return 0f
        var sum = 0.0
        for (i in 0 until count) {
            val value = samples[i] / 32768.0
            sum += value * value
        }
        val rms = sqrt(sum / count)
        if (rms <= 0.002) return 0f
        return (rms * 5.0).pow(0.75).coerceIn(0.0, 1.0).toFloat()
    }
}

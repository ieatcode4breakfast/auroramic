package com.auroramic.android

import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit

/** HTTP failure -> short toast message, identical to transcriber._http_error_user_message. */
object TranscriptionErrors {
    fun forStatus(status: Int): String = when {
        status == 401 || status == 403 -> "API key rejected"
        status == 413 -> "Audio too long"
        status == 429 -> "Rate limited"
        status in 400..499 -> "API error ($status)"
        else -> "Service error"
    }
}

class TranscriptionException(val userMessage: String, detail: String) : Exception(detail)

/** Groq Whisper client (openai-compatible transcription endpoint). */
class Transcriber {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    fun transcribe(wav: ByteArray, apiKey: String): String {
        if (wav.isEmpty()) return ""

        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", "speech.wav", wav.toRequestBody(WAV_MEDIA_TYPE))
            .addFormDataPart("model", MODEL)
            .addFormDataPart("response_format", "json")
            .addFormDataPart("temperature", "0.0")
            .build()

        val request = Request.Builder()
            .url(API_URL)
            .header("Authorization", "Bearer $apiKey")
            .post(body)
            .build()

        val response = try {
            client.newCall(request).execute()
        } catch (e: InterruptedIOException) {
            // SocketTimeoutException and OkHttp's callTimeout both land here.
            throw TranscriptionException("Request timed out", "request timed out")
        } catch (e: IOException) {
            throw TranscriptionException("Network error", e.message ?: "network error")
        }

        response.use { resp ->
            if (!resp.isSuccessful) {
                // Never log the request headers: they carry the API key.
                Log.w(TAG, "Transcription failed with HTTP ${resp.code}")
                throw TranscriptionException(
                    TranscriptionErrors.forStatus(resp.code),
                    "HTTP ${resp.code}",
                )
            }
            val payload = try {
                resp.body?.string().orEmpty()
            } catch (e: IOException) {
                throw TranscriptionException("Network error", "response read failed")
            }
            val text = try {
                JSONObject(payload).optString("text", "")
            } catch (e: Exception) {
                throw TranscriptionException("Invalid API response", "invalid json")
            }
            return text.trim()
        }
    }

    private companion object {
        const val TAG = "AuroraMic"
        const val API_URL = "https://api.groq.com/openai/v1/audio/transcriptions"
        const val MODEL = "whisper-large-v3-turbo"
        const val TIMEOUT_SECONDS = 30L
        val WAV_MEDIA_TYPE = "audio/wav".toMediaType()
    }
}

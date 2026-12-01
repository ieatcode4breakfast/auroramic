package com.auroramic.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Single dictation state machine, mirroring main.py's flow:
 * start/stop/cancel/send-enter, the pending-enter queue, and a record-generation
 * counter so a cancelled clip can never be typed after the fact.
 */
object DictationController {

    enum class State { IDLE, RECORDING, TRANSCRIBING, SUCCESS, ERROR }

    sealed interface InsertResult {
        data object Ok : InsertResult
        data class Failed(val message: String) : InsertResult
    }

    /** Implemented by AuroraAccessibilityService. */
    interface Target {
        /** Snapshot the focused editable field as this session's insertion target. */
        fun beginSession()
        fun endSession()
        suspend fun insertText(text: String, suppressTrailingSpace: Boolean = false): InsertResult
        suspend fun sendEnter(): Boolean
    }

    /** Implemented by the floating overlay. */
    interface OverlaySink {
        fun render(state: State, message: String)
    }

    private const val TAG = "AuroraWhisper"
    private const val NO_KEY_MESSAGE = "No API key — open app"
    private const val SUCCESS_MS = PillSpec.SUCCESS_DURATION_MS
    private const val ERROR_MS = PillSpec.ERROR_DURATION_MS

    @Volatile
    var state: State = State.IDLE
        private set

    /** Notified after every state render so the service can re-evaluate visibility. */
    var onStateChanged: (() -> Unit)? = null

    private var generation = 0
    private var stateToken = 0
    private var pendingEnterOnFinish = false
    private var appContext: Context? = null
    private var overlay: OverlaySink? = null
    private var target: Target? = null
    private var autoStopJob: Job? = null
    private var autoResetJob: Job? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun attach(context: Context, overlaySink: OverlaySink, dictationTarget: Target) {
        appContext = context.applicationContext
        overlay = overlaySink
        target = dictationTarget
    }

    fun detach() {
        autoStopJob?.cancel()
        autoResetJob?.cancel()
        autoStopJob = null
        autoResetJob = null
        generation++
        pendingEnterOnFinish = false
        if (AudioCapture.isRecording) {
            // Never block the main thread on the AudioRecord teardown.
            Thread({ AudioCapture.cancel() }, "aurorawhisper-detach").start()
        }
        appContext?.let { RecorderService.stop(it) }
        target?.endSession()
        scope.coroutineContext.cancelChildren()
        overlay = null
        target = null
        onStateChanged = null
        appContext = null
        state = State.IDLE
    }

    // -- Gestures -------------------------------------------------------------

    fun onMicTap() {
        if (appContext == null) return
        when (state) {
            State.IDLE -> startRecording()
            State.RECORDING -> stopRecording(pressEnter = false)
            State.ERROR -> dismiss()
            else -> Unit
        }
    }

    fun onSendTap() {
        if (appContext == null) return
        when (state) {
            State.IDLE -> sendEnterNow()
            State.RECORDING -> stopRecording(pressEnter = true)
            State.TRANSCRIBING -> pendingEnterOnFinish = true
            State.ERROR -> dismiss()
            State.SUCCESS -> sendEnterNow()
        }
    }

    fun onCancelTap() {
        val context = appContext ?: return
        if (state != State.RECORDING) return
        generation++
        pendingEnterOnFinish = false
        autoStopJob?.cancel()
        autoStopJob = null
        updateState(State.IDLE)
        target?.endSession()
        scope.launch {
            withContext(Dispatchers.IO) { AudioCapture.cancel() }
            RecorderService.stop(context)
        }
    }

    fun dismiss() {
        if (state == State.ERROR) updateState(State.IDLE)
    }

    /** Cancels any in-flight recording, transcription, or toast when AuroraWhisper is toggled off. */
    fun pauseAll() {
        val context = appContext
        generation++
        pendingEnterOnFinish = false
        autoStopJob?.cancel()
        autoStopJob = null
        autoResetJob?.cancel()
        autoResetJob = null
        if (state != State.IDLE) {
            updateState(State.IDLE)
        }
        target?.endSession()
        if (AudioCapture.isRecording) {
            scope.launch {
                withContext(Dispatchers.IO) { AudioCapture.cancel() }
                context?.let { RecorderService.stop(it) }
            }
        } else {
            context?.let { RecorderService.stop(it) }
        }
    }

    /** Called by RecorderService when the mic could not be opened. */
    fun onCaptureFailed(reason: String) {
        Log.w(TAG, "Capture failed: $reason")
        autoStopJob?.cancel()
        autoStopJob = null
        pendingEnterOnFinish = false
        if (state == State.RECORDING) updateState(State.ERROR, reason)
        appContext?.let { RecorderService.stop(it) }
        target?.endSession()
    }

    // -- Recording ------------------------------------------------------------

    private fun startRecording() {
        val context = appContext ?: return
        if (Prefs.apiKey(context) == null) {
            updateState(State.ERROR, NO_KEY_MESSAGE)
            return
        }
        if (
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            updateState(State.ERROR, "Mic permission needed")
            return
        }

        generation++
        val activeGeneration = generation
        pendingEnterOnFinish = false
        target?.beginSession()
        updateState(State.RECORDING)

        if (!RecorderService.start(context)) {
            updateState(State.ERROR, "Mic unavailable")
            target?.endSession()
            return
        }

        autoStopJob?.cancel()
        autoStopJob = scope.launch {
            delay(PillSpec.MAX_RECORD_SECONDS * 1000L)
            if (activeGeneration == generation && state == State.RECORDING) {
                stopRecording(pressEnter = false)
            }
        }
    }

    private fun stopRecording(pressEnter: Boolean) {
        val context = appContext ?: return
        if (state != State.RECORDING) {
            if (pressEnter && state == State.TRANSCRIBING) pendingEnterOnFinish = true
            return
        }

        val activeGeneration = generation
        autoStopJob?.cancel()
        autoStopJob = null
        pendingEnterOnFinish = pressEnter
        updateState(State.TRANSCRIBING)

        scope.launch {
            val pcm = withContext(Dispatchers.IO) { AudioCapture.stop() }
            RecorderService.stop(context)
            if (activeGeneration != generation) return@launch

            val wav = WavEncoder.pcmToWav(pcm)
            if (wav == null) {
                finishWithoutTyping(State.IDLE)
                return@launch
            }

            val key = Prefs.apiKey(context)
            if (key == null) {
                finishWithoutTyping(State.ERROR, NO_KEY_MESSAGE)
                return@launch
            }

            val text = try {
                withContext(Dispatchers.IO) { Transcriber().transcribe(wav, key) }
            } catch (e: TranscriptionException) {
                finishWithError(e.userMessage)
                return@launch
            } catch (e: Exception) {
                Log.w(TAG, "Transcription failed: ${e.javaClass.simpleName}")
                finishWithError("Transcription failed")
                return@launch
            }

            if (activeGeneration != generation) return@launch

            if (text.isBlank()) {
                finishWithoutTyping(State.IDLE)
                return@launch
            }

            val dictationTarget = target
            if (dictationTarget == null) {
                finishWithError("Typing failed")
                return@launch
            }

            when (val result = dictationTarget.insertText(text, suppressTrailingSpace = pendingEnterOnFinish)) {
                is InsertResult.Failed -> {
                    finishWithError(result.message)
                    return@launch
                }
                InsertResult.Ok -> Unit
            }

            // Send taps that arrived while transcribing are replayed after typing.
            var enter = pendingEnterOnFinish
            pendingEnterOnFinish = false
            while (enter) {
                if (!dictationTarget.sendEnter()) {
                    finishWithError("Enter not supported")
                    return@launch
                }
                enter = pendingEnterOnFinish
                pendingEnterOnFinish = false
            }

            dictationTarget.endSession()
            updateState(State.SUCCESS)
        }
    }

    /** Test hook (called only by the debug-build DebugHookReceiver). */
    internal suspend fun debugInsert(text: String): String {
        val dictationTarget = target ?: return "no accessibility service"
        dictationTarget.beginSession()
        val result = dictationTarget.insertText(text)
        dictationTarget.endSession()
        return result.toString()
    }

    /** Test hook (called only by the debug-build DebugHookReceiver). */
    internal suspend fun debugEnter(): String {
        val dictationTarget = target ?: return "no accessibility service"
        return "enter=${dictationTarget.sendEnter()}"
    }

    /** Runs a debug hook on the controller's main-thread scope. */
    internal fun launchDebug(block: suspend () -> Unit) {
        scope.launch { block() }
    }

    private fun sendEnterNow() {
        val dictationTarget = target ?: return
        scope.launch {
            if (!dictationTarget.sendEnter() && state != State.RECORDING && state != State.TRANSCRIBING) {
                updateState(State.ERROR, "Enter not supported")
            }
        }
    }

    private fun finishWithError(userMessage: String) {
        if (state != State.TRANSCRIBING) return
        finishWithoutTyping(State.ERROR, userMessage)
    }

    private fun finishWithoutTyping(next: State, nextMessage: String = "") {
        pendingEnterOnFinish = false
        target?.endSession()
        if (state == State.TRANSCRIBING) updateState(next, nextMessage)
    }

    // -- State ----------------------------------------------------------------

    private fun updateState(next: State, stateMessage: String = "") {
        stateToken++
        val token = stateToken
        state = next

        overlay?.render(next, stateMessage)
        onStateChanged?.invoke()

        autoResetJob?.cancel()
        autoResetJob = null
        val resetDelay = when (next) {
            State.SUCCESS -> SUCCESS_MS
            State.ERROR -> ERROR_MS
            else -> null
        }
        if (resetDelay != null) {
            autoResetJob = scope.launch {
                delay(resetDelay)
                if (token == stateToken) {
                    autoResetJob = null
                    updateState(State.IDLE)
                }
            }
        }
    }
}

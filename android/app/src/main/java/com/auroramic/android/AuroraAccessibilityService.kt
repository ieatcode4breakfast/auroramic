package com.auroramic.android

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.delay

/**
 * Detects focused text fields, shows the floating pill, and inserts transcripts
 * into the focused field. This replaces the desktop Win32 SendInput typer.
 */
class AuroraAccessibilityService : AccessibilityService(), DictationController.Target {

    private val handler = Handler(Looper.getMainLooper())
    private var overlay: OverlayWindow? = null
    private var lastEditable: AccessibilityNodeInfo? = null
    private var sessionTarget: AccessibilityNodeInfo? = null
    private var inputActive = false

    private val evaluateRunnable = Runnable { evaluateVisibility() }
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Prefs.KEY_ENABLED) {
            handler.post { onMasterEnabledChanged(Prefs.isEnabled(this)) }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        overlay?.destroy()
        val window = OverlayWindow(this)
        overlay = window
        DictationController.attach(this, window, this)
        DictationController.onStateChanged = { scheduleEvaluate() }
        Prefs.registerListener(this, prefsListener)
        scheduleEvaluate()
    }

    // -- Visibility rule ------------------------------------------------------

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!Prefs.isEnabled(this)) return
        val type = event?.eventType ?: return
        if (
            type == AccessibilityEvent.TYPE_VIEW_FOCUSED ||
            type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            type == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
            type == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED
        ) {
            rememberFocusedEditable()
            scheduleEvaluate()
        }
    }

    override fun onInterrupt() = Unit

    private fun scheduleEvaluate() {
        handler.removeCallbacks(evaluateRunnable)
        handler.postDelayed(evaluateRunnable, EVALUATE_DEBOUNCE_MS)
    }

    private fun onMasterEnabledChanged(enabled: Boolean) {
        if (!enabled) {
            DictationController.pauseAll()
            if (inputActive) {
                inputActive = false
                overlay?.setInputActive(false)
            }
        } else {
            scheduleEvaluate()
        }
    }

    private fun evaluateVisibility() {
        if (!Prefs.isEnabled(this)) {
            if (inputActive) {
                inputActive = false
                overlay?.setInputActive(false)
            }
            return
        }
        val active = try {
            val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null && focused.isEditable) {
                setLastEditable(focused)
                true
            } else {
                windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            }
        } catch (t: Throwable) {
            false
        }
        if (active == inputActive) return
        inputActive = active
        overlay?.setInputActive(active)
    }

    private fun rememberFocusedEditable() {
        try {
            val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null && focused.isEditable) setLastEditable(focused)
        } catch (t: Throwable) {
            // The active window went away mid-event; the saved target remains.
        }
    }

    @Suppress("DEPRECATION")
    private fun setLastEditable(node: AccessibilityNodeInfo?) {
        val previous = lastEditable
        if (previous === node) return
        lastEditable = node
        if (previous != null && previous !== sessionTarget && Build.VERSION.SDK_INT < 33) {
            previous.recycle()
        }
    }

    // -- DictationController.Target ------------------------------------------

    override fun beginSession() {
        sessionTarget = editableTarget()
    }

    @Suppress("DEPRECATION")
    override fun endSession() {
        val session = sessionTarget ?: return
        sessionTarget = null
        if (session !== lastEditable && Build.VERSION.SDK_INT < 33) {
            session.recycle()
        }
    }

    override suspend fun insertText(
        text: String,
        suppressTrailingSpace: Boolean,
    ): DictationController.InsertResult {
        val node = editableTarget() ?: return DictationController.InsertResult.Failed("Typing failed")
        val showingHint = node.isShowingHintText
        val current = if (showingHint) "" else node.text?.toString().orEmpty()
        val merged = TextMerge.mergeDictation(
            current,
            node.textSelectionStart,
            node.textSelectionEnd,
            text,
            showingHint,
            suppressTrailingSpace = suppressTrailingSpace,
        )
        return applyMergedText(node, current, showingHint, merged)
    }

    private suspend fun insertRawText(text: String): DictationController.InsertResult {
        val node = editableTarget() ?: return DictationController.InsertResult.Failed("Typing failed")
        val showingHint = node.isShowingHintText
        val current = if (showingHint) "" else node.text?.toString().orEmpty()
        val merged = TextMerge.merge(
            current,
            node.textSelectionStart,
            node.textSelectionEnd,
            text,
            showingHint,
        )
        return applyMergedText(node, current, showingHint, merged)
    }

    private suspend fun applyMergedText(
        node: AccessibilityNodeInfo,
        current: String,
        showingHint: Boolean,
        merged: TextMerge.Result,
    ): DictationController.InsertResult {
        if (merged.inserted.isEmpty()) return DictationController.InsertResult.Ok

        // Some fields (e.g. Compose text fields with an active IME session) report
        // ACTION_SET_TEXT as handled but drop the change. Verify the text actually
        // changed; if not, paste at the cursor instead (paste inserts at the
        // selection, so the result is the same).
        if (setText(node, merged.text)) {
            if (textChanged(node, before = current, showingHint = showingHint)) {
                setSelection(node, merged.cursor)
                return DictationController.InsertResult.Ok
            }
            Log.i(TAG, "Set-text was ignored by the field; falling back to paste")
        }

        if (pasteInto(node, merged.inserted) && textChanged(node, before = current, showingHint = showingHint)) {
            return DictationController.InsertResult.Ok
        }

        Log.w(TAG, "Text insertion failed (set-text and paste)")
        return DictationController.InsertResult.Failed("Typing failed")
    }

    /** Polls briefly: the target app applies the change on its next frame. */
    private suspend fun textChanged(node: AccessibilityNodeInfo, before: String, showingHint: Boolean): Boolean {
        repeat(VERIFY_ATTEMPTS) {
            delay(VERIFY_INTERVAL_MS)
            val now = try {
                node.refresh()
                if (node.isShowingHintText) "" else node.text?.toString().orEmpty()
            } catch (t: Throwable) {
                return false
            }
            // Any change counts: apps may reformat text, so never require an exact match.
            if (now != before || (showingHint && now.isNotEmpty())) return true
        }
        return false
    }

    /**
     * Desktop "Enter". Single-line fields get the IME action (search/go/send/done).
     * Multi-line fields (chat composers) usually have no IME action, so tap the app's
     * own Send button next to the field; with none, Enter means a newline.
     */
    override suspend fun sendEnter(): Boolean {
        val node = editableTarget() ?: return false
        val multiLine = try { node.isMultiLine } catch (t: Throwable) { false }

        // 1. Chat composers: the app's own Send button on the field's row. It may only
        //    appear once the field has text, so retry once after a short wait.
        repeat(2) { attempt ->
            if (attempt > 0) delay(SEND_RETRY_MS)
            val button = findSendButton(node)
            if (button != null && clickNodeOrAncestor(button)) return true
        }

        // 2. Multi-line fields (notes, email bodies): Enter is a newline.
        if (multiLine) {
            return insertRawText("\n") == DictationController.InsertResult.Ok
        }

        // 3. Single-line fields (search, URL bar, forms): the IME action (go/search/done).
        //    Compose fields don't report multi-line, so they also land here.
        if (hasAction(node, ACTION_IME_ENTER_ID) && performImeEnter(node)) return true
        return insertRawText("\n") == DictationController.InsertResult.Ok
    }

    private fun performImeEnter(node: AccessibilityNodeInfo): Boolean = try {
        node.performAction(ACTION_IME_ENTER_ID)
    } catch (t: Throwable) {
        false
    }

    private fun hasAction(node: AccessibilityNodeInfo, actionId: Int): Boolean = try {
        node.actionList.any { it.id == actionId }
    } catch (t: Throwable) {
        false
    }

    /** Finds the visible, enabled "Send" control closest to [field] in the same window. */
    private fun findSendButton(field: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val root = try {
            field.window?.root ?: rootInActiveWindow
        } catch (t: Throwable) {
            rootInActiveWindow
        } ?: return null

        val fieldBounds = Rect().also { field.getBoundsInScreen(it) }
        // Only controls on (or right next to) the field's row count, so a "Send" somewhere
        // else on screen is never pressed by accident.
        val rowSlack = maxOf(fieldBounds.height(), (SEND_ROW_SLACK_DP * resources.displayMetrics.density).toInt())
        var best: AccessibilityNodeInfo? = null
        var bestDistance = Long.MAX_VALUE
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_SCAN_NODES) {
            val current = queue.removeFirst()
            visited++
            try {
                if (current.isVisibleToUser && current.isEnabled && !current.isEditable && isSendLabel(current)) {
                    val bounds = Rect().also { current.getBoundsInScreen(it) }
                    val dx = (bounds.centerX() - fieldBounds.centerX()).toLong()
                    val dy = (bounds.centerY() - fieldBounds.centerY()).toLong()
                    val distance = dx * dx + dy * dy
                    if (kotlin.math.abs(dy) <= rowSlack && distance < bestDistance) {
                        bestDistance = distance
                        best = current
                    }
                }
                for (i in 0 until current.childCount) {
                    current.getChild(i)?.let { queue.add(it) }
                }
            } catch (t: Throwable) {
                // Node went stale mid-scan; skip it.
            }
        }
        return best
    }

    private fun isSendLabel(node: AccessibilityNodeInfo): Boolean {
        // Icon buttons carry their label in contentDescription. Plain text only counts on
        // button-type views, so a chat bubble saying "send me the file" is never clicked.
        val description = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
        if (isSendWord(description)) return true
        val isButton = node.className?.toString()?.contains("Button") == true
        val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
        if (isButton && isSendWord(text)) return true
        val id = node.viewIdResourceName?.substringAfterLast('/')?.lowercase() ?: return false
        return id == "send" || id.startsWith("send_") || id.endsWith("_send") ||
            id.contains("send_button") || id.contains("send_btn")
    }

    private fun isSendWord(label: String): Boolean =
        label.isNotEmpty() && label.length <= MAX_SEND_LABEL_CHARS &&
            (SEND_LABEL.matches(label) || label in SEND_WORDS)

    private fun clickNodeOrAncestor(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 4) {
            try {
                if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                current = current.parent
            } catch (t: Throwable) {
                return false
            }
            depth++
        }
        return false
    }

    // -- Node helpers ---------------------------------------------------------

    private fun editableTarget(): AccessibilityNodeInfo? {
        val focused = try {
            rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        } catch (t: Throwable) {
            null
        }
        if (focused != null && focused.isEditable) {
            setLastEditable(focused)
            return focused
        }
        val candidate = sessionTarget ?: lastEditable ?: return null
        return try {
            candidate.refresh()
            if (candidate.isEditable) candidate else null
        } catch (t: Throwable) {
            null
        }
    }

    private fun setText(node: AccessibilityNodeInfo, text: String): Boolean {
        val arguments = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                text,
            )
        }
        return try {
            node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
        } catch (t: Throwable) {
            false
        }
    }

    private fun setSelection(node: AccessibilityNodeInfo, cursor: Int): Boolean {
        val arguments = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, cursor)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, cursor)
        }
        return try {
            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, arguments)
        } catch (t: Throwable) {
            false
        }
    }

    private fun pasteInto(node: AccessibilityNodeInfo, text: String): Boolean {
        return try {
            val clipboard = getSystemService(ClipboardManager::class.java) ?: return false
            clipboard.setPrimaryClip(ClipData.newPlainText("AuroraWhisper", text))
            node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        } catch (t: Throwable) {
            false
        }
    }

    // -- Lifecycle ------------------------------------------------------------

    override fun onUnbind(intent: Intent?): Boolean {
        teardown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun teardown() {
        Prefs.unregisterListener(this, prefsListener)
        handler.removeCallbacksAndMessages(null)
        DictationController.detach()
        overlay?.destroy()
        overlay = null
        sessionTarget = null
        val previous = lastEditable
        lastEditable = null
        if (previous != null && Build.VERSION.SDK_INT < 33) {
            previous.recycle()
        }
        inputActive = false
    }

    private companion object {
        const val TAG = "AuroraWhisper"
        const val EVALUATE_DEBOUNCE_MS = 150L
        const val VERIFY_ATTEMPTS = 6
        const val VERIFY_INTERVAL_MS = 50L
        const val SEND_RETRY_MS = 250L
        const val MAX_SCAN_NODES = 800
        const val SEND_ROW_SLACK_DP = 72
        const val MAX_SEND_LABEL_CHARS = 20
        val ACTION_IME_ENTER_ID = AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id

        /** "Send", "Send message", "Send SMS", ... but not "Sender" or "Sending". */
        val SEND_LABEL = Regex("^send( (message|sms|mms|text|now|button))?$")

        /** Common translations of a Send button label. */
        val SEND_WORDS = setOf(
            "enviar", "envoyer", "senden", "invia", "inviare", "verzenden", "wyślij", "kirim",
            "ipadala", "magpadala", "gửi", "ส่ง", "发送", "傳送", "送信", "전송", "отправить",
            "надіслати", "إرسال", "ارسال", "שלח", "gönder", "भेजें", "skicka", "send melding",
        )
    }
}

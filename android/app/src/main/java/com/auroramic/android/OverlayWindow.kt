package com.auroramic.android

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import kotlin.math.roundToInt

/**
 * TYPE_ACCESSIBILITY_OVERLAY window (no SYSTEM_ALERT_WINDOW needed) that hosts
 * the pill. It is added/removed from the window manager as focus moves, is never
 * focusable, and is sized to the visible content only.
 */
class OverlayWindow(private val service: AccessibilityService) :
    DictationController.OverlaySink,
    OverlayView.Callbacks {

    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val density = service.resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())

    private var view: OverlayView? = null
    private var params: WindowManager.LayoutParams? = null
    private var added = false
    private var inputActive = false
    private var state = DictationController.State.IDLE
    private var message = ""

    /** Top-left of the logical 220x164 desktop canvas, in dp. */
    private var frameX = 0f
    private var frameY = 0f

    private val showRunnable = Runnable { showNow() }
    private val hideRunnable = Runnable { hideNow() }

    init {
        loadFramePosition()
    }

    // -- Controller bridge ----------------------------------------------------

    override fun render(state: DictationController.State, message: String) {
        this.state = state
        this.message = message
        view?.render(state, message)
        if (state == DictationController.State.IDLE) {
            refreshVisibility()
        } else {
            // Recording / transcribing / success / error must never be hidden.
            handler.removeCallbacks(showRunnable)
            handler.removeCallbacks(hideRunnable)
            showNow()
        }
    }

    fun setInputActive(active: Boolean) {
        if (inputActive == active) return
        inputActive = active
        view?.setInputActive(active)
        refreshVisibility()
    }

    private fun refreshVisibility() {
        val shouldShow = inputActive || state != DictationController.State.IDLE
        handler.removeCallbacks(showRunnable)
        handler.removeCallbacks(hideRunnable)
        if (shouldShow) {
            if (!added) handler.postDelayed(showRunnable, DEBOUNCE_MS)
        } else if (added) {
            handler.postDelayed(hideRunnable, DEBOUNCE_MS)
        }
    }

    // -- Window lifecycle -----------------------------------------------------

    private fun showNow() {
        if (!(inputActive || state != DictationController.State.IDLE)) return
        val current = view ?: OverlayView(service, this).also { view = it }
        current.setInputActive(inputActive)
        current.render(state, message)

        if (added) {
            applyPosition()
            return
        }
        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (frameX * density + current.contentLeftPx).roundToInt()
            y = (frameY * density + current.contentTopPx).roundToInt()
        }
        params = layoutParams
        try {
            windowManager.addView(current, layoutParams)
            added = true
        } catch (t: Throwable) {
            Log.w(TAG, "Overlay add failed: ${t.javaClass.simpleName}")
            return
        }
        current.post { applyPosition() }
    }

    private fun hideNow() {
        if (inputActive || state != DictationController.State.IDLE) return
        val current = view ?: return
        if (!added) return
        try {
            windowManager.removeView(current)
        } catch (t: Throwable) {
            Log.w(TAG, "Overlay remove failed: ${t.javaClass.simpleName}")
        }
        added = false
    }

    fun destroy() {
        handler.removeCallbacksAndMessages(null)
        val current = view
        if (current != null && added) {
            try {
                windowManager.removeView(current)
            } catch (t: Throwable) {
                Log.w(TAG, "Overlay remove failed: ${t.javaClass.simpleName}")
            }
        }
        added = false
        view = null
        params = null
    }

    private fun applyPosition() {
        val current = view ?: return
        val layoutParams = params ?: return
        if (!added) return

        val bounds = windowManager.currentWindowMetrics.bounds
        val width = if (current.measuredWidth > 0) {
            current.measuredWidth
        } else {
            current.contentWidthPx().roundToInt()
        }
        val height = if (current.measuredHeight > 0) {
            current.measuredHeight
        } else {
            current.contentHeightPx().roundToInt()
        }
        val maxX = (bounds.width() - width).coerceAtLeast(0)
        val maxY = (bounds.height() - height).coerceAtLeast(0)
        val x = (frameX * density + current.contentLeftPx).roundToInt().coerceIn(0, maxX)
        val y = (frameY * density + current.contentTopPx).roundToInt().coerceIn(0, maxY)

        if (layoutParams.x != x || layoutParams.y != y) {
            layoutParams.x = x
            layoutParams.y = y
            try {
                windowManager.updateViewLayout(current, layoutParams)
            } catch (t: Throwable) {
                Log.w(TAG, "Overlay move failed: ${t.javaClass.simpleName}")
            }
        }
    }

    private fun loadFramePosition() {
        val savedX = Prefs.frameX(service)
        val savedY = Prefs.frameY(service)
        if (savedX != null && savedY != null) {
            frameX = savedX
            frameY = savedY
            return
        }
        val bounds = windowManager.currentWindowMetrics.bounds
        val screenWidthDp = bounds.width() / density
        val screenHeightDp = bounds.height() / density
        // Right edge, 35% down the screen.
        frameX = screenWidthDp - PillSpec.EXPANDED_RIGHT * PillSpec.SCALE
        frameY = screenHeightDp * 0.35f
    }

    private fun saveFramePosition() {
        Prefs.saveFrame(service, frameX, frameY)
    }

    // -- OverlayView.Callbacks ------------------------------------------------

    override fun onMicTap() = DictationController.onMicTap()

    override fun onSendTap() = DictationController.onSendTap()

    override fun onCancelTap() = DictationController.onCancelTap()

    override fun onDismissError() = DictationController.dismiss()

    override fun onLongPressMic() {
        try {
            service.startActivity(
                Intent(service, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Could not open app: ${t.javaClass.simpleName}")
        }
    }

    override fun onDragBy(dxPx: Float, dyPx: Float) {
        frameX += dxPx / density
        frameY += dyPx / density
        applyPosition()
    }

    override fun onDragFinished() {
        val current = view
        val layoutParams = params
        if (current != null && layoutParams != null && added) {
            // Store the clamped on-screen spot as the new anchor.
            frameX = (layoutParams.x - current.contentLeftPx) / density
            frameY = (layoutParams.y - current.contentTopPx) / density
        }
        saveFramePosition()
    }

    override fun onContentSizeChanged() {
        // Re-anchor after the layout pass instead of inside it.
        view?.post { applyPosition() }
    }

    private companion object {
        const val TAG = "AuroraMic"
        const val DEBOUNCE_MS = 150L
    }
}

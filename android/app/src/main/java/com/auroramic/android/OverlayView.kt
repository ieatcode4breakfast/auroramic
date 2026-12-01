package com.auroramic.android

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Canvas recreation of the desktop pill: mic ring, blue Send tab, audio-reactive
 * bar with countdown, transcribing dots, success check, error toast and the cyan
 * aurora glow shown while a text field is focused.
 *
 * All coordinates are desktop pixels (ui.py) drawn through a single
 * density * [PillSpec.SCALE] transform.
 */
class OverlayView(
    context: Context,
    private val callbacks: Callbacks,
    private val mode: Mode = Mode.FULL,
) : View(context) {

    enum class Mode {
        FULL,
        TOP,
        BAR,
    }

    interface Callbacks {
        fun onMicTap()
        fun onSendTap()
        fun onCancelTap()
        fun onDismissError()
        fun onLongPressMic()
        fun onDragBy(dxPx: Float, dyPx: Float)
        fun onDragFinished()
        fun onContentSizeChanged()
    }

    private val density = resources.displayMetrics.density
    private val scale = PillSpec.SCALE * density

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = PillSpec.TOAST_FONT_PX
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT
    }
    private val specularPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rectF = RectF()
    private val shadowRect = RectF()
    private val clipPath = Path()

    private val drawRect = RectF(
        PillSpec.COMPACT_LEFT,
        PillSpec.COMPACT_TOP,
        PillSpec.COMPACT_RIGHT,
        PillSpec.COMPACT_BOTTOM,
    )

    private var state = DictationController.State.IDLE
    private var errorText = ""
    private var barIsError = false
    private var stateEnteredAt = SystemClock.uptimeMillis()
    private var recordStartedAt = stateEnteredAt
    private var lastFrameAt = stateEnteredAt

    private var expanded = false
    private var collapsePosted = false
    private var barVis = 0f
    private var audioLevel = 0f
    private val barLevels = FloatArray(9)
    private var inputActive = false
    private var inputActiveT = 0f
    private var pillSize = PillSpec.TOP_BUTTON_SIZE
    private var sendFlashT = 0f

    private var toastSource = ""
    private var toastFitted = ""
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var downRawX = 0f
    private var downRawY = 0f
    private var dragging = false
    private var longPressFired = false
    private var longPressPosted = false

    private val longPressRunnable = Runnable {
        if (!longPressPosted) return@Runnable
        longPressPosted = false
        longPressFired = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        callbacks.onLongPressMic()
    }

    private val collapseRunnable = Runnable {
        collapsePosted = false
        if (expanded && !wantExpanded() && barVis == 0f) {
            expanded = false
            callbacks.onContentSizeChanged()
            requestLayout()
        }
    }

    init {
        // BlurMaskFilter glows need software rendering.
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        setWillNotDraw(false)
    }

    // -- External API ---------------------------------------------------------

    fun render(next: DictationController.State, nextMessage: String) {
        val now = SystemClock.uptimeMillis()
        val entering = next != state
        if (entering) stateEnteredAt = now
        if (next == DictationController.State.RECORDING && state != DictationController.State.RECORDING) {
            recordStartedAt = now
            audioLevel = 0f
            barLevels.fill(0f)
            errorText = ""
        }
        if (next == DictationController.State.ERROR) {
            if (nextMessage.isNotBlank()) {
                errorText = nextMessage
                barIsError = true
            }
        }
        if (next == DictationController.State.RECORDING) barIsError = false

        state = next

        val want = wantExpanded()
        if (want) {
            removeCallbacks(collapseRunnable)
            collapsePosted = false
            if (!expanded) {
                expanded = true
                callbacks.onContentSizeChanged()
                requestLayout()
            }
        }
        invalidate()
    }

    private fun wantExpanded(): Boolean = state == DictationController.State.RECORDING ||
        (state == DictationController.State.ERROR && errorText.isNotBlank())

    val isExpanded: Boolean get() = expanded

    fun setInputActive(active: Boolean) {
        if (inputActive == active) return
        inputActive = active
        invalidate()
    }

    val contentLeftPx: Float get() = desiredContentRect().left * scale
    val contentTopPx: Float get() = desiredContentRect().top * scale

    fun contentWidthPx(): Float = (desiredContentRect().width() * scale).roundToInt().toFloat()

    fun contentHeightPx(): Float = (desiredContentRect().height() * scale).roundToInt().toFloat()

    // -- Layout ---------------------------------------------------------------

    private fun desiredContentRect(): RectF = when (mode) {
        Mode.TOP -> RectF(
            PillSpec.COMPACT_LEFT,
            PillSpec.COMPACT_TOP,
            PillSpec.COMPACT_RIGHT,
            PillSpec.COMPACT_BOTTOM,
        )
        Mode.BAR -> RectF(
            PillSpec.BAR_WINDOW_LEFT,
            PillSpec.BAR_WINDOW_TOP,
            PillSpec.BAR_WINDOW_RIGHT,
            PillSpec.BAR_WINDOW_BOTTOM,
        )
        Mode.FULL -> if (expanded) {
            RectF(
                PillSpec.EXPANDED_LEFT,
                PillSpec.EXPANDED_TOP,
                PillSpec.EXPANDED_RIGHT,
                PillSpec.EXPANDED_BOTTOM,
            )
        } else {
            RectF(
                PillSpec.COMPACT_LEFT,
                PillSpec.COMPACT_TOP,
                PillSpec.COMPACT_RIGHT,
                PillSpec.COMPACT_BOTTOM,
            )
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        drawRect.set(desiredContentRect())
        val width = ceil(drawRect.width() * scale).toInt().coerceAtLeast(1)
        val height = ceil(drawRect.height() * scale).toInt().coerceAtLeast(1)
        setMeasuredDimension(width, height)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(longPressRunnable)
        removeCallbacks(collapseRunnable)
        longPressPosted = false
        collapsePosted = false
        dragging = false
        super.onDetachedFromWindow()
    }

    // -- Touch ----------------------------------------------------------------

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                lastRawX = event.rawX
                lastRawY = event.rawY
                dragging = false
                longPressFired = false
                longPressPosted = false
                val (x, y) = toDesktop(event)
                if (mode != Mode.BAR && isMicHit(x, y) && state != DictationController.State.RECORDING) {
                    longPressPosted = true
                    postDelayed(longPressRunnable, LONG_PRESS_MS)
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (
                    !dragging &&
                    hypot(event.rawX - downRawX, event.rawY - downRawY) > DRAG_THRESHOLD_DP * density
                ) {
                    dragging = true
                    cancelLongPressTimer()
                }
                if (dragging) {
                    callbacks.onDragBy(event.rawX - lastRawX, event.rawY - lastRawY)
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                cancelLongPressTimer()
                if (dragging) {
                    dragging = false
                    callbacks.onDragFinished()
                    return true
                }
                if (longPressFired) {
                    longPressFired = false
                    return true
                }
                val (x, y) = toDesktop(event)
                handleTap(x, y)
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                cancelLongPressTimer()
                if (dragging) {
                    dragging = false
                    callbacks.onDragFinished()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun cancelLongPressTimer() {
        if (longPressPosted) {
            removeCallbacks(longPressRunnable)
            longPressPosted = false
        }
    }

    private fun handleTap(x: Float, y: Float) {
        if (state == DictationController.State.ERROR) {
            callbacks.onDismissError()
            return
        }
        if (mode == Mode.BAR) {
            if (state == DictationController.State.RECORDING) {
                if (isCancelHit(x, y)) callbacks.onCancelTap() else callbacks.onMicTap()
            }
            return
        }
        if (isSendHit(x, y)) {
            sendFlashT = 1f
            invalidate()
            callbacks.onSendTap()
            return
        }
        if (state == DictationController.State.RECORDING) {
            if (isCancelHit(x, y)) callbacks.onCancelTap() else callbacks.onMicTap()
            return
        }
        if (isMicHit(x, y)) callbacks.onMicTap()
    }

    private fun toDesktop(event: MotionEvent): Pair<Float, Float> {
        val x = event.x / scale + drawRect.left
        val y = event.y / scale + drawRect.top
        return x to y
    }

    private fun isMicHit(x: Float, y: Float): Boolean =
        hypot(x - PillSpec.TOP_CENTER_X, y - PillSpec.TOP_CENTER_Y) <=
            (PillSpec.TOP_BUTTON_SIZE * 0.5f + 2f)

    private fun isCancelHit(x: Float, y: Float): Boolean {
        if (state != DictationController.State.RECORDING) return false
        val cancelCx = (PillSpec.BAR_CENTER_X + PillSpec.BAR_PILL_WIDTH * 0.5f) - 21f
        return hypot(x - cancelCx, y - PillSpec.BAR_CENTER_Y) <= 15f
    }

    private fun isSendHit(x: Float, y: Float): Boolean {
        if (x < 140f || x > PillSpec.SEND_TAB_RIGHT + 3f) return false
        if (y < 23f || y > 77f) return false
        val radius = PillSpec.TOP_BUTTON_SIZE * 0.5f
        return x >= (PillSpec.TOP_CENTER_X + radius) ||
            hypot(x - PillSpec.TOP_CENTER_X, y - PillSpec.TOP_CENTER_Y) > radius
    }

    // -- Drawing --------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        updateAnimation(now)

        canvas.save()
        canvas.scale(scale, scale)
        canvas.translate(-drawRect.left, -drawRect.top)
        drawContent(canvas, now)
        canvas.restore()

        if (needsAnimation()) {
            if (isIdlePulseOnly()) {
                // The slow idle glow pulse doesn't need 60 fps of software rendering
                // while the user types; 30 fps halves the cost.
                postInvalidateDelayed(IDLE_FRAME_MS)
            } else {
                postInvalidateOnAnimation()
            }
        }
    }

    private fun isIdlePulseOnly(): Boolean =
        state == DictationController.State.IDLE && inputActiveT >= 0.995f && barVis == 0f &&
            sendFlashT == 0f && abs(pillSize - PillSpec.TOP_BUTTON_SIZE) < 0.01f

    private fun drawContent(canvas: Canvas, now: Long) {
        val shake = errorShake(now)

        if (mode != Mode.TOP && barVis > 0.005f) {
            val targetY = if (barIsError) PillSpec.TOAST_CENTER_Y else PillSpec.BAR_CENTER_Y
            val shownY = lerp(PillSpec.TOP_CENTER_Y + 28f, targetY, barVis)
            val layer = canvas.saveLayerAlpha(
                0f,
                0f,
                PillSpec.WINDOW_WIDTH,
                PillSpec.WINDOW_HEIGHT,
                (barVis * 255f).roundToInt(),
            )
            canvas.translate(0f, shownY - targetY)
            if (barIsError) drawToast(canvas, now, shake) else drawRecordingBar(canvas, now)
            canvas.restoreToCount(layer)
        }

        if (mode != Mode.BAR) {
            drawSendTab(canvas, shake)
            drawTopPill(canvas, now, shake)
        }
    }

    private fun drawTopPill(canvas: Canvas, now: Long, shake: Float) {
        val elapsed = (now - stateEnteredAt).toFloat()
        val seconds = now / 1000f
        var glow = 0f
        var glowSigma = 2.1f
        var innerGlow = 0f
        var borderWidth = 1.3f

        when (state) {
            DictationController.State.IDLE -> {
                if (inputActiveT > 0.01f) {
                    val pulse = 0.5f + 0.5f * sin(seconds * 5f)
                    glow = (0.62f + 0.20f * pulse) * inputActiveT
                    glowSigma = lerp(2.1f, 2.65f, inputActiveT)
                    innerGlow = (0.36f + 0.14f * pulse) * inputActiveT
                    borderWidth = lerp(1.3f, 2.2f, inputActiveT)
                }
            }
            DictationController.State.RECORDING -> {
                val pulse = 0.5f + 0.5f * sin(seconds * 6f)
                glow = 0.22f + 0.06f * pulse
                innerGlow = 0.18f + 0.06f * pulse
            }
            DictationController.State.TRANSCRIBING -> {
                glow = 0.18f
                innerGlow = 0.15f
            }
            DictationController.State.SUCCESS -> {
                glow = 0.20f * (1f - 0.5f * (elapsed / 450f).coerceIn(0f, 1f))
                innerGlow = 0.15f
            }
            DictationController.State.ERROR -> {
                val pulse = errorPulse(now)
                glow = 0.20f + 0.06f * pulse
                innerGlow = 0.16f + 0.05f * pulse
            }
        }

        val cx = PillSpec.TOP_CENTER_X + shake
        val cy = PillSpec.TOP_CENTER_Y
        val half = pillSize * 0.5f
        val border = borderColor(now)

        drawPill(
            canvas = canvas,
            cx = cx,
            cy = cy,
            halfW = half,
            halfH = half,
            radius = min(half, half),
            fillColor = PillSpec.BG_PILL,
            borderColor = border,
            borderWidth = borderWidth,
            glow = glow,
            glowSigma = glowSigma,
            innerGlow = innerGlow,
            opacity = 1f,
        ) { c ->
            when (state) {
                DictationController.State.IDLE -> drawIdleMic(c, cx, cy)
                DictationController.State.RECORDING -> drawStop(c, cx, cy, now)
                DictationController.State.TRANSCRIBING -> drawTranscribing(c, cx, cy, now)
                DictationController.State.SUCCESS -> drawSuccess(c, cx, cy, elapsed, border)
                DictationController.State.ERROR -> drawErrorGlyph(c, cx, cy, border)
            }
        }
    }

    private fun drawRecordingBar(canvas: Canvas, now: Long) {
        val seconds = now / 1000f
        val pulse = 0.5f + 0.5f * sin(seconds * 6f)
        val border = lerpColor(PillSpec.ACCENT_RECORDING, PillSpec.ACCENT_RECORDING_LIGHT, pulse * 0.25f)
        val barLeft = PillSpec.BAR_CENTER_X - PillSpec.BAR_PILL_WIDTH * 0.5f
        val barsLeft = barLeft + 16f
        val barsRight = barLeft + 84f
        val barStep = (barsRight - barsLeft) / 8f
        val cancelCx = barLeft + PillSpec.BAR_PILL_WIDTH - 21f

        drawPill(
            canvas = canvas,
            cx = PillSpec.BAR_CENTER_X,
            cy = PillSpec.BAR_CENTER_Y,
            halfW = PillSpec.BAR_PILL_WIDTH * 0.5f,
            halfH = PillSpec.BAR_PILL_HEIGHT * 0.5f,
            radius = PillSpec.BAR_PILL_HEIGHT * 0.5f,
            fillColor = PillSpec.BG_PILL,
            borderColor = border,
            borderWidth = 1.3f,
            glow = 0.20f + 0.06f * pulse,
            glowSigma = 2.1f,
            innerGlow = 0.16f + 0.06f * pulse,
            opacity = 1f,
        ) { c ->
            for (i in 0..8) {
                val bx = barsLeft + i * barStep
                val level = barLevels[i]
                val halfHeight = lerp(1.75f, 13f, level)
                fillPaint.color = lerpColor(PillSpec.BAR_LOW, PillSpec.WHITE, level)
                rectF.set(bx - 1.75f, PillSpec.BAR_CENTER_Y - halfHeight, bx + 1.75f, PillSpec.BAR_CENTER_Y + halfHeight)
                c.drawRoundRect(rectF, 1.75f, 1.75f, fillPaint)
            }

            drawCancelButton(c, cancelCx, PillSpec.BAR_CENTER_Y)

            val secondsLeft = TimerFormat.secondsLeft(now - recordStartedAt)
            textPaint.color = if (secondsLeft <= 10) PillSpec.TIMER_URGENT else PillSpec.TIMER_TEXT
            textPaint.textAlign = Paint.Align.CENTER
            val timerCx = 0.5f * ((barsRight + 1.75f) + (cancelCx - 10.5f))
            val metrics = textPaint.fontMetrics
            c.drawText(
                TimerFormat.label(secondsLeft),
                timerCx,
                PillSpec.BAR_CENTER_Y - (metrics.ascent + metrics.descent) * 0.5f,
                textPaint,
            )
        }
    }

    private fun drawToast(canvas: Canvas, now: Long, shake: Float) {
        if (errorText.isBlank()) return
        val fitted = fitToast(errorText)
        val textWidth = textPaint.measureText(fitted)
        val width = (textWidth + PillSpec.TOAST_HORIZONTAL_PADDING)
            .coerceIn(PillSpec.TOAST_MIN_WIDTH, PillSpec.TOAST_PILL_WIDTH)
        val pulse = errorPulse(now)
        val border = lerpColor(PillSpec.ACCENT_ERROR_RED, PillSpec.ACCENT_ERROR_AMBER, pulse)
        val cx = PillSpec.BAR_CENTER_X + shake

        drawPill(
            canvas = canvas,
            cx = cx,
            cy = PillSpec.TOAST_CENTER_Y,
            halfW = width * 0.5f,
            halfH = PillSpec.TOAST_PILL_HEIGHT * 0.5f,
            radius = PillSpec.TOAST_PILL_HEIGHT * 0.5f,
            fillColor = PillSpec.BG_PILL,
            borderColor = border,
            borderWidth = 1.3f,
            glow = 0.20f + 0.06f * pulse,
            glowSigma = 2.1f,
            innerGlow = 0.16f + 0.05f * pulse,
            opacity = 1f,
        ) { c ->
            textPaint.color = PillSpec.TIMER_TEXT
            textPaint.textAlign = Paint.Align.CENTER
            val metrics = textPaint.fontMetrics
            c.drawText(
                fitted,
                cx,
                PillSpec.TOAST_CENTER_Y - (metrics.ascent + metrics.descent) * 0.5f,
                textPaint,
            )
        }
    }

    private fun fitToast(text: String): String {
        if (text == toastSource) return toastFitted
        val clean = text.trim().split(Regex("\\s+")).joinToString(" ")
        val result = if (clean.isEmpty()) {
            ""
        } else if (textPaint.measureText(clean) <= PillSpec.TOAST_MAX_TEXT_WIDTH) {
            clean
        } else {
            var low = 0
            var high = clean.length - 1
            var best = "…"
            while (low <= high) {
                val mid = (low + high) / 2
                var cut = mid
                if (cut in 1 until clean.length &&
                    Character.isLowSurrogate(clean[cut]) &&
                    Character.isHighSurrogate(clean[cut - 1])
                ) {
                    cut -= 1
                }
                val prefix = clean.substring(0, cut).trimEnd()
                val candidate = if (prefix.isEmpty()) "…" else "$prefix…"
                if (textPaint.measureText(candidate) <= PillSpec.TOAST_MAX_TEXT_WIDTH) {
                    best = candidate
                    low = mid + 1
                } else {
                    high = mid - 1
                }
            }
            best
        }
        toastSource = text
        toastFitted = result
        return result
    }

    private fun drawSendTab(canvas: Canvas, shake: Float) {
        val intensity = sendFlashT
        val fill = lerpColor(PillSpec.BG_PILL, 0xFF1C1C23.toInt(), intensity)
        val border = lerpColor(PillSpec.BORDER_IDLE, PillSpec.SEND_ICON_FLASH, intensity)
        val iconColour = lerpColor(PillSpec.SEND_ICON, PillSpec.SEND_ICON_FLASH, intensity)
        val cx = PillSpec.SEND_TAB_CENTER_X + shake
        val iconCx = PillSpec.SEND_ICON_CENTER_X + shake

        drawPill(
            canvas = canvas,
            cx = cx,
            cy = PillSpec.TOP_CENTER_Y,
            halfW = PillSpec.SEND_TAB_WIDTH * 0.5f,
            halfH = PillSpec.SEND_TAB_HEIGHT * 0.5f,
            radius = PillSpec.SEND_TAB_RADIUS,
            fillColor = fill,
            borderColor = border,
            borderWidth = lerp(1.3f, 1.85f, intensity),
            glow = 0.36f * intensity,
            glowSigma = 2.1f,
            innerGlow = 0.28f * intensity,
            opacity = 1f,
        ) { c ->
            val plane = Path()
            plane.moveTo(iconCx - 11.5f, 40f)
            plane.lineTo(iconCx + 11.5f, 50f)
            plane.lineTo(iconCx - 6f, 50f)
            plane.close()
            plane.moveTo(iconCx - 11.5f, 60f)
            plane.lineTo(iconCx + 11.5f, 50f)
            plane.lineTo(iconCx - 6f, 50f)
            plane.close()
            fillPaint.color = iconColour
            c.drawPath(plane, fillPaint)

            strokePaint.color = fill
            strokePaint.strokeWidth = 1.7f
            c.drawLine(iconCx - 6.5f, 50f, iconCx + 3f, 50f, strokePaint)
        }
    }

    private fun drawIdleMic(canvas: Canvas, cx: Float, cy: Float) {
        fillPaint.color = PillSpec.WHITE
        rectF.set(cx - 4.8f, cy - 14.3f, cx + 4.8f, cy + 3.3f)
        canvas.drawRoundRect(rectF, 4.8f, 4.8f, fillPaint)

        strokePaint.color = PillSpec.WHITE
        strokePaint.strokeWidth = 2.5f
        rectF.set(cx - 9.2f, cy - 1.6f - 9.2f, cx + 9.2f, cy - 1.6f + 9.2f)
        canvas.drawArc(rectF, 0f, 180f, false, strokePaint)
        canvas.drawLine(cx - 9.2f, cy - 3.2f, cx - 9.2f, cy - 1.6f, strokePaint)
        canvas.drawLine(cx + 9.2f, cy - 3.2f, cx + 9.2f, cy - 1.6f, strokePaint)
        canvas.drawLine(cx, cy + 7.6f, cx, cy + 14f, strokePaint)
        canvas.drawLine(cx - 5.5f, cy + 14f, cx + 5.5f, cy + 14f, strokePaint)
    }

    private fun drawStop(canvas: Canvas, cx: Float, cy: Float, now: Long) {
        val pulse = 0.5f + 0.5f * sin(now / 1000f * 6.5f)
        fillPaint.color = withAlpha(PillSpec.ACCENT_RECORDING, 0.24f + 0.14f * pulse)
        canvas.drawCircle(cx, cy, 21f + 3.5f * pulse, fillPaint)

        fillPaint.color = PillSpec.ACCENT_RECORDING
        canvas.drawCircle(cx, cy, 16f, fillPaint)

        fillPaint.color = PillSpec.WHITE
        rectF.set(cx - 5.6f, cy - 5.6f, cx + 5.6f, cy + 5.6f)
        canvas.drawRoundRect(rectF, 2f, 2f, fillPaint)
    }

    private fun drawTranscribing(canvas: Canvas, cx: Float, cy: Float, now: Long) {
        val seconds = now / 1000f
        for (i in 0..4) {
            val phase = seconds * 6.5f - i * 0.75f
            val wave = sin(phase)
            val norm = 0.5f + 0.5f * wave
            val dx = cx - 21f + i * 10.5f
            val dy = cy - 4.2f * wave
            val radius = 2.7f + 0.9f * norm
            val colour = lerpColor(
                PillSpec.ACCENT_TRANSCRIBING_A,
                PillSpec.ACCENT_TRANSCRIBING_B,
                norm,
            )
            fillPaint.color = withAlpha(colour, 0.22f)
            canvas.drawCircle(dx, dy, radius + 1.8f, fillPaint)
            fillPaint.color = colour
            canvas.drawCircle(dx, dy, radius, fillPaint)
        }
    }

    private fun drawSuccess(canvas: Canvas, cx: Float, cy: Float, elapsed: Float, border: Int) {
        val t = (elapsed / 400f).coerceIn(0f, 1f)
        if (t < 1f) {
            strokePaint.color = withAlpha(border, (1f - t) * 0.45f)
            strokePaint.strokeWidth = 2f
            canvas.drawCircle(cx, cy, 15f + 11f * t, strokePaint)
        }

        strokePaint.color = border
        strokePaint.strokeWidth = 3.5f
        val check = Path()
        check.moveTo(cx - 9.8f, cy + 0.5f)
        check.lineTo(cx - 2.4f, cy + 7.6f)
        check.lineTo(cx + 10.4f, cy - 7.4f)
        canvas.drawPath(check, strokePaint)
    }

    private fun drawErrorGlyph(canvas: Canvas, cx: Float, cy: Float, colour: Int) {
        strokePaint.color = colour
        strokePaint.strokeWidth = 3.5f
        canvas.drawLine(cx, cy - 9.8f, cx, cy + 2.4f, strokePaint)
        fillPaint.color = colour
        canvas.drawCircle(cx, cy + 9.4f, 2.1f, fillPaint)
    }

    private fun drawCancelButton(canvas: Canvas, cx: Float, cy: Float) {
        fillPaint.color = withAlpha(PillSpec.WHITE, 0.09f)
        canvas.drawCircle(cx, cy, 10.5f, fillPaint)

        strokePaint.color = PillSpec.CANCEL_ICON
        strokePaint.strokeWidth = 1.9f
        canvas.drawLine(cx - 3.6f, cy - 3.6f, cx + 3.6f, cy + 3.6f, strokePaint)
        canvas.drawLine(cx - 3.6f, cy + 3.6f, cx + 3.6f, cy - 3.6f, strokePaint)
    }

    private fun drawPill(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        halfW: Float,
        halfH: Float,
        radius: Float,
        fillColor: Int,
        borderColor: Int,
        borderWidth: Float,
        glow: Float,
        glowSigma: Float,
        innerGlow: Float,
        opacity: Float,
        content: ((Canvas) -> Unit)?,
    ) {
        if (halfW <= 0f || halfH <= 0f || opacity <= 0f) return
        val left = cx - halfW
        val top = cy - halfH
        val right = cx + halfW
        val bottom = cy + halfH
        rectF.set(left, top, right, bottom)

        // 1. Soft drop shadow.
        shadowRect.set(left, top + 2.5f, right, bottom + 2.5f)
        fillPaint.color = withAlpha(0xFF000000.toInt(), 0.40f * opacity)
        fillPaint.maskFilter = BlurMaskFilter(4f, BlurMaskFilter.Blur.NORMAL)
        canvas.drawRoundRect(shadowRect, radius, radius, fillPaint)
        fillPaint.maskFilter = null

        // 2. Ambient outer glow.
        if (glow > 0.005f) {
            glowPaint.color = withAlpha(borderColor, glow * opacity)
            glowPaint.strokeWidth = 2.5f
            glowPaint.maskFilter = BlurMaskFilter(glowSigma * 2.4f, BlurMaskFilter.Blur.NORMAL)
            canvas.drawRoundRect(rectF, radius, radius, glowPaint)
            glowPaint.maskFilter = null
        }

        // 3. Glass body.
        fillPaint.color = withAlpha(fillColor, opacity)
        canvas.drawRoundRect(rectF, radius, radius, fillPaint)

        // 4. Inward rim glow, specular highlight and content, clipped to the body.
        val clip = canvas.save()
        clipPath.reset()
        clipPath.addRoundRect(rectF, radius, radius, Path.Direction.CW)
        canvas.clipPath(clipPath)

        if (innerGlow > 0.005f) {
            glowPaint.color = withAlpha(borderColor, innerGlow * opacity)
            glowPaint.strokeWidth = 4.5f
            glowPaint.maskFilter = BlurMaskFilter(2.6f, BlurMaskFilter.Blur.NORMAL)
            canvas.drawRoundRect(rectF, radius, radius, glowPaint)
            glowPaint.maskFilter = null
        }

        if (halfH > 4f) {
            specularPaint.shader = LinearGradient(
                0f,
                top,
                0f,
                cy,
                withAlpha(PillSpec.WHITE, 0.14f * opacity),
                0x00FFFFFF,
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(left, top, right, cy, specularPaint)
            specularPaint.shader = null
        }

        content?.invoke(canvas)
        canvas.restoreToCount(clip)

        // 5. Crisp border ring. Content drawers reuse rectF for their glyphs, so
        //    restore the pill bounds first (otherwise the ring lands on the glyph).
        rectF.set(left, top, right, bottom)
        if (borderWidth > 0f) {
            strokePaint.color = withAlpha(borderColor, opacity)
            strokePaint.strokeWidth = borderWidth
            canvas.drawRoundRect(rectF, radius, radius, strokePaint)
        }
    }

    // -- Animation ------------------------------------------------------------

    private fun updateAnimation(now: Long) {
        val dtSeconds = (now - lastFrameAt).coerceIn(1L, 50L) / 1000f
        lastFrameAt = now

        inputActiveT = approach(inputActiveT, if (inputActive) 1f else 0f, 12f, dtSeconds)

        val targetBar = if (state == DictationController.State.RECORDING ||
            (state == DictationController.State.ERROR && errorText.isNotBlank())
        ) {
            1f
        } else {
            0f
        }
        barVis = approach(barVis, targetBar, 18f, dtSeconds)
        if (targetBar == 0f && barVis < 0.005f) {
            barVis = 0f
            if (state != DictationController.State.ERROR && errorText.isNotBlank()) {
                errorText = ""
            }
            if (expanded && !collapsePosted && !wantExpanded()) {
                collapsePosted = true
                post(collapseRunnable)
            }
        }

        val targetSize = if (state == DictationController.State.SUCCESS) {
            val elapsed = (now - stateEnteredAt).toFloat()
            PillSpec.TOP_BUTTON_SIZE + 3.5f * sin(
                (PI * (elapsed / 280f).coerceIn(0f, 1f)).toFloat(),
            )
        } else {
            PillSpec.TOP_BUTTON_SIZE
        }
        pillSize = approach(pillSize, targetSize, 18f, dtSeconds)

        if (state == DictationController.State.RECORDING) {
            val raw = AudioCapture.currentLevel.coerceIn(0f, 1f)
            val perceptual = (raw * 1.45f).pow(0.72f).coerceIn(0f, 1f)
            val levelRate = if (perceptual > audioLevel) 40.9f else 12.4f
            audioLevel = approach(audioLevel, perceptual, levelRate, dtSeconds)

            val seconds = now / 1000f
            for (i in 0..8) {
                val phase = 0.5f + 0.5f * (
                    sin(seconds * 8.2f + i * 0.92f) * 0.65f +
                        cos(seconds * 4.3f - i * 0.58f) * 0.35f
                    )
                val ambient = 0.08f + 0.07f * phase
                val driven = audioLevel * PillSpec.BAR_ENVELOPE[i] * (0.45f + 0.55f * phase)
                val target = max(ambient, driven).coerceIn(0.06f, 1f)
                val rate = if (target > barLevels[i]) 45.8f else 17.1f
                barLevels[i] = approach(barLevels[i], target, rate, dtSeconds)
            }
        } else if (audioLevel > 0.002f) {
            audioLevel *= exp(-16f * dtSeconds)
            for (i in 0..8) barLevels[i] *= exp(-16f * dtSeconds)
        } else {
            audioLevel = 0f
            barLevels.fill(0f)
        }

        if (sendFlashT > 0.005f) sendFlashT *= exp(-10f * dtSeconds) else sendFlashT = 0f
    }

    private fun needsAnimation(): Boolean {
        if (state != DictationController.State.IDLE) return true
        if (inputActive || inputActiveT > 0.005f) return true
        val targetBar = if (errorText.isNotBlank()) 1f else 0f
        if (abs(barVis - targetBar) > 0.005f) return true
        return sendFlashT > 0.005f
    }

    private fun errorShake(now: Long): Float {
        if (state != DictationController.State.ERROR) return 0f
        val elapsed = (now - stateEnteredAt).toFloat()
        if (elapsed >= 350f) return 0f
        val seconds = elapsed / 1000f
        return 2.5f * sin(seconds * 45f) * exp(-seconds * 8f)
    }

    private fun errorPulse(now: Long): Float {
        val elapsed = ((now - stateEnteredAt).coerceAtLeast(0L)) / 1000f
        return 0.5f - 0.5f * cos(elapsed * 7f)
    }

    private fun borderColor(now: Long): Int {
        val seconds = now / 1000f
        return when (state) {
            DictationController.State.IDLE -> {
                if (inputActiveT > 0.01f) {
                    val pulse = 0.5f + 0.5f * sin(seconds * 5f)
                    lerpColor(
                        PillSpec.BORDER_IDLE,
                        lerpColor(PillSpec.INPUT_GLOW_A, PillSpec.INPUT_GLOW_B, pulse),
                        inputActiveT,
                    )
                } else {
                    PillSpec.BORDER_IDLE
                }
            }
            DictationController.State.RECORDING -> {
                val pulse = 0.5f + 0.5f * sin(seconds * 6f)
                lerpColor(PillSpec.ACCENT_RECORDING, PillSpec.ACCENT_RECORDING_LIGHT, pulse * 0.25f)
            }
            DictationController.State.TRANSCRIBING -> {
                val wave = 0.5f + 0.5f * sin(seconds * 4.5f)
                lerpColor(PillSpec.ACCENT_TRANSCRIBING_A, PillSpec.ACCENT_TRANSCRIBING_B, wave)
            }
            DictationController.State.SUCCESS -> PillSpec.ACCENT_SUCCESS
            DictationController.State.ERROR -> lerpColor(
                PillSpec.ACCENT_ERROR_RED,
                PillSpec.ACCENT_ERROR_AMBER,
                errorPulse(now),
            )
        }
    }

    private companion object {
        const val LONG_PRESS_MS = 500L
        const val DRAG_THRESHOLD_DP = 5f
    }
}

/** Frame interval for the idle "text field active" glow pulse (about 30 fps). */
private const val IDLE_FRAME_MS = 33L

private fun approach(current: Float, target: Float, rate: Float, dtSeconds: Float): Float =
    current + (target - current) * (1f - exp(-rate * dtSeconds))

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t.coerceIn(0f, 1f)

private fun withAlpha(color: Int, alpha: Float): Int {
    val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
    return (color and 0x00FFFFFF) or (a shl 24)
}

private fun lerpColor(from: Int, to: Int, t: Float): Int {
    val f = t.coerceIn(0f, 1f)
    val r = ((from shr 16 and 0xFF) + ((to shr 16 and 0xFF) - (from shr 16 and 0xFF)) * f).roundToInt()
    val g = ((from shr 8 and 0xFF) + ((to shr 8 and 0xFF) - (from shr 8 and 0xFF)) * f).roundToInt()
    val b = ((from and 0xFF) + ((to and 0xFF) - (from and 0xFF)) * f).roundToInt()
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}

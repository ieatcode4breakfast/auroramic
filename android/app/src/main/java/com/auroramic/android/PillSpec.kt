package com.auroramic.android

/**
 * Exact desktop geometry and colours from ui.py, expressed in desktop pixels.
 * [SCALE] maps one desktop pixel to 0.8 dp on Android.
 */
object PillSpec {
    const val SCALE = 0.8f

    const val WINDOW_WIDTH = 220f
    const val WINDOW_HEIGHT = 164f
    const val TOP_CENTER_X = 110f
    const val TOP_CENTER_Y = 50f
    const val TOP_BUTTON_SIZE = 74f

    const val BAR_PILL_WIDTH = 166f
    const val BAR_PILL_HEIGHT = 44f
    const val BAR_CENTER_X = TOP_CENTER_X
    const val BAR_CENTER_Y = 119f

    const val TOAST_PILL_WIDTH = 188f
    const val TOAST_MIN_WIDTH = 128f
    const val TOAST_PILL_HEIGHT = 38f
    const val TOAST_CENTER_Y = 116f
    const val TOAST_MAX_TEXT_WIDTH = 156f
    const val TOAST_HORIZONTAL_PADDING = 36f
    const val TOAST_FONT_PX = 12f

    const val SEND_TAB_LEFT = 118f
    const val SEND_TAB_RIGHT = 188f
    const val SEND_TAB_CENTER_X = 153f
    const val SEND_TAB_WIDTH = 70f
    const val SEND_TAB_HEIGHT = 50f
    const val SEND_TAB_RADIUS = 15f
    const val SEND_ICON_CENTER_X = 166.5f

    const val MAX_RECORD_SECONDS = 60
    const val SUCCESS_DURATION_MS = 450L
    const val ERROR_DURATION_MS = 2600L

    // Window content bounds (desktop px). Tight compact bounds keep idle touch
    // interception strictly around the visible mic + Send pill so there is no
    // invisible dead zone and the pill can be dragged flush to the left edge.
    // The recording bar / error toast lives in a separate overlay window anchored
    // below the mic window, so the mic window's origin and size never change.
    const val COMPACT_LEFT = 58f
    const val COMPACT_TOP = 0f
    const val COMPACT_RIGHT = 204f
    const val COMPACT_BOTTOM = 104f
    const val BAR_WINDOW_LEFT = 0f
    const val BAR_WINDOW_TOP = 90f
    const val BAR_WINDOW_RIGHT = 220f
    const val BAR_WINDOW_BOTTOM = 158f
    const val EXPANDED_LEFT = 0f
    const val EXPANDED_TOP = 0f
    const val EXPANDED_RIGHT = 220f
    const val EXPANDED_BOTTOM = 158f

    val BAR_ENVELOPE = floatArrayOf(0.55f, 0.72f, 0.88f, 0.98f, 1f, 0.98f, 0.88f, 0.72f, 0.55f)

    val BG_PILL = 0xFF141418.toInt()
    val BORDER_IDLE = 0xFF2D2D35.toInt()
    val BORDER_HOVER = 0xFF4B4B5A.toInt()
    val ACCENT_RECORDING = 0xFFFF4757.toInt()
    val ACCENT_RECORDING_LIGHT = 0xFFFF7682.toInt()
    val ACCENT_TRANSCRIBING_A = 0xFF5352ED.toInt()
    val ACCENT_TRANSCRIBING_B = 0xFF70A1FF.toInt()
    val ACCENT_SUCCESS = 0xFF2ED573.toInt()
    val ACCENT_ERROR_AMBER = 0xFFFFA502.toInt()
    val ACCENT_ERROR_RED = 0xFFFF4757.toInt()
    val TIMER_TEXT = 0xFFE6E8F0.toInt()
    val TIMER_URGENT = 0xFFFF6B78.toInt()
    val CANCEL_ICON = 0xFFCCD0DC.toInt()
    val INPUT_GLOW_A = 0xFF00E5FF.toInt()
    val INPUT_GLOW_B = 0xFF38F9D7.toInt()
    val SEND_ICON = 0xFF0084FF.toInt()
    val SEND_ICON_HOVER = 0xFF38A8FF.toInt()
    val SEND_ICON_FLASH = 0xFF9BDCFF.toInt()
    val BAR_LOW = 0xFFD7DAE2.toInt()
    val WHITE = 0xFFFFFFFF.toInt()
}

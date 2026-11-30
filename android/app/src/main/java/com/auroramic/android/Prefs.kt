package com.auroramic.android

import android.content.Context

/** Private app storage: Groq key and the floating overlay position. */
object Prefs {
    private const val FILE = "auroramic"
    private const val KEY_API_KEY = "groq_api_key"
    private const val KEY_FRAME_X = "overlay_frame_x_dp"
    private const val KEY_FRAME_Y = "overlay_frame_y_dp"
    private const val KEY_MIC_REQUESTED = "mic_permission_requested"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun apiKey(context: Context): String? =
        prefs(context).getString(KEY_API_KEY, null)?.takeIf { it.isNotBlank() }

    fun saveApiKey(context: Context, key: String) {
        prefs(context).edit().putString(KEY_API_KEY, key).apply()
    }

    fun frameX(context: Context): Float? =
        if (prefs(context).contains(KEY_FRAME_X)) prefs(context).getFloat(KEY_FRAME_X, 0f) else null

    fun frameY(context: Context): Float? =
        if (prefs(context).contains(KEY_FRAME_Y)) prefs(context).getFloat(KEY_FRAME_Y, 0f) else null

    fun saveFrame(context: Context, x: Float, y: Float) {
        prefs(context).edit().putFloat(KEY_FRAME_X, x).putFloat(KEY_FRAME_Y, y).apply()
    }

    fun micRequested(context: Context): Boolean =
        prefs(context).getBoolean(KEY_MIC_REQUESTED, false)

    fun setMicRequested(context: Context) {
        prefs(context).edit().putBoolean(KEY_MIC_REQUESTED, true).apply()
    }
}

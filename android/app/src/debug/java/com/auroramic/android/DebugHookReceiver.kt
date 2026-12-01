package com.auroramic.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Debug-only: drives the accessibility insertion path from adb for device tests.
 * adb shell am broadcast -n com.auroramic.android/.DebugHookReceiver -a com.auroramic.android.DEBUG_INSERT --es text "hello"
 */
class DebugHookReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val action = intent.action
        val text = intent.getStringExtra("text").orEmpty()
        DictationController.launchDebug {
            val result = when (action) {
                "com.auroramic.android.DEBUG_INSERT" -> DictationController.debugInsert(text)
                "com.auroramic.android.DEBUG_ENTER" -> DictationController.debugEnter()
                else -> "unknown action"
            }
            Log.i("AuroraWhisperDebug", "$action -> $result")
            pending.resultData = result
            pending.finish()
        }
    }
}

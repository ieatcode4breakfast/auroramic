package com.auroramic.android

/** Countdown label formatting for the 60-second recording window. */
object TimerFormat {
    const val MAX_SECONDS = 60

    fun secondsLeft(elapsedMs: Long): Int {
        val elapsedSeconds = (elapsedMs.coerceAtLeast(0L) / 1000L).toInt()
        return (MAX_SECONDS - elapsedSeconds).coerceIn(0, MAX_SECONDS)
    }

    fun label(secondsLeft: Int): String {
        val seconds = secondsLeft.coerceIn(0, MAX_SECONDS)
        return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
    }

    fun labelForElapsed(elapsedMs: Long): String = label(secondsLeft(elapsedMs))
}

package com.auroramic.android

import org.junit.Assert.assertEquals
import org.junit.Test

class TimerFormatTest {

    @Test
    fun `full minute is formatted as 1 colon 00`() {
        assertEquals("1:00", TimerFormat.label(60))
    }

    @Test
    fun `single digit seconds are zero padded`() {
        assertEquals("0:09", TimerFormat.label(9))
        assertEquals("0:00", TimerFormat.label(0))
        assertEquals("0:59", TimerFormat.label(59))
    }

    @Test
    fun `elapsed time counts down from sixty`() {
        assertEquals(60, TimerFormat.secondsLeft(0))
        assertEquals(59, TimerFormat.secondsLeft(1_000))
        assertEquals(60, TimerFormat.secondsLeft(999))
        assertEquals(51, TimerFormat.secondsLeft(9_200))
        assertEquals(0, TimerFormat.secondsLeft(60_000))
        assertEquals(0, TimerFormat.secondsLeft(90_000))
    }

    @Test
    fun `negative elapsed is treated as the start`() {
        assertEquals(60, TimerFormat.secondsLeft(-500))
        assertEquals("1:00", TimerFormat.labelForElapsed(-500))
    }

    @Test
    fun `labels are clamped to the recording window`() {
        assertEquals("1:00", TimerFormat.label(120))
        assertEquals("0:00", TimerFormat.label(-3))
    }
}

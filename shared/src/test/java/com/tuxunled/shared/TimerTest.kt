package com.tuxunled.shared

import org.junit.Assert.assertEquals
import org.junit.Test

/** Pins the auto-off timer presets and countdown text (v0.7.0). */
class TimerTest {

    @Test
    fun presetDurationsAreRight() {
        assertEquals(0L, TimerPreset.NONE.millis)
        assertEquals(300_000L, TimerPreset.FIVE.millis)
        assertEquals(600_000L, TimerPreset.TEN.millis)
        assertEquals(1_800_000L, TimerPreset.THIRTY.millis)
        assertEquals(3_600_000L, TimerPreset.SIXTY.millis)
    }

    @Test
    fun freshTimerShowsFullMinutes() {
        assertEquals("5:00", formatTimerRemaining(300_000L))
        assertEquals("10:00", formatTimerRemaining(600_000L))
        assertEquals("30:00", formatTimerRemaining(1_800_000L))
        assertEquals("60:00", formatTimerRemaining(3_600_000L))
    }

    @Test
    fun countdownRoundsUpToNextSecond() {
        // Just under a minute left still reads as a full minute.
        assertEquals("1:00", formatTimerRemaining(59_999L))
        assertEquals("5:00", formatTimerRemaining(299_500L))
        assertEquals("0:01", formatTimerRemaining(1L))
        assertEquals("0:01", formatTimerRemaining(999L))
    }

    @Test
    fun midCountdownFormatsMinutesAndSeconds() {
        assertEquals("4:59", formatTimerRemaining(299_000L))
        assertEquals("29:59", formatTimerRemaining(1_799_000L))
        assertEquals("0:07", formatTimerRemaining(7_000L))
    }

    @Test
    fun zeroAndNegativeShowZero() {
        assertEquals("0:00", formatTimerRemaining(0L))
        assertEquals("0:00", formatTimerRemaining(-5_000L))
    }
}

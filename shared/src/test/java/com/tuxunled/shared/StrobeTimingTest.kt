package com.tuxunled.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pins the strobe rate mapping (shared, v0.6.0). */
class StrobeTimingTest {

    @Test
    fun slowestIsTwoHertz() {
        assertEquals(2.0, strobeHertzForPercent(0), 0.001)
        assertEquals(2, strobeHertzDisplay(0))
        assertEquals(250L, strobeHalfPeriodMs(0))
    }

    @Test
    fun fastestIsTwentyHertz() {
        assertEquals(20.0, strobeHertzForPercent(100), 0.001)
        assertEquals(20, strobeHertzDisplay(100))
        assertEquals(25L, strobeHalfPeriodMs(100))
    }

    @Test
    fun defaultPercentIsAboutTenHertz() {
        // 2 + 44 * 18 / 100 = 9.92Hz, displayed as 10,
        // half a cycle 50ms on / 50ms off.
        assertEquals(44, STROBE_DEFAULT_PERCENT)
        assertEquals(9.92, strobeHertzForPercent(44), 0.001)
        assertEquals(10, strobeHertzDisplay(44))
        assertEquals(50L, strobeHalfPeriodMs(44))
    }

    @Test
    fun midSliderIsElevenHertz() {
        assertEquals(11.0, strobeHertzForPercent(50), 0.001)
        assertEquals(11, strobeHertzDisplay(50))
        assertEquals(45L, strobeHalfPeriodMs(50))
    }

    @Test
    fun rateRisesAndHalfPeriodFallsWithTheSlider() {
        var lastHz = 0.0
        var lastHalf = Long.MAX_VALUE
        for (percent in 0..100 step 5) {
            val hz = strobeHertzForPercent(percent)
            val half = strobeHalfPeriodMs(percent)
            assertTrue(hz >= lastHz)
            assertTrue(half <= lastHalf)
            lastHz = hz
            lastHalf = half
        }
    }

    @Test
    fun halfPeriodAlwaysInRange() {
        for (percent in 0..100) {
            val half = strobeHalfPeriodMs(percent)
            assertTrue(half in 25L..250L)
        }
    }

    @Test
    fun outOfRangePercentsAreClamped() {
        assertEquals(2.0, strobeHertzForPercent(-10), 0.001)
        assertEquals(20.0, strobeHertzForPercent(150), 0.001)
        assertEquals(250L, strobeHalfPeriodMs(-10))
        assertEquals(25L, strobeHalfPeriodMs(150))
    }
}

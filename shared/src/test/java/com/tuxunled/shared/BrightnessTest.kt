package com.tuxunled.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pins the 0-100% -> hardware strength mapping (shared). */
class BrightnessTest {

    @Test
    fun zeroPercentIsOff() {
        assertEquals(0, brightnessPercentToLevel(0, 5))
        assertEquals(0, brightnessPercentToLevel(0, 1))
    }

    @Test
    fun onePercentIsMinimumLevel() {
        assertEquals(1, brightnessPercentToLevel(1, 5))
        assertEquals(1, brightnessPercentToLevel(1, 10))
    }

    @Test
    fun hundredPercentIsMaximum() {
        assertEquals(5, brightnessPercentToLevel(100, 5))
        assertEquals(10, brightnessPercentToLevel(100, 10))
    }

    @Test
    fun middleIsLinearAndRounded() {
        // 50% of 1..5 -> 1 + round(49*4/99) = 3
        assertEquals(3, brightnessPercentToLevel(50, 5))
        // 25% of 1..5 -> 1 + round(24*4/99) = 2
        assertEquals(2, brightnessPercentToLevel(25, 5))
    }

    @Test
    fun outOfRangeIsClamped() {
        assertEquals(0, brightnessPercentToLevel(-10, 5))
        assertEquals(5, brightnessPercentToLevel(150, 5))
    }

    @Test
    fun noStrengthControlIsJustOnOrOff() {
        assertEquals(1, brightnessPercentToLevel(50, 1))
        assertEquals(1, brightnessPercentToLevel(100, 1))
        assertEquals(0, brightnessPercentToLevel(0, 1))
    }

    @Test
    fun levelsNeverLeaveRange() {
        for (max in 1..10) {
            for (percent in -5..105) {
                val level = brightnessPercentToLevel(percent, max)
                assertTrue(level in 0..max)
            }
        }
    }

    @Test
    fun screenBrightnessZeroIsNoOverride() {
        assertEquals(-1f, screenBrightnessForPercent(0))
        assertEquals(-1f, screenBrightnessForPercent(-10))
    }

    @Test
    fun screenBrightnessIsLinearWithVisibleFloor() {
        assertEquals(0.02f, screenBrightnessForPercent(1))
        assertEquals(0.5f, screenBrightnessForPercent(50))
        assertEquals(1.0f, screenBrightnessForPercent(100))
    }

    @Test
    fun screenBrightnessOutOfRangeIsClamped() {
        assertEquals(1.0f, screenBrightnessForPercent(150))
    }
}

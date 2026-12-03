package com.tuxunled.shared

import org.junit.Assert.assertEquals
import org.junit.Test

class OverheatTest {

    @Test
    fun batteryAtThresholdTriggers() {
        assertEquals(true, isOverheated(45f, 45, false))
        assertEquals(true, isOverheated(46.5f, 45, false))
        assertEquals(false, isOverheated(44.9f, 45, false))
    }

    @Test
    fun thresholdIsRespected() {
        assertEquals(false, isOverheated(44f, 50, false))
        assertEquals(true, isOverheated(50f, 50, false))
        assertEquals(true, isOverheated(41f, 40, false))
        assertEquals(false, isOverheated(39f, 40, false))
    }

    @Test
    fun severeThermalStatusTriggersOnItsOwn() {
        assertEquals(true, isOverheated(30f, 45, true))
        assertEquals(true, isOverheated(null, 45, true))
    }

    @Test
    fun missingBatteryReadingNeverTriggersAlone() {
        assertEquals(false, isOverheated(null, 45, false))
    }

    @Test
    fun defaultsAreInRange() {
        assertEquals(45, OVERHEAT_DEFAULT_THRESHOLD_C)
        assertEquals(40, OVERHEAT_MIN_THRESHOLD_C)
        assertEquals(50, OVERHEAT_MAX_THRESHOLD_C)
    }
}

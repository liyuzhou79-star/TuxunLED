package com.tuxunled.shared

import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Strobe (flashing) rate from a 0-100 slider percent.
 *
 * The slider is frequency, not brightness: 0% is the slowest
 * (about 2 flashes per second) and 100% the fastest (about
 * 20 per second), linear in between. The flash intensity is
 * still the brightness value — the slider only changes how
 * fast it blinks.
 *
 * Pure functions, pinned by unit tests in StrobeTimingTest.
 * Shared by the modern and legacy modules (v0.6.0): one copy,
 * one test, instead of the same numbers pasted in both.
 */

/** The slider percent that gives the default ~10Hz rate:
 * 2 + 44 * 18 / 100 = 9.92Hz, which displays as 10. */
const val STROBE_DEFAULT_PERCENT = 44

/** Flashes per second for a slider percent (2.0..20.0). */
fun strobeHertzForPercent(percent: Int): Double {
    val p = percent.coerceIn(0, 100)
    return 2.0 + p * 18.0 / 100.0
}

/** Whole flashes per second, for the on-screen number. */
fun strobeHertzDisplay(percent: Int): Int =
    strobeHertzForPercent(percent).roundToInt()

/**
 * Half a flash cycle in milliseconds: the light stays on for
 * this long, then off for the same. 10Hz is 50ms on / 50ms
 * off; 2Hz is 250ms on / 250ms off; 20Hz is 25ms on / 25ms off.
 */
fun strobeHalfPeriodMs(percent: Int): Long {
    val hz = strobeHertzForPercent(percent)
    return (500.0 / hz).roundToLong()
}

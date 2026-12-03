package com.tuxunled.shared

import kotlin.math.ceil

/**
 * Auto-off timer presets (v0.7.0): the light turns itself off
 * after the chosen time, or never.
 *
 * Pure functions, pinned by unit tests in TimerTest. Shared by
 * the modern and legacy modules: one copy, one test, instead of
 * the same numbers pasted in both.
 */

/** Auto-off choices. NONE is the default: no timer. */
enum class TimerPreset(val minutes: Int) {
    NONE(0),
    FIVE(5),
    TEN(10),
    THIRTY(30),
    SIXTY(60);

    /** The delay in milliseconds before the light turns off. */
    val millis: Long get() = minutes * 60_000L
}

/**
 * Remaining time as "M:SS" for the on-screen countdown. Rounds
 * UP to the next whole second, so a fresh 5-minute timer shows
 * "5:00" instead of "4:59", and "0:01" is the last thing shown
 * before the light goes out.
 */
fun formatTimerRemaining(remainingMs: Long): String {
    val totalSeconds = ceil(remainingMs.coerceAtLeast(0L) / 1000.0).toLong()
    return "${totalSeconds / 60}:${(totalSeconds % 60).toString().padStart(2, '0')}"
}

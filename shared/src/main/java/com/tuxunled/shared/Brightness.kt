package com.tuxunled.shared

/**
 * Maps a 0-100 brightness percent to a hardware torch strength
 * level for a camera whose maximum strength is [maxStrength].
 *
 * Pure function, pinned by unit tests in BrightnessTest:
 * 0% -> 0 (off), 1% -> 1, 100% -> maxStrength, linear in between
 * (rounded, never out of range). With maxStrength <= 1 the device
 * has no strength control at all: anything above 0 is just level 1.
 *
 * Shared by the modern and legacy modules (v0.3.0): one copy,
 * one test, instead of the same function pasted in both.
 */
fun brightnessPercentToLevel(percent: Int, maxStrength: Int): Int {
    if (maxStrength <= 1) return if (percent <= 0) 0 else 1
    val p = percent.coerceIn(0, 100)
    if (p == 0) return 0
    val level = 1 + ((p - 1) * (maxStrength - 1) + 49) / 99
    return level.coerceIn(1, maxStrength)
}

/**
 * Maps a 0-100 screen brightness percent to a Window
 * screenBrightness value (0.02..1.0). 0% (or less) means "no
 * override": the window keeps the system brightness, so the
 * caller returns BRIGHTNESS_OVERRIDE_NONE (-1f) instead.
 *
 * Pure function, pinned by unit tests in BrightnessTest.
 * The 0.02 floor keeps a 1% screen just visible instead of
 * pitch black — a screen light that goes fully black at 1%
 * would look broken.
 */
fun screenBrightnessForPercent(percent: Int): Float {
    if (percent <= 0) return -1f
    val p = percent.coerceIn(1, 100)
    return maxOf(0.02f, p / 100f)
}

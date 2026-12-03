package com.tuxunled.shared

/**
 * Overheat stop (v0.8.0): when the phone gets too hot, the light
 * either warns or turns itself off — the user's choice, stored in
 * SharedPreferences. The trigger is a battery temperature the
 * user sets (40-50°C, default 45°C), or the system thermal status
 * reaching "severe" (a fixed rule, not settable: Android does not
 * hand apps the camera module's own temperature, so the battery
 * and the system thermal status are the honest signals).
 *
 * Pure function, pinned by unit tests in OverheatTest. Shared by
 * the modern and legacy modules: one copy, one test, instead of
 * the same check pasted in both.
 */

/** Default battery-temperature trigger, °C. */
const val OVERHEAT_DEFAULT_THRESHOLD_C = 45

/** The threshold slider's ends, °C. */
const val OVERHEAT_MIN_THRESHOLD_C = 40
const val OVERHEAT_MAX_THRESHOLD_C = 50

/**
 * True when the light must act: the system thermal status is
 * severe (or worse), or the battery temperature reached the
 * user's threshold. batteryTempC is null when the battery
 * temperature could not be read — then only the thermal status
 * can trigger, never a missing reading.
 */
fun isOverheated(
    batteryTempC: Float?,
    thresholdC: Int,
    thermalSevere: Boolean
): Boolean {
    if (thermalSevere) return true
    return batteryTempC != null && batteryTempC >= thresholdC
}

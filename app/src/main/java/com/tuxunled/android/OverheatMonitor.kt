package com.tuxunled.android

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import com.tuxunled.shared.OVERHEAT_DEFAULT_THRESHOLD_C
import com.tuxunled.shared.isOverheated

/**
 * Overheat watch (v0.8.0): while the light is on, the battery
 * temperature and the system thermal status are checked every 15
 * seconds. The trigger is a battery temperature the user sets
 * (40-50°C, default 45°C), or the system thermal status reaching
 * "severe" (a fixed rule, not settable). Android does not hand
 * apps the camera module's own temperature, so the battery and
 * the system thermal status are the honest signals — the page
 * says so in plain words.
 *
 * The battery temperature is read from the sticky
 * ACTION_BATTERY_CHANGED broadcast: no receiver to register, no
 * lifecycle to manage. The thermal status is PowerManager
 * (API 29+ — the modern module's minSdk). The pure trigger check
 * lives in :shared (isOverheated) and is pinned by unit tests.
 */
class OverheatMonitor(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(
        "tuxunled_prefs", Context.MODE_PRIVATE
    )

    /** The user's battery-temperature trigger, °C. */
    val thresholdC: Int
        get() = prefs.getInt(
            "overheat_threshold_c", OVERHEAT_DEFAULT_THRESHOLD_C
        )

    /** True when the user chose "turn the light off" (the
     * default); false means "just remind me". */
    val actionClose: Boolean
        get() = prefs.getString("overheat_action", "close") != "remind"

    /** The master switch (v0.9.0): off means no overheat
     * monitoring at all. Stored in prefs, default on. */
    val enabled: Boolean
        get() = prefs.getBoolean("overheat_enabled", true)

    /** True while a "keep using it" suppression is running:
     * 10 minutes from the tap, or until the phone cools down
     * (clearSuppression). Stored in prefs so it survives a
     * rotation or a relaunch inside the window. */
    fun isSuppressed(): Boolean {
        val until = prefs.getLong("overheat_suppressed_until_ms", 0L)
        return until > System.currentTimeMillis()
    }

    /** Start the 10-minute suppression (v0.9.0). */
    fun suppressFor10Min() {
        prefs.edit().putLong(
            "overheat_suppressed_until_ms",
            System.currentTimeMillis() + 10 * 60 * 1000L
        ).apply()
    }

    /** Lift the suppression early: the phone has cooled below
     * the trigger, so the next real overheat must warn again. */
    fun clearSuppression() {
        prefs.edit().remove("overheat_suppressed_until_ms").apply()
    }

    /** Battery temperature in °C, or null when unreadable. */
    fun batteryTempC(): Float? {
        val intent = appContext.registerReceiver(
            null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        ) ?: return null
        val tenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)
        if (tenths < 0) return null
        return tenths / 10f
    }

    /** True when the system thermal status is severe or worse. */
    fun thermalSevere(): Boolean {
        val pm = appContext.getSystemService(Context.POWER_SERVICE)
            as? PowerManager ?: return false
        return pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
    }

    /** True when the light must act right now. */
    fun isOverheated(): Boolean =
        isOverheated(batteryTempC(), thresholdC, thermalSevere())
}

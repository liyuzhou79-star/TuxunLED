package com.tuxunled.android.legacy

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Haptic feedback, always on in v0.2.0 (there is no toggle yet —
 * a vibration switch is scheduled for v0.16.0). VIBRATE is a
 * normal permission, so nothing is asked at runtime. Every call
 * is best-effort: a device without a vibrator just stays silent.
 */
class Haptics(context: Context) {
    private val vibrator: Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE)
                as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }.getOrNull()

    /** Short buzz when the power button is tapped. */
    fun click() = buzz(30L)

    /** Light buzz when the brightness slider is released. */
    fun light() = buzz(20L)

    private fun buzz(millis: Long) {
        val v = vibrator ?: return
        runCatching {
            if (v.hasVibrator()) {
                v.vibrate(
                    VibrationEffect.createOneShot(
                        millis, VibrationEffect.DEFAULT_AMPLITUDE
                    )
                )
            }
        }
    }
}

package com.tuxunled.android

import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build

/**
 * Maps a 0-100 brightness percent to a hardware torch strength
 * level for a camera whose maximum strength is [maxStrength].
 *
 * Pure function, pinned by unit tests in BrightnessTest:
 * 0% -> 0 (off), 1% -> 1, 100% -> maxStrength, linear in between
 * (rounded, never out of range). With maxStrength <= 1 the device
 * has no strength control at all: anything above 0 is just level 1.
 */
fun brightnessPercentToLevel(percent: Int, maxStrength: Int): Int {
    if (maxStrength <= 1) return if (percent <= 0) 0 else 1
    val p = percent.coerceIn(0, 100)
    if (p == 0) return 0
    val level = 1 + ((p - 1) * (maxStrength - 1) + 49) / 99
    return level.coerceIn(1, maxStrength)
}

/**
 * Torch control with real brightness (Android 13+ strength API).
 *
 * How brightness really works: on Android 13+ the camera HAL may
 * advertise CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL
 * greater than 1; only then does turnOnTorchWithStrengthLevel
 * change the real light level. Otherwise the flash is on/off only
 * and [supportsBrightness] is false — the UI then disables the
 * slider and says so in plain words instead of pretending.
 */
class TorchController(context: Context) {
    private val cameraManager =
        context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val cameraId: String? = findFlashCameraId()

    /** False on devices with no flash unit at all. */
    val hasFlash: Boolean get() = cameraId != null

    /** Maximum torch strength level (1 = on/off only). */
    val maxTorchStrength: Int = run {
        val id = cameraId ?: return@run 1
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@run 1
        try {
            cameraManager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL)
                ?: 1
        } catch (e: CameraAccessException) {
            1
        }
    }

    /** True only when the hardware can really change brightness. */
    val supportsBrightness: Boolean get() = maxTorchStrength > 1

    /** True while the torch is on (tracked here so a brightness
     * drag can never switch a dark torch on by accident). */
    var isOn: Boolean = false
        private set

    private fun findFlashCameraId(): String? {
        return try {
            cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (e: CameraAccessException) {
            null
        }
    }

    /** Turn the torch on at [brightnessPercent] (0-100), or off.
     * Returns false when the hardware call failed. */
    fun setTorch(on: Boolean, brightnessPercent: Int = 100): Boolean {
        val id = cameraId ?: return false
        return try {
            if (!on) {
                cameraManager.setTorchMode(id, false)
                isOn = false
                true
            } else {
                val level = brightnessPercentToLevel(
                    brightnessPercent, maxTorchStrength
                )
                if (level <= 0) return false
                if (supportsBrightness &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ) {
                    cameraManager.turnOnTorchWithStrengthLevel(id, level)
                } else {
                    cameraManager.setTorchMode(id, true)
                }
                isOn = true
                true
            }
        } catch (e: CameraAccessException) {
            false
        } catch (e: IllegalArgumentException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }

    /**
     * Change brightness while the torch is already on. Returns
     * false (and changes nothing) when the torch is off or the
     * device cannot really change brightness. A percent of 0
     * switches the torch off.
     */
    fun applyBrightness(brightnessPercent: Int): Boolean {
        val id = cameraId ?: return false
        if (!isOn) return false
        if (brightnessPercent <= 0) return setTorch(false)
        if (!supportsBrightness) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        return try {
            val level = brightnessPercentToLevel(
                brightnessPercent, maxTorchStrength
            )
            cameraManager.turnOnTorchWithStrengthLevel(id, level)
            true
        } catch (e: CameraAccessException) {
            false
        } catch (e: IllegalArgumentException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }
}

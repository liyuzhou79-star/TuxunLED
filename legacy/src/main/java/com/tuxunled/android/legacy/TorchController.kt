package com.tuxunled.android.legacy

import android.content.Context
import android.hardware.Camera
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import com.tuxunled.shared.brightnessPercentToLevel

/**
 * Torch control for old devices, with real brightness where the
 * hardware allows it (Android 13+ strength API).
 *
 * API 23 and up: CameraManager.setTorchMode, and on Android 13+
 * turnOnTorchWithStrengthLevel when the HAL advertises
 * FLASH_INFO_STRENGTH_MAXIMUM_LEVEL greater than 1. API 21-22
 * predates setTorchMode, so those fall back to the legacy Camera
 * API (FLASH_MODE_TORCH + startPreview) — on/off only, never
 * pretending to change brightness.
 *
 * v0.3.0 (deep optimisation for old / low-end phones): the
 * camera lookup is lazy (v0.2.0 did it in the constructor,
 * during Activity.onCreate). The legacy Camera object is opened
 * only while the torch is on and released the moment it goes
 * off, so a low-memory phone never holds a camera it is not
 * using. Brightness drags are throttled too: when the dragged
 * percent maps to the level already applied, no second binder
 * call is made.
 */
class TorchController(context: Context) {
    private val appContext = context.applicationContext

    private val cameraManager: CameraManager by lazy {
        appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    }

    private val cameraId: String? by lazy { findFlashCameraId() }

    private var legacyCamera: Camera? = null

    /** False on devices with no flash unit at all. */
    val hasFlash: Boolean get() = cameraId != null

    /** Maximum torch strength level (1 = on/off only). */
    val maxTorchStrength: Int by lazy {
        val id = cameraId ?: return@lazy 1
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@lazy 1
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

    /** Hardware level last applied by [applyBrightness]/[setTorch]
     * (-1 = none / off). Drags that map to this level skip the
     * hardware call entirely. */
    private var lastAppliedLevel: Int = -1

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
        // Local copy: cameraId is a lazy property (no backing
        // field), so it cannot be smart-cast after a null check.
        val id = cameraId ?: return false
        if (!on) lastAppliedLevel = -1
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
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
                        cameraManager.turnOnTorchWithStrengthLevel(
                            id, level
                        )
                    } else {
                        cameraManager.setTorchMode(id, true)
                    }
                    lastAppliedLevel = level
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
        } else {
            val ok = setTorchLegacy(on)
            if (ok) {
                isOn = on
                if (!on) lastAppliedLevel = -1
            }
            ok
        }
    }

    /**
     * Change brightness while the torch is already on. Returns
     * false (and changes nothing) when the torch is off or the
     * device cannot really change brightness. A percent of 0
     * switches the torch off. When the percent maps to the level
     * already applied, the hardware is not called again.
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
            if (level == lastAppliedLevel) return true
            cameraManager.turnOnTorchWithStrengthLevel(id, level)
            lastAppliedLevel = level
            true
        } catch (e: CameraAccessException) {
            false
        } catch (e: IllegalArgumentException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun setTorchLegacy(on: Boolean): Boolean {
        return try {
            if (on) {
                val camera = Camera.open()
                legacyCamera = camera
                val params = camera.parameters
                params.flashMode = Camera.Parameters.FLASH_MODE_TORCH
                camera.parameters = params
                camera.startPreview()
            } else {
                legacyCamera?.let {
                    val params = it.parameters
                    params.flashMode = Camera.Parameters.FLASH_MODE_OFF
                    it.parameters = params
                    it.stopPreview()
                    it.release()
                }
                legacyCamera = null
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}

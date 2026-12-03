package com.tuxunled.android.legacy

import android.content.Context
import android.hardware.Camera
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build

/**
 * Minimal torch control for old devices.
 *
 * API 23 and up: CameraManager.setTorchMode. API 21-22 predates
 * setTorchMode, so those fall back to the legacy Camera API
 * (FLASH_MODE_TORCH + startPreview).
 */
class TorchController(context: Context) {
    private val cameraManager =
        context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val cameraId: String? = findFlashCameraId()
    private var legacyCamera: Camera? = null

    /** False on devices with no flash unit at all. */
    val hasFlash: Boolean get() = cameraId != null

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

    /** Returns false when the hardware call failed. */
    fun setTorch(on: Boolean): Boolean {
        if (cameraId == null) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                cameraManager.setTorchMode(cameraId, on)
                true
            } catch (e: CameraAccessException) {
                false
            } catch (e: IllegalArgumentException) {
                false
            } catch (e: SecurityException) {
                false
            }
        } else {
            setTorchLegacy(on)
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

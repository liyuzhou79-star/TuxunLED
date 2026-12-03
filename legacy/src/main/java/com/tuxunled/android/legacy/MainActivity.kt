package com.tuxunled.android.legacy

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.drawable.TransitionDrawable
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * v0.1.0 legacy: one big power button, one status line.
 *
 * Motion follows the same design-card standard as the modern
 * module, done with the View animation system: press scales to
 * 0.95 and springs back (OvershootInterpolator), the button face
 * crossfades 300ms (TransitionDrawable), the halo diffuses out
 * (scale 0.8 -> 1 + alpha 0 -> 1, 300ms), and the status text
 * fades out/in over 300ms total.
 */
class MainActivity : AppCompatActivity() {
    private lateinit var torch: TorchController
    private lateinit var powerButton: Button
    private lateinit var statusText: TextView
    private lateinit var haloView: View
    private lateinit var allowButton: Button
    private lateinit var faceTransition: TransitionDrawable
    private var torchOn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        torch = TorchController(this)
        powerButton = findViewById(R.id.power_button)
        statusText = findViewById(R.id.status_text)
        haloView = findViewById(R.id.halo_view)
        allowButton = findViewById(R.id.allow_button)

        faceTransition = TransitionDrawable(
            arrayOf(
                ContextCompat.getDrawable(this, R.drawable.btn_power_off),
                ContextCompat.getDrawable(this, R.drawable.btn_power_on)
            )
        )
        powerButton.background = faceTransition
        haloView.scaleX = 0.8f
        haloView.scaleY = 0.8f
        haloView.alpha = 0f

        // Press scale 0.95, spring back on release.
        powerButton.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    powerButton.animate()
                        .scaleX(0.95f).scaleY(0.95f)
                        .setDuration(100).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    powerButton.animate()
                        .scaleX(1f).scaleY(1f)
                        .setDuration(300)
                        .setInterpolator(OvershootInterpolator(2f))
                        .start()
                }
            }
            false
        }
        powerButton.setOnClickListener { toggleTorch() }
        allowButton.setOnClickListener {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.CAMERA), REQUEST_CAMERA
            )
        }

        if (!torch.hasFlash) {
            setStatus(R.string.no_flash)
            powerButton.isEnabled = false
        } else if (!hasCameraPermission()) {
            showRationale()
        }
    }

    private fun hasCameraPermission() =
        ContextCompat.checkSelfPermission(
            this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

    private fun showRationale() {
        AlertDialog.Builder(this)
            .setTitle(R.string.permission_title)
            .setMessage(R.string.permission_text)
            .setPositiveButton(R.string.allow) { _, _ ->
                ActivityCompat.requestPermissions(
                    this, arrayOf(Manifest.permission.CAMERA), REQUEST_CAMERA
                )
            }
            .setNegativeButton(R.string.not_now, null)
            .show()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_CAMERA) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            allowButton.visibility = View.GONE
            setStatus(R.string.status_off)
        } else {
            allowButton.visibility = View.VISIBLE
            setStatus(R.string.need_permission)
        }
    }

    private fun toggleTorch() {
        if (!hasCameraPermission() || !torch.hasFlash) return
        val next = !torchOn
        if (torch.setTorch(next)) {
            torchOn = next
            // Button face crossfade, 300ms.
            if (next) faceTransition.startTransition(300)
            else faceTransition.reverseTransition(300)
            powerButton.setText(
                if (next) R.string.turn_off else R.string.turn_on
            )
            powerButton.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (next) R.color.text_on_amber else R.color.text_primary
                )
            )
            // Halo diffusion: scale 0.8 -> 1 + alpha 0 -> 1.
            if (next) {
                haloView.animate()
                    .scaleX(1f).scaleY(1f).alpha(1f)
                    .setDuration(300)
                    .setInterpolator(OvershootInterpolator(1.5f))
                    .start()
            } else {
                haloView.animate()
                    .scaleX(0.8f).scaleY(0.8f).alpha(0f)
                    .setDuration(300)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
            }
            setStatus(if (next) R.string.status_on else R.string.status_off)
        } else {
            setStatus(R.string.torch_error)
        }
    }

    /** Status text fades out, swaps, fades in: 300ms total. */
    private fun setStatus(resId: Int) {
        val text = getString(resId)
        if (statusText.text.toString() == text) return
        statusText.animate()
            .alpha(0f)
            .setDuration(150)
            .withEndAction {
                statusText.setText(resId)
                statusText.animate().alpha(1f).setDuration(150).start()
            }
            .start()
    }

    override fun onDestroy() {
        if (!isChangingConfigurations) {
            runCatching { torch.setTorch(false) }
        }
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_CAMERA = 1
    }
}

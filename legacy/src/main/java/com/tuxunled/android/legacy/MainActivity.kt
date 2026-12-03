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
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * v0.3.0 legacy: one big power button, one status line, plus a
 * brightness slider (0-100%) and haptic feedback (always on).
 *
 * Motion follows the same design-card standard as the modern
 * module, done with the View animation system: press scales to
 * 0.95 and springs back (OvershootInterpolator), the button face
 * crossfades 300ms (TransitionDrawable), the halo diffuses out
 * (scale 0.8 -> 1 + alpha 0 -> 1, 300ms), and the status text
 * fades out/in over 300ms total. The brightness number follows
 * the thumb at once; the slider grows slightly while it is held.
 */
class MainActivity : AppCompatActivity() {
    private lateinit var torch: TorchController
    private lateinit var haptics: Haptics
    private lateinit var powerButton: Button
    private lateinit var statusText: TextView
    private lateinit var haloView: View
    private lateinit var allowButton: Button
    private lateinit var brightnessValueText: TextView
    private lateinit var brightnessSeekBar: SeekBar
    private lateinit var brightnessNoteText: TextView
    private lateinit var faceTransition: TransitionDrawable
    private var torchOn = false
    private var brightness = 100

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        torch = TorchController(this)
        haptics = Haptics(this)
        powerButton = findViewById(R.id.power_button)
        statusText = findViewById(R.id.status_text)
        haloView = findViewById(R.id.halo_view)
        allowButton = findViewById(R.id.allow_button)
        brightnessValueText = findViewById(R.id.brightness_value_text)
        brightnessSeekBar = findViewById(R.id.brightness_seekbar)
        brightnessNoteText = findViewById(R.id.brightness_note_text)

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

        // Signature check, fresh launch only (not after a
        // rotation): a non-official install gets one plain-language
        // warning and nothing more — the torch keeps working.
        if (savedInstanceState == null && !isOfficialInstall(this)) {
            AlertDialog.Builder(this)
                .setTitle(R.string.tamper_title)
                .setMessage(R.string.tamper_text)
                .setPositiveButton(R.string.tamper_dismiss, null)
                .show()
        }

        // Brightness slider: the number follows the thumb at once,
        // the real light changes at once while the torch is on,
        // and letting go buzzes lightly. While off, the value is
        // just remembered for the next switch-on.
        brightnessSeekBar.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: SeekBar, progress: Int, fromUser: Boolean
                ) {
                    if (!fromUser) return
                    brightness = progress
                    brightnessValueText.text =
                        getString(R.string.brightness_value, progress)
                    if (torchOn) {
                        if (progress <= 0) {
                            // Dragged to dark: light out.
                            if (torch.setTorch(false)) {
                                torchOn = false
                                applyTorchUi(false)
                            }
                        } else {
                            torch.applyBrightness(progress)
                            // Only the number changes while dragging:
                            // swap it at once, no fade, or the text
                            // would flicker mid-drag.
                            setStatusTextInstant(
                                getString(
                                    R.string.status_on_brightness, progress
                                )
                            )
                        }
                    }
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) {
                    // Thumb held: grow slightly, 150ms.
                    seekBar.animate()
                        .scaleX(1.05f).scaleY(1.1f)
                        .setDuration(150).start()
                }

                override fun onStopTrackingTouch(seekBar: SeekBar) {
                    seekBar.animate()
                        .scaleX(1f).scaleY(1f)
                        .setDuration(200).start()
                    haptics.light()
                }
            }
        )

        if (!torch.hasFlash) {
            setStatus(R.string.no_flash)
            powerButton.isEnabled = false
            brightnessValueText.visibility = View.GONE
            brightnessSeekBar.visibility = View.GONE
            brightnessNoteText.visibility = View.GONE
        } else {
            if (!torch.supportsBrightness) {
                // Honest fallback: this flash cannot really change
                // brightness, so the slider stays put and the page
                // says so instead of pretending.
                brightnessSeekBar.isEnabled = false
                brightnessNoteText.visibility = View.VISIBLE
            }
            if (!hasCameraPermission()) {
                showRationale()
            }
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
        // Pressing power always lights up: a stored 0% (dragged
        // to dark) is bumped back to full first.
        val level = if (next && brightness <= 0) {
            brightness = 100
            brightnessSeekBar.progress = 100
            brightnessValueText.text =
                getString(R.string.brightness_value, 100)
            100
        } else {
            brightness
        }
        if (torch.setTorch(next, level)) {
            torchOn = next
            applyTorchUi(next)
            haptics.click()
        } else {
            setStatus(R.string.torch_error)
        }
    }

    /** Button face, halo and status for the new torch state. */
    private fun applyTorchUi(on: Boolean) {
        // Button face crossfade, 300ms.
        if (on) faceTransition.startTransition(300)
        else faceTransition.reverseTransition(300)
        powerButton.setText(
            if (on) R.string.turn_off else R.string.turn_on
        )
        powerButton.setTextColor(
            ContextCompat.getColor(
                this,
                if (on) R.color.text_on_amber else R.color.text_primary
            )
        )
        // Halo diffusion: scale 0.8 -> 1 + alpha 0 -> 1.
        if (on) {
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
        if (on) {
            setStatusText(
                getString(R.string.status_on_brightness, brightness)
            )
        } else {
            setStatus(R.string.status_off)
        }
    }

    /** Status text fades out, swaps, fades in: 300ms total. */
    private fun setStatus(resId: Int) {
        setStatusText(getString(resId))
    }

    /** Same text swap with no animation: only for the brightness
     * number changing while the slider is dragged. */
    private fun setStatusTextInstant(text: String) {
        statusText.animate().cancel()
        statusText.alpha = 1f
        statusText.text = text
    }

    private fun setStatusText(text: String) {
        if (statusText.text.toString() == text) return
        statusText.animate()
            .alpha(0f)
            .setDuration(150)
            .withEndAction {
                statusText.text = text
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

package com.tuxunled.android.legacy

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.drawable.TransitionDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import com.tuxunled.shared.STROBE_DEFAULT_PERCENT
import com.tuxunled.shared.screenBrightnessForPercent
import com.tuxunled.shared.sosCycle
import com.tuxunled.shared.strobeHalfPeriodMs
import com.tuxunled.shared.strobeHertzDisplay

/**
 * v0.6.0 legacy: one big power button, one status line, a
 * brightness slider (0-100%), haptic feedback (always on), and
 * a mode row: torch | screen | SOS | strobe. Screen mode turns
 * the flash off and lights the whole screen white instead, at
 * the slider's brightness, keeping the screen awake only while
 * it is on. SOS mode blinks ...---... in a loop (shared
 * timing); the halo pulses in Morse rhythm with the flash,
 * while the button face stays amber for the whole signal.
 * Strobe mode flips the flash on/off at the slider's rate
 * (2-20 flashes per second, shared timing); the halo snaps
 * with each flip, and the button face stays amber while it
 * is flashing.
 * * Motion follows the same design-card standard as the modern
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
    private lateinit var rootScroll: View
    private lateinit var powerButton: Button
    private lateinit var statusText: TextView
    private lateinit var haloView: View
    private lateinit var allowButton: Button
    private lateinit var brightnessValueText: TextView
    private lateinit var brightnessSeekBar: SeekBar
    private lateinit var brightnessNoteText: TextView
    private lateinit var modeTorchButton: Button
    private lateinit var modeScreenButton: Button
    private lateinit var modeSosButton: Button
    private lateinit var modeStrobeButton: Button
    private lateinit var faceTransition: TransitionDrawable
    private var torchOn = false
    private var brightness = 100
    // Mode (v0.6.0): torch, screen light, SOS, or strobe.
    // torchOn is shared as the light-on state — true means
    // "the light is on" in either mode, and in SOS mode it
    // means "the signal is sending", in strobe mode "it is
    // flashing".
    private var mode = Mode.TORCH
    // SOS blink phase (v0.5.0): the loop sets this on every
    // step, so the halo pulses in Morse rhythm with the real
    // flash. Only read while mode is SOS and torchOn is true,
    // so a stale value can never show.
    private var sosBlink = false
    // Strobe (v0.6.0): the slider is frequency here, not
    // brightness, so the rate has its own 0-100 value —
    // brightness keeps meaning flash intensity and is left
    // alone when the mode changes. Default 44% is about
    // 10 flashes per second (shared STROBE_DEFAULT_PERCENT).
    private var strobePercent = STROBE_DEFAULT_PERCENT
    // Strobe blink phase: the loop flips this every half
    // cycle, so the halo snaps with the real flash. Only read
    // while mode is STROBE and torchOn is true.
    private var strobeBlink = false
    // Which half of a strobe cycle we are in: true = lit.
    private var strobeLit = false
    private val strobeHandler = Handler(Looper.getMainLooper())
    // The SOS cycle, from the shared sosCycle() (v0.5.0):
    // ...---..., short 200ms, long 600ms, 1000ms dark at the
    // end of a cycle before it loops.
    private val sosSteps = sosCycle()
    private var sosStepIndex = 0
    private val sosHandler = Handler(Looper.getMainLooper())

    /**
     * One SOS step per post: set the flash, update the blink,
     * then post the next step. The guard at the top stops the
     * loop the moment the mode changes or the power goes off —
     * and every way out (mode switch, power off, app exit) also
     * removes this callback and kills the flash synchronously,
     * so no step can re-light the torch after the stop.
     */
    private val sosRunnable = object : Runnable {
        override fun run() {
            if (mode != Mode.SOS || !torchOn) return
            val step = sosSteps[sosStepIndex]
            if (step.on) {
                if (brightness <= 0) {
                    // Dragged to dark: this step stays dark
                    // but the signal keeps running.
                    runCatching { torch.setTorch(false) }
                    sosBlink = false
                } else if (torch.setTorch(true, brightness)) {
                    sosBlink = true
                } else {
                    torchOn = false
                    stopSos()
                    applyTorchUi(false)
                    setStatus(R.string.torch_error)
                    return
                }
            } else {
                runCatching { torch.setTorch(false) }
                sosBlink = false
            }
            applySosButtonBlink()
            sosStepIndex = (sosStepIndex + 1) % sosSteps.size
            sosHandler.postDelayed(this, step.durationMs)
        }
    }

    /** Start the SOS loop from the first step. */
    private fun startSos() {
        sosStepIndex = 0
        sosBlink = false
        sosHandler.post(sosRunnable)
    }

    /** Stop the SOS loop and kill the flash at once. */
    private fun stopSos() {
        sosHandler.removeCallbacks(sosRunnable)
        sosBlink = false
        runCatching { torch.setTorch(false) }
    }

    /** SOS blink: the halo pulses in Morse rhythm with the
     * flash, set instantly per step (no 300ms fade — a fade
     * would smooth a 200ms blink into a mush). The button face
     * stays amber for the whole signal. */
    private fun applySosButtonBlink() {
        if (mode != Mode.SOS || !torchOn) return
        haloView.animate().cancel()
        if (sosBlink) {
            haloView.scaleX = 1f
            haloView.scaleY = 1f
            haloView.alpha = 1f
        } else {
            haloView.scaleX = 0.8f
            haloView.scaleY = 0.8f
            haloView.alpha = 0f
        }
    }

    /**
     * One strobe half-cycle per post: flip the flash, update
     * the blink, then post the next half-cycle. The rate is
     * re-read every half-cycle (shared strobeHalfPeriodMs),
     * so a slider drag takes effect within one flip. The
     * guard at the top stops the loop the moment the mode
     * changes or the power goes off — and every way out (mode
     * switch, power off, app exit) also removes this callback
     * and kills the flash synchronously, so no step can
     * re-light the torch after the stop.
     */
    private val strobeRunnable = object : Runnable {
        override fun run() {
            if (mode != Mode.STROBE || !torchOn) return
            if (strobeLit) {
                if (brightness <= 0) {
                    runCatching { torch.setTorch(false) }
                    strobeBlink = false
                } else if (torch.setTorch(true, brightness)) {
                    strobeBlink = true
                } else {
                    torchOn = false
                    stopStrobe()
                    applyTorchUi(false)
                    setStatus(R.string.torch_error)
                    return
                }
            } else {
                runCatching { torch.setTorch(false) }
                strobeBlink = false
            }
            applyStrobeButtonBlink()
            strobeLit = !strobeLit
            strobeHandler.postDelayed(this, strobeHalfPeriodMs(strobePercent))
        }
    }

    /** Start the strobe loop, lit first. */
    private fun startStrobe() {
        strobeLit = true
        strobeBlink = false
        strobeHandler.post(strobeRunnable)
    }

    /** Stop the strobe loop and kill the flash at once. */
    private fun stopStrobe() {
        strobeHandler.removeCallbacks(strobeRunnable)
        strobeBlink = false
        runCatching { torch.setTorch(false) }
    }

    /** Strobe blink: the halo snaps with each flip, set
     * instantly per half-cycle (no fade — at 20Hz a half
     * cycle is 25ms, and any fade would smooth the flashing
     * into a mush). The button face stays amber while it is
     * flashing. */
    private fun applyStrobeButtonBlink() {
        if (mode != Mode.STROBE || !torchOn) return
        haloView.animate().cancel()
        if (strobeBlink) {
            haloView.scaleX = 1f
            haloView.scaleY = 1f
            haloView.alpha = 1f
        } else {
            haloView.scaleX = 0.8f
            haloView.scaleY = 0.8f
            haloView.alpha = 0f
        }
    }

    /**
     * The slider shows brightness in every mode except strobe,
     * where it shows the flash rate. Call it on every mode
     * switch so the thumb and the number never show the other
     * mode's value. Setting progress in code fires
     * onProgressChanged with fromUser=false, which returns
     * early — no side effects.
     */
    private fun syncSliderToMode() {
        if (mode == Mode.STROBE) {
            brightnessSeekBar.progress = strobePercent
            brightnessValueText.text = getString(
                R.string.strobe_value,
                strobeHertzDisplay(strobePercent)
            )
        } else {
            brightnessSeekBar.progress = brightness
            brightnessValueText.text =
                getString(R.string.brightness_value, brightness)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        torch = TorchController(this)
        haptics = Haptics(this)
        rootScroll = findViewById(R.id.root_scroll)
        powerButton = findViewById(R.id.power_button)
        statusText = findViewById(R.id.status_text)
        haloView = findViewById(R.id.halo_view)
        allowButton = findViewById(R.id.allow_button)
        brightnessValueText = findViewById(R.id.brightness_value_text)
        brightnessSeekBar = findViewById(R.id.brightness_seekbar)
        brightnessNoteText = findViewById(R.id.brightness_note_text)
        modeTorchButton = findViewById(R.id.mode_torch_button)
        modeScreenButton = findViewById(R.id.mode_screen_button)
        modeSosButton = findViewById(R.id.mode_sos_button)
        modeStrobeButton = findViewById(R.id.mode_strobe_button)
        modeTorchButton.setOnClickListener { switchMode(Mode.TORCH) }
        modeScreenButton.setOnClickListener { switchMode(Mode.SCREEN) }
        modeSosButton.setOnClickListener { switchMode(Mode.SOS) }
        modeStrobeButton.setOnClickListener { switchMode(Mode.STROBE) }
        updateModeRow()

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
                    if (mode == Mode.STROBE) {
                        // Strobe: the slider is frequency, not
                        // brightness — the intensity stays as it
                        // was. The loop re-reads the rate every
                        // half cycle, so a drag takes effect
                        // within one flip. 0% still flashes,
                        // just at the slowest 2Hz — dragging
                        // left never turns the light off.
                        strobePercent = progress
                        val hz = strobeHertzDisplay(progress)
                        brightnessValueText.text =
                            getString(R.string.strobe_value, hz)
                        // Only the number changes while dragging:
                        // swap it at once, no fade, or the text
                        // would flicker.
                        if (torchOn) {
                            setStatusTextInstant(
                                getString(R.string.status_strobe_on, hz)
                            )
                        }
                        return
                    }
                    brightness = progress
                    brightnessValueText.text =
                        getString(R.string.brightness_value, progress)
                    if (mode == Mode.SCREEN) {
                        // Screen brightness follows at once
                        // (applyScreenUi sets the window value);
                        // dragging to 0% turns the light off.
                        if (torchOn) {
                            if (progress <= 0) {
                                torchOn = false
                                applyTorchUi(false)
                                applyScreenUi()
                            } else {
                                applyScreenUi()
                                // Only the number changes while
                                // dragging: swap it at once, no
                                // fade, or the text would flicker.
                                setStatusTextInstant(
                                    getString(
                                        R.string.status_screen_on_brightness,
                                        progress
                                    )
                                )
                            }
                        }
                        return
                    }
                    if (mode == Mode.SOS) {
                        // SOS: the loop reads the brightness on
                        // its next step, so a drag just takes
                        // effect then. Dragging to 0% stops the
                        // signal, like the other modes.
                        if (torchOn && progress <= 0) {
                            torchOn = false
                            stopSos()
                            applyTorchUi(false)
                        }
                        return
                    }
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
            modeSosButton.isEnabled = false
            modeStrobeButton.isEnabled = false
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
        // The dialog was asked for in torch mode; if the user has
        // since switched to screen, SOS or strobe mode, the light
        // and the status there do not depend on this answer (in
        // SOS / strobe mode the signal stays paused until the
        // power button is pressed again).
        if (mode != Mode.TORCH) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            allowButton.visibility = View.GONE
            setStatus(R.string.status_off)
        } else {
            allowButton.visibility = View.VISIBLE
            setStatus(R.string.need_permission)
        }
    }

    private fun toggleTorch() {
        if (mode == Mode.SOS || mode == Mode.STROBE) {
            // SOS / strobe: the power button starts and stops
            // the signal. Turning it off stops the loop and
            // kills the flash at once; turning it on restarts
            // the loop. A stored 0% is bumped back to full
            // first, like the other modes.
            val next = !torchOn
            if (next && brightness <= 0) {
                brightness = 100
                if (mode != Mode.STROBE) {
                    // In strobe mode the slider shows the flash
                    // rate, not brightness — leave it alone.
                    brightnessSeekBar.progress = 100
                    brightnessValueText.text =
                        getString(R.string.brightness_value, 100)
                }
            }
            torchOn = next
            if (next) {
                if (!hasCameraPermission() || !torch.hasFlash) {
                    torchOn = false
                    if (!torch.hasFlash) {
                        setStatus(R.string.no_flash)
                    } else {
                        setStatus(R.string.need_permission)
                        allowButton.visibility = View.VISIBLE
                    }
                    return
                }
                applyTorchUi(true)
                if (mode == Mode.SOS) startSos() else startStrobe()
            } else {
                if (mode == Mode.SOS) stopSos() else stopStrobe()
                applyTorchUi(false)
            }
            haptics.click()
            return
        }
        if (mode == Mode.SCREEN) {
            // Screen light: no flash and no permission needed,
            // so it works on flash-less devices too.
            val next = !torchOn
            if (next && brightness <= 0) {
                brightness = 100
                brightnessSeekBar.progress = 100
                brightnessValueText.text =
                    getString(R.string.brightness_value, 100)
            }
            torchOn = next
            applyTorchUi(next)
            applyScreenUi()
            haptics.click()
            return
        }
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
        // Halo diffusion: scale 0.8 -> 1 + alpha 0 -> 1 — but
        // only for the flash. In screen mode the white screen
        // itself is the light, so the halo stays out. In SOS
        // mode the loop drives the halo per step instead (see
        // applySosButtonBlink), so this only sets the starting
        // state.
        if (on && mode != Mode.SCREEN) {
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
            if (mode == Mode.SCREEN) {
                setStatusText(
                    getString(
                        R.string.status_screen_on_brightness, brightness
                    )
                )
            } else if (mode == Mode.SOS) {
                setStatusText(getString(R.string.status_sos_on))
            } else if (mode == Mode.STROBE) {
                setStatusText(
                    getString(
                        R.string.status_strobe_on,
                        strobeHertzDisplay(strobePercent)
                    )
                )
            } else {
                setStatusText(
                    getString(R.string.status_on_brightness, brightness)
                )
            }
        } else {
            if (mode == Mode.SCREEN) {
                setStatusText(getString(R.string.status_screen_off))
            } else if (mode == Mode.SOS) {
                setStatusText(getString(R.string.status_sos_off))
            } else if (mode == Mode.STROBE) {
                setStatusText(getString(R.string.status_strobe_off))
            } else {
                setStatus(R.string.status_off)
            }
        }
    }

    /**
     * Mode switch. Screen mode kills the flash (torchOn stays as
     * the light-on state); SOS mode starts the signal at once
     * (torchOn is forced on — SOS is on by itself); strobe mode
     * starts flashing at once (same); switching back to torch
     * re-lights the flash only when permission and a flash are
     * there, and restores the system screen brightness either
     * way. Leaving SOS or strobe stops the loop and kills the
     * flash first, so no step can re-light it after.
     */
    private fun switchMode(to: Mode) {
        if (mode == to) return
        if (mode == Mode.SOS) {
            stopSos()
        }
        if (mode == Mode.STROBE) {
            stopStrobe()
        }
        mode = to
        updateModeRow()
        syncSliderToMode()
        when (to) {
            Mode.SCREEN -> {
                if (torchOn) {
                    runCatching { torch.setTorch(false) }
                }
                // The screen light needs no permission; the
                // torch's allow button and "cannot dim" note do
                // not apply.
                allowButton.visibility = View.GONE
                brightnessNoteText.visibility = View.GONE
                // A flash-less device can still use the screen:
                // show the slider and enable the button for it.
                // (The SOS button stays disabled: SOS needs a
                // flash.)
                if (!torch.hasFlash) {
                    brightnessValueText.visibility = View.VISIBLE
                    brightnessSeekBar.visibility = View.VISIBLE
                    powerButton.isEnabled = true
                }
                brightnessSeekBar.isEnabled = true
                applyTorchUi(torchOn)
                applyScreenUi()
            }
            Mode.SOS -> {
                // SOS is on by itself: entering it starts the
                // signal whatever the power switch said before.
                torchOn = true
                // No flash: the button is disabled, so this is
                // only a safety net.
                if (!torch.hasFlash) {
                    torchOn = false
                    setStatus(R.string.no_flash)
                    return
                }
                if (!hasCameraPermission()) {
                    torchOn = false
                    setStatus(R.string.need_permission)
                    allowButton.visibility = View.VISIBLE
                    return
                }
                applyTorchUi(true)
                startSos()
            }
            Mode.STROBE -> {
                // Strobe is on by itself too: entering it
                // starts flashing whatever the power switch
                // said before. A stored 0% brightness would
                // leave the flash dark, so bump it to full
                // first, like the other modes do on power-on.
                if (brightness <= 0) {
                    brightness = 100
                }
                torchOn = true
                // No flash: the button is disabled, so this is
                // only a safety net.
                if (!torch.hasFlash) {
                    torchOn = false
                    setStatus(R.string.no_flash)
                    return
                }
                if (!hasCameraPermission()) {
                    torchOn = false
                    setStatus(R.string.need_permission)
                    allowButton.visibility = View.VISIBLE
                    return
                }
                // In strobe mode the slider is frequency, which
                // always works — the "cannot dim" note does not
                // apply, and the slider is always enabled.
                brightnessNoteText.visibility = View.GONE
                brightnessSeekBar.isEnabled = true
                applyTorchUi(true)
                startStrobe()
                // Safety warning, once per device: flashing
                // light can be unpleasant, and people with
                // photosensitive epilepsy should not look at
                // it. The strobe starts anyway — the warning
                // is a reminder, not a gate.
                val prefs = getSharedPreferences(
                    "tuxunled_prefs", Context.MODE_PRIVATE
                )
                if (!prefs.getBoolean("strobe_warning_shown", false)) {
                    prefs.edit()
                        .putBoolean("strobe_warning_shown", true).apply()
                    AlertDialog.Builder(this)
                        .setTitle(R.string.strobe_warning_title)
                        .setMessage(R.string.strobe_warning_text)
                        .setPositiveButton(
                            R.string.strobe_warning_dismiss, null
                        )
                        .show()
                }
            }
            Mode.TORCH -> {
                applyScreenUi() // restores screen brightness + dark bg
                if (!torch.hasFlash) {
                    // The light was the screen; there is no flash
                    // to go back to — reset the shared on-state
                    // too, or the button would show "on" while
                    // nothing is lit.
                    torchOn = false
                    powerButton.isEnabled = false
                    brightnessValueText.visibility = View.GONE
                    brightnessSeekBar.visibility = View.GONE
                    applyTorchUi(false)
                    setStatus(R.string.no_flash)
                    return
                }
                brightnessSeekBar.isEnabled = torch.supportsBrightness
                if (!torch.supportsBrightness) {
                    brightnessNoteText.visibility = View.VISIBLE
                }
                if (torchOn) {
                    if (hasCameraPermission()) {
                        if (!torch.setTorch(true, brightness)) {
                            torchOn = false
                            applyTorchUi(false)
                            setStatus(R.string.torch_error)
                        } else {
                            applyTorchUi(true)
                        }
                    } else {
                        torchOn = false
                        applyTorchUi(false)
                        setStatus(R.string.need_permission)
                        allowButton.visibility = View.VISIBLE
                    }
                } else {
                    applyTorchUi(false)
                    if (!hasCameraPermission()) {
                        setStatus(R.string.need_permission)
                        allowButton.visibility = View.VISIBLE
                    }
                }
            }
        }
    }

    /**
     * Screen light: white background + window brightness +
     * keep the screen awake, only while the screen light is on.
     * Anything else restores the dark background, the system
     * screen brightness and lets the screen sleep again.
     */
    private fun applyScreenUi() {
        val screenLight = mode == Mode.SCREEN && torchOn && brightness > 0
        if (screenLight) {
            rootScroll.setBackgroundColor(
                ContextCompat.getColor(this, android.R.color.white)
            )
            statusText.setTextColor(
                ContextCompat.getColor(this, R.color.text_on_amber)
            )
            brightnessValueText.setTextColor(
                ContextCompat.getColor(this, R.color.text_on_amber)
            )
            val params = window.attributes
            params.screenBrightness = screenBrightnessForPercent(brightness)
            window.attributes = params
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            rootScroll.setBackgroundColor(
                ContextCompat.getColor(this, R.color.background)
            )
            statusText.setTextColor(
                ContextCompat.getColor(this, R.color.text_primary)
            )
            brightnessValueText.setTextColor(
                ContextCompat.getColor(this, R.color.text_primary)
            )
            val params = window.attributes
            params.screenBrightness =
                WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = params
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    /** Mode row: the current mode is amber, the others dark. */
    private fun updateModeRow() {
        styleModeButton(modeTorchButton, mode == Mode.TORCH)
        styleModeButton(modeScreenButton, mode == Mode.SCREEN)
        styleModeButton(modeSosButton, mode == Mode.SOS)
        styleModeButton(modeStrobeButton, mode == Mode.STROBE)
    }

    private fun styleModeButton(button: Button, selected: Boolean) {
        ViewCompat.setBackgroundTintList(
            button,
            ColorStateList.valueOf(
                ContextCompat.getColor(
                    this,
                    if (selected) R.color.amber else R.color.surface_variant
                )
            )
        )
        button.setTextColor(
            ContextCompat.getColor(
                this,
                if (selected) R.color.text_on_amber else R.color.text_primary
            )
        )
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
            // Stop the SOS and strobe loops first (they also
            // kill the flash), so no posted step can re-light
            // the torch after the app is gone.
            stopSos()
            stopStrobe()
            runCatching { torch.setTorch(false) }
            // The window dies with the activity, but restore the
            // screen brightness explicitly anyway so a finishing
            // activity never leaves the override behind.
            runCatching {
                val params = window.attributes
                params.screenBrightness =
                    WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = params
                window.clearFlags(
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                )
            }
        }
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_CAMERA = 1
    }

    /** The light mode: torch, screen light, SOS, or strobe. */
    private enum class Mode { TORCH, SCREEN, SOS, STROBE }
}

package com.tuxunled.android.legacy

import android.Manifest
import android.animation.Animator
import android.animation.Keyframe
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.drawable.TransitionDrawable
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.Toolbar
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.view.ViewCompat
import com.tuxunled.shared.OVERHEAT_DEFAULT_THRESHOLD_C
import com.tuxunled.shared.STROBE_DEFAULT_PERCENT
import com.tuxunled.shared.TimerPreset
import com.tuxunled.shared.formatTimerRemaining
import com.tuxunled.shared.isOverheated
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
 * 0.95 and springs back with a v0.10.0 keyframe bounce
 * (current -> 1.06 -> 1.0, 420ms), the button face
 * crossfades 300ms (TransitionDrawable), the halo diffuses out
 * (scale 0.8 -> 1 + alpha 0 -> 1, 300ms), and the status text
 * fades out/in over 300ms total. The brightness number follows
 * the thumb at once; the slider grows slightly while it is held.
 */
class MainActivity : BaseActivity() {
    private lateinit var torch: TorchController
    private lateinit var haptics: Haptics
    private lateinit var toolbar: Toolbar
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
    // Auto-off timer (v0.7.0): the light turns itself off after
    // 5/10/30/60 minutes, or never (NONE, the default). The
    // countdown only ticks while the light is on — the preset
    // waits if the light is off, and starts the moment it is
    // turned on. Switching modes does not cancel it; turning
    // the light off by hand does. Like the rest of the legacy
    // state it is a plain field, so a rotation loses it (the
    // modern module keeps it in rememberSaveable); killing the
    // app loses it too — no background keep-alive.
    private lateinit var timerNoneButton: Button
    private lateinit var timer5Button: Button
    private lateinit var timer10Button: Button
    private lateinit var timer30Button: Button
    private lateinit var timer60Button: Button
    private lateinit var timerRemainingText: TextView
    private var timerPreset = TimerPreset.NONE
    private var timerRemainingMs = 0L
    private val timerHandler = Handler(Looper.getMainLooper())
    // Overheat stop (v0.8.0): while the light is on, the battery
    // temperature is checked every 15 seconds. The legacy track
    // has no thermal-status API (it starts at API 29), so the
    // battery is the only signal here. On trigger, either turn
    // the light off at once (the default) or warn and keep it on.
    private val overheatHandler = Handler(Looper.getMainLooper())
    private var overheatWarned = false
    private val overheatRunnable = object : Runnable {
        override fun run() {
            if (!torchOn) return
            fireOverheatIfNeeded()
            if (torchOn) {
                overheatHandler.postDelayed(this, 15_000L)
            }
        }
    }
    private lateinit var faceTransition: TransitionDrawable
    private var torchOn = false
    // v0.10.0 bounce: the release animator (keyframes
    // current -> 1.06 -> 1.0), kept so a new press can
    // cancel it mid-flight instead of fighting it.
    private var bounceAnimator: Animator? = null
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
                    cancelTimer()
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
                    cancelTimer()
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
     * One timer tick per second (v0.7.0): count down while a
     * preset is armed and the light is on, then turn the light
     * off and say so in plain words. The guard stops the
     * ticking the moment the light goes off — the preset itself
     * is only cleared by cancelTimer() (a manual switch-off),
     * so a pause does not eat it. Every way out (mode switch,
     * power off, app exit) also removes this callback, so no
     * tick can fire after the stop.
     */
    private val timerRunnable = object : Runnable {
        override fun run() {
            if (timerPreset == TimerPreset.NONE || !torchOn) return
            timerRemainingMs = (timerRemainingMs - 1000L).coerceAtLeast(0L)
            if (timerRemainingMs <= 0L) {
                // Time is up: the light goes off, whatever mode
                // it was in (SOS / strobe loops are stopped
                // first, so no step can re-light it), and a
                // plain note says so.
                if (mode == Mode.SOS) stopSos()
                if (mode == Mode.STROBE) stopStrobe()
                runCatching { torch.setTorch(false) }
                torchOn = false
                timerPreset = TimerPreset.NONE
                applyTorchUi(false)
                applyScreenUi()
                updateTimerUi()
                AlertDialog.Builder(this@MainActivity)
                    .setTitle(R.string.timer_done_title)
                    .setMessage(R.string.timer_done_text)
                    .setPositiveButton(R.string.timer_done_dismiss, null)
                    .show()
                return
            }
            updateTimerRemainingText()
            timerHandler.postDelayed(this, 1000L)
        }
    }

    /** Start (or resume) the ticking: only while a preset is
     * armed and the light is on. Removing the callback first
     * keeps a second copy from ever running. */
    private fun kickTimer() {
        timerHandler.removeCallbacks(timerRunnable)
        if (timerPreset != TimerPreset.NONE && torchOn) {
            timerHandler.postDelayed(timerRunnable, 1000L)
        }
    }

    /** Cancel the timer outright: back to "never". Called
     * whenever the light is turned off by hand. */
    private fun cancelTimer() {
        timerHandler.removeCallbacks(timerRunnable)
        timerPreset = TimerPreset.NONE
        timerRemainingMs = 0L
        updateTimerUi()
    }

    /** Battery temperature in °C, or null when unreadable.
     * Read from the sticky ACTION_BATTERY_CHANGED broadcast:
     * no receiver to register, no lifecycle to manage. */
    private fun batteryTempC(): Float? {
        val intent = registerReceiver(
            null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        ) ?: return null
        val tenths = intent.getIntExtra(
            BatteryManager.EXTRA_TEMPERATURE, -1
        )
        if (tenths < 0) return null
        return tenths / 10f
    }

    /** The user's battery-temperature trigger, °C. */
    private fun overheatThreshold(): Int {
        return getSharedPreferences("tuxunled_prefs", MODE_PRIVATE)
            .getInt(
                "overheat_threshold_c", OVERHEAT_DEFAULT_THRESHOLD_C
            )
    }

    /** True when the user chose "turn the light off" (the
     * default); false means "just remind me". */
    private fun overheatActionClose(): Boolean {
        return getSharedPreferences("tuxunled_prefs", MODE_PRIVATE)
            .getString("overheat_action", "close") != "remind"
    }

    /** The master switch (v0.9.0): off means no overheat
     * monitoring at all. Stored in prefs, default on. */
    private fun overheatEnabled(): Boolean {
        return getSharedPreferences("tuxunled_prefs", MODE_PRIVATE)
            .getBoolean("overheat_enabled", true)
    }

    /** True while a "keep using it" suppression is running:
     * 10 minutes from the tap, or until the phone cools down
     * (clearOverheatSuppression). Stored in prefs so it
     * survives a rotation or a relaunch inside the window. */
    private fun isOverheatSuppressed(): Boolean {
        val until = getSharedPreferences("tuxunled_prefs", MODE_PRIVATE)
            .getLong("overheat_suppressed_until_ms", 0L)
        return until > System.currentTimeMillis()
    }

    /** Start the 10-minute suppression (v0.9.0). */
    private fun suppressOverheat10Min() {
        getSharedPreferences("tuxunled_prefs", MODE_PRIVATE).edit()
            .putLong(
                "overheat_suppressed_until_ms",
                System.currentTimeMillis() + 10 * 60 * 1000L
            ).apply()
    }

    /** Lift the suppression early: the phone has cooled below
     * the trigger, so the next real overheat must warn again. */
    private fun clearOverheatSuppression() {
        getSharedPreferences("tuxunled_prefs", MODE_PRIVATE).edit()
            .remove("overheat_suppressed_until_ms").apply()
    }

    /** Check once; if overheated, act and return true. Only
     * one warning per round: the flag resets when the light
     * goes off, so the next switch-on is watched again. The
     * master switch gates the whole watch, and a "keep using
     * it" suppression (10 minutes, or until the phone cools
     * down) blocks the dialog while it lasts (v0.9.0). */
    private fun fireOverheatIfNeeded(): Boolean {
        if (!torchOn || overheatWarned || !overheatEnabled()) return false
        if (!isOverheated(batteryTempC(), overheatThreshold(), false)) {
            // Cooled down: any suppression lifts early, so the
            // next real overheat warns again.
            clearOverheatSuppression()
            return false
        }
        if (isOverheatSuppressed()) return false
        overheatWarned = true
        if (overheatActionClose()) {
            turnOffForOverheat()
            showOverheatDialog(true)
        } else {
            haptics.click()
            showOverheatDialog(false)
        }
        return true
    }

    /** Turn the light off because it is too hot: stop the
     * SOS / strobe loops first, so no step can re-light it,
     * then kill the flash and cancel the timer. */
    private fun turnOffForOverheat() {
        if (mode == Mode.SOS) stopSos()
        if (mode == Mode.STROBE) stopStrobe()
        runCatching { torch.setTorch(false) }
        torchOn = false
        applyTorchUi(false)
        applyScreenUi()
        cancelTimer()
    }

    /** Re-light after the user taps "keep using it" on the
     * overheat dialog (v0.9.0): the light was turned off for
     * cooling down (close mode), and the tap means "I want
     * the light back". Torch mode needs a hardware call;
     * screen / SOS / strobe resume from torchOn = true. A
     * stored 0% is bumped to full first, like the power
     * button does. */
    private fun relightAfterOverheat() {
        if (brightness <= 0) {
            brightness = 100
            if (mode != Mode.STROBE) {
                brightnessSeekBar.progress = 100
                brightnessValueText.text =
                    getString(R.string.brightness_value, 100)
            }
        }
        when (mode) {
            Mode.TORCH -> {
                if (!hasCameraPermission() || !torch.hasFlash) return
                if (torch.setTorch(true, brightness)) {
                    torchOn = true
                    applyTorchUi(true)
                } else {
                    setStatus(R.string.torch_error)
                }
            }
            Mode.SCREEN -> {
                torchOn = true
                applyTorchUi(true)
                applyScreenUi()
            }
            Mode.SOS -> {
                torchOn = true
                applyTorchUi(true)
                startSos()
            }
            Mode.STROBE -> {
                torchOn = true
                applyTorchUi(true)
                startStrobe()
            }
        }
    }

    /** The overheat note: "close" means the light was already
     * turned off for cooling down; "remind" means the light
     * is still on and the user decides. Two buttons (v0.9.0):
     * "keep using it" (true blue #1E88E5) closes the dialog and
     * buys a 10-minute suppression — and in close mode lights
     * the lamp again; "turn off and let it cool" (error
     * colour) leaves the light off. Dismissing by back press
     * behaves like the red button: with an overheated phone,
     * failing safe (light off) is the only honest default. */
    private fun showOverheatDialog(wasClosed: Boolean) {
        if (isFinishing) return
        val dialog = AlertDialog.Builder(this)
            .setTitle(
                if (wasClosed) R.string.overheat_close_title
                else R.string.overheat_warn_title
            )
            .setMessage(
                if (wasClosed) R.string.overheat_close_text
                else R.string.overheat_warn_text
            )
            .setPositiveButton(R.string.overheat_continue) { _, _ ->
                suppressOverheat10Min()
                if (wasClosed) {
                    relightAfterOverheat()
                }
            }
            .setNegativeButton(R.string.overheat_cool_down) { _, _ ->
                if (torchOn) {
                    turnOffForOverheat()
                }
            }
            .setOnCancelListener {
                if (torchOn) {
                    turnOffForOverheat()
                }
            }
            .create()
        dialog.setOnShowListener {
            // The negative button takes the error colour (M3
            // error, dark theme); the positive one is true blue
            // (#1E88E5) — one red, one blue, as the user asked —
            // not the amber theme primary.
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(
                ContextCompat.getColor(this, R.color.continue_blue)
            )
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(
                ContextCompat.getColor(this, R.color.error_red)
            )
        }
        dialog.show()
    }

    /** SOS / strobe gate (v0.9.0): tapping SOS or strobe asks
     * first, every time. The OK button stays grey until the
     * checkbox is ticked; Cancel leaves the mode and the
     * light exactly as they were. This replaces the v0.6.0
     * once-per-device strobe warning — one dialog only, never
     * two. */
    private fun askSignalConfirm(to: Mode) {
        if (mode == to) return
        val checkBox = CheckBox(this).apply {
            text = getString(R.string.signal_confirm_ack)
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (24 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 3, pad, 0)
            addView(checkBox)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.signal_confirm_title)
            .setMessage(R.string.signal_confirm_text)
            .setView(container)
            .setPositiveButton(R.string.signal_confirm_ok) { _, _ ->
                switchMode(to)
            }
            .setNegativeButton(R.string.signal_confirm_cancel, null)
            .create()
        dialog.setOnShowListener {
            val ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            ok.isEnabled = false
            checkBox.setOnCheckedChangeListener { _, checked ->
                ok.isEnabled = checked
            }
        }
        dialog.show()
    }

    /** (Re)start the watch: check at once, then every 15s
     * while the light is on. Called from applyTorchUi, the
     * one funnel every torch state change goes through. */
    private fun kickOverheatWatch() {
        overheatHandler.removeCallbacks(overheatRunnable)
        if (!torchOn) {
            overheatWarned = false
            return
        }
        overheatWarned = false
        if (!fireOverheatIfNeeded()) {
            overheatHandler.postDelayed(overheatRunnable, 15_000L)
        }
    }

    /** Stop the watch: the light is off. */
    private fun stopOverheatWatch() {
        overheatHandler.removeCallbacks(overheatRunnable)
        overheatWarned = false
    }

    /** Pick a timer preset: tapping a preset arms it (the
     * countdown starts at once if the light is already on, or
     * waits for the next switch-on). Tapping the preset that
     * is already running restarts it from the full time. */
    private fun selectTimer(preset: TimerPreset) {
        timerPreset = preset
        timerRemainingMs = preset.millis
        kickTimer()
        updateTimerUi()
        haptics.light()
    }

    /** Timer row: the current preset is amber, the others dark
     * (same as the mode row). The countdown line only shows
     * while a preset is armed — the time left while the light
     * is on, or "turns off N minutes after the light goes on"
     * while it is off. */
    private fun updateTimerUi() {
        styleModeButton(timerNoneButton, timerPreset == TimerPreset.NONE)
        styleModeButton(timer5Button, timerPreset == TimerPreset.FIVE)
        styleModeButton(timer10Button, timerPreset == TimerPreset.TEN)
        styleModeButton(timer30Button, timerPreset == TimerPreset.THIRTY)
        styleModeButton(timer60Button, timerPreset == TimerPreset.SIXTY)
        updateTimerRemainingText()
    }

    private fun updateTimerRemainingText() {
        if (timerPreset == TimerPreset.NONE) {
            timerRemainingText.visibility = View.GONE
            return
        }
        timerRemainingText.visibility = View.VISIBLE
        timerRemainingText.text = if (torchOn) {
            getString(
                R.string.timer_remaining,
                formatTimerRemaining(timerRemainingMs)
            )
        } else {
            getString(
                R.string.timer_starts_when_on,
                timerPreset.minutes
            )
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
        // Home top bar (v0.8.0): the title plus the gear menu
        // that opens Settings.
        toolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.title = getString(R.string.app_name)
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
        modeSosButton.setOnClickListener { askSignalConfirm(Mode.SOS) }
        modeStrobeButton.setOnClickListener { askSignalConfirm(Mode.STROBE) }
        updateModeRow()
        timerNoneButton = findViewById(R.id.timer_none_button)
        timer5Button = findViewById(R.id.timer_5_button)
        timer10Button = findViewById(R.id.timer_10_button)
        timer30Button = findViewById(R.id.timer_30_button)
        timer60Button = findViewById(R.id.timer_60_button)
        timerRemainingText = findViewById(R.id.timer_remaining_text)
        timerNoneButton.setOnClickListener { selectTimer(TimerPreset.NONE) }
        timer5Button.setOnClickListener { selectTimer(TimerPreset.FIVE) }
        timer10Button.setOnClickListener { selectTimer(TimerPreset.TEN) }
        timer30Button.setOnClickListener { selectTimer(TimerPreset.THIRTY) }
        timer60Button.setOnClickListener { selectTimer(TimerPreset.SIXTY) }
        updateTimerUi()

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

        // Press scale 0.95, spring back on release (v0.10.0
        // bounce, design card): the old release peaked at
        // ~1.007 — an OvershootInterpolator's overshoot is a
        // fraction of the tiny 0.05 press displacement, so
        // nobody could feel it. The release now pops to 1.06
        // first (keyframes), then settles to 1.0.
        powerButton.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    bounceAnimator?.cancel()
                    powerButton.animate()
                        .scaleX(0.95f).scaleY(0.95f)
                        .setDuration(100).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    // A running press animation would fight
                    // the keyframes over the same property.
                    powerButton.animate().cancel()
                    val start = powerButton.scaleX
                    bounceAnimator = ObjectAnimator.ofPropertyValuesHolder(
                        powerButton,
                        PropertyValuesHolder.ofKeyframe("scaleX",
                            Keyframe.ofFloat(0f, start),
                            Keyframe.ofFloat(0.45f, 1.06f),
                            Keyframe.ofFloat(1f, 1f)),
                        PropertyValuesHolder.ofKeyframe("scaleY",
                            Keyframe.ofFloat(0f, start),
                            Keyframe.ofFloat(0.45f, 1.06f),
                            Keyframe.ofFloat(1f, 1f))
                    ).apply {
                        duration = 420
                        interpolator = LinearInterpolator()
                        start()
                    }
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
                                cancelTimer()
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
                            cancelTimer()
                        }
                        return
                    }
                    if (torchOn) {
                        if (progress <= 0) {
                            // Dragged to dark: light out.
                            if (torch.setTorch(false)) {
                                torchOn = false
                                applyTorchUi(false)
                                cancelTimer()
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

        // Language switch / rotation recreates the activity
        // while the hardware torch may still be on (onDestroy
        // does not kill it on a config change): resync the
        // on-state from the controller, or the UI would say
        // "off" while the flash is lit. Screen / SOS / strobe
        // state is plain fields and resets to torch mode — the
        // light itself stays on, steady.
        if (torch.isOn) {
            torchOn = true
            applyTorchUi(true)
        }
    }

    override fun onResume() {
        super.onResume()
        // The user may have picked a language in Settings: if
        // this activity's resources are not in the in-effect
        // language any more, recreate so every string switches.
        if (LocaleHelper.localeMismatch(this)) recreate()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.action_settings) {
            startActivity(Intent(this, SettingsActivity::class.java))
            return true
        }
        return super.onOptionsItemSelected(item)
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
                cancelTimer()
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
            if (!next) cancelTimer()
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
            if (!next) cancelTimer()
            haptics.click()
        } else {
            setStatus(R.string.torch_error)
        }
    }

    /** Button face, halo and status for the new torch state. */
    private fun applyTorchUi(on: Boolean) {
        // The auto-off timer only ticks while the light is on:
        // every turn-on (re)starts it, every turn-off pauses
        // it. The preset itself is only cleared by cancelTimer()
        // — a manual switch-off — so a pause does not eat it.
        // The countdown line follows the light state too: the
        // time left while it is on, or "turns off N minutes
        // after the light goes on" while it is off.
        if (on) kickTimer() else timerHandler.removeCallbacks(timerRunnable)
        // The overheat watch runs with the light too (v0.8.0).
        if (on) kickOverheatWatch() else stopOverheatWatch()
        updateTimerRemainingText()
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
     * Mode switch. Iron rule (v0.9.0): the display state must
     * equal the real light state. The switch first captures how
     * the light was (wasOn), stops any SOS / strobe loop and
     * clears the shared on-state, and then each target branch
     * rebuilds torchOn from wasOn — so the button and the
     * status line can never claim a light that is actually
     * dark. Screen mode kills the flash (the screen is the
     * light now, so it is on only when it was on and the
     * slider is above dark); SOS / strobe start at once
     * (torchOn is forced on — they are on by themselves);
     * switching back to torch re-lights the flash only when
     * permission and a flash are there, and restores the
     * system screen brightness either way.
     */
    private fun switchMode(to: Mode) {
        if (mode == to) return
        val wasOn = torchOn
        if (mode == Mode.SOS) {
            stopSos()
        }
        if (mode == Mode.STROBE) {
            stopStrobe()
        }
        if (mode == Mode.SOS || mode == Mode.STROBE) {
            torchOn = false
        }
        mode = to
        updateModeRow()
        syncSliderToMode()
        when (to) {
            Mode.SCREEN -> {
                // Kill the flash; the screen is the light now,
                // so it is on only when it was on and the
                // slider is above dark. A 0% slider means dark,
                // and the button must show dark too.
                if (wasOn) {
                    runCatching { torch.setTorch(false) }
                }
                torchOn = wasOn && brightness > 0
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
                // A stored 0% would leave the flash dark while
                // the button shows on, so bump it to full
                // first, like strobe already does.
                if (brightness <= 0) {
                    brightness = 100
                    brightnessSeekBar.progress = 100
                    brightnessValueText.text =
                        getString(R.string.brightness_value, 100)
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
                // The v0.6.0 once-per-device strobe warning is
                // gone in v0.9.0: the confirm dialog in
                // askSignalConfirm is the only signal dialog
                // now, and it asks every time, before the
                // strobe starts.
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
                if (wasOn) {
                    // Pressing power always lights up: a stored
                    // 0% is bumped back to full first, like the
                    // power button does.
                    if (brightness <= 0) {
                        brightness = 100
                        brightnessSeekBar.progress = 100
                        brightnessValueText.text =
                            getString(R.string.brightness_value, 100)
                    }
                    if (hasCameraPermission()) {
                        if (!torch.setTorch(true, brightness)) {
                            torchOn = false
                            applyTorchUi(false)
                            cancelTimer()
                            setStatus(R.string.torch_error)
                        } else {
                            torchOn = true
                            applyTorchUi(true)
                        }
                    } else {
                        torchOn = false
                        applyTorchUi(false)
                        cancelTimer()
                        setStatus(R.string.need_permission)
                        allowButton.visibility = View.VISIBLE
                    }
                } else {
                    torchOn = false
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
     * The top bar switches in the same beat as the page
     * (v1.0.1): it used to keep its dark theme colours whatever
     * the screen did, so in screen mode the page was white
     * under a dark banner. White bar + black title while the
     * screen light is on, dark bar + light title otherwise —
     * set at once, no fade. The gear is a fixed amber vector,
     * so it is tinted black on white (amber on white goes
     * faint); mutate() first, or the tint would leak into the
     * shared drawable. findItem is null-safe: if the menu has
     * not been inflated yet there is no gear to tint.
     */
    private fun applyScreenUi() {
        val screenLight = mode == Mode.SCREEN && torchOn && brightness > 0
        toolbar.setBackgroundColor(
            ContextCompat.getColor(
                this,
                if (screenLight) android.R.color.white
                else R.color.background
            )
        )
        toolbar.setTitleTextColor(
            ContextCompat.getColor(
                this,
                if (screenLight) R.color.text_on_amber
                else R.color.text_primary
            )
        )
        toolbar.menu.findItem(R.id.action_settings)?.icon?.let { icon ->
            DrawableCompat.setTint(
                DrawableCompat.wrap(icon.mutate()),
                ContextCompat.getColor(
                    this,
                    if (screenLight) R.color.text_on_amber
                    else R.color.amber
                )
            )
            toolbar.invalidate()
        }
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
        // The overheat watch must never fire after the activity
        // is gone (a config change restarts it in the new one,
        // through the torch resync in onCreate).
        overheatHandler.removeCallbacks(overheatRunnable)
        if (!isChangingConfigurations) {
            // Stop the SOS and strobe loops first (they also
            // kill the flash), so no posted step can re-light
            // the torch after the app is gone. The timer goes
            // too — killing the app does not keep it.
            timerHandler.removeCallbacks(timerRunnable)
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

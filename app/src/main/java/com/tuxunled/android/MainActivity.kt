package com.tuxunled.android

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.tuxunled.android.ui.theme.TuxunLEDTheme
import com.tuxunled.shared.STROBE_DEFAULT_PERCENT
import com.tuxunled.shared.TimerPreset
import com.tuxunled.shared.formatTimerRemaining
import com.tuxunled.shared.screenBrightnessForPercent
import com.tuxunled.shared.sosCycle
import com.tuxunled.shared.strobeHalfPeriodMs
import com.tuxunled.shared.strobeHertzDisplay
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** The light mode. Stored as an Int ordinal in rememberSaveable
 * (an Int saves with no custom Saver; the enum itself would
 * need one). 0 = torch, 1 = screen, 2 = SOS, 3 = strobe. */
private enum class LightMode { TORCH, SCREEN, SOS, STROBE }

/** Screen-mode background colour (v1.0.1): white while the
 * screen light is on, the dark theme background otherwise. A
 * pure function of the current state — no animation sits
 * between the state and this colour, so the banner and the
 * page switch in the same beat as the light. (Before: a
 * 300ms animateColorAsState here made the banner and the page
 * trail every toggle by one step.) Unit-tested in
 * ScreenColorTest. */
internal fun screenBackgroundColor(
    screenLight: Boolean, darkBackground: Color
): Color = if (screenLight) Color.White else darkBackground

class MainActivity : ComponentActivity() {
    private lateinit var torch: TorchController

    override fun attachBaseContext(newBase: Context) {
        // Language (v0.8.0): wrap the base context with the
        // stored language, so resources load in the right
        // language from the first frame.
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        torch = TorchController(this)
        setContent {
            TuxunLEDApp(torch)
        }
    }

    override fun onDestroy() {
        // Never leave the torch on after the app is gone (but keep
        // it across a rotation: that destroy is only a rebuild).
        if (!isChangingConfigurations) {
            runCatching { torch.setTorch(false) }
        }
        super.onDestroy()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TuxunLEDApp(torch: TorchController) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var showRationale by remember { mutableStateOf(false) }
    // Initialised from the controller, not from a hard-coded
    // false: after a rotation (or a language switch, which
    // recreates the activity) the hardware torch is still on,
    // and the UI must say so instead of showing "off" while
    // the flash is lit. Screen mode is the exception — there
    // the flash is off, so a recreate turns the screen light
    // off; the mode itself is rememberSaveable, so one tap
    // brings it back.
    var torchOn by remember { mutableStateOf(torch.isOn) }
    var torchError by remember { mutableStateOf(false) }
    // Tamper warning: shown once per launch when the install is
    // not signed with the official key. Only a warning — the
    // torch keeps working (a rebuild from source signs with its
    // own key, which is legitimate).
    var showTamperWarning by rememberSaveable { mutableStateOf(false) }
    var tamperChecked by rememberSaveable { mutableStateOf(false) }
    // Brightness 0-100, default full. Dragging it while the torch
    // is on changes the real light at once; while off it is just
    // remembered for the next time the torch is switched on.
    var brightness by remember { mutableStateOf(100) }
    val haptics = remember { Haptics(context) }
    // Overheat watch (v0.8.0): battery temperature + system
    // thermal status, checked while the light is on.
    val overheatMonitor = remember { OverheatMonitor(context) }
    // Overheat master switch (v0.9.0): hoisted here so the
    // watch effect below can stop when it is off, and the
    // Overheat page writes through this state (and prefs).
    var overheatEnabled by remember {
        mutableStateOf(overheatMonitor.enabled)
    }
    val noFlash = !torch.hasFlash
    val brightnessSupported = torch.supportsBrightness
    // Mode: torch, screen light, SOS, or strobe. Four modes
    // since v0.6.0 — the row is complete now. Screen mode
    // needs no flash and no camera permission, so it also
    // works on flash-less devices; SOS and strobe need the
    // flash, so their buttons are disabled there. The on/off
    // state is shared: torchOn means "the light is on" in
    // whichever mode is active. rememberSaveable so a rotation
    // keeps the mode (and the light stays on across it, like
    // the torch does).
    var modeIndex by rememberSaveable {
        mutableStateOf(LightMode.TORCH.ordinal)
    }
    val mode = LightMode.values()[modeIndex]
    val isScreenMode = mode == LightMode.SCREEN
    val isSosMode = mode == LightMode.SOS
    val isStrobeMode = mode == LightMode.STROBE
    // SOS blink phase (v0.5.0): the loop sets this on every
    // step, so the button face and halo pulse in Morse rhythm
    // with the real flash. It only matters while torchOn is
    // true in SOS mode, so a stale value can never show.
    var sosBlink by remember { mutableStateOf(false) }
    // Strobe (v0.6.0): the slider is frequency here, not
    // brightness, so the rate has its own 0-100 value —
    // brightness keeps meaning flash intensity and is left
    // alone when the mode changes. Default 44% is about
    // 10 flashes per second (shared STROBE_DEFAULT_PERCENT).
    var strobePercent by remember { mutableStateOf(STROBE_DEFAULT_PERCENT) }
    // Strobe blink phase: the loop flips this every half
    // cycle, so the button face and halo pulse with the real
    // flash. Only matters while torchOn is true in strobe mode.
    var strobeBlink by remember { mutableStateOf(false) }
    // SOS / strobe confirmation (v0.9.0): tapping SOS or
    // strobe asks first, every time — a dialog with a
    // "I understand" checkbox that gates the OK button.
    // It replaces the v0.6.0 once-per-device strobe warning
    // (that warning is gone: one dialog only, never two).
    var confirmMode by remember { mutableStateOf<LightMode?>(null) }
    var confirmChecked by remember { mutableStateOf(false) }
    // Auto-off timer (v0.7.0): the light turns itself off after
    // 5/10/30/60 minutes, or never (NONE, the default). The
    // countdown only ticks while the light is on — the preset
    // waits if the light is off, and starts the moment it is
    // turned on. Switching modes does not cancel it; turning
    // the light off by hand does. The remaining time survives
    // a rotation (rememberSaveable); killing the app does not
    // keep it — there is no background keep-alive.
    var timerPreset by rememberSaveable { mutableStateOf(TimerPreset.NONE) }
    var timerRemainingMs by rememberSaveable { mutableStateOf(0L) }
    var showTimerDone by remember { mutableStateOf(false) }
    // Settings navigation (v0.8.0): "home" or one of the
    // settings screens. rememberSaveable, so a language switch
    // (which recreates the activity) lands back on the same
    // page instead of dropping the user on the home screen.
    var screen by rememberSaveable { mutableStateOf("home") }
    // Overheat dialog (v0.8.0): "remind" or "close", or null
    // when nothing is showing. overheatWarned stops the same
    // round from warning twice; it resets when the light goes
    // off, so the next switch-on is watched again.
    var overheatDialog by remember { mutableStateOf<String?>(null) }
    var overheatWarned by remember { mutableStateOf(false) }
    // True only while the screen itself is the light.
    val screenLight = isScreenMode && torchOn && brightness > 0
    // The button face / halo follow the blink in SOS and
    // strobe mode, and the plain on/off state in the other
    // modes. The icon itself stays steady (FlashlightOn)
    // during SOS and strobe — a 300ms icon crossfade fighting
    // 200ms blinks (or 25ms strobe flips) would only flicker.
    val buttonLit = if (isSosMode) {
        torchOn && sosBlink
    } else if (isStrobeMode) {
        torchOn && strobeBlink
    } else if (isScreenMode) {
        // The screen is the light: the button follows the
        // screen being actually lit, not the raw on-state
        // (v0.9.0 — a 0% slider must show dark).
        screenLight
    } else {
        torchOn
    }

    // Cancel the auto-off timer: back to "never", no countdown.
    // Called whenever the light is turned off by hand — power
    // button, slider dragged to dark, or the flash failing to
    // light. Switching modes does NOT cancel it (see switchMode).
    fun cancelTimer() {
        timerPreset = TimerPreset.NONE
        timerRemainingMs = 0L
    }

    // Turn the light off for the timer: the flash is killed at
    // once, and the SOS/strobe loops see torchOn go false at
    // their next guard check and stop. The screen SideEffect
    // restores the system brightness when screenLight goes false.
    fun turnOffLight() {
        runCatching { torch.setTorch(false) }
        torchOn = false
        torchError = false
    }

    // Re-light after the user taps "keep using it" on the
    // overheat dialog (v0.9.0): the light was turned off for
    // cooling down (close mode), and the tap means "I want
    // the light back". Torch mode needs a hardware call;
    // screen / SOS / strobe resume from torchOn = true (the
    // SideEffect / loops pick it up). A stored 0% is bumped
    // to full first, like the power button does.
    fun relightAfterOverheat() {
        if (mode == LightMode.TORCH) {
            if (!hasPermission || noFlash) return
            val level = if (brightness <= 0) {
                brightness = 100
                100
            } else {
                brightness
            }
            if (torch.setTorch(true, level)) {
                torchOn = true
                torchError = false
            } else {
                torchError = true
            }
            return
        }
        if (brightness <= 0) {
            brightness = 100
        }
        torchOn = true
        torchError = false
    }

    // Pick a timer preset: tapping a preset arms it (the
    // countdown starts at once if the light is already on, or
    // waits for the next switch-on). Tapping the preset that
    // is already running restarts it from the full time.
    fun selectTimer(preset: TimerPreset) {
        timerPreset = preset
        timerRemainingMs = preset.millis
        haptics.light()
    }

    // Mode switch, declared BEFORE any lambda that calls it
    // (a local fun referenced from a lambda body must be
    // declared first — a forward reference fails to compile).
    //
    // Iron rule (v0.9.0): the display state must equal the
    // real light state. The switch first captures how the
    // light was (wasOn), kills the flash and clears the
    // shared on-state when leaving SOS / strobe, and then
    // each target branch rebuilds torchOn from wasOn — so
    // the button and the status line can never claim a light
    // that is actually dark.
    fun switchMode(to: LightMode) {
        if (mode == to) return
        val wasOn = torchOn
        // SOS and strobe stop the moment we leave them: kill
        // the flash first and clear the on-state. Each loop's
        // per-step guard sees the mode change and returns
        // without touching the torch, so whatever the target
        // branch does below is final.
        if (isSosMode || isStrobeMode) {
            runCatching { torch.setTorch(false) }
            torchOn = false
        }
        when (to) {
            LightMode.SCREEN -> {
                // Kill the flash; the screen is the light now,
                // so it is on only when it was on and the
                // slider is above dark. A 0% slider means dark,
                // and the button must show dark too.
                if (wasOn) {
                    runCatching { torch.setTorch(false) }
                }
                torchOn = wasOn && brightness > 0
                modeIndex = LightMode.SCREEN.ordinal
            }
            LightMode.SOS -> {
                // SOS is on by itself: entering it starts the
                // signal whatever the power switch said before.
                // A stored 0% would leave the flash dark while
                // the button shows on, so bump it to full
                // first, like strobe already does.
                if (brightness <= 0) {
                    brightness = 100
                }
                torchOn = true
                torchError = false
                modeIndex = LightMode.SOS.ordinal
            }
            LightMode.STROBE -> {
                // Strobe is on by itself too: entering it
                // starts flashing whatever the power switch
                // said before. A stored 0% brightness would
                // leave the flash dark, so bump it to full
                // first, like the other modes do on power-on.
                if (brightness <= 0) {
                    brightness = 100
                }
                torchOn = true
                torchError = false
                modeIndex = LightMode.STROBE.ordinal
            }
            LightMode.TORCH -> {
                modeIndex = LightMode.TORCH.ordinal
                if (wasOn) {
                    // Pressing power always lights up: a
                    // stored 0% is bumped back to full first,
                    // like the power button does.
                    if (brightness <= 0) {
                        brightness = 100
                    }
                    if (hasPermission && !noFlash) {
                        if (!torch.setTorch(true, brightness)) {
                            torchOn = false
                            torchError = true
                            cancelTimer()
                        } else {
                            torchOn = true
                            torchError = false
                        }
                    } else {
                        // No flash / no permission: the light
                        // goes out and the status line says why
                        // (see statusKind).
                        torchOn = false
                        cancelTimer()
                    }
                } else {
                    torchOn = false
                }
            }
        }
    }

    // Mode tap with the SOS / strobe gate (v0.9.0): tapping
    // SOS or strobe asks first, every time. The dialog (see
    // the confirm block at the bottom) only calls switchMode
    // after the checkbox is ticked and OK is pressed; Cancel
    // leaves the mode and the light exactly as they were.
    fun requestMode(to: LightMode) {
        if (mode == to) return
        if (to == LightMode.SOS || to == LightMode.STROBE) {
            confirmChecked = false
            confirmMode = to
        } else {
            switchMode(to)
        }
    }

    // Screen light, applied on every recomposition: window
    // brightness follows the slider at once, the screen stays
    // awake only while the screen light is on, and everything
    // is restored to the system value the moment the light is
    // off or the mode changes back (BRIGHTNESS_OVERRIDE_NONE).
    val activity = context as? Activity
    SideEffect {
        val window = activity?.window ?: return@SideEffect
        // Status-bar icons switch black/white in the same beat
        // as the light (v1.0.1): dark icons on the white screen,
        // light icons on the dark screen — otherwise they vanish
        // against the new background for a beat, like the banner
        // used to.
        WindowCompat.getInsetsController(window, window.decorView)
            .isAppearanceLightStatusBars = screenLight
        val params = window.attributes
        if (screenLight) {
            params.screenBrightness =
                screenBrightnessForPercent(brightness)
            window.attributes = params
            window.addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        } else {
            if (params.screenBrightness !=
                WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            ) {
                params.screenBrightness =
                    WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = params
            }
            window.clearFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }
    }

    // SOS signal (v0.5.0): ...---... looped, from the shared
    // sosCycle() steps. The loop only touches the hardware
    // while its guard still holds — every way out (power off,
    // mode switch, app exit) turns the torch off synchronously
    // at the site that caused it, so the loop never has to,
    // and no step can re-light the torch after the stop. The
    // per-step guard re-reads the mode and the on-state, so a
    // stop that lands mid-cycle is seen at the next step.
    val sosActive = isSosMode && torchOn
    LaunchedEffect(sosActive) {
        if (!sosActive) return@LaunchedEffect
        if (noFlash || !hasPermission) {
            // No flash to blink with, or no permission to use
            // it: stop, and let the status line say why.
            torchOn = false
            return@LaunchedEffect
        }
        while (true) {
            for (step in sosCycle()) {
                if (!isSosMode || !torchOn) return@LaunchedEffect
                if (step.on) {
                    if (brightness <= 0) {
                        // Dragged to dark: this step stays dark
                        // but the signal keeps running.
                        runCatching { torch.setTorch(false) }
                        sosBlink = false
                    } else if (torch.setTorch(true, brightness)) {
                        sosBlink = true
                        torchError = false
                    } else {
                        runCatching { torch.setTorch(false) }
                        sosBlink = false
                        torchOn = false
                        torchError = true
                        cancelTimer()
                        return@LaunchedEffect
                    }
                } else {
                    runCatching { torch.setTorch(false) }
                    sosBlink = false
                }
                delay(step.durationMs)
            }
        }
    }

    // Strobe (v0.6.0): the flash flips on/off every half
    // cycle, at the rate the slider sets (2-20Hz, shared
    // strobeHalfPeriodMs — the rate is re-read every half
    // cycle, so a drag takes effect within one flip). Same
    // stop rules as SOS: every way out (power off, mode
    // switch, app exit) turns the torch off synchronously at
    // the site that caused it, and the per-step guard re-reads
    // the mode and the on-state, so a stop that lands
    // mid-cycle is seen at the next flip.
    val strobeActive = isStrobeMode && torchOn
    LaunchedEffect(strobeActive) {
        if (!strobeActive) return@LaunchedEffect
        if (noFlash || !hasPermission) {
            // No flash to blink with, or no permission to use
            // it: stop, and let the status line say why.
            torchOn = false
            return@LaunchedEffect
        }
        while (true) {
            if (!isStrobeMode || !torchOn) return@LaunchedEffect
            if (brightness <= 0) {
                runCatching { torch.setTorch(false) }
                strobeBlink = false
            } else if (torch.setTorch(true, brightness)) {
                strobeBlink = true
                torchError = false
            } else {
                runCatching { torch.setTorch(false) }
                strobeBlink = false
                torchOn = false
                torchError = true
                cancelTimer()
                return@LaunchedEffect
            }
            delay(strobeHalfPeriodMs(strobePercent))
            if (!isStrobeMode || !torchOn) return@LaunchedEffect
            runCatching { torch.setTorch(false) }
            strobeBlink = false
            delay(strobeHalfPeriodMs(strobePercent))
        }
    }

    // Auto-off timer (v0.7.0): ticks once a second while a
    // preset is armed and the light is on. The remaining time
    // is the source of truth, so a re-tap (restart) or a
    // rotation (state restored) just picks up where it is. At
    // zero the light goes off and a plain-language note pops
    // up. The effect is keyed on the armed-and-lit state, so
    // it stops the moment the light goes off and resumes the
    // moment it comes back on — the timer pauses with the
    // light instead of running down while it is dark.
    val timerActive = timerPreset != TimerPreset.NONE && torchOn
    LaunchedEffect(timerActive) {
        if (!timerActive) return@LaunchedEffect
        while (true) {
            if (timerRemainingMs <= 0L) {
                turnOffLight()
                timerPreset = TimerPreset.NONE
                timerRemainingMs = 0L
                showTimerDone = true
                return@LaunchedEffect
            }
            delay(1000L)
            timerRemainingMs = (timerRemainingMs - 1000L).coerceAtLeast(0L)
        }
    }

    // Overheat stop (v0.8.0, two buttons + master switch in
    // v0.9.0): while the light is on, check the battery
    // temperature and the system thermal status every 15
    // seconds. On trigger, either turn the light off at once
    // (the default) or warn and keep the light on — the user's
    // choice in Settings. Only one warning per round: the flag
    // resets when the light goes off, so the next switch-on is
    // watched again. A check runs at once on switch-on too, so
    // a still-hot phone does not get a free 15 seconds. The
    // master switch (overheatEnabled) gates the whole watch;
    // the 10-minute suppression (tapped "keep using it")
    // blocks the dialog while it lasts, and lifts early as
    // soon as a check finds the phone cool again.
    LaunchedEffect(torchOn, overheatEnabled) {
        if (!torchOn || !overheatEnabled) {
            overheatWarned = false
            return@LaunchedEffect
        }
        while (true) {
            if (!overheatMonitor.isOverheated()) {
                // Cooled down: any suppression lifts early,
                // so the next real overheat warns again.
                overheatMonitor.clearSuppression()
            } else if (!overheatWarned &&
                !overheatMonitor.isSuppressed()
            ) {
                overheatWarned = true
                if (overheatMonitor.actionClose) {
                    turnOffLight()
                    cancelTimer()
                    overheatDialog = "close"
                } else {
                    overheatDialog = "remind"
                    haptics.click()
                }
            }
            delay(15_000L)
            if (!torchOn || !overheatEnabled) return@LaunchedEffect
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
    }

    // First launch without permission: explain first in plain
    // words, then ask the system. The dialog shows once per launch;
    // saying "not now" leaves the in-page button below.
    LaunchedEffect(Unit) {
        if (!hasPermission && !noFlash) {
            showRationale = true
        }
    }

    // Signature check, once per launch (rememberSaveable keeps it
    // from re-firing after a rotation).
    LaunchedEffect(Unit) {
        if (!tamperChecked) {
            tamperChecked = true
            if (!isOfficialInstall(context)) {
                showTamperWarning = true
            }
        }
    }

    TuxunLEDTheme {
        // Screen light (v1.0.1): the background takes the new
        // colour in the same beat as the light — no fade. The
        // 300ms animateColorAsState that used to sit here made
        // the banner and the page trail every toggle by one
        // step (the light, the title and the status all flip
        // at once; only the background faded after them, so
        // for a beat the title was white on white when
        // switching off, black on dark when switching on).
        // Defined here, inside the theme, so
        // MaterialTheme.colorScheme reads the dark scheme.
        val screenBg = screenBackgroundColor(
            screenLight, MaterialTheme.colorScheme.background
        )
        // Settings navigation (v0.8.0): the settings screens
        // overlay the home screen; the home composition stays
        // alive underneath, so a running light (torch, SOS,
        // strobe, screen) keeps running while the user is in
        // settings. Back goes one level up, not out of the app.
        BackHandler(enabled = screen != "home") {
            screen = when (screen) {
                "overheat", "language", "about" -> "settings"
                else -> "home"
            }
        }
        Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = screenBg,
            topBar = {
                CenterAlignedTopAppBar(
                    title = { Text(stringResource(R.string.app_name)) },
                    actions = {
                        // Settings (v0.8.0): the gear opens the
                        // settings page (overheat stop, language,
                        // about). The light keeps running while
                        // the user is in settings.
                        IconButton(onClick = { screen = "settings" }) {
                            Icon(
                                Icons.Filled.Settings,
                                contentDescription = stringResource(
                                    R.string.settings_desc
                                )
                            )
                        }
                    },
                    colors = TopAppBarDefaults
                        .centerAlignedTopAppBarColors(
                            containerColor = screenBg,
                            titleContentColor = if (screenLight) {
                                Color.Black
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                )
            }
        ) { padding ->
            // One screen, centred — but scrollable as a safety net:
            // on a very small screen, in landscape, or with a huge
            // system font the content scrolls instead of being
            // pushed off-screen. On a normal phone it never scrolls.
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(screenBg)
                    .padding(padding)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                    // Power button with a glow halo while on, and a
                    // v0.10.0 bounce (design card): press to 0.93
                    // fast, release pops to 1.06 and springs back
                    // to 1.0 — the old 0.95 -> 1.0 spring peaked
                    // at ~1.02, too small to feel on a 160dp
                    // button. The two-leg release (tween up, then
                    // a spring settle) makes the peak explicit
                    // instead of relying on one spring's natural
                    // overshoot, which is proportional to the
                    // tiny press displacement. hasPressed keeps
                    // the first composition from bouncing on
                    // launch, before the button was ever touched.
                    val interactionSource = remember { MutableInteractionSource() }
                    val pressed by interactionSource.collectIsPressedAsState()
                    val scaleAnim = remember { Animatable(1f) }
                    var hasPressed by remember { mutableStateOf(false) }
                    LaunchedEffect(pressed) {
                        if (pressed) {
                            hasPressed = true
                            scaleAnim.animateTo(
                                0.93f,
                                spring(
                                    stiffness = 600f,
                                    dampingRatio = 0.7f
                                )
                            )
                        } else if (hasPressed) {
                            scaleAnim.animateTo(
                                1.06f,
                                tween(
                                    durationMillis = 170,
                                    easing = FastOutSlowInEasing
                                )
                            )
                            scaleAnim.animateTo(
                                1f,
                                spring(
                                    stiffness = 350f,
                                    dampingRatio = 0.4f
                                )
                            )
                        }
                    }
                    val scale = scaleAnim.value
                    // Halo diffusion on turn-on: scale 0.8 -> 1,
                    // alpha 0 -> 1, same spring; it animates out
                    // in reverse when the torch goes off. The halo
                    // belongs to the flash only — in screen mode
                    // the white screen itself is the light. In
                    // SOS mode it follows the blink, so the glow
                    // pulses in Morse rhythm with the real flash.
                    val haloProgress by animateFloatAsState(
                        targetValue = if (buttonLit && !isScreenMode) 1f else 0f,
                        animationSpec = spring(
                            stiffness = 400f,
                            dampingRatio = 0.25f
                        ),
                        label = "halo"
                    )
                    // In strobe mode the flash flips as fast as
                    // every 25ms — no spring can track that, so
                    // the halo snaps with the blink instead of
                    // smoothing it into a mush. In the other
                    // modes the spring diffusion stays.
                    val haloShown = if (isStrobeMode) {
                        if (buttonLit) 1f else 0f
                    } else {
                        haloProgress
                    }
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .size(220.dp)
                                .graphicsLayer {
                                    // The halo rides the button
                                    // bounce (v0.10.0): it grows
                                    // ~3% when the button pops to
                                    // 1.06 and tightens slightly
                                    // while pressed.
                                    val s = (0.8f + 0.2f * haloShown) *
                                        (1f + (scale - 1f) * 0.5f)
                                    scaleX = s
                                    scaleY = s
                                    alpha = haloShown
                                }
                                .background(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            // 1.0.0: the lit amber
                                            // now comes from the
                                            // theme primary (which
                                            // is this same amber),
                                            // not a hardcoded hex.
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                            Color.Transparent
                                        ),
                                        radius = 320f
                                    ),
                                    shape = CircleShape
                                )
                        )
                        FilledIconButton(
                            onClick = {
                                if (isSosMode || isStrobeMode) {
                                    // SOS / strobe: the power
                                    // button starts and stops the
                                    // signal. Turning it off kills
                                    // the flash at once; turning it
                                    // on restarts the loop (the
                                    // LaunchedEffect picks the state
                                    // change up). A stored 0% is
                                    // bumped back to full first,
                                    // like the other modes.
                                    val next = !torchOn
                                    if (next && brightness <= 0) {
                                        brightness = 100
                                    }
                                    torchOn = next
                                    if (!next) {
                                        runCatching { torch.setTorch(false) }
                                        cancelTimer()
                                    } else {
                                        torchError = false
                                    }
                                    haptics.click()
                                    return@FilledIconButton
                                }
                                if (isScreenMode) {
                                    // Screen light: no flash and no
                                    // permission needed, so it works
                                    // on flash-less devices too.
                                    val next = !torchOn
                                    if (next && brightness <= 0) {
                                        brightness = 100
                                    }
                                    torchOn = next
                                    if (!next) cancelTimer()
                                    torchError = false
                                    haptics.click()
                                    return@FilledIconButton
                                }
                                if (!hasPermission || noFlash) return@FilledIconButton
                                val next = !torchOn
                                // Pressing power always lights up:
                                // a stored 0% (dragged to dark) is
                                // bumped back to full first.
                                val level = if (next && brightness <= 0) {
                                    brightness = 100
                                    100
                                } else {
                                    brightness
                                }
                                if (torch.setTorch(next, level)) {
                                    torchOn = next
                                    if (!next) cancelTimer()
                                    torchError = false
                                    haptics.click()
                                } else {
                                    torchError = true
                                }
                            },
                            modifier = Modifier
                                .size(160.dp)
                                .scale(scale),
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = if (buttonLit) {
                                    // 1.0.0: theme primary, not a
                                    // hardcoded amber hex (same
                                    // value, follows the theme).
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                contentColor = if (buttonLit) {
                                    Color.Black
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            ),
                            interactionSource = interactionSource
                        ) {
                            // On/off icon crossfade, 300ms (design card).
                            AnimatedContent(
                                targetState = torchOn,
                                transitionSpec = {
                                    fadeIn(animationSpec = tween(300)) togetherWith
                                        fadeOut(animationSpec = tween(300))
                                },
                                label = "powerIcon"
                            ) { on ->
                                Icon(
                                    imageVector = if (on) {
                                        Icons.Filled.FlashlightOn
                                    } else {
                                        Icons.Filled.PowerSettingsNew
                                    },
                                    contentDescription = stringResource(
                                        if (on) R.string.turn_off_desc
                                        else R.string.turn_on_desc
                                    ),
                                    modifier = Modifier.size(96.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                    // Status line: the fade runs only when the kind
                    // of status changes (on/off/error/...), while
                    // the brightness number inside follows the
                    // slider drag instantly — no mid-drag flicker.
                    // Screen kinds come first: the screen light
                    // needs no flash and no permission, so those
                    // states must not override it.
                    val statusKind = when {
                        isScreenMode && torchOn && brightness > 0 -> "screenOn"
                        isScreenMode -> "screenOff"
                        noFlash -> "noFlash"
                        !hasPermission -> "needPermission"
                        torchError -> "error"
                        isSosMode && torchOn -> "sosOn"
                        isSosMode -> "sosOff"
                        isStrobeMode && torchOn -> "strobeOn"
                        isStrobeMode -> "strobeOff"
                        torchOn -> "on"
                        else -> "off"
                    }
                    AnimatedContent(
                        targetState = statusKind,
                        transitionSpec = {
                            fadeIn(animationSpec = tween(300)) togetherWith
                                fadeOut(animationSpec = tween(300))
                        },
                        label = "status"
                    ) { kind ->
                        Text(
                            text = when (kind) {
                                "screenOn" -> stringResource(
                                    R.string.status_screen_on_brightness,
                                    brightness
                                )
                                "screenOff" -> stringResource(
                                    R.string.status_screen_off
                                )
                                "noFlash" -> stringResource(R.string.no_flash)
                                "needPermission" -> stringResource(
                                    R.string.need_permission
                                )
                                "error" -> stringResource(R.string.torch_error)
                                "sosOn" -> stringResource(R.string.status_sos_on)
                                "sosOff" -> stringResource(R.string.status_sos_off)
                                "strobeOn" -> stringResource(
                                    R.string.status_strobe_on,
                                    strobeHertzDisplay(strobePercent)
                                )
                                "strobeOff" -> stringResource(
                                    R.string.status_strobe_off
                                )
                                "on" -> stringResource(
                                    R.string.status_on_brightness, brightness
                                )
                                else -> stringResource(R.string.status_off)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = if (screenLight) {
                                Color.Black
                            } else {
                                Color.Unspecified
                            },
                            textAlign = TextAlign.Center
                        )
                    }
                    // The permission button is a torch-mode thing:
                    // the screen light needs no permission.
                    if (!hasPermission && !noFlash && !isScreenMode) {
                        Spacer(Modifier.height(16.dp))
                        TextButton(
                            onClick = {
                                permissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        ) {
                            Text(stringResource(R.string.allow_permission_button))
                        }
                    }
                    // The brightness block also shows in screen mode
                    // on flash-less devices: the screen light works
                    // there, and its brightness is the screen's.
                    if (!noFlash || isScreenMode) {
                        Spacer(Modifier.height(24.dp))
                        // Brightness number, displaySmall, follows
                        // the thumb in real time. In strobe mode
                        // the slider is frequency, so the number
                        // shows flashes per second instead.
                        Text(
                            text = if (isStrobeMode) {
                                stringResource(
                                    R.string.strobe_value,
                                    strobeHertzDisplay(strobePercent)
                                )
                            } else {
                                stringResource(
                                    R.string.brightness_value, brightness
                                )
                            },
                            style = MaterialTheme.typography.displaySmall,
                            color = if (screenLight) {
                                Color.Black
                            } else {
                                Color.Unspecified
                            },
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(8.dp))
                        // Slider thumb grows to 1.1x while pressed
                        // (design card), same spring as the button.
                        val sliderInteraction = remember {
                            MutableInteractionSource()
                        }
                        val sliderPressed by sliderInteraction
                            .collectIsPressedAsState()
                        val sliderScale by animateFloatAsState(
                            targetValue = if (sliderPressed) 1.1f else 1f,
                            animationSpec = spring(
                                stiffness = 400f,
                                dampingRatio = 0.25f
                            ),
                            label = "sliderScale"
                        )
                        Slider(
                            value = if (isStrobeMode) {
                                strobePercent.toFloat()
                            } else {
                                brightness.toFloat()
                            },
                            onValueChange = { value ->
                                val percent = value.roundToInt()
                                if (isStrobeMode) {
                                    // Strobe: the slider is
                                    // frequency, not brightness.
                                    // The loop re-reads the rate
                                    // every half cycle, so a drag
                                    // takes effect within one flip.
                                    // 0% still flashes, just at the
                                    // slowest 2Hz — dragging left
                                    // never turns the light off.
                                    strobePercent = percent
                                    return@Slider
                                }
                                brightness = percent
                                if (isScreenMode) {
                                    // Screen brightness follows at
                                    // once (the SideEffect applies
                                    // it on recomposition); dragging
                                    // to 0% turns the light off.
                                    if (torchOn && percent <= 0) {
                                        torchOn = false
                                        cancelTimer()
                                    }
                                } else if (isSosMode) {
                                    // SOS: the loop reads the
                                    // brightness on its next step,
                                    // so a drag just takes effect
                                    // then. Dragging to 0% stops
                                    // the signal, like the other
                                    // modes.
                                    if (torchOn && percent <= 0) {
                                        torchOn = false
                                        runCatching { torch.setTorch(false) }
                                        cancelTimer()
                                    }
                                } else if (torchOn) {
                                    if (percent <= 0) {
                                        // Dragged to dark: light out.
                                        torch.setTorch(false)
                                        torchOn = false
                                        cancelTimer()
                                    } else {
                                        torch.applyBrightness(percent)
                                    }
                                }
                            },
                            onValueChangeFinished = {
                                // Light buzz when the thumb is let go.
                                haptics.light()
                            },
                            valueRange = 0f..100f,
                            steps = 99,
                            enabled = if (isScreenMode || isStrobeMode) {
                                // The screen can always be dimmed,
                                // and the strobe rate can always be
                                // changed — neither needs the flash
                                // to support brightness levels.
                                true
                            } else {
                                hasPermission && brightnessSupported
                            },
                            interactionSource = sliderInteraction,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp)
                                .graphicsLayer {
                                    scaleX = sliderScale
                                    scaleY = sliderScale
                                }
                        )
                        // The "cannot dim" note is a torch-mode
                        // fact only: in screen mode the screen
                        // brightness always works, and in strobe
                        // mode the slider is frequency, which
                        // always works.
                        if (!brightnessSupported && !isScreenMode &&
                            !isStrobeMode
                        ) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = stringResource(
                                    R.string.brightness_unsupported
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            )
                        }
                    }
                    // Mode row, always visible — even on flash-less
                    // devices, where the screen is the only light.
                    // Four modes since v0.6.0: torch | screen |
                    // SOS | strobe — the row is complete now.
                    // SOS and strobe need the flash, so they are
                    // disabled on flash-less devices. SegmentedButton
                    // highlights the current mode; switching fades
                    // the status line and the background (300ms)
                    // instead of jumping.
                    Spacer(Modifier.height(16.dp))
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                    ) {
                        SegmentedButton(
                            selected = mode == LightMode.TORCH,
                            onClick = { switchMode(LightMode.TORCH) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = 0, count = 4
                            ),
                            label = {
                                Text(
                                    stringResource(R.string.mode_torch),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        )
                        SegmentedButton(
                            selected = isScreenMode,
                            onClick = { switchMode(LightMode.SCREEN) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = 1, count = 4
                            ),
                            label = {
                                Text(
                                    stringResource(R.string.mode_screen),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        )
                        SegmentedButton(
                            selected = isSosMode,
                            onClick = { requestMode(LightMode.SOS) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = 2, count = 4
                            ),
                            enabled = !noFlash,
                            label = {
                                Text(
                                    stringResource(R.string.mode_sos),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        )
                        SegmentedButton(
                            selected = isStrobeMode,
                            onClick = { requestMode(LightMode.STROBE) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = 3, count = 4
                            ),
                            enabled = !noFlash,
                            label = {
                                Text(
                                    stringResource(R.string.mode_strobe),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        )
                    }
                    // Timer row (v0.7.0), at the bottom (design
                    // card): five presets — never, 5, 10, 30, 60
                    // minutes. Same segmented family as the mode
                    // row, so it reads as one page; the current
                    // preset is highlighted. Tapping a preset arms
                    // it at once; the countdown line below shows
                    // the time left, refreshing every second.
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.timer_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        textAlign = TextAlign.Start
                    )
                    Spacer(Modifier.height(8.dp))
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                    ) {
                        TimerPreset.values().forEachIndexed { index, preset ->
                            SegmentedButton(
                                selected = timerPreset == preset,
                                onClick = { selectTimer(preset) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = TimerPreset.values().size
                                ),
                                label = {
                                    Text(
                                        stringResource(
                                            when (preset) {
                                                TimerPreset.NONE ->
                                                    R.string.timer_none
                                                TimerPreset.FIVE ->
                                                    R.string.timer_5
                                                TimerPreset.TEN ->
                                                    R.string.timer_10
                                                TimerPreset.THIRTY ->
                                                    R.string.timer_30
                                                TimerPreset.SIXTY ->
                                                    R.string.timer_60
                                            }
                                        ),
                                        // Five segments in one row:
                                        // labelMedium so the three
                                        // characters of "不定时"
                                        // still fit on a narrow phone.
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            )
                        }
                    }
                    // Countdown line: only while a preset is armed.
                    // The text itself swaps every second with no
                    // fade (a fade per second would flicker); the
                    // whole line fades in and out when the timer
                    // starts or stops (300ms).
                    Spacer(Modifier.height(8.dp))
                    AnimatedVisibility(
                        visible = timerPreset != TimerPreset.NONE,
                        enter = fadeIn(animationSpec = tween(300)),
                        exit = fadeOut(animationSpec = tween(300))
                    ) {
                        Text(
                            text = if (torchOn) {
                                stringResource(
                                    R.string.timer_remaining,
                                    formatTimerRemaining(timerRemainingMs)
                                )
                            } else {
                                stringResource(
                                    R.string.timer_starts_when_on,
                                    timerPreset.minutes
                                )
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp)
                        )
                    }
                }
        }
            // The settings layer (v0.8.0): a full-screen overlay
            // on top of the home screen. Sub-pages crossfade and
            // slide (300ms); leaving settings fades the whole
            // layer out.
            AnimatedVisibility(
                visible = screen != "home",
                enter = fadeIn(animationSpec = tween(300)) +
                    slideInHorizontally(
                        animationSpec = tween(300)
                    ) { it / 3 },
                exit = fadeOut(animationSpec = tween(300)) +
                    slideOutHorizontally(
                        animationSpec = tween(300)
                    ) { -it / 3 }
            ) {
                AnimatedContent(
                    targetState = screen,
                    transitionSpec = {
                        (fadeIn(animationSpec = tween(300)) +
                            slideInHorizontally(
                                animationSpec = tween(300)
                            ) { it / 3 }) togetherWith
                            (fadeOut(animationSpec = tween(300)) +
                                slideOutHorizontally(
                                    animationSpec = tween(300)
                                ) { -it / 3 })
                    },
                    label = "settingsScreen"
                ) { current ->
                    when (current) {
                        "settings" -> SettingsScreen(
                            onBack = { screen = "home" },
                            onNavigate = { screen = it },
                            versionName = BuildConfig.VERSION_NAME
                        )
                        "overheat" -> OverheatScreen(
                            onBack = { screen = "settings" },
                            enabled = overheatEnabled,
                            onEnabledChange = { overheatEnabled = it }
                        )
                        "language" -> LanguageScreen(
                            onBack = { screen = "settings" }
                        )
                        "about" -> AboutScreen(
                            onBack = { screen = "settings" }
                        )
                        else -> Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
        if (showRationale) {
            AlertDialog(
                onDismissRequest = { showRationale = false },
                title = { Text(stringResource(R.string.permission_title)) },
                text = { Text(stringResource(R.string.permission_text)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showRationale = false
                            permissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    ) { Text(stringResource(R.string.allow)) }
                },
                dismissButton = {
                    TextButton(onClick = { showRationale = false }) {
                        Text(stringResource(R.string.not_now))
                    }
                }
            )
        }
        // SOS / strobe confirmation (v0.9.0): every tap on SOS
        // or strobe asks first. The OK button stays grey until
        // the checkbox is ticked; Cancel (or back / outside
        // tap) leaves the mode and the light exactly as they
        // were. This is the only signal dialog now — the v0.6.0
        // once-per-device strobe warning is gone.
        if (confirmMode != null) {
            val pending = confirmMode
            AlertDialog(
                onDismissRequest = { confirmMode = null },
                title = {
                    Text(stringResource(R.string.signal_confirm_title))
                },
                text = {
                    Column {
                        Text(
                            stringResource(R.string.signal_confirm_text)
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(
                                checked = confirmChecked,
                                onCheckedChange = { confirmChecked = it }
                            )
                            Text(
                                stringResource(R.string.signal_confirm_ack)
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = confirmChecked,
                        onClick = {
                            confirmMode = null
                            if (pending != null) {
                                haptics.click()
                                switchMode(pending)
                            }
                        }
                    ) { Text(stringResource(R.string.signal_confirm_ok)) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmMode = null }) {
                        Text(stringResource(R.string.signal_confirm_cancel))
                    }
                }
            )
        }
        if (showTimerDone) {
            AlertDialog(
                onDismissRequest = { showTimerDone = false },
                title = { Text(stringResource(R.string.timer_done_title)) },
                text = { Text(stringResource(R.string.timer_done_text)) },
                confirmButton = {
                    TextButton(onClick = { showTimerDone = false }) {
                        Text(stringResource(R.string.timer_done_dismiss))
                    }
                }
            )
        }
        if (showTamperWarning) {
            AlertDialog(
                onDismissRequest = { showTamperWarning = false },
                title = { Text(stringResource(R.string.tamper_title)) },
                text = { Text(stringResource(R.string.tamper_text)) },
                confirmButton = {
                    TextButton(onClick = { showTamperWarning = false }) {
                        Text(stringResource(R.string.tamper_dismiss))
                    }
                }
            )
        }
        // Overheat stop (v0.8.0, two buttons in v0.9.0):
        // "close" means the light was already turned off for
        // cooling down; "remind" means the light is still on
        // and the user decides. "Keep using it" (primary
        // colour) closes the dialog and buys a 10-minute
        // suppression — no overheat dialog for 10 minutes, so
        // the light can actually be used — and in close mode
        // it lights the lamp again. "Turn off and let it cool"
        // (error colour) leaves the light off. Dismissing by
        // back press or an outside tap behaves like the red
        // button: with an overheated phone, failing safe (light
        // off) is the only honest default.
        if (overheatDialog != null) {
            val isClose = overheatDialog == "close"
            AlertDialog(
                onDismissRequest = {
                    overheatDialog = null
                    if (torchOn) {
                        turnOffLight()
                        cancelTimer()
                    }
                },
                title = {
                    Text(
                        stringResource(
                            if (isClose) R.string.overheat_close_title
                            else R.string.overheat_warn_title
                        )
                    )
                },
                text = {
                    Text(
                        stringResource(
                            if (isClose) R.string.overheat_close_text
                            else R.string.overheat_warn_text
                        )
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            overheatDialog = null
                            overheatMonitor.suppressFor10Min()
                            if (isClose) {
                                relightAfterOverheat()
                            }
                        }
                    ) {
                        Text(
                            stringResource(R.string.overheat_continue),
                            // True blue (#1E88E5, M3 Blue 600), not the
                            // theme primary (amber #FFC107): the user
                            // asked for one red button and one blue one.
                            color = Color(0xFF1E88E5)
                        )
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            overheatDialog = null
                            if (torchOn) {
                                turnOffLight()
                                cancelTimer()
                            }
                        }
                    ) {
                        Text(
                            stringResource(R.string.overheat_cool_down),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            )
        }
    }
}

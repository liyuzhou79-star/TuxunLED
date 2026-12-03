package com.tuxunled.android

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.tuxunled.android.ui.theme.TuxunLEDTheme
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private lateinit var torch: TorchController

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
    var torchOn by remember { mutableStateOf(false) }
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
    val noFlash = !torch.hasFlash
    val brightnessSupported = torch.supportsBrightness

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
        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    title = { Text(stringResource(R.string.app_name)) }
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
                    .padding(padding)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                    // Power button with a glow halo while on, and a
                    // 0.95 press scale (design card: spring,
                    // stiffness 400, dampingRatio 0.25 — the card's
                    // "damping 25" read as a 0.25 ratio so the
                    // release bounces back instead of overdamping).
                    val interactionSource = remember { MutableInteractionSource() }
                    val pressed by interactionSource.collectIsPressedAsState()
                    val scale by animateFloatAsState(
                        targetValue = if (pressed) 0.95f else 1f,
                        animationSpec = spring(
                            stiffness = 400f,
                            dampingRatio = 0.25f
                        ),
                        label = "powerScale"
                    )
                    // Halo diffusion on turn-on: scale 0.8 -> 1,
                    // alpha 0 -> 1, same spring; it animates out
                    // in reverse when the torch goes off.
                    val haloProgress by animateFloatAsState(
                        targetValue = if (torchOn) 1f else 0f,
                        animationSpec = spring(
                            stiffness = 400f,
                            dampingRatio = 0.25f
                        ),
                        label = "halo"
                    )
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .size(220.dp)
                                .graphicsLayer {
                                    val s = 0.8f + 0.2f * haloProgress
                                    scaleX = s
                                    scaleY = s
                                    alpha = haloProgress
                                }
                                .background(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            Color(0xFFFFC107).copy(alpha = 0.35f),
                                            Color.Transparent
                                        ),
                                        radius = 320f
                                    ),
                                    shape = CircleShape
                                )
                        )
                        FilledIconButton(
                            onClick = {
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
                                containerColor = if (torchOn) {
                                    Color(0xFFFFC107)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                contentColor = if (torchOn) {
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
                    val statusKind = when {
                        noFlash -> "noFlash"
                        !hasPermission -> "needPermission"
                        torchError -> "error"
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
                                "noFlash" -> stringResource(R.string.no_flash)
                                "needPermission" -> stringResource(
                                    R.string.need_permission
                                )
                                "error" -> stringResource(R.string.torch_error)
                                "on" -> stringResource(
                                    R.string.status_on_brightness, brightness
                                )
                                else -> stringResource(R.string.status_off)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center
                        )
                    }
                    if (!hasPermission && !noFlash) {
                        Spacer(Modifier.height(16.dp))
                        TextButton(
                            onClick = {
                                permissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        ) {
                            Text(stringResource(R.string.allow_permission_button))
                        }
                    }
                    if (!noFlash) {
                        Spacer(Modifier.height(24.dp))
                        // Brightness number, displaySmall, follows
                        // the thumb in real time.
                        Text(
                            text = stringResource(
                                R.string.brightness_value, brightness
                            ),
                            style = MaterialTheme.typography.displaySmall,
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
                            value = brightness.toFloat(),
                            onValueChange = { value ->
                                val percent = value.roundToInt()
                                brightness = percent
                                if (torchOn) {
                                    if (percent <= 0) {
                                        // Dragged to dark: light out.
                                        torch.setTorch(false)
                                        torchOn = false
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
                            enabled = hasPermission && brightnessSupported,
                            interactionSource = sliderInteraction,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp)
                                .graphicsLayer {
                                    scaleX = sliderScale
                                    scaleY = sliderScale
                                }
                        )
                        if (!brightnessSupported) {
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
    }
}

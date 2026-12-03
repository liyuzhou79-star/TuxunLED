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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
    val noFlash = !torch.hasFlash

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

    TuxunLEDTheme {
        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    title = { Text(stringResource(R.string.app_name)) }
                )
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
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
                                if (torch.setTorch(next)) {
                                    torchOn = next
                                    torchError = false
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
                    AnimatedContent(
                        targetState = when {
                            noFlash -> stringResource(R.string.no_flash)
                            !hasPermission -> stringResource(R.string.need_permission)
                            torchError -> stringResource(R.string.torch_error)
                            torchOn -> stringResource(R.string.status_on)
                            else -> stringResource(R.string.status_off)
                        },
                        transitionSpec = {
                            fadeIn(animationSpec = tween(300)) togetherWith
                                fadeOut(animationSpec = tween(300))
                        },
                        label = "status"
                    ) { text ->
                        Text(
                            text = text,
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
    }
}

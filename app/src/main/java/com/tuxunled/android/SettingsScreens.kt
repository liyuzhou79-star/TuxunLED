package com.tuxunled.android

import android.app.Activity
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tuxunled.shared.LANGUAGE_SYSTEM
import com.tuxunled.shared.OVERHEAT_DEFAULT_THRESHOLD_C
import com.tuxunled.shared.OVERHEAT_MAX_THRESHOLD_C
import com.tuxunled.shared.OVERHEAT_MIN_THRESHOLD_C
import com.tuxunled.shared.SUPPORTED_LANGUAGE_CODES
import com.tuxunled.shared.languageNativeName
import com.tuxunled.shared.resolveLanguageCode
import kotlin.math.roundToInt

/** The public repo, shown on the About page (tap to copy). */
private const val REPO_URL = "https://github.com/liyuzhou79-star/TuxunLED"

/** A sub-page top bar: centred title + back arrow. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsTopBar(title: String, onBack: () -> Unit) {
    CenterAlignedTopAppBar(
        title = { Text(title) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back_desc)
                )
            }
        }
    )
}

/**
 * One capsule row on the Settings page: icon + title + chevron.
 * Press feedback is the M3 ripple plus a 0.98 press scale
 * (spring 400 / 0.25, the design card's press standard).
 */
@Composable
private fun CapsuleRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = spring(stiffness = 400f, dampingRatio = 0.25f),
        label = "capsuleScale"
    )
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(16.dp))
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f)
            )
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** One radio option row (overheat action, language). The whole
 * row is the tap target; the RadioButton itself is not clickable
 * on its own, so a tap can never fire the action twice. */
@Composable
private fun RadioRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Spacer(Modifier.width(8.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .alpha(if (enabled) 1f else 0.5f)
        ) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** One row on the About page: icon + title + value. */
@Composable
private fun InfoRow(
    icon: ImageVector,
    title: String,
    value: String,
    onClick: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                enabled = onClick != null,
                onClick = { onClick?.invoke() }
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
        if (onClick != null) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Settings page (v0.8.0): just three capsule rows — overheat
 * stop, language, about — and the version at the very bottom,
 * in the secondary colour so it sits quietly with the
 * background instead of shouting.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onNavigate: (String) -> Unit,
    versionName: String
) {
    Scaffold(
        topBar = {
            SettingsTopBar(
                title = stringResource(R.string.settings_title),
                onBack = onBack
            )
        }
    ) { padding ->
        // 1.0.0 scroll safety net: this was the only modern
        // page without one — on a tiny screen with a huge
        // font the version line at the bottom could be
        // pushed off-screen. The inner column is at least
        // viewport-high, so the weight spacer still pins
        // the version to the bottom on a normal screen;
        // when the content outgrows the screen the outer
        // column scrolls.
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // maxHeight belongs to the BoxWithConstraints
            // scope; capture it here, because the inner
            // Column's own scope hides it (the compiler
            // refuses an implicit receiver inside it).
            val minHeight = maxHeight
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = minHeight)
                        .padding(horizontal = 24.dp)
                ) {
                    Spacer(Modifier.height(8.dp))
                    CapsuleRow(
                        Icons.Filled.Thermostat,
                        stringResource(R.string.settings_overheat)
                    ) { onNavigate("overheat") }
                    Spacer(Modifier.height(8.dp))
                    CapsuleRow(
                        Icons.Filled.Language,
                        stringResource(R.string.settings_language)
                    ) { onNavigate("language") }
                    Spacer(Modifier.height(8.dp))
                    CapsuleRow(
                        Icons.Filled.Info,
                        stringResource(R.string.settings_about)
                    ) { onNavigate("about") }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = stringResource(R.string.settings_version, versionName),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp)
                    )
                }
            }
        }
    }
}

/**
 * Overheat stop page (v0.8.0): a battery-temperature threshold
 * slider (40-50°C, default 45°C) and what happens when it is
 * reached — remind, or turn the light off (the default). The
 * "severe" system thermal status always triggers too; that rule
 * is fixed and the page says so in plain words.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverheatScreen(
    onBack: () -> Unit,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { LocaleHelper.prefs(context) }
    var threshold by remember {
        mutableStateOf(
            prefs.getInt(
                "overheat_threshold_c", OVERHEAT_DEFAULT_THRESHOLD_C
            )
        )
    }
    var action by remember {
        mutableStateOf(
            prefs.getString("overheat_action", "close") ?: "close"
        )
    }
    val haptics = remember { Haptics(context) }
    Scaffold(
        topBar = {
            SettingsTopBar(
                title = stringResource(R.string.overheat_title),
                onBack = onBack
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 24.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(Modifier.height(8.dp))
            // Master switch (v0.9.0): off means no overheat
            // monitoring at all — the options below go grey
            // and cannot be tapped until it is back on.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.overheat_title),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        stringResource(R.string.overheat_master_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = { checked ->
                        prefs.edit()
                            .putBoolean("overheat_enabled", checked).apply()
                        onEnabledChange(checked)
                        haptics.light()
                    }
                )
            }
            Spacer(Modifier.height(24.dp))
            Text(
                stringResource(R.string.overheat_threshold_label),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.alpha(if (enabled) 1f else 0.5f)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.overheat_threshold_value, threshold),
                style = MaterialTheme.typography.displaySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (enabled) 1f else 0.5f)
            )
            Spacer(Modifier.height(8.dp))
            // Slider thumb grows to 1.1x while pressed, same
            // spring as the main slider (design card).
            val sliderInteraction = remember { MutableInteractionSource() }
            val sliderPressed by sliderInteraction.collectIsPressedAsState()
            val sliderScale by animateFloatAsState(
                targetValue = if (sliderPressed) 1.1f else 1f,
                animationSpec = spring(
                    stiffness = 400f,
                    dampingRatio = 0.25f
                ),
                label = "overheatSliderScale"
            )
            Slider(
                value = threshold.toFloat(),
                onValueChange = { threshold = it.roundToInt() },
                enabled = enabled,
                onValueChangeFinished = {
                    prefs.edit()
                        .putInt("overheat_threshold_c", threshold).apply()
                    haptics.light()
                },
                valueRange = OVERHEAT_MIN_THRESHOLD_C.toFloat()..
                    OVERHEAT_MAX_THRESHOLD_C.toFloat(),
                steps = OVERHEAT_MAX_THRESHOLD_C -
                    OVERHEAT_MIN_THRESHOLD_C - 1,
                interactionSource = sliderInteraction,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = sliderScale
                        scaleY = sliderScale
                    }
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.overheat_severe_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.alpha(if (enabled) 1f else 0.5f)
            )
            Spacer(Modifier.height(24.dp))
            Text(
                stringResource(R.string.overheat_action_label),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.alpha(if (enabled) 1f else 0.5f)
            )
            Spacer(Modifier.height(8.dp))
            RadioRow(
                title = stringResource(R.string.overheat_action_remind),
                subtitle = stringResource(
                    R.string.overheat_action_remind_desc
                ),
                selected = action == "remind",
                enabled = enabled,
                onClick = {
                    action = "remind"
                    prefs.edit().putString("overheat_action", "remind")
                        .apply()
                    haptics.light()
                }
            )
            RadioRow(
                title = stringResource(R.string.overheat_action_close),
                subtitle = stringResource(
                    R.string.overheat_action_close_desc
                ),
                selected = action == "close",
                enabled = enabled,
                onClick = {
                    action = "close"
                    prefs.edit().putString("overheat_action", "close")
                        .apply()
                    haptics.light()
                }
            )
        }
    }
}

/**
 * Language page (v0.8.0): "follow system" plus the twelve
 * languages, each in its own script. Picking one saves it and
 * recreates the activity, so the whole app switches at once —
 * no app restart, and the page stays right here (the screen is
 * rememberSaveable). First launch defaults to "follow system".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? Activity
    var stored by remember {
        mutableStateOf(LocaleHelper.storedCode(context))
    }
    // What "follow system" resolves to right now, shown as a
    // subtitle so the user can see what the system language is.
    val systemLocale = remember { LocaleHelper.systemLocale() }
    val systemCode = remember {
        resolveLanguageCode(
            LANGUAGE_SYSTEM, systemLocale.language, systemLocale.country
        )
    }
    Scaffold(
        topBar = {
            SettingsTopBar(
                title = stringResource(R.string.language_title),
                onBack = onBack
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 24.dp)
                .verticalScroll(rememberScrollState())
        ) {
            SUPPORTED_LANGUAGE_CODES.forEach { code ->
                RadioRow(
                    title = if (code == LANGUAGE_SYSTEM) {
                        stringResource(R.string.language_follow_system)
                    } else {
                        languageNativeName(code)
                    },
                    subtitle = if (code == LANGUAGE_SYSTEM) {
                        languageNativeName(systemCode)
                    } else {
                        null
                    },
                    selected = stored == code,
                    onClick = {
                        if (stored == code) return@RadioRow
                        LocaleHelper.saveCode(context, code)
                        stored = code
                        // Recreate: the new activity wraps its
                        // base context in the new language, so
                        // every string on every page switches
                        // at once. Not an app restart.
                        activity?.recreate()
                    }
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.language_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 16.dp)
            )
        }
    }
}

/**
 * About page (v0.8.0): the real app icon (the bitmap foreground
 * — never painterResource(R.mipmap...), which crashes on the
 * adaptive-icon XML), the version, the developer LZQ, the repo
 * address (tap to copy), the GPLv3 licence, and one plain line
 * saying what the app is.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    // Entrance: the icon springs in from 0.8 (spring 400 / 0.25).
    var entered by remember { mutableStateOf(false) }
    val iconScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.8f,
        animationSpec = spring(stiffness = 400f, dampingRatio = 0.25f),
        label = "aboutIcon"
    )
    LaunchedEffect(Unit) { entered = true }
    Scaffold(
        topBar = {
            SettingsTopBar(
                title = stringResource(R.string.about_title),
                onBack = onBack
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 24.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(16.dp))
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier
                    .size(96.dp)
                    .scale(iconScale)
                    .clip(CircleShape)
            )
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge
            )
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(
                    R.string.settings_version, BuildConfig.VERSION_NAME
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    InfoRow(
                        Icons.Filled.Person,
                        stringResource(R.string.about_developer),
                        "LZQ",
                        null
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                            .copy(alpha = 0.2f)
                    )
                    InfoRow(
                        Icons.Filled.Link,
                        stringResource(R.string.about_repo),
                        REPO_URL
                    ) {
                        clipboard.setText(AnnotatedString(REPO_URL))
                        Toast.makeText(
                            context,
                            context.getString(R.string.about_copied),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                            .copy(alpha = 0.2f)
                    )
                    InfoRow(
                        Icons.Filled.Description,
                        stringResource(R.string.about_license),
                        "GPLv3",
                        null
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                            .copy(alpha = 0.2f)
                    )
                    InfoRow(
                        Icons.Filled.Info,
                        stringResource(R.string.about_intro),
                        stringResource(R.string.about_intro_text),
                        null
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

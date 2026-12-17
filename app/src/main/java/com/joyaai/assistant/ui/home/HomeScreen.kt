package com.joyaai.assistant.ui.home

import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.joyaai.assistant.R
import com.joyaai.assistant.service.JoyaUiStatus
import com.joyaai.assistant.ui.orb.GeminiConnectionState
import com.joyaai.assistant.ui.orb.JoyaOrb
import com.joyaai.assistant.ui.orb.OrbState
import com.joyaai.assistant.ui.theme.AccentViolet
import com.joyaai.assistant.ui.theme.JoyaTextStyles
import com.joyaai.assistant.ui.theme.LocalJoyaColors

data class HudDisplayState(
    val orbState: OrbState,
    val connectionState: GeminiConnectionState,
    val voiceStatusLabel: String,
    val canMute: Boolean
)

/**
 * Computes a responsive Fibonacci Orb diameter in dp so small/landscape displays never clip HUD controls.
 */
fun computeResponsiveOrbSizeDp(maxWidthDp: Float, maxHeightDp: Float): Float {
    val byHeight = maxHeightDp * 0.44f
    val byWidth = maxWidthDp * 0.68f
    return minOf(256f, byHeight, byWidth).coerceIn(148f, 256f)
}

/**
 * Pure state mapper guaranteeing that the HUD orb, connection pill, status label,
 * and mute control remain strictly synchronized with the underlying voice session.
 */
fun resolveHudState(
    status: JoyaUiStatus,
    hasApiKey: Boolean,
    debugOverride: OrbState? = null
): HudDisplayState {
    if (debugOverride != null) {
        return HudDisplayState(
            orbState = debugOverride,
            connectionState = status.connectionState,
            voiceStatusLabel = debugOverride.statusText,
            canMute = status.isVoiceSessionActive
        )
    }

    val effectiveOrb = when {
        status.transientError != null -> OrbState.ERROR
        status.isVoiceSessionActive && status.isMuted &&
            status.orbState != OrbState.SPEAKING &&
            status.orbState != OrbState.THINKING -> OrbState.MUTED
        !status.isVoiceSessionActive && status.isSleeping -> OrbState.SLEEPING
        !status.isVoiceSessionActive && status.connectionState == GeminiConnectionState.ERROR -> OrbState.ERROR
        else -> status.orbState
    }

    val label = when {
        status.transientError != null -> status.transientError
        !hasApiKey && !status.isVoiceSessionActive -> "add your api key in settings"
        effectiveOrb == OrbState.SLEEPING -> "sleeping"
        effectiveOrb == OrbState.MUTED -> "muted"
        status.isVoiceSessionActive && status.connectionState == GeminiConnectionState.CONNECTING &&
            effectiveOrb == OrbState.CONNECTING -> "connecting..."
        else -> effectiveOrb.statusText
    }

    return HudDisplayState(
        orbState = effectiveOrb,
        connectionState = status.connectionState,
        voiceStatusLabel = label,
        canMute = status.isVoiceSessionActive
    )
}

private data class QuickVoiceChipItem(
    val label: String,
    val prompt: String
)

private val voiceQuickPrompts = listOf(
    QuickVoiceChipItem("একটা বাংলা গান চালাও", "ইউটিউবে বাংলা গান চালাও"),
    QuickVoiceChipItem("সময় ও ব্যাটারি বলো", "এখন সময় ও ব্যাটারি বলো")
)

/**
 * Cyan/Purple Midnight Voice HUD (Microphone tab):
 * (1) Gemini connection status pill,
 * (2) preserved 700-dot 3D Fibonacci Orb with harmonic ribbons & pulse rings,
 * (3) floating quick voice prompt pills + live status pill + wake hint,
 * (4) Start/Stop & Mute/Unmute controls + hidden long-press debug bar & battery notice.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    status: JoyaUiStatus,
    hasApiKey: Boolean,
    wakeWordEnabled: Boolean,
    batteryPromptShown: Boolean,
    onMarkBatteryPromptShown: () -> Unit,
    onOrbClick: () -> Unit,
    onToggleMute: () -> Unit = {},
    onSleepClick: () -> Unit = {},
    onQuickPrompt: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    val context = LocalContext.current
    val hairline = with(LocalDensity.current) { 1.toDp() }

    var debugVisible by rememberSaveable { mutableStateOf(false) }
    var debugStateOverride by remember { mutableStateOf<OrbState?>(null) }
    var debugAudioOverride by remember { mutableFloatStateOf(0.5f) }
    var pulseEnabled by rememberSaveable { mutableStateOf(true) }

    val pm = remember(context) { context.getSystemService(PowerManager::class.java) }
    val needsBatteryPrompt = remember(wakeWordEnabled, batteryPromptShown) {
        wakeWordEnabled &&
            !batteryPromptShown &&
            pm != null &&
            !pm.isIgnoringBatteryOptimizations(context.packageName)
    }
    var showBatteryPrompt by remember(needsBatteryPrompt) { mutableStateOf(needsBatteryPrompt) }

    val hudState = remember(status, hasApiKey, debugStateOverride) {
        resolveHudState(status, hasApiKey, debugStateOverride)
    }
    val effectiveAudioLevel = when {
        debugStateOverride != null -> debugAudioOverride
        hudState.orbState == OrbState.MUTED -> 0f
        else -> status.audioLevel
    }

    val mutedHint = stringResource(R.string.hud_mic_muted_hint)
    val sleepingHint = stringResource(R.string.hud_sleeping_hint)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        val responsiveOrbDp = remember(maxWidth, maxHeight) {
            minOf(maxWidth.value * 0.72f, maxHeight.value * 0.50f, 290f).coerceIn(156f, 290f).dp
        }
        val compactVertical = maxHeight < 460.dp

        val banglaStatusLabel = when {
            status.transientError != null -> status.transientError
            !hasApiKey && !status.isVoiceSessionActive -> "Settings-এ API Key যোগ করুন"
            hudState.orbState == OrbState.SLEEPING -> "স্লিপ মোড"
            hudState.orbState == OrbState.MUTED -> "মিউট করা"
            hudState.orbState == OrbState.LISTENING -> "শুনছি…"
            hudState.orbState == OrbState.CONNECTING -> "সংযোগ হচ্ছে…"
            hudState.orbState == OrbState.THINKING -> "ভাবছি…"
            hudState.orbState == OrbState.SPEAKING -> "জয়া বলছে"
            hudState.orbState == OrbState.ERROR -> "সংযোগ ত্রুটি"
            else -> "প্রস্তুত"
        }

        val statusDotColor = when (hudState.orbState) {
            OrbState.SPEAKING -> AccentViolet
            OrbState.ERROR -> colors.accentDanger
            OrbState.MUTED, OrbState.SLEEPING -> colors.secondary
            else -> colors.accentCyan
        }
        val statusTextColor = when {
            hudState.orbState == OrbState.SPEAKING -> AccentViolet
            status.isVoiceSessionActive || hudState.orbState == OrbState.LISTENING ||
                hudState.orbState == OrbState.CONNECTING || hudState.orbState == OrbState.THINKING -> colors.accentCyan
            hudState.orbState == OrbState.ERROR -> colors.accentDanger
            else -> colors.secondary
        }
        val isLivePill = status.isVoiceSessionActive ||
            hudState.orbState == OrbState.LISTENING ||
            hudState.orbState == OrbState.THINKING ||
            hudState.orbState == OrbState.SPEAKING

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // TOP: Minimal Mockup Status Pill (`voiceTopStatus` — long press reveals debug controls)
            Row(
                modifier = Modifier
                    .padding(top = if (compactVertical) 2.dp else 4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (isLivePill) colors.accentCyan.copy(alpha = 0.09f)
                        else Color.White.copy(alpha = 0.045f)
                    )
                    .border(
                        hairline,
                        if (isLivePill) colors.accentCyan.copy(alpha = 0.30f) else colors.cardBorder,
                        RoundedCornerShape(999.dp)
                    )
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                        onLongClick = {
                            debugVisible = !debugVisible
                            if (!debugVisible) {
                                debugStateOverride = null
                            }
                        }
                    )
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(statusDotColor)
                )
                Text(
                    text = banglaStatusLabel,
                    style = JoyaTextStyles.bodyLight.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = statusTextColor,
                    textAlign = TextAlign.Center
                )
            }

            // CENTER: Pure Fluid Light Orb (`fluidOrbArea`)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                JoyaOrb(
                    state = hudState.orbState,
                    audioLevel = effectiveAudioLevel,
                    pulseEnabled = pulseEnabled,
                    onClick = onOrbClick,
                    orbSize = responsiveOrbDp,
                    modifier = Modifier.semantics {
                        contentDescription = if (status.isVoiceSessionActive) {
                            "Joya Orb, ${hudState.voiceStatusLabel}. Tap to stop session."
                        } else {
                            "Joya Orb, ${hudState.voiceStatusLabel}. Tap to start session."
                        }
                    }
                )
            }

            // BOTTOM (`voiceBottomArea`): Acoustic EQ + Transcript + Hint + Chips / Active Mute+Sleep Pills
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = if (compactVertical) 4.dp else 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val eqActive = hudState.orbState == OrbState.LISTENING ||
                    hudState.orbState == OrbState.SPEAKING ||
                    hudState.orbState == OrbState.THINKING ||
                    hudState.orbState == OrbState.CONNECTING
                if (eqActive) {
                    AcousticEqualizerBars(
                        orbState = hudState.orbState,
                        audioLevel = effectiveAudioLevel,
                        primaryColor = colors.accentCyan,
                        secondaryColor = colors.accentPurple
                    )
                }

                val transcriptLine = when {
                    status.isScreenReadingActive -> stringResource(R.string.hud_screen_reading_active)
                    hudState.orbState == OrbState.SLEEPING -> "ঠিক আছে, আমি ঘুমাচ্ছি…"
                    hudState.orbState == OrbState.MUTED -> "মাইক মিউট করা আছে"
                    hudState.orbState == OrbState.LISTENING -> "আমি শুনছি, বলো কী করতে হবে?"
                    hudState.orbState == OrbState.THINKING || hudState.orbState == OrbState.CONNECTING -> "একটু অপেক্ষা করো, দেখছি…"
                    hudState.orbState == OrbState.SPEAKING -> "জয়া কথা বলছে…"
                    hudState.orbState == OrbState.ERROR -> status.transientError ?: "আবার চেষ্টা করতে অরবে ট্যাপ করো"
                    else -> "হ্যালো, কীভাবে সাহায্য করতে পারি?"
                }
                Text(
                    text = transcriptLine,
                    style = JoyaTextStyles.bodyLight.copy(
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 22.sp
                    ),
                    color = colors.foreground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )

                val subHint = when {
                    !status.isVoiceSessionActive && hudState.orbState == OrbState.SLEEPING ->
                        "জাগাতে Orb-এ ট্যাপ করো বা \"Hey Joya\" বলো"
                    status.isVoiceSessionActive -> "থামাতে আবার অরবে ট্যাপ করো"
                    else -> "কথা বলতে অরবে ট্যাপ করো"
                }
                Text(
                    text = subHint,
                    style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp),
                    textAlign = TextAlign.Center,
                    color = colors.secondary
                )

                if (!status.isVoiceSessionActive) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                    ) {
                        voiceQuickPrompts.forEach { item ->
                            Text(
                                text = item.label,
                                style = JoyaTextStyles.bodyLight.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = colors.secondary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.White.copy(alpha = 0.045f))
                                    .border(hairline, colors.cardBorder, RoundedCornerShape(999.dp))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Button
                                    ) {
                                        onQuickPrompt(item.prompt)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .height(40.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (status.isMuted) {
                                        colors.accentDanger.copy(alpha = 0.16f)
                                    } else {
                                        Color.White.copy(alpha = 0.045f)
                                    }
                                )
                                .border(
                                    hairline,
                                    if (status.isMuted) colors.accentDanger.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.13f),
                                    RoundedCornerShape(999.dp)
                                )
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = onToggleMute
                                )
                                .padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MuteMicGlyph(
                                muted = status.isMuted,
                                color = if (status.isMuted) Color(0xFFFCA5A5) else colors.foreground
                            )
                            Text(
                                text = stringResource(if (status.isMuted) R.string.hud_muted else R.string.hud_mute),
                                style = JoyaTextStyles.bodyLight.copy(
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = if (status.isMuted) Color(0xFFFCA5A5) else colors.foreground
                            )
                        }

                        Row(
                            modifier = Modifier
                                .height(40.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.045f))
                                .border(hairline, Color.White.copy(alpha = 0.13f), RoundedCornerShape(999.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = onSleepClick
                                )
                                .padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.hud_sleep_action),
                                style = JoyaTextStyles.bodyLight.copy(
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = colors.foreground
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = debugVisible,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .border(hairline, colors.borderHighlight, RoundedCornerShape(16.dp))
                    .background(colors.elevated)
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(
                        OrbState.STANDBY,
                        OrbState.LISTENING,
                        OrbState.THINKING,
                        OrbState.SPEAKING,
                        OrbState.MUTED,
                        OrbState.SLEEPING
                    ).forEach { stateOption ->
                        val selected = debugStateOverride == stateOption
                        Text(
                            text = stateOption.name.lowercase(),
                            style = JoyaTextStyles.statusLabel.copy(fontSize = 9.sp, letterSpacing = 0.8.sp),
                            color = if (selected) colors.accentCyan else colors.secondary,
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    debugStateOverride = if (selected) null else stateOption
                                }
                                .padding(4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Slider(
                        value = debugAudioOverride,
                        onValueChange = { debugAudioOverride = it },
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = colors.accentCyan,
                            activeTrackColor = colors.accentCyan,
                            inactiveTrackColor = colors.divider
                        )
                    )
                    Spacer(modifier = Modifier.padding(horizontal = 6.dp))
                    Text(
                        text = if (pulseEnabled) "pulse:on" else "pulse:off",
                        style = JoyaTextStyles.statusLabel,
                        color = colors.accentCyan,
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { pulseEnabled = !pulseEnabled }
                            .padding(4.dp)
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showBatteryPrompt && !debugVisible,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .border(hairline, colors.borderHighlight, RoundedCornerShape(16.dp))
                    .background(colors.elevated)
                    .padding(16.dp)
            ) {
                Text(
                    text = stringResource(R.string.hud_battery_prompt),
                    style = JoyaTextStyles.bodyLight,
                    color = colors.foreground
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Text(
                        text = stringResource(R.string.action_later),
                        style = JoyaTextStyles.actionLink,
                        color = colors.secondary,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) {
                                showBatteryPrompt = false
                                onMarkBatteryPromptShown()
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                    Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                    Text(
                        text = stringResource(R.string.action_allow),
                        style = JoyaTextStyles.actionLink,
                        color = colors.accentCyan,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) {
                                showBatteryPrompt = false
                                onMarkBatteryPromptShown()
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                    )
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MuteMicGlyph(muted: Boolean, color: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val stroke = 1.5.dp.toPx()
        val w = size.width
        val h = size.height
        val capW = w * 0.34f
        val capH = h * 0.44f
        drawRoundRect(
            color = color,
            topLeft = Offset((w - capW) * 0.5f, h * 0.12f),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(capW / 2f, capW / 2f),
            style = Stroke(width = stroke)
        )
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.22f, h * 0.34f),
            size = Size(w * 0.56f, h * 0.38f),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
        drawLine(
            color = color,
            start = Offset(w * 0.5f, h * 0.72f),
            end = Offset(w * 0.5f, h * 0.90f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        if (muted) {
            drawLine(
                color = color,
                start = Offset(w * 0.14f, h * 0.86f),
                end = Offset(w * 0.86f, h * 0.14f),
                strokeWidth = stroke * 1.15f,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun AcousticEqualizerBars(
    orbState: OrbState,
    audioLevel: Float,
    primaryColor: Color,
    secondaryColor: Color
) {
    var wavePhase by remember { mutableFloatStateOf(0f) }
    val isDynamic = orbState == OrbState.LISTENING ||
        orbState == OrbState.SPEAKING ||
        orbState == OrbState.THINKING ||
        orbState == OrbState.CONNECTING

    LaunchedEffect(isDynamic) {
        var last = 0L
        while (true) {
            withFrameNanos { nanos ->
                if (last == 0L) {
                    last = nanos
                    return@withFrameNanos
                }
                val dt = ((nanos - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                last = nanos
                val speed = when (orbState) {
                    OrbState.SPEAKING -> 7.2f
                    OrbState.LISTENING -> 5.4f
                    OrbState.THINKING -> 4.6f
                    OrbState.CONNECTING -> 3.6f
                    else -> 1.4f
                }
                wavePhase = (wavePhase + dt * speed) % (2f * kotlin.math.PI.toFloat())
            }
        }
    }

    val barCount = 10
    val barColor = if (orbState == OrbState.SPEAKING) secondaryColor else primaryColor
    val baseAlpha = when (orbState) {
        OrbState.SLEEPING, OrbState.MUTED -> 0.25f
        OrbState.STANDBY -> 0.48f
        else -> 0.92f
    }

    Canvas(
        modifier = Modifier
            .width(104.dp)
            .height(26.dp)
    ) {
        val barWidth = 3.2.dp.toPx()
        val gap = (size.width - barCount * barWidth) / (barCount - 1)
        val energy = audioLevel.coerceIn(0f, 1f)
        for (i in 0 until barCount) {
            val centerFactor = 1f - kotlin.math.abs(i - 4.5f) / 5.5f
            val wave = 0.5f + 0.5f * kotlin.math.sin(wavePhase + i * 0.72f)
            val heightFrac = when {
                orbState == OrbState.SLEEPING || orbState == OrbState.MUTED -> 0.18f
                isDynamic -> (0.22f + wave * (0.48f + energy * 0.30f) * (0.65f + centerFactor * 0.35f)).coerceIn(0.16f, 1f)
                else -> (0.18f + wave * 0.22f * centerFactor).coerceIn(0.16f, 0.46f)
            }
            val barH = size.height * heightFrac
            val x = i * (barWidth + gap)
            val y = (size.height - barH) * 0.5f
            drawRoundRect(
                color = barColor.copy(alpha = baseAlpha * (0.55f + 0.45f * centerFactor)),
                topLeft = Offset(x, y),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth * 0.5f, barWidth * 0.5f)
            )
        }
    }
}

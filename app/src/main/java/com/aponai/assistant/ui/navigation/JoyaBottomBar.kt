package com.aponai.assistant.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.stringResource
import com.aponai.assistant.R
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aponai.assistant.ui.orb.OrbState
import com.aponai.assistant.ui.theme.AccentSky
import com.aponai.assistant.ui.theme.AccentViolet
import com.aponai.assistant.ui.theme.JoyaTextStyles
import com.aponai.assistant.ui.theme.LocalJoyaColors

/**
 * Flagship 5-tab glassmorphic bottom navigation bar with rounded top corners:
 * Chat -> Camera -> prominent glowing circular Microphone (center) -> Browser -> Settings.
 */
@Composable
fun JoyaBottomBar(
    selectedTab: NavigationDestination,
    orbState: OrbState,
    isVoiceActive: Boolean,
    audioLevel: Float,
    onSelectChat: () -> Unit,
    onCenterMicClick: () -> Unit,
    onSelectSettings: () -> Unit,
    onSelectCamera: () -> Unit = {},
    onSelectBrowser: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    val topShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val chatLabel = stringResource(R.string.tab_chat)
    val cameraLabel = stringResource(R.string.tab_camera)
    val browserLabel = stringResource(R.string.tab_browser)
    val settingsLabel = stringResource(R.string.tab_settings)

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.navBackground)
                .border(width = hairline, color = colors.divider)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                SideNavTab(
                    label = chatLabel,
                    isSelected = selectedTab == NavigationDestination.CHAT,
                    description = chatLabel,
                    onClick = onSelectChat,
                    modifier = Modifier.weight(1f),
                    icon = { tint -> ChatBubbleIcon(color = tint) }
                )

                SideNavTab(
                    label = cameraLabel,
                    isSelected = selectedTab == NavigationDestination.CAMERA,
                    description = cameraLabel,
                    onClick = onSelectCamera,
                    modifier = Modifier.weight(1f),
                    icon = { tint -> CameraIcon(color = tint) }
                )

                CenterMicrophoneButton(
                    isSelected = selectedTab == NavigationDestination.MICROPHONE,
                    orbState = orbState,
                    isVoiceActive = isVoiceActive,
                    audioLevel = audioLevel,
                    onClick = onCenterMicClick,
                    modifier = Modifier.weight(1.18f)
                )

                SideNavTab(
                    label = browserLabel,
                    isSelected = selectedTab == NavigationDestination.BROWSER,
                    description = browserLabel,
                    onClick = onSelectBrowser,
                    modifier = Modifier.weight(1f),
                    icon = { tint -> BrowserGlobeIcon(color = tint) }
                )

                SideNavTab(
                    label = settingsLabel,
                    isSelected = selectedTab == NavigationDestination.SETTINGS,
                    description = settingsLabel,
                    onClick = onSelectSettings,
                    modifier = Modifier.weight(1f),
                    icon = { tint -> SettingsSlidersIcon(color = tint) }
                )
            }
        }
    }
}

@Composable
private fun SideNavTab(
    label: String,
    isSelected: Boolean,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable (Color) -> Unit
) {
    val colors = LocalJoyaColors.current
    val tint by animateColorAsState(
        targetValue = if (isSelected) colors.accentCyan else colors.secondary,
        animationSpec = tween(180),
        label = "tab_tint"
    )

    Column(
        modifier = modifier
            .height(60.dp)
            .semantics {
                selected = isSelected
                contentDescription = description
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(if (isSelected) colors.accentCyan.copy(alpha = 0.14f) else Color.Transparent)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            icon(tint)
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = JoyaTextStyles.bodyLight.copy(
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = tint,
            maxLines = 1
        )
    }
}

@Composable
private fun CenterMicrophoneButton(
    isSelected: Boolean,
    orbState: OrbState,
    isVoiceActive: Boolean,
    audioLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    val isSpeaking = orbState == OrbState.SPEAKING
    val activeVisual = isVoiceActive ||
        (orbState != OrbState.STANDBY &&
            orbState != OrbState.SLEEPING &&
            orbState != OrbState.DISCONNECTED &&
            orbState != OrbState.ERROR)

    val pulseTransition = rememberInfiniteTransition(label = "mic_pulse")
    val pulseFactor by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.09f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (orbState == OrbState.THINKING) 550 else 850),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val audioBoost by animateFloatAsState(
        targetValue = if (activeVisual) audioLevel.coerceIn(0f, 1f) * 0.08f else 0f,
        animationSpec = tween(100),
        label = "audio_boost"
    )

    val ringBorderColor by animateColorAsState(
        targetValue = when {
            isSpeaking -> AccentViolet
            activeVisual -> colors.accentCyan
            isSelected -> colors.accentCyan.copy(alpha = 0.45f)
            else -> colors.divider
        },
        animationSpec = tween(200),
        label = "ring_border"
    )

    val coreBrush = when {
        isSpeaking -> Brush.radialGradient(listOf(Color(0xFFD1FAE5), colors.accentEmerald, Color(0xFF047857)))
        isSelected || activeVisual -> Brush.radialGradient(listOf(Color(0xFFCFFAFE), Color(0xFF22D3EE), Color(0xFF059669)))
        else -> Brush.linearGradient(listOf(Color.White.copy(alpha = 0.082f), Color.White.copy(alpha = 0.082f)))
    }

    val coreBorderColor by animateColorAsState(
        targetValue = when {
            activeVisual -> Color.White.copy(alpha = 0.72f)
            isSelected -> Color(0xFFBAE6FD).copy(alpha = 0.55f)
            else -> Color.White.copy(alpha = 0.14f)
        },
        animationSpec = tween(200),
        label = "core_border"
    )

    val iconTint by animateColorAsState(
        targetValue = when {
            isSelected || activeVisual -> Color(0xFF050811)
            else -> colors.foreground
        },
        animationSpec = tween(200),
        label = "mic_icon_tint"
    )

    val accessDesc = when {
        isVoiceActive -> "Stop Apon voice session"
        isSelected -> "Start Apon voice session"
        else -> "Microphone Home"
    }

    Box(
        modifier = modifier
            .height(64.dp)
            .semantics {
                selected = isSelected
                contentDescription = accessDesc
            },
        contentAlignment = Alignment.Center
    ) {
        val scale = if (activeVisual) (pulseFactor + audioBoost).coerceIn(1f, 1.16f) else 1f
        val haloColor = if (isSpeaking) colors.accentPurple else colors.accentCyan

        if (activeVisual) {
            Box(
                modifier = Modifier
                    .offset(y = (-8).dp)
                    .size((66f * scale).dp)
                    .clip(CircleShape)
                    .border(1.5.dp, haloColor.copy(alpha = 0.55f), CircleShape)
            )
        }

        Box(
            modifier = Modifier
                .offset(y = (-8).dp)
                .size(56.dp)
                .shadow(
                    elevation = if (isSelected || activeVisual) 12.dp else 0.dp,
                    shape = CircleShape,
                    ambientColor = colors.accentCyan.copy(alpha = 0.35f),
                    spotColor = colors.accentCyan.copy(alpha = 0.35f)
                )
                .clip(CircleShape)
                .background(coreBrush)
                .border(1.dp, coreBorderColor, CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            MicrophoneIcon(color = iconTint)
        }
    }
}

@Composable
private fun ChatBubbleIcon(color: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = 1.7.dp.toPx()
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.16f, h * 0.22f)
            lineTo(w * 0.84f, h * 0.22f)
            lineTo(w * 0.84f, h * 0.68f)
            lineTo(w * 0.42f, h * 0.68f)
            lineTo(w * 0.22f, h * 0.84f)
            lineTo(w * 0.22f, h * 0.68f)
            lineTo(w * 0.16f, h * 0.68f)
            close()
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun MicrophoneIcon(color: Color) {
    Canvas(modifier = Modifier.size(21.dp)) {
        val stroke = 1.9.dp.toPx()
        val w = size.width
        val h = size.height
        val capW = w * 0.30f
        val capH = h * 0.44f
        val capLeft = (w - capW) * 0.5f
        val capTop = h * 0.14f
        drawRoundRect(
            color = color,
            topLeft = Offset(capLeft, capTop),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(capW / 2f, capW / 2f),
            style = Stroke(width = stroke)
        )
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.23f, h * 0.34f),
            size = Size(w * 0.54f, h * 0.38f),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
        drawLine(
            color = color,
            start = Offset(w * 0.5f, h * 0.72f),
            end = Offset(w * 0.5f, h * 0.88f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(w * 0.34f, h * 0.88f),
            end = Offset(w * 0.66f, h * 0.88f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun SettingsSlidersIcon(color: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = 1.7.dp.toPx()
        val w = size.width
        val h = size.height
        val rows = listOf(
            Triple(0.24f, 0.36f, 0.11f),
            Triple(0.50f, 0.68f, 0.11f),
            Triple(0.76f, 0.44f, 0.11f)
        )
        for ((yFrac, knobXFrac, rFrac) in rows) {
            val y = h * yFrac
            val kx = w * knobXFrac
            val r = w * rFrac
            drawLine(color, Offset(w * 0.12f, y), Offset(kx - r, y), stroke, StrokeCap.Round)
            drawLine(color, Offset(kx + r, y), Offset(w * 0.88f, y), stroke, StrokeCap.Round)
            drawCircle(color, radius = r, center = Offset(kx, y), style = Stroke(width = stroke))
        }
    }
}

@Composable
private fun CameraIcon(color: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = 1.7.dp.toPx()
        val w = size.width
        val h = size.height
        val bodyPath = Path().apply {
            moveTo(w * 0.14f, h * 0.30f)
            lineTo(w * 0.32f, h * 0.30f)
            lineTo(w * 0.39f, h * 0.19f)
            lineTo(w * 0.61f, h * 0.19f)
            lineTo(w * 0.68f, h * 0.30f)
            lineTo(w * 0.86f, h * 0.30f)
            lineTo(w * 0.86f, h * 0.78f)
            lineTo(w * 0.14f, h * 0.78f)
            close()
        }
        drawPath(
            path = bodyPath,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawCircle(
            color = color,
            radius = w * 0.15f,
            center = Offset(w * 0.50f, h * 0.54f),
            style = Stroke(width = stroke)
        )
    }
}

@Composable
private fun BrowserGlobeIcon(color: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = 1.65.dp.toPx()
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = w * 0.37f
        drawCircle(
            color = color,
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = stroke)
        )
        drawLine(color, Offset(cx - r, cy), Offset(cx + r, cy), stroke * 0.85f)
        drawLine(color, Offset(cx, cy - r), Offset(cx, cy + r), stroke * 0.85f)
        drawOval(
            color = color,
            topLeft = Offset(cx - r * 0.48f, cy - r),
            size = Size(r * 0.96f, r * 2f),
            style = Stroke(width = stroke * 0.85f)
        )
    }
}

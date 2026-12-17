package com.joyaai.assistant.ui.orb

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Fluid Light Sphere orb renderer:
 * Organic sine-deformed glass boundary, expanding sonic ripples on state energy,
 * soft obsidian/cyan/indigo screen-blended plasma blobs, and crystal crescent highlight.
 */
@Composable
fun JoyaOrb(
    state: OrbState,
    audioLevel: Float,
    pulseEnabled: Boolean,
    onClick: () -> Unit,
    orbSize: Dp = 256.dp,
    modifier: Modifier = Modifier
) {
    val latestState by rememberUpdatedState(state)
    val latestAudio by rememberUpdatedState(audioLevel)
    val latestPulse by rememberUpdatedState(pulseEnabled)

    var phase by remember { mutableFloatStateOf(0f) }
    var ripplePhase by remember { mutableFloatStateOf(0f) }
    var smoothedAudio by remember { mutableFloatStateOf(0f) }
    var curDeform by remember { mutableFloatStateOf(4.5f) }
    var orbAlpha by remember { mutableFloatStateOf(1f) }
    val organicPath = remember { Path() }

    val targetMidColor = when (state) {
        OrbState.STANDBY -> Color(0xFF38BDF8)
        OrbState.CONNECTING -> Color(0xFF38BDF8)
        OrbState.LISTENING -> Color(0xFF38BDF8)
        OrbState.THINKING -> Color(0xFF818CF8)
        OrbState.SPEAKING -> Color(0xFF7DD3FC)
        OrbState.MUTED -> Color(0xFF64748B)
        OrbState.SLEEPING -> Color(0xFF334155)
        OrbState.DISCONNECTED -> Color(0xFF4B5563)
        OrbState.ERROR -> Color(0xFFF87171)
    }

    val targetDeepColor = when (state) {
        OrbState.STANDBY -> Color(0xFF4F46E5)
        OrbState.CONNECTING -> Color(0xFF6366F1)
        OrbState.LISTENING -> Color(0xFF6366F1)
        OrbState.THINKING -> Color(0xFF06B6D4)
        OrbState.SPEAKING -> Color(0xFFA78BFA)
        OrbState.MUTED -> Color(0xFF334155)
        OrbState.SLEEPING -> Color(0xFF1E1B4B)
        OrbState.DISCONNECTED -> Color(0xFF374151)
        OrbState.ERROR -> Color(0xFFDC2626)
    }

    val midColor by animateColorAsState(
        targetValue = targetMidColor,
        animationSpec = tween(durationMillis = 360),
        label = "orb_mid_color"
    )
    val deepColor by animateColorAsState(
        targetValue = targetDeepColor,
        animationSpec = tween(durationMillis = 360),
        label = "orb_deep_color"
    )
    val stateScale by animateFloatAsState(
        targetValue = when (state) {
            OrbState.SPEAKING -> 1.07f + smoothedAudio.coerceIn(0f, 1f) * 0.08f
            OrbState.LISTENING -> 1.04f + smoothedAudio.coerceIn(0f, 1f) * 0.06f
            OrbState.THINKING, OrbState.CONNECTING -> 1.02f
            OrbState.SLEEPING -> 0.84f
            OrbState.MUTED -> 0.92f
            OrbState.ERROR -> 1.02f
            else -> 1f
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "orb_state_scale"
    )

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            if (!latestPulse && (latestState == OrbState.STANDBY ||
                    latestState == OrbState.SLEEPING ||
                    latestState == OrbState.DISCONNECTED ||
                    latestState == OrbState.MUTED)
            ) {
                lastNanos = 0L
                kotlinx.coroutines.delay(120L)
                continue
            }
            withFrameNanos { nanos ->
                if (lastNanos == 0L) {
                    lastNanos = nanos
                    return@withFrameNanos
                }
                val dt = ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = nanos

                val st = latestState
                val rawAudio = latestAudio.coerceIn(0f, 1f)
                smoothedAudio += (rawAudio - smoothedAudio) * (dt * 10f).coerceIn(0f, 1f)

                val speed = when (st) {
                    OrbState.STANDBY -> 1.15f
                    OrbState.CONNECTING -> 2.15f
                    OrbState.LISTENING -> 1.95f + smoothedAudio * 1.4f
                    OrbState.THINKING -> 2.85f
                    OrbState.SPEAKING -> 2.45f + smoothedAudio * 2.0f
                    OrbState.MUTED -> 0.55f
                    OrbState.SLEEPING -> 0.42f
                    OrbState.DISCONNECTED -> 0.45f
                    OrbState.ERROR -> 1.85f
                }
                phase += dt * speed
                ripplePhase = (ripplePhase + dt * if (st == OrbState.SPEAKING) 1.25f else 0.72f) % 1f

                val targetDeform = when {
                    !latestPulse -> 0f
                    st == OrbState.SPEAKING -> 10f + smoothedAudio * 8f
                    st == OrbState.THINKING -> 8.5f
                    st == OrbState.LISTENING -> 6.5f + smoothedAudio * 5f
                    st == OrbState.SLEEPING -> 1.8f
                    else -> 3.4f
                }
                curDeform += (targetDeform - curDeform) * (dt * 6f).coerceIn(0f, 1f)

                val targetAlpha = when (st) {
                    OrbState.SLEEPING -> 0.42f
                    OrbState.DISCONNECTED -> 0.58f
                    OrbState.MUTED -> 0.68f
                    else -> 1f
                }
                orbAlpha += (targetAlpha - orbAlpha) * (dt * 6f).coerceIn(0f, 1f)
            }
        }
    }

    Box(
        modifier = modifier
            .size(orbSize)
            .semantics {
                contentDescription = "Joya Orb status: ${state.statusText}"
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val center = Offset(cx, cy)
            val baseRadius = size.minDimension * 0.35f * stateScale
            val deformPx = (curDeform * (baseRadius / 140f))
            val isSpeakingOrListening = state == OrbState.SPEAKING ||
                state == OrbState.LISTENING ||
                state == OrbState.THINKING ||
                state == OrbState.CONNECTING

            // 1. Soft Ambient Halo Glow (`orb-halo`)
            val haloRadius = baseRadius * (1.62f + smoothedAudio * 0.22f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        midColor.copy(alpha = (0.34f + smoothedAudio * 0.14f) * orbAlpha),
                        deepColor.copy(alpha = 0.16f * orbAlpha),
                        Color.Transparent
                    ),
                    center = center,
                    radius = haloRadius
                ),
                radius = haloRadius,
                center = center
            )

            // 2. Expanding Sonic Ripples on active states
            if (isSpeakingOrListening) {
                for (ringIndex in 0..1) {
                    val p = (ripplePhase + ringIndex * 0.5f) % 1f
                    val ringRadius = baseRadius * (1.04f + p * (0.42f + smoothedAudio * 0.20f))
                    val ringAlpha = (1f - p) * (0.42f + smoothedAudio * 0.24f) * orbAlpha
                    drawCircle(
                        color = midColor.copy(alpha = ringAlpha),
                        radius = ringRadius,
                        center = center,
                        style = Stroke(width = 1.6.dp.toPx())
                    )
                }
            }

            // 3. Organic Sine-Deformed Sphere Path
            updateOrganicCirclePath(
                path = organicPath,
                cx = cx,
                cy = cy,
                radius = baseRadius,
                phase = phase,
                deformPx = deformPx
            )

            clipPath(organicPath) {
                // Deep Liquid Core Gradient
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            midColor.copy(alpha = 0.94f * orbAlpha),
                            deepColor.copy(alpha = 0.92f * orbAlpha),
                            Color(0xFF0B1024)
                        ),
                        center = Offset(cx - baseRadius * 0.25f, cy - baseRadius * 0.28f),
                        radius = baseRadius * 1.18f
                    ),
                    radius = baseRadius * 1.25f,
                    center = center
                )

                // Screen-Blended Aurora Plasma Blob A (Pearl Ice Cyan)
                val b1x = cx + cos(phase * 0.9f) * baseRadius * 0.34f
                val b1y = cy + sin(phase * 1.1f) * baseRadius * 0.30f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFE0F2FE).copy(alpha = 0.82f * orbAlpha),
                            midColor.copy(alpha = 0.48f * orbAlpha),
                            Color.Transparent
                        ),
                        center = Offset(b1x, b1y),
                        radius = baseRadius * 0.88f
                    ),
                    radius = baseRadius * 0.90f,
                    center = Offset(b1x, b1y),
                    blendMode = BlendMode.Screen
                )

                // Screen-Blended Violet Mist Plasma Blob B
                val b2x = cx + sin(phase * 1.2f + 2.1f) * baseRadius * 0.38f
                val b2y = cy + cos(phase * 0.8f + 1.3f) * baseRadius * 0.34f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            deepColor.copy(alpha = 0.72f * orbAlpha),
                            Color(0xFF6366F1).copy(alpha = 0.34f * orbAlpha),
                            Color.Transparent
                        ),
                        center = Offset(b2x, b2y),
                        radius = baseRadius * 0.84f
                    ),
                    radius = baseRadius * 0.85f,
                    center = Offset(b2x, b2y),
                    blendMode = BlendMode.Screen
                )

                // Luminous Inner Pearl Core
                val b3x = cx + cos(-phase * 1.4f) * baseRadius * 0.16f
                val b3y = cy + sin(-phase * 1.1f) * baseRadius * 0.18f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.88f * orbAlpha),
                            Color.Transparent
                        ),
                        center = Offset(b3x, b3y),
                        radius = baseRadius * 0.56f
                    ),
                    radius = baseRadius * 0.58f,
                    center = Offset(b3x, b3y),
                    blendMode = BlendMode.Screen
                )

                // Crystal Glass Crescent Specular Highlight
                val hlRadius = baseRadius * 0.52f
                val hlCenter = Offset(cx - baseRadius * 0.24f, cy - baseRadius * 0.26f)
                drawArc(
                    color = Color.White.copy(alpha = if (state == OrbState.SLEEPING) 0.10f else 0.36f * orbAlpha),
                    startAngle = 189f,
                    sweepAngle = 113f,
                    useCenter = false,
                    topLeft = Offset(hlCenter.x - hlRadius, hlCenter.y - hlRadius),
                    size = Size(hlRadius * 2f, hlRadius * 2f),
                    style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Crisp Glass Boundary Rim
            drawPath(
                path = organicPath,
                color = Color(0xFFE0F2FE).copy(
                    alpha = if (state == OrbState.SLEEPING) 0.16f else 0.44f * orbAlpha
                ),
                style = Stroke(width = 1.6.dp.toPx())
            )
        }
    }
}

private const val ORB_STEPS = 72
private const val ORB_TWO_PI = (2.0 * PI).toFloat()

private fun updateOrganicCirclePath(
    path: Path,
    cx: Float,
    cy: Float,
    radius: Float,
    phase: Float,
    deformPx: Float
) {
    path.reset()
    for (i in 0 until ORB_STEPS) {
        val angle = (i.toFloat() / ORB_STEPS.toFloat()) * ORB_TWO_PI
        val n1 = sin(angle * 2f + phase * 1.2f) * deformPx
        val n2 = cos(angle * 3f - phase * 1.7f) * (deformPx * 0.65f)
        val n3 = sin(angle * 5f + phase * 0.9f) * (deformPx * 0.35f)
        val r = radius + n1 + n2 + n3
        val x = cx + cos(angle) * r
        val y = cy + sin(angle) * r
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
}

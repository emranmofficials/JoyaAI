package com.aponai.assistant.ui.orb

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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aponai.assistant.ui.theme.AponColorTokens
import com.aponai.assistant.ui.theme.LocalJoyaColors
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Multi-style futuristic Orb renderer supporting all 10 Joya AI Orb designs
 * with zero per-frame mesh/Path heap allocations and responsive audio/voice physics.
 */
@Composable
fun JoyaOrb(
    state: OrbState,
    audioLevel: Float,
    pulseEnabled: Boolean,
    onClick: () -> Unit,
    orbSize: Dp = 256.dp,
    orbStyle: OrbStyle = OrbStyle.DEFAULT,
    interactive: Boolean = true,
    modifier: Modifier = Modifier
) {
    val isDarkTheme = LocalJoyaColors.current.isDark
    val latestState by rememberUpdatedState(state)
    val latestAudio by rememberUpdatedState(audioLevel)
    val latestPulse by rememberUpdatedState(pulseEnabled)

    var phase by remember { mutableFloatStateOf(0f) }
    var ripplePhase by remember { mutableFloatStateOf(0f) }
    var smoothedAudio by remember { mutableFloatStateOf(0f) }
    var curDeform by remember { mutableFloatStateOf(4.5f) }
    var orbAlpha by remember { mutableFloatStateOf(1f) }

    val organicPath = remember { Path() }
    val vortexPath = remember { Path() }
    val fibOut = remember { FloatArray(4) }
    val meshX = remember { FloatArray(OrbGeometry.CONSTELLATION_NODE_COUNT) }
    val meshY = remember { FloatArray(OrbGeometry.CONSTELLATION_NODE_COUNT) }
    val meshZ = remember { FloatArray(OrbGeometry.CONSTELLATION_NODE_COUNT) }
    val prismX = remember { FloatArray(OrbGeometry.prismVertices.size) }
    val prismY = remember { FloatArray(OrbGeometry.prismVertices.size) }
    val prismZ = remember { FloatArray(OrbGeometry.prismVertices.size) }

    val targetMidColor = when (state) {
        OrbState.STANDBY -> AponColorTokens.DeepEmeraldBright
        OrbState.CONNECTING -> AponColorTokens.DeepEmeraldBright
        OrbState.LISTENING -> AponColorTokens.DeepEmeraldBright
        OrbState.THINKING -> AponColorTokens.SoftGoldBright
        OrbState.SPEAKING -> AponColorTokens.IslamicGreenBright
        OrbState.MUTED -> Color(0xFF64748B)
        OrbState.SLEEPING -> Color(0xFF475569)
        OrbState.DISCONNECTED -> Color(0xFF4B5563)
        OrbState.ERROR -> Color(0xFFF87171)
    }

    val targetDeepColor = when (state) {
        OrbState.STANDBY -> AponColorTokens.DeepEmerald
        OrbState.CONNECTING -> AponColorTokens.IslamicGreen
        OrbState.LISTENING -> AponColorTokens.IslamicGreen
        OrbState.THINKING -> AponColorTokens.DeepEmerald
        OrbState.SPEAKING -> AponColorTokens.DeepEmerald
        OrbState.MUTED -> Color(0xFF334155)
        OrbState.SLEEPING -> Color(0xFF0A241B)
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
                delay(120L)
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
                    OrbState.SLEEPING -> 0.44f
                    OrbState.DISCONNECTED -> 0.58f
                    OrbState.MUTED -> 0.68f
                    else -> 1f
                }
                orbAlpha += (targetAlpha - orbAlpha) * (dt * 6f).coerceIn(0f, 1f)
            }
        }
    }

    val clickableModifier = if (interactive) {
        modifier
            .size(orbSize)
            .semantics {
                contentDescription = "Apon Orb (${orbStyle.displayNameEn}): ${state.statusText}"
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
    } else {
        modifier.size(orbSize)
    }

    Box(
        modifier = clickableModifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val center = Offset(cx, cy)
            val baseRadius = size.minDimension * 0.34f * stateScale
            val isSpeakingOrListening = state == OrbState.SPEAKING ||
                state == OrbState.LISTENING ||
                state == OrbState.THINKING ||
                state == OrbState.CONNECTING

            // Subtle Light-theme dark-glass backdrop so luminous spheres stay crisp on bright canvases
            if (!isDarkTheme) {
                drawCircle(
                    color = Color(0xFF061E16).copy(alpha = 0.90f * orbAlpha),
                    radius = baseRadius * 1.15f,
                    center = center
                )
            }

            // Common Soft Ambient Halo Glow
            val haloRadius = baseRadius * (1.60f + smoothedAudio * 0.22f)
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

            // Subtle expanding sonic pulse rings on active voice turns
            if (isSpeakingOrListening) {
                for (ringIndex in 0..1) {
                    val p = (ripplePhase + ringIndex * 0.5f) % 1f
                    val ringRadius = baseRadius * (1.06f + p * (0.40f + smoothedAudio * 0.18f))
                    val ringAlpha = (1f - p) * (0.36f + smoothedAudio * 0.22f) * orbAlpha
                    drawCircle(
                        color = midColor.copy(alpha = ringAlpha),
                        radius = ringRadius,
                        center = center,
                        style = Stroke(width = 1.4.dp.toPx())
                    )
                }
            }

            when (orbStyle) {
                OrbStyle.AURORA -> drawAuroraLiquidOrb(
                    cx = cx,
                    cy = cy,
                    center = center,
                    baseRadius = baseRadius,
                    phase = phase,
                    deformPx = curDeform * (baseRadius / 140f),
                    midColor = midColor,
                    deepColor = deepColor,
                    orbAlpha = orbAlpha,
                    sleeping = state == OrbState.SLEEPING,
                    organicPath = organicPath
                )
                OrbStyle.FIBONACCI -> drawFibonacciNeuralOrb(
                    cx = cx,
                    cy = cy,
                    baseRadius = baseRadius,
                    phase = phase,
                    audio = smoothedAudio,
                    midColor = midColor,
                    deepColor = deepColor,
                    orbAlpha = orbAlpha,
                    out = fibOut
                )
                OrbStyle.QUANTUM -> drawQuantumOrbitalRingsOrb(
                    cx = cx,
                    cy = cy,
                    center = center,
                    baseRadius = baseRadius,
                    phase = phase,
                    audio = smoothedAudio,
                    midColor = midColor,
                    deepColor = deepColor,
                    orbAlpha = orbAlpha
                )
                OrbStyle.VORTEX -> drawHarmonicVortexOrb(
                    cx = cx,
                    cy = cy,
                    center = center,
                    baseRadius = baseRadius,
                    phase = phase,
                    audio = smoothedAudio,
                    midColor = midColor,
                    deepColor = deepColor,
                    orbAlpha = orbAlpha,
                    sleeping = state == OrbState.SLEEPING,
                    wavePath = vortexPath
                )
                OrbStyle.PRISM -> drawCrystalPrismOrb(
                    cx = cx,
                    cy = cy,
                    center = center,
                    baseRadius = baseRadius,
                    phase = phase,
                    midColor = midColor,
                    deepColor = deepColor,
                    orbAlpha = orbAlpha,
                    outX = prismX,
                    outY = prismY,
                    outZ = prismZ
                )
                OrbStyle.REACTOR -> drawHoloHudReactorOrb(
                    cx = cx,
                    cy = cy,
                    center = center,
                    baseRadius = baseRadius,
                    phase = phase,
                    audio = smoothedAudio,
                    midColor = midColor,
                    deepColor = deepColor,
                    orbAlpha = orbAlpha
                )
                OrbStyle.SINGULARITY -> drawSolarSingularityOrb(
                    cx = cx,
                    cy = cy,
                    center = center,
                    baseRadius = baseRadius,
                    phase = phase,
                    audio = smoothedAudio,
                    midColor = midColor,
                    deepColor = deepColor,
                    orbAlpha = orbAlpha
                )
                OrbStyle.CONSTELLATION -> drawNeuralConstellationOrb(
                    cx = cx,
                    cy = cy,
                    baseRadius = baseRadius,
                    phase = phase,
                    midColor = midColor,
                    deepColor = deepColor,
                    orbAlpha = orbAlpha,
                    outX = meshX,
                    outY = meshY,
                    outZ = meshZ
                )
                OrbStyle.HELIX -> drawDnaFluxHelixOrb(
                    cx = cx,
                    cy = cy,
                    center = center,
                    baseRadius = baseRadius,
                    phase = phase,
                    audio = smoothedAudio,
                    midColor = midColor,
                    deepColor = deepColor,
                    orbAlpha = orbAlpha
                )
                OrbStyle.MATRIX -> drawPulseRadarMatrixOrb(
                    cx = cx,
                    cy = cy,
                    center = center,
                    baseRadius = baseRadius,
                    phase = phase,
                    audio = smoothedAudio,
                    midColor = midColor,
                    deepColor = deepColor,
                    orbAlpha = orbAlpha
                )
            }
        }
    }
}

private fun DrawScope.drawAuroraLiquidOrb(
    cx: Float,
    cy: Float,
    center: Offset,
    baseRadius: Float,
    phase: Float,
    deformPx: Float,
    midColor: Color,
    deepColor: Color,
    orbAlpha: Float,
    sleeping: Boolean,
    organicPath: Path
) {
    updateOrganicCirclePath(organicPath, cx, cy, baseRadius, phase, deformPx)
    clipPath(organicPath) {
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
        val b3x = cx + cos(-phase * 1.4f) * baseRadius * 0.16f
        val b3y = cy + sin(-phase * 1.1f) * baseRadius * 0.18f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.88f * orbAlpha), Color.Transparent),
                center = Offset(b3x, b3y),
                radius = baseRadius * 0.56f
            ),
            radius = baseRadius * 0.58f,
            center = Offset(b3x, b3y),
            blendMode = BlendMode.Screen
        )
        val hlRadius = baseRadius * 0.52f
        val hlCenter = Offset(cx - baseRadius * 0.24f, cy - baseRadius * 0.26f)
        drawArc(
            color = Color.White.copy(alpha = if (sleeping) 0.10f else 0.36f * orbAlpha),
            startAngle = 189f,
            sweepAngle = 113f,
            useCenter = false,
            topLeft = Offset(hlCenter.x - hlRadius, hlCenter.y - hlRadius),
            size = Size(hlRadius * 2f, hlRadius * 2f),
            style = Stroke(width = (baseRadius * 0.032f).coerceAtLeast(1.4.dp.toPx()), cap = StrokeCap.Round)
        )
    }
    drawPath(
        path = organicPath,
        color = Color(0xFFE0F2FE).copy(alpha = if (sleeping) 0.16f else 0.44f * orbAlpha),
        style = Stroke(width = 1.5.dp.toPx())
    )
}

private fun DrawScope.drawFibonacciNeuralOrb(
    cx: Float,
    cy: Float,
    baseRadius: Float,
    phase: Float,
    audio: Float,
    midColor: Color,
    deepColor: Color,
    orbAlpha: Float,
    out: FloatArray
) {
    val rotY = phase * 0.65f
    val rotX = sin(phase * 0.4f) * 0.32f
    val cosY = cos(rotY)
    val sinY = sin(rotY)
    val cosX = cos(rotX)
    val sinX = sin(rotX)

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(midColor.copy(alpha = 0.25f * orbAlpha), Color.Transparent),
            center = Offset(cx, cy),
            radius = baseRadius * 0.78f
        ),
        radius = baseRadius * 0.78f,
        center = Offset(cx, cy)
    )

    val dotBase = (baseRadius * 0.015f).coerceAtLeast(0.9.dp.toPx())
    val points = FibonacciSphere.unitPoints
    for (i in points.indices) {
        val pt = points[i]
        val wave = 1f + audio * 0.14f * sin(pt.y * 5f - phase * 4.2f)
        FibonacciSphere.projectInto(
            point = pt,
            cosY = cosY,
            sinY = sinY,
            cosX = cosX,
            sinX = sinX,
            radialScale = baseRadius * wave,
            out = out
        )
        val depthNorm = ((out[2] / baseRadius + 1f) * 0.5f).coerceIn(0f, 1f)
        val col = if (depthNorm > 0.55f) midColor else deepColor
        drawCircle(
            color = col.copy(alpha = orbAlpha * (0.16f + depthNorm * 0.84f)),
            radius = dotBase * out[3] * (0.65f + depthNorm * 0.70f),
            center = Offset(cx + out[0], cy + out[1])
        )
    }
}

private fun DrawScope.drawQuantumOrbitalRingsOrb(
    cx: Float,
    cy: Float,
    center: Offset,
    baseRadius: Float,
    phase: Float,
    audio: Float,
    midColor: Color,
    deepColor: Color,
    orbAlpha: Float
) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.95f * orbAlpha),
                midColor.copy(alpha = 0.80f * orbAlpha),
                Color.Transparent
            ),
            center = center,
            radius = baseRadius * 0.44f
        ),
        radius = baseRadius * 0.44f,
        center = center
    )

    val strokeW = (baseRadius * 0.025f).coerceAtLeast(1.3.dp.toPx())
    val nodeR = (baseRadius * 0.045f).coerceAtLeast(2.dp.toPx())

    drawQuantumRing(cx, cy, center, baseRadius * 1.06f * (1f + audio * 0.07f), baseRadius * 0.36f * (1f + audio * 0.1f), 32f + sin(phase * 0.5f) * 8f, phase * 1.9f, midColor.copy(alpha = 0.82f * orbAlpha), strokeW, nodeR)
    drawQuantumRing(cx, cy, center, baseRadius * 1.12f * (1f + audio * 0.07f), baseRadius * 0.38f * (1f + audio * 0.1f), -34f + cos(phase * 0.45f) * 8f, -phase * 1.6f + 1.2f, deepColor.copy(alpha = 0.86f * orbAlpha), strokeW, nodeR)
    drawQuantumRing(cx, cy, center, baseRadius * 0.95f * (1f + audio * 0.07f), baseRadius * 0.34f * (1f + audio * 0.1f), 86f + sin(phase * 0.6f) * 6f, phase * 2.3f + 2.4f, Color(0xFF38BDF8).copy(alpha = 0.80f * orbAlpha), strokeW, nodeR)
}

private fun DrawScope.drawQuantumRing(
    cx: Float,
    cy: Float,
    center: Offset,
    rx: Float,
    ry: Float,
    tiltDeg: Float,
    nodeAngle: Float,
    ringColor: Color,
    strokeW: Float,
    nodeR: Float
) {
    rotate(degrees = tiltDeg, pivot = center) {
        drawOval(
            color = ringColor,
            topLeft = Offset(cx - rx, cy - ry),
            size = Size(rx * 2f, ry * 2f),
            style = Stroke(width = strokeW)
        )
        drawCircle(
            color = Color.White,
            radius = nodeR,
            center = Offset(cx + cos(nodeAngle) * rx, cy + sin(nodeAngle) * ry)
        )
    }
}

private fun DrawScope.drawHarmonicVortexOrb(
    cx: Float,
    cy: Float,
    center: Offset,
    baseRadius: Float,
    phase: Float,
    audio: Float,
    midColor: Color,
    deepColor: Color,
    orbAlpha: Float,
    sleeping: Boolean,
    wavePath: Path
) {
    val steps = 72
    for (layer in 0 until 4) {
        val dir = if (layer % 2 == 0) 1f else -1f
        val ringR = baseRadius * (0.48f + layer * 0.17f)
        val amp = (if (sleeping) 2f else (3.5f + audio * 12f) * (baseRadius / 100f)) * (0.6f + layer * 0.22f)
        wavePath.reset()
        for (i in 0 until steps) {
            val a = (i.toFloat() / steps.toFloat()) * ORB_TWO_PI
            val w = sin(a * (4 + layer) + phase * 2.4f * dir + layer * 1.4f) * amp
            val x = cx + cos(a) * (ringR + w)
            val y = cy + sin(a) * (ringR + w)
            if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
        }
        wavePath.close()
        val col = if (layer % 2 == 0) midColor else deepColor
        drawPath(
            path = wavePath,
            color = col.copy(alpha = (0.85f - layer * 0.12f) * orbAlpha),
            style = Stroke(width = (baseRadius * (0.030f - layer * 0.004f)).coerceAtLeast(1.1.dp.toPx()))
        )
    }
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = 0.95f * orbAlpha), midColor.copy(alpha = 0.65f * orbAlpha), Color.Transparent),
            center = center,
            radius = baseRadius * 0.34f
        ),
        radius = baseRadius * 0.34f,
        center = center
    )
}

private fun DrawScope.drawCrystalPrismOrb(
    cx: Float,
    cy: Float,
    center: Offset,
    baseRadius: Float,
    phase: Float,
    midColor: Color,
    deepColor: Color,
    orbAlpha: Float,
    outX: FloatArray,
    outY: FloatArray,
    outZ: FloatArray
) {
    val rotY = phase * 0.85f
    val rotX = 0.38f + sin(phase * 0.5f) * 0.22f
    OrbGeometry.projectIntoArrays(
        nodes = OrbGeometry.prismVertices,
        cx = cx,
        cy = cy,
        scale = baseRadius * 0.80f,
        cosY = cos(rotY),
        sinY = sin(rotY),
        cosX = cos(rotX),
        sinX = sin(rotX),
        outX = outX,
        outY = outY,
        outZ = outZ
    )

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = 0.85f * orbAlpha), midColor.copy(alpha = 0.55f * orbAlpha), Color.Transparent),
            center = center,
            radius = baseRadius * 0.55f
        ),
        radius = baseRadius * 0.55f,
        center = center
    )

    val strokeW = (baseRadius * 0.022f).coerceAtLeast(1.1.dp.toPx())
    val edges = OrbGeometry.prismEdges
    for (i in edges.indices) {
        val e = edges[i]
        val avgZ = (outZ[e.a] + outZ[e.b]) * 0.5f
        val alpha = orbAlpha * (0.28f + ((avgZ + 1f) * 0.36f).coerceAtLeast(0f))
        val col = if (i % 2 == 0) midColor else deepColor
        drawLine(
            color = col.copy(alpha = alpha.coerceIn(0f, 1f)),
            start = Offset(outX[e.a], outY[e.a]),
            end = Offset(outX[e.b], outY[e.b]),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawHoloHudReactorOrb(
    cx: Float,
    cy: Float,
    center: Offset,
    baseRadius: Float,
    phase: Float,
    audio: Float,
    midColor: Color,
    deepColor: Color,
    orbAlpha: Float
) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = orbAlpha), midColor.copy(alpha = 0.65f * orbAlpha), Color.Transparent),
            center = center,
            radius = baseRadius * 0.45f
        ),
        radius = baseRadius * 0.45f,
        center = center
    )

    val r1 = baseRadius * 0.55f * (1f + audio * 0.06f)
    val r2 = baseRadius * 0.76f * (1f + audio * 0.06f)
    val r3 = baseRadius * 0.96f * (1f + audio * 0.06f)
    val degPhase = (phase * 180f / PI.toFloat())

    drawSegmentedArcs(cx, cy, r1, degPhase * 1.4f, 4, 52f, midColor.copy(alpha = 0.92f * orbAlpha), (baseRadius * 0.036f).coerceAtLeast(1.4.dp.toPx()))
    drawSegmentedArcs(cx, cy, r2, -degPhase * 1.0f, 6, 32f, deepColor.copy(alpha = 0.88f * orbAlpha), (baseRadius * 0.028f).coerceAtLeast(1.2.dp.toPx()))
    drawSegmentedArcs(cx, cy, r3, degPhase * 0.7f, 3, 72f, Color(0xFF38BDF8).copy(alpha = 0.84f * orbAlpha), (baseRadius * 0.024f).coerceAtLeast(1.1.dp.toPx()))

    val tickStroke = (baseRadius * 0.015f).coerceAtLeast(0.9.dp.toPx())
    val rotRad = -phase * 0.35f
    for (k in 0 until 24) {
        val a = (k / 24f) * ORB_TWO_PI + rotRad
        val rIn = baseRadius * 1.08f
        val rOut = baseRadius * if (k % 3 == 0) 1.18f else 1.13f
        val col = if (k % 3 == 0) midColor.copy(alpha = 0.9f * orbAlpha) else Color.White.copy(alpha = 0.35f * orbAlpha)
        drawLine(
            color = col,
            start = Offset(cx + cos(a) * rIn, cy + sin(a) * rIn),
            end = Offset(cx + cos(a) * rOut, cy + sin(a) * rOut),
            strokeWidth = tickStroke,
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawSegmentedArcs(
    cx: Float,
    cy: Float,
    radius: Float,
    startOffsetDeg: Float,
    count: Int,
    sweepDeg: Float,
    color: Color,
    strokeW: Float
) {
    val step = 360f / count
    val topLeft = Offset(cx - radius, cy - radius)
    val sz = Size(radius * 2f, radius * 2f)
    for (i in 0 until count) {
        drawArc(
            color = color,
            startAngle = startOffsetDeg + i * step,
            sweepAngle = sweepDeg,
            useCenter = false,
            topLeft = topLeft,
            size = sz,
            style = Stroke(width = strokeW, cap = StrokeCap.Round)
        )
    }
}

private fun DrawScope.drawSolarSingularityOrb(
    cx: Float,
    cy: Float,
    center: Offset,
    baseRadius: Float,
    phase: Float,
    audio: Float,
    midColor: Color,
    deepColor: Color,
    orbAlpha: Float
) {
    for (ring in 0 until 3) {
        val tilt = -16f + sin(phase * 0.6f + ring) * 5f
        val rx = baseRadius * (1.25f - ring * 0.14f) * (1f + audio * 0.07f)
        val ry = baseRadius * (0.34f - ring * 0.04f)
        val col = when (ring) {
            0 -> midColor.copy(alpha = 0.78f * orbAlpha)
            1 -> deepColor.copy(alpha = 0.85f * orbAlpha)
            else -> Color.White.copy(alpha = 0.72f * orbAlpha)
        }
        val strokeW = (baseRadius * (0.032f - ring * 0.006f)).coerceAtLeast(1.1.dp.toPx())
        rotate(degrees = tilt, pivot = center) {
            drawOval(
                color = col,
                topLeft = Offset(cx - rx, cy - ry),
                size = Size(rx * 2f, ry * 2f),
                style = Stroke(width = strokeW)
            )
        }
    }

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFF03050A),
                Color(0xFF03050A),
                midColor.copy(alpha = 0.90f * orbAlpha),
                deepColor.copy(alpha = 0.48f * orbAlpha),
                Color.Transparent
            ),
            center = center,
            radius = baseRadius * 0.74f
        ),
        radius = baseRadius * 0.74f,
        center = center
    )

    drawCircle(
        color = Color(0xFF03050A),
        radius = baseRadius * 0.46f,
        center = center
    )
    drawCircle(
        color = Color(0xFFE0F2FE).copy(alpha = 0.82f * orbAlpha),
        radius = baseRadius * 0.47f,
        center = center,
        style = Stroke(width = (baseRadius * 0.02f).coerceAtLeast(1.dp.toPx()))
    )
}

private fun DrawScope.drawNeuralConstellationOrb(
    cx: Float,
    cy: Float,
    baseRadius: Float,
    phase: Float,
    midColor: Color,
    deepColor: Color,
    orbAlpha: Float,
    outX: FloatArray,
    outY: FloatArray,
    outZ: FloatArray
) {
    val rotY = phase * 0.55f
    val rotX = sin(phase * 0.35f) * 0.35f
    OrbGeometry.projectIntoArrays(
        nodes = OrbGeometry.constellationNodes,
        cx = cx,
        cy = cy,
        scale = baseRadius * 0.92f,
        cosY = cos(rotY),
        sinY = sin(rotY),
        cosX = cos(rotX),
        sinX = sin(rotX),
        outX = outX,
        outY = outY,
        outZ = outZ
    )

    val lineStroke = (baseRadius * 0.014f).coerceAtLeast(0.8.dp.toPx())
    val edges = OrbGeometry.constellationEdges
    for (i in edges.indices) {
        val e = edges[i]
        val avgZ = (outZ[e.a] + outZ[e.b]) * 0.5f
        val lineAlpha = orbAlpha * (0.14f + ((avgZ + 1f) * 0.25f).coerceAtLeast(0f))
        val col = if (i % 2 == 0) midColor else deepColor
        drawLine(
            color = col.copy(alpha = lineAlpha.coerceIn(0f, 1f)),
            start = Offset(outX[e.a], outY[e.a]),
            end = Offset(outX[e.b], outY[e.b]),
            strokeWidth = lineStroke
        )
    }

    val baseNodeR = (baseRadius * 0.024f).coerceAtLeast(1.2.dp.toPx())
    for (i in outX.indices) {
        val activePulse = sin(phase * 4f + i * 0.7f) > 0.65f
        val depthAlpha = orbAlpha * (0.35f + ((outZ[i] + 1f) * 0.32f).coerceAtLeast(0f))
        drawCircle(
            color = (if (activePulse) Color.White else midColor).copy(alpha = depthAlpha.coerceIn(0f, 1f)),
            radius = if (activePulse) baseNodeR * 1.55f else baseNodeR,
            center = Offset(outX[i], outY[i])
        )
    }
}

private fun DrawScope.drawDnaFluxHelixOrb(
    cx: Float,
    cy: Float,
    center: Offset,
    baseRadius: Float,
    phase: Float,
    audio: Float,
    midColor: Color,
    deepColor: Color,
    orbAlpha: Float
) {
    drawCircle(
        color = midColor.copy(alpha = 0.28f * orbAlpha),
        radius = baseRadius * 1.02f,
        center = center,
        style = Stroke(width = (baseRadius * 0.018f).coerceAtLeast(1.dp.toPx()))
    )

    val steps = 18
    val rungStroke = (baseRadius * 0.014f).coerceAtLeast(0.8.dp.toPx())
    val nodeR = (baseRadius * 0.036f).coerceAtLeast(1.6.dp.toPx())

    for (i in 0 until steps) {
        val norm = (i.toFloat() / (steps - 1)) * 2f - 1f
        val y = cy + norm * baseRadius * 0.78f
        val env = sqrt((1f - norm * norm * 0.85f).coerceAtLeast(0f))
        val ang = norm * 3.8f + phase * 2.6f
        val dx = sin(ang) * baseRadius * 0.56f * env * (1f + audio * 0.14f)
        val x1 = cx + dx
        val x2 = cx - dx

        drawLine(
            color = Color.White.copy(alpha = 0.22f * orbAlpha),
            start = Offset(x1, y),
            end = Offset(x2, y),
            strokeWidth = rungStroke
        )
        drawCircle(color = midColor.copy(alpha = orbAlpha), radius = nodeR, center = Offset(x1, y))
        drawCircle(color = deepColor.copy(alpha = orbAlpha), radius = nodeR, center = Offset(x2, y))
    }
}

private fun DrawScope.drawPulseRadarMatrixOrb(
    cx: Float,
    cy: Float,
    center: Offset,
    baseRadius: Float,
    phase: Float,
    audio: Float,
    midColor: Color,
    deepColor: Color,
    orbAlpha: Float
) {
    val ringStroke = (baseRadius * 0.014f).coerceAtLeast(0.9.dp.toPx())
    listOf(0.42f, 0.72f, 1.02f).forEachIndexed { idx, mult ->
        drawCircle(
            color = if (idx == 2) midColor.copy(alpha = 0.42f * orbAlpha) else Color.White.copy(alpha = 0.15f * orbAlpha),
            radius = baseRadius * mult,
            center = center,
            style = Stroke(width = ringStroke)
        )
    }

    val sweepDeg = (phase * 126f) % 360f
    val radarR = baseRadius * 1.02f
    drawArc(
        brush = Brush.radialGradient(
            colors = listOf(midColor.copy(alpha = 0.55f * orbAlpha), Color.Transparent),
            center = center,
            radius = radarR
        ),
        startAngle = sweepDeg,
        sweepAngle = 42f,
        useCenter = true,
        topLeft = Offset(cx - radarR, cy - radarR),
        size = Size(radarR * 2f, radarR * 2f)
    )

    val bars = 32
    val barStroke = (baseRadius * 0.025f).coerceAtLeast(1.2.dp.toPx())
    for (i in 0 until bars) {
        val a = (i.toFloat() / bars.toFloat()) * ORB_TWO_PI
        val level = 0.12f + audio * (0.45f + 0.55f * abs(sin(phase * 5f + i * 0.7f)))
        val rIn = baseRadius * 0.48f
        val rOut = rIn + baseRadius * 0.46f * level
        val col = if (i % 2 == 0) midColor else deepColor
        drawLine(
            color = col.copy(alpha = orbAlpha),
            start = Offset(cx + cos(a) * rIn, cy + sin(a) * rIn),
            end = Offset(cx + cos(a) * rOut, cy + sin(a) * rOut),
            strokeWidth = barStroke,
            cap = StrokeCap.Round
        )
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

package com.aponai.assistant.ui.camera

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aponai.assistant.R
import com.aponai.assistant.camera.CameraFramePolicy
import com.aponai.assistant.camera.CameraLensFacing
import com.aponai.assistant.camera.CameraVisionController
import com.aponai.assistant.service.CameraDirective
import com.aponai.assistant.ui.theme.JoyaTextStyles
import com.aponai.assistant.ui.theme.LocalJoyaColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class VisionMode {
    VISION,
    OCR,
    TRANSLATE,
    DOCUMENT
}

/**
 * Glassmorphic Apon Vision & Camera2 Viewfinder HUD:
 * - Clean vector controls (Flash, Rule-of-Thirds Grid, Lens Flip)
 * - Live Camera Vision pulsing status + animated mini voice wave bar
 * - Tap-to-focus reticle, digital sensor zoom (1x / 1.5x / 2x), 4 capture modes
 * - Captured photo preview + editable prompt bottom sheet before sending to Chat
 */
@Composable
fun CameraScreen(
    isVoiceSessionActive: Boolean = false,
    isVisionActive: Boolean = false,
    isMicMuted: Boolean = false,
    assistantName: String? = null,
    onToggleMute: () -> Unit = {},
    cameraDirective: CameraDirective? = null,
    onConsumeCameraDirective: () -> Unit = {},
    onSetVisionActive: (Boolean) -> Unit = {},
    onStartVoiceWithEyes: () -> Unit = {},
    onSendLiveVisionFrame: (ByteArray) -> Boolean = { false },
    onSendCapturedBitmap: (bitmap: Bitmap, prompt: String) -> Unit,
    onSendGalleryUri: (uri: Uri, prompt: String) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val hairline = with(LocalDensity.current) { 1.toDp() }

    var selectedMode by rememberSaveable { mutableStateOf(VisionMode.VISION) }
    var flashEnabled by remember { mutableStateOf(false) }
    var gridEnabled by rememberSaveable { mutableStateOf(true) }
    var zoomRatio by remember { mutableFloatStateOf(1.0f) }
    var lensFacing by remember { mutableStateOf(CameraLensFacing.BACK) }
    var previewReady by remember { mutableStateOf(false) }
    var lastCapturedBitmap by remember { mutableStateOf<Bitmap?>(null) }

    var pendingPreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pendingPromptText by remember { mutableStateOf("") }

    var focusTapOffset by remember { mutableStateOf<Offset?>(null) }
    var focusPulseTick by remember { mutableIntStateOf(0) }
    val focusRingAnim = remember { Animatable(0f) }

    LaunchedEffect(focusPulseTick) {
        if (focusPulseTick > 0) {
            focusRingAnim.snapTo(0f)
            focusRingAnim.animateTo(1f, animationSpec = tween(durationMillis = 550))
            focusTapOffset = null
        }
    }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val cameraController = remember(context) {
        CameraVisionController(
            context = context,
            onCameraError = { msg -> onShowMessage(msg) },
            onPreviewReadyChanged = { ready -> previewReady = ready }
        )
    }

    val visionPrompt = stringResource(R.string.camera_captured_prompt_vision)
    val ocrPrompt = stringResource(R.string.camera_captured_prompt_ocr)
    val translatePrompt = stringResource(R.string.camera_captured_prompt_translate)
    val documentPrompt = stringResource(R.string.camera_captured_prompt_document)

    fun effectivePrompt(): String = when (selectedMode) {
        VisionMode.VISION -> visionPrompt
        VisionMode.OCR -> ocrPrompt
        VisionMode.TRANSLATE -> translatePrompt
        VisionMode.DOCUMENT -> documentPrompt
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (granted) {
            cameraController.resumeIfAvailable()
        } else {
            onShowMessage("ক্যামেরা পারমিশন দেওয়া হয়নি")
        }
    }

    val captureIntentFallbackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        if (bitmap != null) {
            lastCapturedBitmap = bitmap
            pendingPreviewBitmap = bitmap
            pendingPromptText = effectivePrompt()
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            onSendGalleryUri(uri, effectivePrompt())
        }
    }

    // Lifecycle & hardware cleanup
    DisposableEffect(lifecycleOwner, cameraController) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    hasCameraPermission = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasCameraPermission) {
                        cameraController.resumeIfAvailable()
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    flashEnabled = false
                    cameraController.setFlash(false)
                    cameraController.closeCameraOnly()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            onSetVisionActive(false)
            cameraController.release()
        }
    }

    // Respond to AI voice/chat `apon_eyes` directives cleanly
    LaunchedEffect(cameraDirective?.id, hasCameraPermission) {
        val directive = cameraDirective ?: return@LaunchedEffect
        when (directive.action) {
            "open", "start_live" -> {
                if (!hasCameraPermission) {
                    permissionLauncher.launch(Manifest.permission.CAMERA)
                } else {
                    cameraController.resumeIfAvailable()
                    if (directive.action == "start_live") {
                        onStartVoiceWithEyes()
                    }
                }
            }
            "stop_live", "close" -> onSetVisionActive(false)
            "flip" -> {
                lensFacing = cameraController.flipLens()
                flashEnabled = cameraController.flashEnabled
                zoomRatio = 1.0f
            }
            "flash_on" -> flashEnabled = cameraController.setFlash(true)
            "flash_off" -> flashEnabled = cameraController.setFlash(false)
        }
        onConsumeCameraDirective()
    }

    // Live Gemini Eyes streamer (`realtimeInput.video` JPEG frames every ~1.2s during Voice Session)
    LaunchedEffect(isVisionActive, isVoiceSessionActive, hasCameraPermission, previewReady) {
        if (!isVisionActive || !isVoiceSessionActive || !hasCameraPermission || !previewReady) {
            return@LaunchedEffect
        }
        while (isActive) {
            val frame = withContext(Dispatchers.Default) {
                cameraController.captureLiveFrameJpegBytes()
            }
            if (frame != null && frame.isNotEmpty()) {
                onSendLiveVisionFrame(frame)
            }
            delay(CameraFramePolicy.LIVE_FRAME_INTERVAL_MS)
        }
    }

    val scanProgress by rememberInfiniteTransition(label = "vision_scan").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scan_line_y"
    )

    val liveEyesStreamingNow = isVisionActive && isVoiceSessionActive && hasCameraPermission && previewReady
    val reticleWidth by animateDpAsState(
        targetValue = if (selectedMode == VisionMode.DOCUMENT) 224.dp else 208.dp,
        animationSpec = tween(260),
        label = "reticle_w"
    )
    val reticleHeight by animateDpAsState(
        targetValue = if (selectedMode == VisionMode.DOCUMENT) 268.dp else 208.dp,
        animationSpec = tween(260),
        label = "reticle_h"
    )

    val modeHint = when (selectedMode) {
        VisionMode.VISION -> "যেকোনো বস্তু বা দৃশ্য দেখাতে শাটার চাপুন"
        VisionMode.OCR -> "বই বা কাগজের লেখা স্ক্যান করতে শাটার চাপুন"
        VisionMode.TRANSLATE -> "যেকোনো লেখা সরাসরি বাংলায় অনুবাদ করুন"
        VisionMode.DOCUMENT -> "ডকুমেন্ট ফ্রেমের ভেতর রেখে স্ক্যান করুন"
    }

    fun captureToPreviewSheet() {
        if (hasCameraPermission && previewReady) {
            scope.launch {
                val bmp = withContext(Dispatchers.Default) {
                    cameraController.captureScaledBitmap(CameraFramePolicy.SNAPSHOT_MAX_DIM)
                }
                if (bmp != null) {
                    lastCapturedBitmap = bmp
                    pendingPreviewBitmap = bmp
                    pendingPromptText = effectivePrompt()
                } else {
                    runCatching { captureIntentFallbackLauncher.launch(null) }
                        .onFailure { onShowMessage(it.message ?: "Camera unavailable") }
                }
            }
        } else if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        } else {
            runCatching { captureIntentFallbackLauncher.launch(null) }
                .onFailure { onShowMessage(it.message ?: "Camera unavailable") }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(Color(0xFF060912))
            .border(
                hairline,
                if (liveEyesStreamingNow) colors.accentEmerald.copy(alpha = 0.6f)
                else Color.White.copy(alpha = 0.14f),
                RoundedCornerShape(28.dp)
            )
    ) {
        // Real Live Camera2 Preview Surface + Tap-to-Focus Ripple
        if (hasCameraPermission) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        cameraController.attachTextureView(this)
                    }
                },
                update = { view ->
                    cameraController.attachTextureView(view)
                },
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(hasCameraPermission) {
                        detectTapGestures { offset ->
                            focusTapOffset = offset
                            focusPulseTick++
                        }
                    }
            )
            // Soft dark edge vignette so glass HUD stays readable over bright objects
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.54f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.68f)
                            )
                        )
                    )
            )
        } else {
            val previewBitmap = lastCapturedBitmap
            if (previewBitmap != null) {
                Image(
                    bitmap = previewBitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.camera_vision_title),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Toggleable Rule-of-Thirds Grid & Tap-to-Focus Circle
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (gridEnabled) {
                val w = size.width
                val h = size.height
                val gridColor = Color.White.copy(alpha = if (hasCameraPermission) 0.11f else 0.045f)
                drawLine(gridColor, Offset(w * 0.333f, 0f), Offset(w * 0.333f, h), 1.dp.toPx())
                drawLine(gridColor, Offset(w * 0.666f, 0f), Offset(w * 0.666f, h), 1.dp.toPx())
                drawLine(gridColor, Offset(0f, h * 0.333f), Offset(w, h * 0.333f), 1.dp.toPx())
                drawLine(gridColor, Offset(0f, h * 0.666f), Offset(w, h * 0.666f), 1.dp.toPx())
            }
            val tap = focusTapOffset
            if (tap != null) {
                val p = focusRingAnim.value
                val radius = (36.dp.toPx() * (1.25f - 0.35f * p))
                drawCircle(
                    color = colors.accentCyan.copy(alpha = (1f - p).coerceIn(0f, 1f)),
                    radius = radius,
                    center = tap,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Floating Glass Bar: Live Eyes Pill + Vector Tool Cluster (Flash / Grid / Flip)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Live Vision Pill + Animated Mini Voice Wave
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (liveEyesStreamingNow) colors.accentEmerald.copy(alpha = 0.20f)
                            else if (isVisionActive) colors.accentCyan.copy(alpha = 0.20f)
                            else Color(0xFF0C101A).copy(alpha = 0.76f)
                        )
                        .border(
                            hairline,
                            when {
                                liveEyesStreamingNow -> colors.accentEmerald.copy(alpha = 0.65f)
                                isVisionActive -> colors.accentCyan.copy(alpha = 0.55f)
                                else -> Color.White.copy(alpha = 0.14f)
                            },
                            RoundedCornerShape(999.dp)
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button
                        ) {
                            if (!hasCameraPermission) {
                                permissionLauncher.launch(Manifest.permission.CAMERA)
                            } else if (isVisionActive) {
                                onSetVisionActive(false)
                                onShowMessage("লাইভ ভিশন বন্ধ হয়েছে")
                            } else {
                                onStartVoiceWithEyes()
                                onShowMessage(
                                    if (isVoiceSessionActive) {
                                        "লাইভ ভিশন চালু হয়েছে"
                                    } else {
                                        "লাইভ ভিশন ও ভয়েস কল একসাথে চালু হচ্ছে"
                                    }
                                )
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(
                                if (liveEyesStreamingNow) colors.accentEmerald
                                else if (isVisionActive) colors.accentCyan
                                else colors.secondary
                            )
                    )
                    Text(
                        text = when {
                            liveEyesStreamingNow -> "Apon Eyes · LIVE"
                            isVisionActive -> stringResource(R.string.camera_eyes_on)
                            else -> stringResource(R.string.camera_eyes_off)
                        },
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                        color = if (liveEyesStreamingNow) Color(0xFFA7F3D0) else colors.foreground
                    )
                    if (liveEyesStreamingNow || isVoiceSessionActive) {
                        MiniVoiceWaveIndicator(
                            color = if (liveEyesStreamingNow) colors.accentEmerald else colors.accentCyan,
                            muted = isMicMuted
                        )
                    }
                }

                // Right Glass Icon Cluster: Flash + Grid + Flip Lens
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF0C101A).copy(alpha = 0.76f))
                        .border(hairline, Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val flashCd = stringResource(R.string.camera_flash_btn)
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(if (flashEnabled) colors.accentCyan.copy(alpha = 0.24f) else Color.Transparent)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) {
                                if (!hasCameraPermission) {
                                    permissionLauncher.launch(Manifest.permission.CAMERA)
                                } else {
                                    flashEnabled = cameraController.toggleFlash()
                                    if (lensFacing == CameraLensFacing.FRONT) {
                                        onShowMessage("ফ্ল্যাশ শুধু ব্যাক ক্যামেরায় কাজ করে")
                                    }
                                }
                            }
                            .semantics { contentDescription = flashCd },
                        contentAlignment = Alignment.Center
                    ) {
                        FlashBoltIcon(
                            color = if (flashEnabled) colors.accentCyan else colors.foreground,
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    val gridCd = stringResource(R.string.camera_grid_cd)
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(if (gridEnabled) colors.accentCyan.copy(alpha = 0.22f) else Color.Transparent)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) { gridEnabled = !gridEnabled }
                            .semantics { contentDescription = gridCd },
                        contentAlignment = Alignment.Center
                    ) {
                        GridVectorIcon(
                            color = if (gridEnabled) colors.accentCyan else colors.foreground,
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    val flipCd = stringResource(R.string.camera_flip_btn)
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) {
                                if (!hasCameraPermission) {
                                    permissionLauncher.launch(Manifest.permission.CAMERA)
                                } else {
                                    lensFacing = cameraController.flipLens()
                                    flashEnabled = cameraController.flashEnabled
                                    zoomRatio = 1.0f
                                }
                            }
                            .semantics { contentDescription = flipCd },
                        contentAlignment = Alignment.Center
                    ) {
                        FlipCameraIcon(
                            color = colors.foreground,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            // Center Focus Reticle OR Camera Permission Prompt
            if (!hasCameraPermission) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF0A0F1A).copy(alpha = 0.90f))
                        .border(hairline, colors.accentCyan.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.camera_permission_title),
                        style = JoyaTextStyles.rowTitle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                        color = colors.foreground,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(R.string.camera_permission_body),
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp, lineHeight = 18.sp),
                        color = colors.secondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Brush.linearGradient(listOf(colors.accentCyan, colors.accentPurple)))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) {
                                permissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.camera_grant_btn),
                            style = JoyaTextStyles.bodyLight.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Bold),
                            color = Color(0xFF050810)
                        )
                    }
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier.size(width = reticleWidth, height = reticleHeight),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            val cornerLen = 24.dp.toPx()
                            val stroke = 2.5.dp.toPx()
                            val c = if (liveEyesStreamingNow) colors.accentEmerald else colors.accentCyan
                            drawLine(c, Offset(0f, 0f), Offset(cornerLen, 0f), stroke, StrokeCap.Round)
                            drawLine(c, Offset(0f, 0f), Offset(0f, cornerLen), stroke, StrokeCap.Round)
                            drawLine(c, Offset(w, 0f), Offset(w - cornerLen, 0f), stroke, StrokeCap.Round)
                            drawLine(c, Offset(w, 0f), Offset(w, cornerLen), stroke, StrokeCap.Round)
                            drawLine(c, Offset(0f, h), Offset(cornerLen, h), stroke, StrokeCap.Round)
                            drawLine(c, Offset(0f, h), Offset(0f, h - cornerLen), stroke, StrokeCap.Round)
                            drawLine(c, Offset(w, h), Offset(w - cornerLen, h), stroke, StrokeCap.Round)
                            drawLine(c, Offset(w, h), Offset(w, h - cornerLen), stroke, StrokeCap.Round)

                            val laserY = 16.dp.toPx() + (h - 32.dp.toPx()) * scanProgress
                            drawLine(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(Color.Transparent, c, Color.Transparent),
                                    startX = 12.dp.toPx(),
                                    endX = w - 12.dp.toPx()
                                ),
                                start = Offset(12.dp.toPx(), laserY),
                                end = Offset(w - 12.dp.toPx(), laserY),
                                strokeWidth = 2.dp.toPx()
                            )
                        }

                        if (!previewReady) {
                            Text(
                                text = "ক্যামেরা চালু হচ্ছে…",
                                style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp),
                                color = colors.secondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.Black.copy(alpha = 0.50f))
                            .border(hairline, Color.White.copy(alpha = 0.12f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = modeHint,
                            style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp),
                            color = Color.White.copy(alpha = 0.88f)
                        )
                    }
                }
            }

            // Bottom Glass Control Deck: Zoom Rail + 4-Mode Pill + Gallery / Shutter / Voice Mic
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Digital Zoom Rail (1x / 1.5x / 2x)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.52f))
                        .border(hairline, Color.White.copy(alpha = 0.10f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(1.0f to "1x", 1.5f to "1.5x", 2.0f to "2x").forEach { (z, label) ->
                        val active = kotlin.math.abs(zoomRatio - z) < 0.05f
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (active) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button
                                ) {
                                    zoomRatio = cameraController.setZoomRatio(z)
                                }
                                .padding(horizontal = 10.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = label,
                                style = JoyaTextStyles.bodyLight.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (active) colors.accentCyan else colors.secondary
                            )
                        }
                    }
                }

                // 4-Mode Pill Switcher: Vision | OCR | অনুবাদ | ডকুমেন্ট
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF0C101A).copy(alpha = 0.78f))
                        .border(hairline, Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        VisionMode.VISION to stringResource(R.string.camera_mode_vision),
                        VisionMode.OCR to "OCR",
                        VisionMode.TRANSLATE to stringResource(R.string.camera_mode_translate),
                        VisionMode.DOCUMENT to stringResource(R.string.camera_mode_document)
                    ).forEach { (mode, label) ->
                        val active = selectedMode == mode
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (active) Brush.linearGradient(listOf(colors.accentCyan, colors.accentPurple))
                                    else SolidColor(Color.Transparent)
                                )
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Tab
                                ) { selectedMode = mode }
                                .padding(horizontal = 11.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = label,
                                style = JoyaTextStyles.bodyLight.copy(
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (active) Color(0xFF040711) else colors.secondary
                            )
                        }
                    }
                }

                // Shutter Control Row: Gallery Thumbnail | Dual-Ring Shutter | Voice Mic Button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val galleryCd = stringResource(R.string.camera_gallery_btn)
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF0F172A).copy(alpha = 0.85f))
                            .border(1.5.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(14.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) {
                                runCatching { galleryLauncher.launch("image/*") }
                                    .onFailure { onShowMessage(it.message ?: "Gallery unavailable") }
                            }
                            .semantics { contentDescription = galleryCd },
                        contentAlignment = Alignment.Center
                    ) {
                        val thumb = lastCapturedBitmap
                        if (thumb != null) {
                            Image(
                                bitmap = thumb.asImageBitmap(),
                                contentDescription = galleryCd,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            GalleryVectorIcon(
                                color = colors.accentCyan,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    // Dual-Ring Tactile Shutter Button
                    Box(
                        modifier = Modifier
                            .size(66.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        colors.accentCyan.copy(alpha = 0.30f),
                                        colors.accentPurple.copy(alpha = 0.30f)
                                    )
                                )
                            )
                            .border(3.dp, Color.White.copy(alpha = 0.94f), CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) { captureToPreviewSheet() }
                            .semantics {
                                contentDescription = context.getString(R.string.camera_capture_btn)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                    }

                    // Voice Mic Mute / Start Voice Control
                    val micCd = if (isVoiceSessionActive && isMicMuted) "মাইক আনমিউট" else "ভয়েস কন্ট্রোল"
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isVoiceSessionActive && isMicMuted -> colors.accentDanger.copy(alpha = 0.22f)
                                    isVoiceSessionActive -> colors.accentEmerald.copy(alpha = 0.22f)
                                    else -> Color(0xFF0C101A).copy(alpha = 0.78f)
                                }
                            )
                            .border(
                                hairline,
                                when {
                                    isVoiceSessionActive && isMicMuted -> colors.accentDanger.copy(alpha = 0.55f)
                                    isVoiceSessionActive -> colors.accentEmerald.copy(alpha = 0.55f)
                                    else -> Color.White.copy(alpha = 0.14f)
                                },
                                CircleShape
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) {
                                if (isVoiceSessionActive) {
                                    onToggleMute()
                                    onShowMessage(if (!isMicMuted) "ভয়েস মাইক মিউট" else "ভয়েস মাইক আনমিউট")
                                } else if (!hasCameraPermission) {
                                    permissionLauncher.launch(Manifest.permission.CAMERA)
                                } else {
                                    onStartVoiceWithEyes()
                                    onShowMessage("লাইভ ভিশন ও ভয়েস চালু হচ্ছে")
                                }
                            }
                            .semantics { contentDescription = micCd },
                        contentAlignment = Alignment.Center
                    ) {
                        MicVectorIcon(
                            color = when {
                                isVoiceSessionActive && isMicMuted -> colors.accentDanger
                                isVoiceSessionActive -> colors.accentEmerald
                                else -> colors.foreground
                            },
                            muted = isVoiceSessionActive && isMicMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Captured Snapshot Preview & Custom Prompt Sheet
        AnimatedVisibility(
            visible = pendingPreviewBitmap != null,
            enter = fadeIn(tween(180)) + slideInVertically { it / 2 },
            exit = fadeOut(tween(150)) + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .imePadding()
        ) {
            val previewBmp = pendingPreviewBitmap
            if (previewBmp != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .background(Color(0xFF090D18).copy(alpha = 0.96f))
                        .border(
                            hairline,
                            colors.accentCyan.copy(alpha = 0.34f),
                            RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                        )
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            bitmap = previewBmp.asImageBitmap(),
                            contentDescription = stringResource(R.string.camera_preview_title),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(hairline, colors.accentCyan.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.camera_preview_title),
                                style = JoyaTextStyles.rowTitle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                                color = colors.foreground
                            )
                            Text(
                                text = stringResource(R.string.camera_preview_subtitle),
                                style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp),
                                color = colors.secondary
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "এটা কী?" to "এই ছবিতে কী দেখা যাচ্ছে সহজ বাংলায় বলো।",
                            "সব লেখা পড়ো" to "ছবির সব লেখা পরিষ্কারভাবে টেক্সট আকারে দাও।",
                            "বাংলায় অনুবাদ" to "ছবির লেখাটি সহজ বাংলায় অনুবাদ করে বুঝিয়ে দাও।"
                        ).forEach { (chipLabel, chipPrompt) ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .border(hairline, Color.White.copy(alpha = 0.12f), RoundedCornerShape(999.dp))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Button
                                    ) { pendingPromptText = chipPrompt }
                                    .padding(horizontal = 11.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = chipLabel,
                                    style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp),
                                    color = colors.foreground
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(hairline, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        if (pendingPromptText.isEmpty()) {
                            Text(
                                text = stringResource(R.string.camera_ask_hint),
                                style = JoyaTextStyles.bodyLight.copy(fontSize = 12.5.sp),
                                color = colors.secondary
                            )
                        }
                        BasicTextField(
                            value = pendingPromptText,
                            onValueChange = { pendingPromptText = it },
                            textStyle = JoyaTextStyles.bodyLight.copy(fontSize = 12.5.sp, color = colors.foreground),
                            cursorBrush = SolidColor(colors.accentCyan),
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.06f))
                                .border(hairline, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button
                                ) { pendingPreviewBitmap = null }
                                .padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.camera_retake_btn),
                                style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                color = colors.secondary
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1.6f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Brush.linearGradient(listOf(colors.accentCyan, colors.accentPurple)))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button
                                ) {
                                    val finalPrompt = pendingPromptText.trim().ifBlank { effectivePrompt() }
                                    pendingPreviewBitmap = null
                                    val targetLabel = assistantName?.trim()?.takeIf { it.isNotEmpty() } ?: "আপনার AI সহকারী"
                                    onShowMessage("ছবি ও প্রশ্ন $targetLabel-কে পাঠানো হচ্ছে")
                                    onSendCapturedBitmap(previewBmp, finalPrompt)
                                }
                                .padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${stringResource(R.string.camera_send_btn)} →",
                                style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                                color = Color(0xFF040711)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniVoiceWaveIndicator(
    color: Color,
    muted: Boolean
) {
    val transition = rememberInfiniteTransition(label = "cam_voice_wave")
    val barScales = listOf(0, 150, 300, 450).map { delayMs ->
        transition.animateFloat(
            initialValue = 0.25f,
            targetValue = if (muted) 0.25f else 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 550, delayMillis = delayMs, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "wave_$delayMs"
        ).value
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(12.dp)
    ) {
        barScales.forEach { scale ->
            Box(
                modifier = Modifier
                    .size(width = 2.dp, height = (12.dp * scale).coerceAtLeast(3.dp))
                    .clip(RoundedCornerShape(999.dp))
                    .background(color)
            )
        }
    }
}

@Composable
private fun FlashBoltIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.56f, h * 0.08f)
            lineTo(w * 0.16f, h * 0.56f)
            lineTo(w * 0.50f, h * 0.56f)
            lineTo(w * 0.44f, h * 0.92f)
            lineTo(w * 0.84f, h * 0.44f)
            lineTo(w * 0.50f, h * 0.44f)
            close()
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun GridVectorIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val s = size.minDimension
        val stroke = 1.5.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(0f, 0f),
            size = Size(s, s),
            cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
            style = Stroke(width = stroke)
        )
        drawLine(color, Offset(s * 0.34f, 0f), Offset(s * 0.34f, s), stroke)
        drawLine(color, Offset(s * 0.67f, 0f), Offset(s * 0.67f, s), stroke)
        drawLine(color, Offset(0f, s * 0.34f), Offset(s, s * 0.34f), stroke)
        drawLine(color, Offset(0f, s * 0.67f), Offset(s, s * 0.67f), stroke)
    }
}

@Composable
private fun FlipCameraIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = 1.6.dp.toPx()
        drawArc(
            color = color,
            startAngle = 20f,
            sweepAngle = 140f,
            useCenter = false,
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
        drawArc(
            color = color,
            startAngle = 200f,
            sweepAngle = 140f,
            useCenter = false,
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun GalleryVectorIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.7.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.08f, h * 0.12f),
            size = Size(w * 0.84f, h * 0.76f),
            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
            style = Stroke(width = stroke)
        )
        drawCircle(color = color, radius = w * 0.09f, center = Offset(w * 0.34f, h * 0.38f))
        val path = Path().apply {
            moveTo(w * 0.16f, h * 0.78f)
            lineTo(w * 0.48f, h * 0.50f)
            lineTo(w * 0.66f, h * 0.66f)
            lineTo(w * 0.78f, h * 0.56f)
            lineTo(w * 0.88f, h * 0.78f)
        }
        drawPath(path, color = color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun MicVectorIcon(
    color: Color,
    muted: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.7.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.34f, h * 0.08f),
            size = Size(w * 0.32f, h * 0.48f),
            cornerRadius = CornerRadius(w * 0.16f, w * 0.16f),
            style = Stroke(width = stroke)
        )
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.20f, h * 0.24f),
            size = Size(w * 0.60f, h * 0.44f),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
        drawLine(color, Offset(w * 0.5f, h * 0.68f), Offset(w * 0.5f, h * 0.90f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.34f, h * 0.90f), Offset(w * 0.66f, h * 0.90f), stroke, StrokeCap.Round)
        if (muted) {
            drawLine(color, Offset(w * 0.16f, h * 0.16f), Offset(w * 0.84f, h * 0.84f), stroke, StrokeCap.Round)
        }
    }
}

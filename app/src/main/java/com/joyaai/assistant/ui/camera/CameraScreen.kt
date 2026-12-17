package com.joyaai.assistant.ui.camera

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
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
import com.joyaai.assistant.R
import com.joyaai.assistant.camera.CameraFramePolicy
import com.joyaai.assistant.camera.CameraLensFacing
import com.joyaai.assistant.camera.CameraVisionController
import com.joyaai.assistant.service.CameraDirective
import com.joyaai.assistant.ui.theme.JoyaTextStyles
import com.joyaai.assistant.ui.theme.LocalJoyaColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class VisionMode {
    VISION,
    OCR,
    TRANSLATE
}

/**
 * Live Joya Eyes & Camera2 Viewfinder HUD:
 * - Real-time Camera2 TextureView preview (back & front lenses)
 * - Hardware LED torch toggle (`FLASH_MODE_TORCH`)
 * - Instant snapshot & Vision/OCR/Translate analysis sent to Chat
 * - Live Gemini Eyes video stream (`realtimeInput.video` JPEG @ ~1.2s) during Voice Calls
 */
@Composable
fun CameraScreen(
    isVoiceSessionActive: Boolean = false,
    isVisionActive: Boolean = false,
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
    var lensFacing by remember { mutableStateOf(CameraLensFacing.BACK) }
    var previewReady by remember { mutableStateOf(false) }
    var lastCapturedBitmap by remember { mutableStateOf<Bitmap?>(null) }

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

    fun effectivePrompt(): String = when (selectedMode) {
        VisionMode.VISION -> visionPrompt
        VisionMode.OCR -> ocrPrompt
        VisionMode.TRANSLATE -> translatePrompt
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
            onSendCapturedBitmap(bitmap, effectivePrompt())
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            onSendGalleryUri(uri, effectivePrompt())
        }
    }

    // Lifecycle & hardware cleanup: never leave Camera2 or Live Eyes streaming when inactive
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

    // Respond to AI voice/chat `joya_eyes` directives cleanly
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
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scan_line_y"
    )

    val modeTitle = when (selectedMode) {
        VisionMode.VISION -> "Vision"
        VisionMode.OCR -> "OCR Text"
        VisionMode.TRANSLATE -> "অনুবাদ"
    }

    val liveEyesStreamingNow = isVisionActive && isVoiceSessionActive && hasCameraPermission && previewReady

    fun snapAndSendToChat() {
        if (hasCameraPermission && previewReady) {
            scope.launch {
                val bmp = withContext(Dispatchers.Default) {
                    cameraController.captureScaledBitmap(CameraFramePolicy.SNAPSHOT_MAX_DIM)
                }
                if (bmp != null) {
                    lastCapturedBitmap = bmp
                    onShowMessage("ছবি তোলা হয়েছে — জয়াকে পাঠানো হচ্ছে")
                    onSendCapturedBitmap(bmp, effectivePrompt())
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
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(Color(0xFF060912))
            .border(
                hairline,
                if (liveEyesStreamingNow) Color(0xFF4ADE80).copy(alpha = 0.55f) else Color.White.copy(alpha = 0.13f),
                RoundedCornerShape(28.dp)
            )
    ) {
        // Real Live Camera2 Preview Surface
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
                modifier = Modifier.fillMaxSize()
            )
            // Soft dark edge vignette so HUD icons always stay sharp over bright scenes
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.42f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.55f)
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

        // Subtle Rule-of-Thirds Grid across viewfinder
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val grid = Color.White.copy(alpha = if (hasCameraPermission) 0.10f else 0.045f)
            drawLine(grid, Offset(w * 0.333f, 0f), Offset(w * 0.333f, h), 1.dp.toPx())
            drawLine(grid, Offset(w * 0.666f, 0f), Offset(w * 0.666f, h), 1.dp.toPx())
            drawLine(grid, Offset(0f, h * 0.333f), Offset(w, h * 0.333f), 1.dp.toPx())
            drawLine(grid, Offset(0f, h * 0.666f), Offset(w, h * 0.666f), 1.dp.toPx())
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar inside card: Live Eyes status + Live Toggle + Gallery + Flash
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.58f))
                        .border(
                            hairline,
                            if (liveEyesStreamingNow) Color(0xFF4ADE80).copy(alpha = 0.55f) else colors.cardBorder,
                            RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (liveEyesStreamingNow) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF4ADE80))
                        )
                    }
                    Text(
                        text = if (liveEyesStreamingNow) {
                            "Joya Eyes · LIVE"
                        } else {
                            "Joya $modeTitle · ${if (lensFacing == CameraLensFacing.FRONT) "Front" else "Back"}"
                        },
                        style = JoyaTextStyles.bodyLight.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = if (liveEyesStreamingNow) Color(0xFF4ADE80) else colors.accentCyan
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Live Eyes Streaming Toggle (streams frames directly to Gemini Live voice session)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (isVisionActive) colors.accentCyan.copy(alpha = 0.24f)
                                else Color.Black.copy(alpha = 0.58f)
                            )
                            .border(
                                hairline,
                                if (isVisionActive) colors.accentCyan else colors.cardBorder,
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
                                    onShowMessage("জয়ার লাইভ চোখ বন্ধ হয়েছে")
                                } else {
                                    onStartVoiceWithEyes()
                                    onShowMessage(
                                        if (isVoiceSessionActive) {
                                            "জয়ার লাইভ চোখ চালু হয়েছে"
                                        } else {
                                            "জয়ার চোখ ও ভয়েস কল একসাথে চালু হচ্ছে"
                                        }
                                    )
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (isVisionActive) {
                                stringResource(R.string.camera_eyes_on)
                            } else {
                                stringResource(R.string.camera_eyes_off)
                            },
                            style = JoyaTextStyles.bodyLight.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
                            color = if (isVisionActive) colors.accentCyan else colors.foreground
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.Black.copy(alpha = 0.58f))
                            .border(hairline, colors.cardBorder, RoundedCornerShape(999.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) {
                                runCatching { galleryLauncher.launch("image/*") }
                                    .onFailure { onShowMessage(it.message ?: "Gallery unavailable") }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.camera_gallery_btn),
                            style = JoyaTextStyles.bodyLight.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Medium),
                            color = colors.foreground
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(if (flashEnabled) colors.accentCyan.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.58f))
                            .border(hairline, if (flashEnabled) colors.accentCyan else colors.cardBorder, CircleShape)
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
                            .semantics { contentDescription = context.getString(R.string.camera_flash_btn) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "⚡", fontSize = 13.sp, color = if (flashEnabled) colors.accentCyan else colors.foreground)
                    }
                }
            }

            // Center 214dp Focus Reticle Frame OR Camera Permission Prompt
            if (!hasCameraPermission) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF0A0F1A).copy(alpha = 0.88f))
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
                            .background(
                                Brush.linearGradient(listOf(Color(0xFF7DD3FC), Color(0xFF818CF8)))
                            )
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
                            style = JoyaTextStyles.bodyLight.copy(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = Color(0xFF050810)
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier.size(214.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val cornerLen = 24.dp.toPx()
                        val stroke = 2.5.dp.toPx()
                        val c = if (liveEyesStreamingNow) Color(0xFF4ADE80) else colors.accentCyan
                        drawLine(c, Offset(0f, 0f), Offset(cornerLen, 0f), stroke, StrokeCap.Round)
                        drawLine(c, Offset(0f, 0f), Offset(0f, cornerLen), stroke, StrokeCap.Round)
                        drawLine(c, Offset(w, 0f), Offset(w - cornerLen, 0f), stroke, StrokeCap.Round)
                        drawLine(c, Offset(w, 0f), Offset(w, cornerLen), stroke, StrokeCap.Round)
                        drawLine(c, Offset(0f, h), Offset(cornerLen, h), stroke, StrokeCap.Round)
                        drawLine(c, Offset(0f, h), Offset(0f, h - cornerLen), stroke, StrokeCap.Round)
                        drawLine(c, Offset(w, h), Offset(w - cornerLen, h), stroke, StrokeCap.Round)
                        drawLine(c, Offset(w, h), Offset(w, h - cornerLen), stroke, StrokeCap.Round)

                        val laserY = 18.dp.toPx() + (h - 36.dp.toPx()) * scanProgress
                        drawLine(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, c, Color.Transparent),
                                startX = 14.dp.toPx(),
                                endX = w - 14.dp.toPx()
                            ),
                            start = Offset(14.dp.toPx(), laserY),
                            end = Offset(w - 14.dp.toPx(), laserY),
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
            }

            // Bottom inside card: Mode pill switcher + Action controls
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .border(hairline, colors.cardBorder, RoundedCornerShape(999.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        VisionMode.VISION to "Vision",
                        VisionMode.OCR to "OCR Text",
                        VisionMode.TRANSLATE to "অনুবাদ"
                    ).forEach { (mode, label) ->
                        val active = selectedMode == mode
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (active) colors.accentCyan else Color.Transparent)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Tab
                                ) { selectedMode = mode }
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = label,
                                style = JoyaTextStyles.bodyLight.copy(
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (active) Color(0xFF050810) else colors.secondary
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .border(hairline, colors.cardBorder, RoundedCornerShape(999.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) { snapAndSendToChat() }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "জয়াকে জিজ্ঞেস",
                            style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                            color = colors.foreground
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .clip(CircleShape)
                            .background(colors.accentCyan.copy(alpha = 0.22f))
                            .border(3.dp, Color.White.copy(alpha = 0.90f), CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) { snapAndSendToChat() }
                            .semantics {
                                contentDescription = context.getString(R.string.camera_capture_btn)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .border(hairline, colors.cardBorder, RoundedCornerShape(999.dp))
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
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.camera_flip_btn),
                            style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                            color = colors.foreground
                        )
                    }
                }
            }
        }
    }
}

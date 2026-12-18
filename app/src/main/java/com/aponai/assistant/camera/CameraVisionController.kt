package com.aponai.assistant.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.TextureView
import androidx.core.content.ContextCompat
import com.aponai.assistant.data.AppLogger
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.max

/**
 * Self-contained Android Camera2 controller driving Joya's live viewfinder,
 * front/back lens switching, LED torch flash, still snapshots, and compressed
 * JPEG video frames for Gemini Live ("Joya's Eyes").
 */
class CameraVisionController(
    context: Context,
    private val onCameraError: (String) -> Unit = {},
    private val onPreviewReadyChanged: (Boolean) -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager

    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null

    private var textureView: TextureView? = null
    private var previewSize: Size = Size(1280, 720)
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewRequestBuilder: CaptureRequest.Builder? = null
    private var previewSurface: Surface? = null

    @Volatile
    var lensFacing: CameraLensFacing = CameraLensFacing.BACK
        private set

    @Volatile
    var flashEnabled: Boolean = false
        private set

    @Volatile
    var zoomRatio: Float = 1.0f
        private set

    @Volatile
    private var sensorActiveArray: Rect? = null

    @Volatile
    private var maxDigitalZoom: Float = 1.0f

    @Volatile
    private var isReleased = false

    fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun attachTextureView(view: TextureView) {
        if (textureView === view) {
            if (view.isAvailable && cameraDevice == null && hasCameraPermission()) {
                openCamera()
            }
            return
        }
        textureView = view
        view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                if (hasCameraPermission() && !isReleased) {
                    openCamera()
                }
            }

            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                applyCenterCropTransform(width, height)
            }

            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                closeCameraOnly()
                return true
            }

            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
        }
        if (view.isAvailable && hasCameraPermission() && !isReleased) {
            openCamera()
        }
    }

    fun setLens(facing: CameraLensFacing) {
        if (lensFacing == facing && cameraDevice != null) return
        lensFacing = facing
        zoomRatio = 1.0f
        if (facing == CameraLensFacing.FRONT) {
            flashEnabled = false
        }
        if (hasCameraPermission() && textureView?.isAvailable == true && !isReleased) {
            closeCameraOnly()
            openCamera()
        }
    }

    fun flipLens(): CameraLensFacing {
        val next = if (lensFacing == CameraLensFacing.BACK) {
            CameraLensFacing.FRONT
        } else {
            CameraLensFacing.BACK
        }
        setLens(next)
        return next
    }

    fun setFlash(enabled: Boolean): Boolean {
        val canFlash = lensFacing == CameraLensFacing.BACK
        flashEnabled = enabled && canFlash
        updateRepeatingPreviewRequest()
        return flashEnabled
    }

    fun toggleFlash(): Boolean = setFlash(!flashEnabled)

    fun setZoomRatio(ratio: Float): Float {
        zoomRatio = ratio.coerceIn(1.0f, maxDigitalZoom.coerceAtLeast(1.0f))
        updateRepeatingPreviewRequest()
        return zoomRatio
    }

    @SuppressLint("MissingPermission")
    fun openCamera() {
        if (isReleased || !hasCameraPermission()) return
        val manager = cameraManager ?: run {
            onCameraError("Camera service unavailable")
            return
        }
        val view = textureView ?: return
        if (!view.isAvailable) return

        ensureBackgroundThread()
        closeCameraOnly()

        val targetId = resolveCameraId(manager, lensFacing) ?: run {
            onCameraError("No matching camera hardware found")
            return
        }

        runCatching {
            val chars = manager.getCameraCharacteristics(targetId)
            sensorActiveArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            maxDigitalZoom = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1.0f
            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val choices = map?.getOutputSizes(SurfaceTexture::class.java)?.toList().orEmpty()
            previewSize = chooseOptimalSize(choices, view.width.coerceAtLeast(640), view.height.coerceAtLeast(480))
            view.post {
                applyCenterCropTransform(view.width, view.height)
            }

            manager.openCamera(
                targetId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(device: CameraDevice) {
                        if (isReleased) {
                            device.close()
                            return
                        }
                        cameraDevice = device
                        createPreviewSession(device)
                    }

                    override fun onDisconnected(device: CameraDevice) {
                        runCatching { device.close() }
                        if (cameraDevice === device) cameraDevice = null
                        onPreviewReadyChanged(false)
                    }

                    override fun onError(device: CameraDevice, error: Int) {
                        runCatching { device.close() }
                        if (cameraDevice === device) cameraDevice = null
                        onPreviewReadyChanged(false)
                        onCameraError("Camera hardware error ($error)")
                    }
                },
                backgroundHandler
            )
        }.onFailure { err ->
            AppLogger.w("Camera", "Failed to open camera: ${err.message}")
            onCameraError(err.message ?: "Failed to open camera")
        }
    }

    fun closeCameraOnly() {
        onPreviewReadyChanged(false)
        runCatching { captureSession?.close() }
        captureSession = null
        previewRequestBuilder = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { previewSurface?.release() }
        previewSurface = null
    }

    fun release() {
        isReleased = true
        closeCameraOnly()
        textureView?.surfaceTextureListener = null
        textureView = null
        stopBackgroundThread()
    }

    fun resumeIfAvailable() {
        isReleased = false
        if (hasCameraPermission() && textureView?.isAvailable == true && cameraDevice == null) {
            openCamera()
        }
    }

    /**
     * Captures the currently displayed viewfinder frame cleanly without shutter lag,
     * scaled down to [maxDim] for chat vision or live Gemini streaming.
     */
    fun captureScaledBitmap(maxDim: Int): Bitmap? {
        val view = textureView ?: return null
        if (!view.isAvailable) return null
        val raw = runCatching { view.bitmap }.getOrNull() ?: return null
        val (targetW, targetH) = CameraFramePolicy.computeScaledDimensions(raw.width, raw.height, maxDim)
        if (targetW <= 0 || targetH <= 0) {
            raw.recycle()
            return null
        }
        if (targetW == raw.width && targetH == raw.height) return raw
        val scaled = Bitmap.createScaledBitmap(raw, targetW, targetH, true)
        if (scaled !== raw) raw.recycle()
        return scaled
    }

    fun captureLiveFrameJpegBytes(): ByteArray? {
        val bmp = captureScaledBitmap(CameraFramePolicy.LIVE_FRAME_MAX_DIM) ?: return null
        return try {
            ByteArrayOutputStream().use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, CameraFramePolicy.LIVE_JPEG_QUALITY, out)
                out.toByteArray()
            }
        } catch (_: Throwable) {
            null
        } finally {
            bmp.recycle()
        }
    }

    private fun createPreviewSession(device: CameraDevice) {
        val view = textureView ?: return
        val texture = view.surfaceTexture ?: return
        texture.setDefaultBufferSize(previewSize.width, previewSize.height)
        val surface = Surface(texture)
        previewSurface = surface

        runCatching {
            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(surface)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                set(
                    CaptureRequest.FLASH_MODE,
                    if (flashEnabled && lensFacing == CameraLensFacing.BACK) {
                        CaptureRequest.FLASH_MODE_TORCH
                    } else {
                        CaptureRequest.FLASH_MODE_OFF
                    }
                )
            }
            previewRequestBuilder = builder
            @Suppress("DEPRECATION")
            device.createCaptureSession(
                listOf(surface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (cameraDevice !== device || isReleased) {
                            runCatching { session.close() }
                            return
                        }
                        captureSession = session
                        updateRepeatingPreviewRequest()
                        onPreviewReadyChanged(true)
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        onPreviewReadyChanged(false)
                        onCameraError("Camera preview session failed")
                    }
                },
                backgroundHandler
            )
        }.onFailure { err ->
            AppLogger.w("Camera", "Preview session failed: ${err.message}")
            onCameraError(err.message ?: "Preview failed")
        }
    }

    private fun updateRepeatingPreviewRequest() {
        val session = captureSession ?: return
        val builder = previewRequestBuilder ?: return
        runCatching {
            builder.set(
                CaptureRequest.FLASH_MODE,
                if (flashEnabled && lensFacing == CameraLensFacing.BACK) {
                    CaptureRequest.FLASH_MODE_TORCH
                } else {
                    CaptureRequest.FLASH_MODE_OFF
                }
            )
            sensorActiveArray?.let { active ->
                val bounds = CameraFramePolicy.computeZoomCropBounds(
                    sensorWidth = active.width(),
                    sensorHeight = active.height(),
                    requestedZoom = zoomRatio,
                    maxDigitalZoom = maxDigitalZoom
                )
                builder.set(
                    CaptureRequest.SCALER_CROP_REGION,
                    Rect(
                        active.left + bounds.left,
                        active.top + bounds.top,
                        active.left + bounds.right,
                        active.top + bounds.bottom
                    )
                )
            }
            session.setRepeatingRequest(builder.build(), null, backgroundHandler)
        }
    }

    private fun resolveCameraId(manager: CameraManager, desired: CameraLensFacing): String? {
        val targetFacing = if (desired == CameraLensFacing.FRONT) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        val ids = runCatching { manager.cameraIdList }.getOrNull().orEmpty()
        for (id in ids) {
            val chars = runCatching { manager.getCameraCharacteristics(id) }.getOrNull() ?: continue
            if (chars.get(CameraCharacteristics.LENS_FACING) == targetFacing) {
                return id
            }
        }
        return ids.firstOrNull()
    }

    private fun chooseOptimalSize(choices: List<Size>, viewWidth: Int, viewHeight: Int): Size {
        if (choices.isEmpty()) return Size(1280, 720)
        val filtered = choices.filter { it.width <= 1920 && it.height <= 1920 }
        val pool = if (filtered.isNotEmpty()) filtered else choices
        val targetRatio = max(viewWidth, viewHeight).toDouble() / viewWidth.coerceAtMost(viewHeight).coerceAtLeast(1)
        return pool.minByOrNull { sz ->
            val ratio = max(sz.width, sz.height).toDouble() / sz.width.coerceAtMost(sz.height).coerceAtLeast(1)
            val areaPenalty = abs(sz.width * sz.height - 1280 * 720) / 1_000_000.0
            abs(ratio - targetRatio) * 10.0 + areaPenalty
        } ?: Size(1280, 720)
    }

    private fun applyCenterCropTransform(viewWidth: Int, viewHeight: Int) {
        val view = textureView ?: return
        if (viewWidth <= 0 || viewHeight <= 0) return
        val bufW = previewSize.height.toFloat() // Portrait sensor swap approximation
        val bufH = previewSize.width.toFloat()
        if (bufW <= 0f || bufH <= 0f) return

        val matrix = Matrix()
        val viewAspect = viewWidth.toFloat() / viewHeight.toFloat()
        val bufAspect = bufW / bufH
        val scaleX: Float
        val scaleY: Float
        if (viewAspect > bufAspect) {
            scaleX = 1f
            scaleY = (bufH * (viewWidth.toFloat() / bufW)) / viewHeight.toFloat()
        } else {
            scaleX = (bufW * (viewHeight.toFloat() / bufH)) / viewWidth.toFloat()
            scaleY = 1f
        }
        matrix.setScale(scaleX, scaleY, viewWidth * 0.5f, viewHeight * 0.5f)
        view.setTransform(matrix)
    }

    private fun ensureBackgroundThread() {
        if (backgroundThread != null) return
        val thread = HandlerThread("JoyaCameraThread").apply { start() }
        backgroundThread = thread
        backgroundHandler = Handler(thread.looper)
    }

    private fun stopBackgroundThread() {
        val thread = backgroundThread ?: return
        backgroundThread = null
        backgroundHandler = null
        runCatching {
            thread.quitSafely()
            thread.join(500)
        }
    }
}

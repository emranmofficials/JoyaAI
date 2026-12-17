package com.joyaai.assistant.camera

import com.google.gson.JsonObject
import kotlin.math.max
import kotlin.math.roundToInt

enum class CameraLensFacing {
    BACK,
    FRONT
}

/**
 * Pure JVM-testable helpers for Joya's Camera2 preview sizing,
 * Gemini Live real-time video frame throttling, and `realtimeInput.video` framing.
 */
object CameraFramePolicy {

    const val LIVE_FRAME_INTERVAL_MS = 1_200L
    const val LIVE_FRAME_MAX_DIM = 512
    const val SNAPSHOT_MAX_DIM = 1_024
    const val LIVE_JPEG_QUALITY = 65
    const val SNAPSHOT_JPEG_QUALITY = 90

    val SUPPORTED_TOOL_ACTIONS = setOf(
        "open",
        "start_live",
        "stop_live",
        "flip",
        "flash_on",
        "flash_off",
        "close"
    )

    fun computeScaledDimensions(
        width: Int,
        height: Int,
        maxDimension: Int
    ): Pair<Int, Int> {
        if (width <= 0 || height <= 0 || maxDimension <= 0) return 0 to 0
        val longest = max(width, height)
        if (longest <= maxDimension) return width to height
        val scale = maxDimension.toDouble() / longest.toDouble()
        val outW = (width * scale).roundToInt().coerceAtLeast(1)
        val outH = (height * scale).roundToInt().coerceAtLeast(1)
        return outW to outH
    }

    fun shouldEmitLiveFrame(
        lastSentAtMs: Long,
        nowMs: Long,
        minIntervalMs: Long = LIVE_FRAME_INTERVAL_MS
    ): Boolean {
        if (nowMs < lastSentAtMs) return true
        return (nowMs - lastSentAtMs) >= minIntervalMs
    }

    /**
     * Builds the exact Gemini Live `BidiGenerateContent` `realtimeInput.video` frame JSON.
     * Uses `video` (not deprecated `media`) per official Gemini Live protocol.
     */
    fun buildRealtimeVideoPayloadJson(base64Jpeg: String): String {
        val videoObj = JsonObject().apply {
            addProperty("mimeType", "image/jpeg")
            addProperty("data", base64Jpeg)
        }
        val rtObj = JsonObject().apply {
            add("video", videoObj)
        }
        return JsonObject().apply {
            add("realtimeInput", rtObj)
        }.toString()
    }

    fun normalizeToolAction(rawAction: String?): String? {
        val clean = rawAction?.trim()?.lowercase()?.replace(' ', '_') ?: return null
        return clean.takeIf { it in SUPPORTED_TOOL_ACTIONS }
    }

    data class SensorCropBounds(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    )

    /**
     * Computes centered sensor crop coordinates (`[left, top, right, bottom]`) for digital zoom ratios >= 1.0f.
     */
    fun computeZoomCropBounds(
        sensorWidth: Int,
        sensorHeight: Int,
        requestedZoom: Float,
        maxDigitalZoom: Float
    ): SensorCropBounds {
        if (sensorWidth <= 0 || sensorHeight <= 0) return SensorCropBounds(0, 0, 0, 0)
        val clampedZoom = requestedZoom.coerceIn(1.0f, maxDigitalZoom.coerceAtLeast(1.0f))
        if (clampedZoom <= 1.01f) {
            return SensorCropBounds(0, 0, sensorWidth, sensorHeight)
        }
        val cropW = (sensorWidth / clampedZoom).roundToInt().coerceIn(2, sensorWidth)
        val cropH = (sensorHeight / clampedZoom).roundToInt().coerceIn(2, sensorHeight)
        val left = (sensorWidth - cropW) / 2
        val top = (sensorHeight - cropH) / 2
        return SensorCropBounds(
            left = left,
            top = top,
            right = left + cropW,
            bottom = top + cropH
        )
    }
}

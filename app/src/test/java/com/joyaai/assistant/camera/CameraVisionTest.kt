package com.joyaai.assistant.camera

import com.google.gson.JsonParser
import com.joyaai.assistant.tools.PromptBuilder
import com.joyaai.assistant.tools.ToolSchemas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraVisionTest {

    @Test
    fun scaledDimensionsMaintainAspectRatioWithinMaxBound() {
        assertEquals(1280 to 720, CameraFramePolicy.computeScaledDimensions(1280, 720, 1280))
        assertEquals(512 to 288, CameraFramePolicy.computeScaledDimensions(1280, 720, 512))
        assertEquals(576 to 1024, CameraFramePolicy.computeScaledDimensions(1080, 1920, 1024))
        assertEquals(0 to 0, CameraFramePolicy.computeScaledDimensions(0, 720, 512))
    }

    @Test
    fun liveFrameThrottleRespectsMinimumInterval() {
        assertFalse(CameraFramePolicy.shouldEmitLiveFrame(1_000L, 1_500L))
        assertTrue(CameraFramePolicy.shouldEmitLiveFrame(1_000L, 2_200L))
        assertTrue(CameraFramePolicy.shouldEmitLiveFrame(2_000L, 1_000L))
    }

    @Test
    fun realtimeVideoPayloadUsesVideoKeyInsteadOfDeprecatedMediaKey() {
        val rawJson = CameraFramePolicy.buildRealtimeVideoPayloadJson("QUJDRA==")
        val root = JsonParser.parseString(rawJson).asJsonObject
        val rt = root.getAsJsonObject("realtimeInput")
        assertNotNull(rt)
        assertFalse("Must never use deprecated 'media' key", rt.has("media"))
        val video = rt.getAsJsonObject("video")
        assertNotNull(video)
        assertEquals("image/jpeg", video.get("mimeType").asString)
        assertEquals("QUJDRA==", video.get("data").asString)
    }

    @Test
    fun normalizeToolActionValidatesSupportedActions() {
        assertEquals("start_live", CameraFramePolicy.normalizeToolAction(" start live "))
        assertEquals("flash_on", CameraFramePolicy.normalizeToolAction("FLASH_ON"))
        assertEquals("flip", CameraFramePolicy.normalizeToolAction("flip"))
        assertNull(CameraFramePolicy.normalizeToolAction("delete_photos"))
        assertNull(CameraFramePolicy.normalizeToolAction("   "))
    }

    @Test
    fun joyaEyesToolSchemaAndPromptAreRegistered() {
        val decls = ToolSchemas.buildToolsArray().get(0).asJsonObject.getAsJsonArray("functionDeclarations")
        val eyesDecl = decls.firstOrNull { it.asJsonObject.get("name").asString == "joya_eyes" }?.asJsonObject
        assertNotNull(eyesDecl)
        val required = eyesDecl!!.getAsJsonObject("parameters").getAsJsonArray("required").map { it.asString }
        assertEquals(listOf("action"), required)

        val prompt = PromptBuilder.build("Joya User", "bn")
        assertTrue(prompt.contains("joya_eyes"))
    }

    @Test
    fun zoomCropBoundsCenterAndClampWithinSensorLimits() {
        val full = CameraFramePolicy.computeZoomCropBounds(4000, 3000, 1.0f, 4.0f)
        assertEquals(CameraFramePolicy.SensorCropBounds(0, 0, 4000, 3000), full)

        val twoX = CameraFramePolicy.computeZoomCropBounds(4000, 3000, 2.0f, 4.0f)
        assertEquals(CameraFramePolicy.SensorCropBounds(1000, 750, 3000, 2250), twoX)

        val clamped = CameraFramePolicy.computeZoomCropBounds(4000, 3000, 10.0f, 2.0f)
        assertEquals(twoX, clamped)
    }
}

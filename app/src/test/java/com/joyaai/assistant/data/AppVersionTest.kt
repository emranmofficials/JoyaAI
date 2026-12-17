package com.joyaai.assistant.data

import com.joyaai.assistant.BuildConfig
import com.joyaai.assistant.ui.settings.formatAppVersionDisplay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Properties

class AppVersionTest {

    private fun expectedVersionNameFor(code: Int): String {
        val major = 1 + (code / 100)
        val minor = (code / 10) % 10
        val patch = code % 10
        return "$major.$minor.$patch"
    }

    @Test
    fun buildConfigAndInAppVersionDisplayMatchTargetVersion() {
        val propsFile = listOf(File("version.properties"), File("app/version.properties"))
            .first { it.exists() }
        val props = Properties().apply {
            propsFile.inputStream().use { load(it) }
        }
        val trackedVersionCode = props.getProperty("VERSION_CODE").trim().toInt()
        val expectedVersionName = expectedVersionNameFor(trackedVersionCode)

        assertEquals("1.1.8", expectedVersionNameFor(18))
        assertEquals("1.1.9", expectedVersionNameFor(19))
        assertEquals("1.2.0", expectedVersionNameFor(20))

        assertEquals("com.joyaai.assistant", BuildConfig.APPLICATION_ID)
        assertTrue("Expected build count >= 18", trackedVersionCode >= 18)
        assertEquals(trackedVersionCode, BuildConfig.VERSION_CODE)
        assertEquals(expectedVersionName, BuildConfig.VERSION_NAME)
        assertEquals(
            "$expectedVersionName ($trackedVersionCode)",
            formatAppVersionDisplay(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toLong())
        )
        assertEquals(
            "$expectedVersionName ($trackedVersionCode)",
            formatAppVersionDisplay(null, trackedVersionCode.toLong())
        )
    }
}

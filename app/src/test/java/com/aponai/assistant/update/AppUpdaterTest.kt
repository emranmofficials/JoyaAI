package com.aponai.assistant.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    @Test
    fun normalizeVersionString_handlesTagsAndBuildSuffixes() {
        assertEquals("1.3.9", AppUpdaterPolicy.normalizeVersionString("v1.3.9"))
        assertEquals("1.3.9", AppUpdaterPolicy.normalizeVersionString("1.3.9 (39)"))
        assertEquals("1.10.2", AppUpdaterPolicy.normalizeVersionString("V1.10.2-beta"))
        assertEquals("0.0.0", AppUpdaterPolicy.normalizeVersionString("invalid"))
    }

    @Test
    fun isNewerVersion_comparesNumericSegmentsSemantically() {
        assertTrue(AppUpdaterPolicy.isNewerVersion("v1.3.10", "1.3.9 (39)"))
        assertTrue(AppUpdaterPolicy.isNewerVersion("v1.4.0", "1.3.9 (39)"))
        assertTrue(AppUpdaterPolicy.isNewerVersion("2.0", "1.9.9"))
        assertFalse(AppUpdaterPolicy.isNewerVersion("v1.3.9", "1.3.9 (39)"))
        assertFalse(AppUpdaterPolicy.isNewerVersion("v1.3.8", "1.3.9 (39)"))
    }

    @Test
    fun isTrustedDownloadUrl_allowsGitHubHttpsAndRejectsUntrusted() {
        assertTrue(
            AppUpdaterPolicy.isTrustedDownloadUrl(
                "https://github.com/emranmofficials/JoyaAI/releases/download/v1.3.9/Jaya-debug.apk"
            )
        )
        assertTrue(
            AppUpdaterPolicy.isTrustedDownloadUrl(
                "https://objects.githubusercontent.com/github-production-release-asset-123/app.apk"
            )
        )
        assertFalse(AppUpdaterPolicy.isTrustedDownloadUrl("http://github.com/emranmofficials/JoyaAI/a.apk"))
        assertFalse(AppUpdaterPolicy.isTrustedDownloadUrl("https://evil.example.com/a.apk"))
        assertFalse(AppUpdaterPolicy.isTrustedDownloadUrl(null))
    }

    @Test
    fun parseGitHubReleaseJson_extractsReleaseAndApkAsset() {
        val sampleJson = """
            {
              "tag_name": "v1.3.10",
              "name": "Joya AI v1.3.10",
              "draft": false,
              "body": "Bug fixes and faster voice turn.",
              "published_at": "2026-12-17T12:00:00Z",
              "html_url": "https://github.com/emranmofficials/JoyaAI/releases/tag/v1.3.10",
              "assets": [
                {
                  "name": "checksums.txt",
                  "size": 120,
                  "browser_download_url": "https://github.com/emranmofficials/JoyaAI/releases/download/v1.3.10/checksums.txt"
                },
                {
                  "name": "Jaya-debug.apk",
                  "size": 123456789,
                  "browser_download_url": "https://github.com/emranmofficials/JoyaAI/releases/download/v1.3.10/Jaya-debug.apk"
                }
              ]
            }
        """.trimIndent()

        val parsed = AppUpdaterPolicy.parseGitHubReleaseJson(sampleJson)
        assertNotNull(parsed)
        assertEquals("v1.3.10", parsed!!.tagName)
        assertEquals("1.3.10", parsed.versionName)
        assertEquals("Jaya-debug.apk", parsed.apkAssetName)
        assertEquals(123456789L, parsed.apkSizeBytes)
        assertEquals(
            "https://github.com/emranmofficials/JoyaAI/releases/download/v1.3.10/Jaya-debug.apk",
            parsed.apkDownloadUrl
        )
    }

    @Test
    fun parseGitHubReleaseJson_ignoresDraftReleases() {
        val draftJson = """{"tag_name":"v1.4.0","draft":true,"assets":[]}"""
        assertNull(AppUpdaterPolicy.parseGitHubReleaseJson(draftJson))
    }

    @Test
    fun formatFileSize_formatsMegabytesOrFallback() {
        assertEquals("Unknown size", AppUpdaterPolicy.formatFileSize(0L))
        assertEquals("1.0 MB", AppUpdaterPolicy.formatFileSize(1024L * 1024L))
    }

    @Test
    fun parseReleaseFromTagUrl_extractsTagAndDownloadUrl() {
        val parsed = AppUpdaterPolicy.parseReleaseFromTagUrl(
            "https://github.com/emranmofficials/JoyaAI/releases/tag/v1.4.6"
        )
        assertNotNull(parsed)
        assertEquals("v1.4.6", parsed!!.tagName)
        assertEquals("1.4.6", parsed.versionName)
        assertEquals("AponAI-debug.apk", parsed.apkAssetName)
        assertEquals(
            "https://github.com/emranmofficials/JoyaAI/releases/download/v1.4.6/AponAI-debug.apk",
            parsed.apkDownloadUrl
        )
        assertNull(AppUpdaterPolicy.parseReleaseFromTagUrl("https://github.com/emranmofficials/JoyaAI/releases"))
        assertNull(AppUpdaterPolicy.parseReleaseFromTagUrl(null))
    }

    @Test
    fun isValidApkMagicHeader_verifiesZipMagicBytes() {
        assertTrue(AppUpdaterPolicy.isValidApkMagicHeader(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14)))
        assertFalse(AppUpdaterPolicy.isValidApkMagicHeader(byteArrayOf('<'.code.toByte(), '!'.code.toByte(), 'D'.code.toByte(), 'O'.code.toByte())))
        assertFalse(AppUpdaterPolicy.isValidApkMagicHeader(byteArrayOf(0x50, 0x4B)))
        assertFalse(AppUpdaterPolicy.isValidApkMagicHeader(null))
    }
}

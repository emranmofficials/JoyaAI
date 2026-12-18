package com.aponai.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM unit tests covering YouTube + YouTube Music smart routing, Bangla/English query handling,
 * trusted URL validation, app availability fallbacks, conservative playback controls, and schemas.
 */
class YouTubeToolTest {

    private class FakeYouTubeTransport(
        var availability: YouTubeAvailability = YouTubeAvailability(
            youtubeInstalled = true,
            youtubeMusicInstalled = true
        ),
        var openResult: Boolean = true,
        var controlOutcome: YouTubeControlOutcome = YouTubeControlOutcome.ControlledViaSession(
            YouTubeHelper.YOUTUBE_MUSIC_PACKAGE
        )
    ) : YouTubeTransport {
        var lastOpenedUrl: String? = null
        var lastTargetPackage: String? = null
        var lastControlAction: YouTubeMediaAction? = null

        override fun checkAvailability(): YouTubeAvailability = availability

        override fun openUrl(url: String, targetPackage: String?): Boolean {
            lastOpenedUrl = url
            lastTargetPackage = targetPackage
            return openResult
        }

        override fun performPlaybackControl(action: YouTubeMediaAction): YouTubeControlOutcome {
            lastControlAction = action
            return controlOutcome
        }
    }

    @Test
    fun searchAndPlayHandleBanglaEnglishEmptyQueriesAndMusicVsVideoClassification() = runBlocking {
        val transport = FakeYouTubeTransport()

        // Bangla music query -> YouTube Music, preserves Bangla query intact
        val banglaSong = YouTubeHelper.executeSearchOrPlay(
            isPlayRequest = true,
            query = "হাবিব ওয়াহিদের গান",
            contentTypeRaw = "auto",
            preferredAppRaw = "auto",
            transport = transport
        )
        assertTrue(banglaSong.get("ok").asBoolean)
        assertEquals("YouTube Music", banglaSong.get("selected_app").asString)
        assertEquals("হাবিব ওয়াহিদের গান", banglaSong.get("query").asString)
        assertEquals(YouTubeHelper.YOUTUBE_MUSIC_PACKAGE, transport.lastTargetPackage)
        assertTrue(transport.lastOpenedUrl!!.startsWith("https://music.youtube.com/search?q="))

        // Bangla video / waz query -> standard YouTube
        val banglaWaz = YouTubeHelper.executeSearchOrPlay(
            isPlayRequest = false,
            query = "একটা বাংলা ওয়াজ",
            contentTypeRaw = "auto",
            preferredAppRaw = "auto",
            transport = transport
        )
        assertTrue(banglaWaz.get("ok").asBoolean)
        assertEquals("YouTube", banglaWaz.get("selected_app").asString)
        assertEquals(YouTubeHelper.YOUTUBE_PACKAGE, transport.lastTargetPackage)
        assertTrue(transport.lastOpenedUrl!!.startsWith("https://www.youtube.com/results?search_query="))

        // English relaxing music -> YouTube Music + URL encoding check
        val englishMusic = YouTubeHelper.executeSearchOrPlay(
            isPlayRequest = true,
            query = "relaxing music playlist",
            contentTypeRaw = "auto",
            preferredAppRaw = "auto",
            transport = transport
        )
        assertEquals("YouTube Music", englishMusic.get("selected_app").asString)
        assertEquals("https://music.youtube.com/search?q=relaxing%20music%20playlist", englishMusic.get("search_url").asString)

        // Explicit YouTube even for song/music query respects user choice
        val explicitYt = YouTubeHelper.executeSearchOrPlay(
            isPlayRequest = true,
            query = "Arijit Singh song",
            contentTypeRaw = "music",
            preferredAppRaw = "youtube",
            transport = transport
        )
        assertEquals("YouTube", explicitYt.get("selected_app").asString)
        assertEquals(YouTubeHelper.YOUTUBE_PACKAGE, transport.lastTargetPackage)

        // Empty query returns validation error without opening app
        transport.lastOpenedUrl = null
        val emptyErr = YouTubeHelper.executeSearchOrPlay(
            isPlayRequest = true,
            query = "   ",
            contentTypeRaw = "auto",
            preferredAppRaw = "auto",
            transport = transport
        )
        assertFalse(emptyErr.get("ok").asBoolean)
        assertEquals("invalid_arguments", emptyErr.get("error").asString)
        assertNull(transport.lastOpenedUrl)
    }

    @Test
    fun urlValidationAllowsTrustedYouTubeDomainsAndRejectsArbitraryOrSpoofedUrls() {
        assertNotNull(YouTubeHelper.validateYouTubeUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertNotNull(YouTubeHelper.validateYouTubeUrl("https://music.youtube.com/search?q=habib"))
        assertNotNull(YouTubeHelper.validateYouTubeUrl("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals(
            "https://m.youtube.com/watch?v=abc",
            YouTubeHelper.validateYouTubeUrl("http://m.youtube.com/watch?v=abc")?.normalizedUrl
        )

        assertNull(YouTubeHelper.validateYouTubeUrl("https://evil.com/watch?v=abc"))
        assertNull(YouTubeHelper.validateYouTubeUrl("https://youtube.com.evil.com/watch?v=abc"))
        assertNull(YouTubeHelper.validateYouTubeUrl("https://www.youtube.com@evil.com/watch?v=abc"))
        assertNull(YouTubeHelper.validateYouTubeUrl("javascript:alert(1)"))
        assertNull(YouTubeHelper.validateYouTubeUrl("intent://youtube.com/#Intent;end"))
        assertNull(YouTubeHelper.validateYouTubeUrl("https://youtu.be/"))
    }

    @Test
    fun appSelectionHandlesAllFourInstallationStatesAndUnknownApps() = runBlocking {
        // 1. Both installed -> music to YouTube Music, video to YouTube
        val both = FakeYouTubeTransport(YouTubeAvailability(youtubeInstalled = true, youtubeMusicInstalled = true))
        assertEquals(
            "YouTube Music",
            YouTubeHelper.executeSearchOrPlay(true, "Arijit Singh song", "auto", "auto", both).get("selected_app").asString
        )
        assertEquals(
            "YouTube",
            YouTubeHelper.executeSearchOrPlay(false, "Flutter tutorial", "auto", "auto", both).get("selected_app").asString
        )

        // 2. Only YouTube installed -> auto music falls back to YouTube; explicit YT Music explains unavailability
        val ytOnly = FakeYouTubeTransport(YouTubeAvailability(youtubeInstalled = true, youtubeMusicInstalled = false))
        val musicFallback = YouTubeHelper.executeSearchOrPlay(true, "বাংলা গান", "auto", "auto", ytOnly)
        assertTrue(musicFallback.get("ok").asBoolean)
        assertEquals("YouTube", musicFallback.get("selected_app").asString)
        assertTrue(musicFallback.get("fallback_used").asBoolean)

        val explicitYtmMissing = YouTubeHelper.executeSearchOrPlay(true, "বাংলা গান", "music", "youtube_music", ytOnly)
        assertFalse(explicitYtmMissing.get("ok").asBoolean)
        assertEquals("youtube_music_unavailable", explicitYtmMissing.get("error").asString)

        // 3. Only YouTube Music installed -> music succeeds, video explains standard YouTube unavailable
        val ytmOnly = FakeYouTubeTransport(YouTubeAvailability(youtubeInstalled = false, youtubeMusicInstalled = true))
        val musicOk = YouTubeHelper.executeSearchOrPlay(true, "ইসলামিক নাশিদ", "auto", "auto", ytmOnly)
        assertTrue(musicOk.get("ok").asBoolean)
        assertEquals("YouTube Music", musicOk.get("selected_app").asString)

        val videoMissingYt = YouTubeHelper.executeSearchOrPlay(false, "construction video", "video", "auto", ytmOnly)
        assertFalse(videoMissingYt.get("ok").asBoolean)
        assertEquals("youtube_unavailable", videoMissingYt.get("error").asString)
        assertTrue(videoMissingYt.get("fallback_url").asString.startsWith("https://www.youtube.com/results?search_query="))

        // 4. Neither installed -> falls back to browser with validated official URL
        val neither = FakeYouTubeTransport(YouTubeAvailability(youtubeInstalled = false, youtubeMusicInstalled = false))
        val browserFallback = YouTubeHelper.executeSearchOrPlay(false, "Android tutorial", "auto", "auto", neither)
        assertTrue(browserFallback.get("ok").asBoolean)
        assertEquals("Browser", browserFallback.get("selected_app").asString)
        assertTrue(browserFallback.get("fallback_used").asBoolean)
        assertNull(neither.lastTargetPackage)

        // 5. Unknown preferred_app rejected cleanly
        val unknownApp = YouTubeHelper.executeSearchOrPlay(true, "song", "auto", "spotify", both)
        assertFalse(unknownApp.get("ok").asBoolean)
        assertEquals("unknown_app", unknownApp.get("error").asString)
    }

    @Test
    fun openUrlValidatesDomainRespectsPreferenceAndRejectsUntrustedLinks() {
        val transport = FakeYouTubeTransport()
        val okMusic = YouTubeHelper.executeOpenUrl("https://music.youtube.com/watch?v=xyz123", null, transport)
        assertTrue(okMusic.get("ok").asBoolean)
        assertEquals("YouTube Music", okMusic.get("selected_app").asString)

        val rejected = YouTubeHelper.executeOpenUrl("https://example.com/watch?v=xyz", null, transport)
        assertFalse(rejected.get("ok").asBoolean)
        assertEquals("invalid_url", rejected.get("error").asString)
    }

    @Test
    fun playbackControlHandlesSupportedActionsMissingMediaSessionAndUnsupportedAction() {
        val withSession = FakeYouTubeTransport(
            controlOutcome = YouTubeControlOutcome.ControlledViaSession(YouTubeHelper.YOUTUBE_MUSIC_PACKAGE)
        )
        for (action in listOf("play", "pause", "next", "previous", "stop")) {
            val res = YouTubeHelper.executePlaybackControl(action, withSession)
            assertTrue("Expected $action to succeed when session accessible", res.get("ok").asBoolean)
            assertTrue(res.get("controlled").asBoolean)
            assertEquals(action, res.get("action").asString)
        }

        // No accessible media session -> must NOT pretend playback was paused/stopped
        val noSession = FakeYouTubeTransport(
            controlOutcome = YouTubeControlOutcome.NoAccessibleSession(
                reason = "No active listener permission",
                musicStreamActive = true
            )
        )
        val pauseWithoutSession = YouTubeHelper.executePlaybackControl("pause", noSession)
        assertFalse(pauseWithoutSession.get("ok").asBoolean)
        assertFalse(pauseWithoutSession.get("controlled").asBoolean)
        assertEquals("no_accessible_media_session", pauseWithoutSession.get("error").asString)

        // Unsupported action rejected
        val invalid = YouTubeHelper.executePlaybackControl("download_mp3", withSession)
        assertFalse(invalid.get("ok").asBoolean)
        assertEquals("invalid_action", invalid.get("error").asString)
    }

    @Test
    fun toolSchemasRegisterAllFourYouTubeToolsWithoutDuplicates() {
        val decls = ToolSchemas.buildToolsArray().get(0).asJsonObject.getAsJsonArray("functionDeclarations")
        val byName = decls.associateBy { it.asJsonObject.get("name").asString }

        fun requiredFields(toolName: String): List<String> = byName
            .getValue(toolName)
            .asJsonObject
            .getAsJsonObject("parameters")
            .getAsJsonArray("required")
            .map { it.asString }

        assertEquals(31, decls.size())
        assertEquals(decls.size(), byName.size)
        for (toolName in listOf("youtube_search", "youtube_play", "youtube_open", "youtube_control")) {
            assertTrue("Missing schema for $toolName", toolName in byName)
        }
        assertEquals(listOf("query"), requiredFields("youtube_search"))
        assertEquals(listOf("query"), requiredFields("youtube_play"))
        assertEquals(listOf("url"), requiredFields("youtube_open"))
        assertEquals(listOf("action"), requiredFields("youtube_control"))
    }
}

package com.aponai.assistant.tools

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import com.google.gson.JsonObject
import java.net.URI
import java.net.URLEncoder

enum class YouTubeTarget(val appDisplayName: String, val packageName: String?) {
    YOUTUBE("YouTube", YouTubeHelper.YOUTUBE_PACKAGE),
    YOUTUBE_MUSIC("YouTube Music", YouTubeHelper.YOUTUBE_MUSIC_PACKAGE),
    BROWSER("Browser", null)
}

enum class YouTubeMediaAction(val wireName: String) {
    PLAY("play"),
    PAUSE("pause"),
    NEXT("next"),
    PREVIOUS("previous"),
    STOP("stop");

    companion object {
        fun fromString(raw: String): YouTubeMediaAction? {
            return when (raw.trim().lowercase()) {
                "play", "resume" -> PLAY
                "pause" -> PAUSE
                "next", "skip" -> NEXT
                "previous", "prev", "back" -> PREVIOUS
                "stop" -> STOP
                else -> null
            }
        }
    }
}

sealed interface YouTubeControlOutcome {
    data class ControlledViaSession(val packageName: String?) : YouTubeControlOutcome
    data class NoAccessibleSession(val reason: String, val musicStreamActive: Boolean) : YouTubeControlOutcome
    data class Unsupported(val reason: String) : YouTubeControlOutcome
}

data class YouTubeAvailability(
    val youtubeInstalled: Boolean,
    val youtubeMusicInstalled: Boolean
)

data class ResolvedAppPlan(
    val target: YouTubeTarget?,
    val isFallback: Boolean,
    val errorCode: String? = null,
    val message: String? = null
)

interface YouTubeTransport {
    fun checkAvailability(): YouTubeAvailability
    fun openUrl(url: String, targetPackage: String?): Boolean
    fun performPlaybackControl(action: YouTubeMediaAction): YouTubeControlOutcome
}

/**
 * Smart YouTube + YouTube Music classification, URL validation, availability fallback,
 * and conservative MediaSession control helpers.
 */
object YouTubeHelper {

    const val YOUTUBE_PACKAGE = "com.google.android.youtube"
    const val YOUTUBE_MUSIC_PACKAGE = "com.google.android.apps.youtube.music"

    private val TRUSTED_HOSTS = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com",
        "youtu.be"
    )

    private val YOUTUBE_MUSIC_HOSTS = setOf("music.youtube.com")

    private val MUSIC_KEYWORDS = listOf(
        "song", "songs", "music", "album", "playlist", "mp3", "lofi", "lo-fi",
        "remix", "acoustic", "nasheed", "nashid", "track", "tracks", "singer",
        "melody", "tune", "গান", "সঙ্গীত", "সংগীত", "অ্যালবাম", "প্লেলিস্ট",
        "নাশিদ", "গজল", "মিউজিক", "সুর"
    )

    private val VIDEO_KEYWORDS = listOf(
        "video", "videos", "tutorial", "lecture", "documentary", "podcast", "vlog",
        "course", "class", "how to", "review", "news", "highlight", "sermon",
        "ভিডিও", "ওয়াজ", "ওয়াজ", "বক্তৃতা", "টিউটোরিয়াল", "টিউটোরিয়াল",
        "ডকুমেন্টারি", "ক্লাস", "নাটক", "সিনেমা", "মুভি", "খবর"
    )

    fun parsePreferredApp(raw: String?): String? {
        val norm = raw?.trim()?.lowercase().orEmpty()
        if (norm.isEmpty() || norm == "auto") return "auto"
        return when (norm) {
            "youtube", "yt" -> "youtube"
            "youtube_music", "youtube music", "yt_music", "ytmusic" -> "youtube_music"
            else -> null
        }
    }

    fun parseContentType(raw: String?): String? {
        val norm = raw?.trim()?.lowercase().orEmpty()
        if (norm.isEmpty() || norm == "auto") return "auto"
        return when (norm) {
            "music", "video", "playlist" -> norm
            else -> null
        }
    }

    fun classifyDesiredTarget(
        query: String,
        contentType: String,
        preferredApp: String
    ): Pair<YouTubeTarget, Boolean> {
        if (preferredApp == "youtube_music") return YouTubeTarget.YOUTUBE_MUSIC to true
        if (preferredApp == "youtube") return YouTubeTarget.YOUTUBE to true

        val lower = query.lowercase()
        val explicitYtMusicInQuery = lower.contains("youtube music") ||
            lower.contains("yt music") ||
            lower.contains("ইউটিউব মিউজিক")
        if (explicitYtMusicInQuery) return YouTubeTarget.YOUTUBE_MUSIC to true

        val explicitYtInQuery = lower.contains("youtube") || lower.contains("ইউটিউব")
        val hasVideoCue = contentType == "video" || VIDEO_KEYWORDS.any { containsKeyword(lower, it) }
        val hasMusicCue = contentType == "music" || MUSIC_KEYWORDS.any { containsKeyword(lower, it) }

        if (explicitYtInQuery && !hasMusicCue) return YouTubeTarget.YOUTUBE to true
        if (hasVideoCue && contentType != "music") return YouTubeTarget.YOUTUBE to false
        if (hasMusicCue) return YouTubeTarget.YOUTUBE_MUSIC to false
        if (explicitYtInQuery) return YouTubeTarget.YOUTUBE to true
        return YouTubeTarget.YOUTUBE to false
    }

    private fun containsKeyword(textLower: String, keyword: String): Boolean {
        val isAsciiWord = keyword.all { it.isLetterOrDigit() || it == '-' || it == ' ' }
        if (!isAsciiWord) {
            return textLower.contains(keyword)
        }
        val regex = Regex("""\b${Regex.escape(keyword)}\b""")
        return regex.containsMatchIn(textLower)
    }

    fun encodeQueryParam(query: String): String {
        return URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20")
    }

    fun buildSearchUrl(query: String, target: YouTubeTarget): String {
        val encoded = encodeQueryParam(query)
        return when (target) {
            YouTubeTarget.YOUTUBE_MUSIC -> "https://music.youtube.com/search?q=$encoded"
            YouTubeTarget.YOUTUBE, YouTubeTarget.BROWSER -> "https://www.youtube.com/results?search_query=$encoded"
        }
    }

    data class ValidatedYouTubeUrl(
        val normalizedUrl: String,
        val isMusicDomain: Boolean
    )

    fun validateYouTubeUrl(rawUrl: String): ValidatedYouTubeUrl? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() || it.isISOControl() }) {
            return null
        }
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme != "https" && scheme != "http") return null
        if (uri.userInfo != null) return null

        val host = uri.host?.lowercase()?.trimEnd('.').orEmpty()
        if (host !in TRUSTED_HOSTS) return null

        val path = uri.rawPath.orEmpty()
        if (host == "youtu.be") {
            val videoId = path.trimStart('/')
            if (videoId.isEmpty() || videoId.contains('/')) return null
        } else {
            val validPrefix = path.isEmpty() ||
                path == "/" ||
                path == "/watch" ||
                path == "/results" ||
                path == "/search" ||
                path == "/playlist" ||
                path.startsWith("/channel/") ||
                path.startsWith("/c/") ||
                path.startsWith("/@") ||
                path.startsWith("/shorts/") ||
                path.startsWith("/browse/")
            if (!validPrefix) return null
        }

        val httpsUrl = if (scheme == "http") {
            "https://" + trimmed.removePrefix("http://").removePrefix("HTTP://")
        } else {
            trimmed
        }
        return ValidatedYouTubeUrl(
            normalizedUrl = httpsUrl,
            isMusicDomain = host in YOUTUBE_MUSIC_HOSTS
        )
    }

    fun resolveAppAvailabilityPlan(
        desiredTarget: YouTubeTarget,
        explicitAppPreference: Boolean,
        availability: YouTubeAvailability
    ): ResolvedAppPlan {
        val yt = availability.youtubeInstalled
        val ytm = availability.youtubeMusicInstalled

        return when {
            yt && ytm -> ResolvedAppPlan(target = desiredTarget, isFallback = false)

            yt && !ytm -> {
                if (desiredTarget == YouTubeTarget.YOUTUBE_MUSIC) {
                    if (explicitAppPreference) {
                        ResolvedAppPlan(
                            target = null,
                            isFallback = false,
                            errorCode = "youtube_music_unavailable",
                            message = "YouTube Music is not installed on this device (only standard YouTube is installed)."
                        )
                    } else {
                        ResolvedAppPlan(
                            target = YouTubeTarget.YOUTUBE,
                            isFallback = true,
                            message = "YouTube Music is not installed; using standard YouTube instead."
                        )
                    }
                } else {
                    ResolvedAppPlan(target = YouTubeTarget.YOUTUBE, isFallback = false)
                }
            }

            !yt && ytm -> {
                if (desiredTarget == YouTubeTarget.YOUTUBE_MUSIC) {
                    ResolvedAppPlan(target = YouTubeTarget.YOUTUBE_MUSIC, isFallback = false)
                } else {
                    ResolvedAppPlan(
                        target = null,
                        isFallback = false,
                        errorCode = "youtube_unavailable",
                        message = "Standard YouTube is not installed on this device (only YouTube Music is installed)."
                    )
                }
            }

            else -> {
                ResolvedAppPlan(
                    target = YouTubeTarget.BROWSER,
                    isFallback = true,
                    message = "Neither YouTube nor YouTube Music app is installed; falling back to browser."
                )
            }
        }
    }

    suspend fun executeSearchOrPlay(
        isPlayRequest: Boolean,
        query: String,
        contentTypeRaw: String?,
        preferredAppRaw: String?,
        transport: YouTubeTransport
    ): JsonObject {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) {
            return errJson("invalid_arguments", "Missing required string argument 'query'.")
        }

        val parsedContentType = parseContentType(contentTypeRaw)
            ?: return errJson(
                "invalid_content_type",
                "Unsupported content_type '$contentTypeRaw'. Allowed: music, video, playlist, auto."
            )
        val parsedPreferred = parsePreferredApp(preferredAppRaw)
            ?: return errJson(
                "unknown_app",
                "Unsupported preferred_app '$preferredAppRaw'. Allowed: youtube, youtube_music, auto."
            )

        val (desiredTarget, explicitPref) = classifyDesiredTarget(cleanQuery, parsedContentType, parsedPreferred)
        val availability = transport.checkAvailability()
        val plan = resolveAppAvailabilityPlan(desiredTarget, explicitPref, availability)

        if (plan.target == null) {
            val fallbackUrl = buildSearchUrl(cleanQuery, desiredTarget)
            return JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", plan.errorCode ?: "app_unavailable")
                addProperty("query", cleanQuery)
                addProperty("desired_app", desiredTarget.appDisplayName)
                addProperty("fallback_url", fallbackUrl)
                addProperty("hint", "${plan.message} Official URL: $fallbackUrl")
            }
        }

        val selectedTarget = plan.target
        val urlTarget = if (selectedTarget == YouTubeTarget.BROWSER) desiredTarget else selectedTarget
        val searchUrl = buildSearchUrl(cleanQuery, urlTarget)

        val opened = transport.openUrl(searchUrl, selectedTarget.packageName)
        if (!opened) {
            return errJson(
                "launch_failed",
                "Could not open ${selectedTarget.appDisplayName} for query \"$cleanQuery\"."
            ).apply {
                addProperty("query", cleanQuery)
                addProperty("selected_app", selectedTarget.appDisplayName)
                addProperty("search_url", searchUrl)
            }
        }

        val modeLabel = if (isPlayRequest) "Opened search in" else "Opened results in"
        val fallbackNote = if (plan.isFallback && plan.message != null) " (${plan.message})" else ""
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("action", if (isPlayRequest) "play_search" else "search")
            addProperty("query", cleanQuery)
            addProperty(
                "content_type",
                if (parsedContentType != "auto") parsedContentType
                else if (desiredTarget == YouTubeTarget.YOUTUBE_MUSIC) "music" else "video"
            )
            addProperty("selected_app", selectedTarget.appDisplayName)
            addProperty("fallback_used", plan.isFallback)
            addProperty("search_url", searchUrl)
            addProperty("opened", true)
            addProperty(
                "message",
                "$modeLabel ${selectedTarget.appDisplayName} for \"$cleanQuery\".$fallbackNote"
            )
        }
    }

    fun executeOpenUrl(
        rawUrl: String,
        preferredAppRaw: String?,
        transport: YouTubeTransport
    ): JsonObject {
        val validated = validateYouTubeUrl(rawUrl)
            ?: return errJson(
                "invalid_url",
                "Only official youtube.com, music.youtube.com, and youtu.be HTTPS/HTTP URLs are allowed."
            )

        val parsedPreferred = parsePreferredApp(preferredAppRaw)
            ?: return errJson(
                "unknown_app",
                "Unsupported preferred_app '$preferredAppRaw'. Allowed: youtube, youtube_music, auto."
            )

        val (desiredTarget, explicitPref) = when (parsedPreferred) {
            "youtube_music" -> YouTubeTarget.YOUTUBE_MUSIC to true
            "youtube" -> YouTubeTarget.YOUTUBE to true
            else -> (if (validated.isMusicDomain) YouTubeTarget.YOUTUBE_MUSIC else YouTubeTarget.YOUTUBE) to false
        }

        val availability = transport.checkAvailability()
        val plan = resolveAppAvailabilityPlan(desiredTarget, explicitPref, availability)
        if (plan.target == null) {
            return JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", plan.errorCode ?: "app_unavailable")
                addProperty("url", validated.normalizedUrl)
                addProperty("hint", plan.message ?: "Requested YouTube app is unavailable.")
            }
        }

        val target = plan.target
        val opened = transport.openUrl(validated.normalizedUrl, target.packageName)
        if (!opened) {
            return errJson(
                "launch_failed",
                "Could not open URL in ${target.appDisplayName}."
            )
        }

        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("selected_app", target.appDisplayName)
            addProperty("fallback_used", plan.isFallback)
            addProperty("url", validated.normalizedUrl)
            addProperty("opened", true)
            addProperty("message", "Opened YouTube link in ${target.appDisplayName}.")
        }
    }

    fun executePlaybackControl(
        actionRaw: String,
        transport: YouTubeTransport
    ): JsonObject {
        val action = YouTubeMediaAction.fromString(actionRaw)
            ?: return errJson(
                "invalid_action",
                "Unsupported action '$actionRaw'. Supported: play, pause, next, previous, stop."
            )

        return when (val outcome = transport.performPlaybackControl(action)) {
            is YouTubeControlOutcome.ControlledViaSession -> JsonObject().apply {
                addProperty("ok", true)
                addProperty("controlled", true)
                addProperty("action", action.wireName)
                if (outcome.packageName != null) addProperty("app", outcome.packageName)
                addProperty("message", "Sent ${action.wireName} command to active media session.")
            }
            is YouTubeControlOutcome.NoAccessibleSession -> JsonObject().apply {
                addProperty("ok", false)
                addProperty("controlled", false)
                addProperty("error", "no_accessible_media_session")
                addProperty("music_active", outcome.musicStreamActive)
                addProperty(
                    "hint",
                    "Cannot directly access an authorized YouTube/YouTube Music media session (${outcome.reason}). Tell the user honestly to use the media app or notification controls."
                )
            }
            is YouTubeControlOutcome.Unsupported -> JsonObject().apply {
                addProperty("ok", false)
                addProperty("controlled", false)
                addProperty("error", "playback_control_unavailable")
                addProperty("hint", outcome.reason)
            }
        }
    }

    private fun errJson(code: String, hint: String): JsonObject = JsonObject().apply {
        addProperty("ok", false)
        addProperty("error", code)
        addProperty("hint", hint)
    }
}

class AndroidYouTubeTransport(context: Context) : YouTubeTransport {

    private val appContext = context.applicationContext

    override fun checkAvailability(): YouTubeAvailability {
        val pm = appContext.packageManager
        return YouTubeAvailability(
            youtubeInstalled = isPackageInstalled(pm, YouTubeHelper.YOUTUBE_PACKAGE),
            youtubeMusicInstalled = isPackageInstalled(pm, YouTubeHelper.YOUTUBE_MUSIC_PACKAGE)
        )
    }

    private fun isPackageInstalled(pm: PackageManager, pkg: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, 0)
            }
        }.isSuccess
    }

    override fun openUrl(url: String, targetPackage: String?): Boolean {
        val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val intent = Intent(Intent.ACTION_VIEW, parsed).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (!targetPackage.isNullOrBlank()) {
                setPackage(targetPackage)
            }
        }
        val canResolve = intent.resolveActivity(appContext.packageManager) != null
        if (!canResolve && targetPackage == null) {
            return false
        }
        return ActivityLauncher.launch(appContext, intent).isSuccess
    }

    override fun performPlaybackControl(action: YouTubeMediaAction): YouTubeControlOutcome {
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val musicActive = runCatching { am.isMusicActive }.getOrDefault(false)
        val msm = appContext.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            ?: return YouTubeControlOutcome.NoAccessibleSession(
                reason = "MediaSessionManager unavailable",
                musicStreamActive = musicActive
            )

        val controllers: List<MediaController> = try {
            msm.getActiveSessions(null)
        } catch (_: SecurityException) {
            return YouTubeControlOutcome.NoAccessibleSession(
                reason = "Android requires active media session listener access",
                musicStreamActive = musicActive
            )
        } catch (t: Throwable) {
            return YouTubeControlOutcome.NoAccessibleSession(
                reason = t.message ?: "Media session lookup failed",
                musicStreamActive = musicActive
            )
        }

        if (controllers.isEmpty()) {
            return YouTubeControlOutcome.NoAccessibleSession(
                reason = "No active media session found",
                musicStreamActive = musicActive
            )
        }

        val targetController = controllers.firstOrNull {
            it.packageName == YouTubeHelper.YOUTUBE_MUSIC_PACKAGE ||
                it.packageName == YouTubeHelper.YOUTUBE_PACKAGE
        } ?: controllers.firstOrNull {
            val st = it.playbackState?.state
            st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING || st == PlaybackState.STATE_PAUSED
        } ?: return YouTubeControlOutcome.NoAccessibleSession(
            reason = "No controllable active playback session",
            musicStreamActive = musicActive
        )

        val controls = targetController.transportControls
        val applied = runCatching {
            when (action) {
                YouTubeMediaAction.PLAY -> controls.play()
                YouTubeMediaAction.PAUSE -> controls.pause()
                YouTubeMediaAction.NEXT -> controls.skipToNext()
                YouTubeMediaAction.PREVIOUS -> controls.skipToPrevious()
                YouTubeMediaAction.STOP -> controls.stop()
            }
            true
        }.getOrDefault(false)

        return if (applied) {
            YouTubeControlOutcome.ControlledViaSession(targetController.packageName)
        } else {
            YouTubeControlOutcome.Unsupported("Active session rejected ${action.wireName} command.")
        }
    }
}

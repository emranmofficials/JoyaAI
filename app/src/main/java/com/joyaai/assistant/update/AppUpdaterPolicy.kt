package com.joyaai.assistant.update

import com.google.gson.JsonParser
import java.util.Locale

data class GitHubReleaseInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val releaseNotes: String,
    val publishedAt: String,
    val htmlUrl: String,
    val apkAssetName: String?,
    val apkDownloadUrl: String?,
    val apkSizeBytes: Long
)

/**
 * Pure JVM-testable GitHub Releases updater policy:
 * semantic version parsing/comparison, release JSON extraction, and trusted HTTPS APK verification.
 */
object AppUpdaterPolicy {

    const val GITHUB_OWNER = "emranmofficials"
    const val GITHUB_REPO = "JoyaAI"
    const val LATEST_RELEASE_API_URL =
        "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val RELEASES_PAGE_URL =
        "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases"

    private val VERSION_EXTRACT_REGEX = Regex("""(\d+(?:\.\d+)*)""")

    fun normalizeVersionString(raw: String): String {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        return VERSION_EXTRACT_REGEX.find(cleaned)?.groupValues?.getOrNull(1) ?: "0.0.0"
    }

    /**
     * Compares dotted numeric semantic versions accurately (e.g. `1.3.10` > `1.3.9`).
     */
    fun isNewerVersion(remoteRaw: String, installedRaw: String): Boolean {
        val remoteParts = normalizeVersionString(remoteRaw).split('.').map { it.toIntOrNull() ?: 0 }
        val installedParts = normalizeVersionString(installedRaw).split('.').map { it.toIntOrNull() ?: 0 }
        val count = maxOf(remoteParts.size, installedParts.size)
        for (i in 0 until count) {
            val r = remoteParts.getOrElse(i) { 0 }
            val l = installedParts.getOrElse(i) { 0 }
            if (r > l) return true
            if (r < l) return false
        }
        return false
    }

    fun isTrustedDownloadUrl(url: String?): Boolean {
        val normalized = url?.trim()?.lowercase(Locale.US).orEmpty()
        return normalized.startsWith("https://github.com/") ||
            normalized.startsWith("https://api.github.com/") ||
            normalized.startsWith("https://objects.githubusercontent.com/") ||
            normalized.startsWith("https://release-assets.githubusercontent.com/")
    }

    fun parseGitHubReleaseJson(jsonText: String): GitHubReleaseInfo? {
        val root = runCatching { JsonParser.parseString(jsonText).asJsonObject }.getOrNull() ?: return null
        val tagName = root.get("tag_name")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
        if (tagName.isEmpty()) return null

        val draft = root.get("draft")?.takeIf { !it.isJsonNull }?.asBoolean ?: false
        if (draft) return null

        val title = root.get("name")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
            .ifEmpty { tagName }
        val notes = root.get("body")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
        val publishedAt = root.get("published_at")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
        val htmlUrl = root.get("html_url")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
            .ifEmpty { RELEASES_PAGE_URL }

        var apkName: String? = null
        var apkUrl: String? = null
        var apkSize = 0L

        val assets = root.getAsJsonArray("assets")
        if (assets != null) {
            for (el in assets) {
                val obj = el.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                val assetName = obj.get("name")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                val downloadUrl = obj.get("browser_download_url")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                if (assetName.endsWith(".apk", ignoreCase = true) && isTrustedDownloadUrl(downloadUrl)) {
                    apkName = assetName
                    apkUrl = downloadUrl
                    apkSize = obj.get("size")?.takeIf { !it.isJsonNull }?.asLong ?: 0L
                    break
                }
            }
        }

        return GitHubReleaseInfo(
            tagName = tagName,
            versionName = normalizeVersionString(tagName),
            title = title,
            releaseNotes = notes,
            publishedAt = publishedAt,
            htmlUrl = htmlUrl,
            apkAssetName = apkName,
            apkDownloadUrl = apkUrl,
            apkSizeBytes = apkSize
        )
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }
}

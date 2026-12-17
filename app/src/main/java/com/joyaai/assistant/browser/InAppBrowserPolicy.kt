package com.joyaai.assistant.browser

import com.joyaai.assistant.tools.TerminalBackend
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Pure JVM-testable URL validation, action normalization, and text extraction hygiene
 * for Joya's shared In-App Browser (`in_app_browser` AI tool + Browser Tab UI).
 */
object InAppBrowserPolicy {

    const val MAX_EXCERPT_CHARS = 3_500
    const val PAGE_LOAD_WAIT_MS = 8_500L
    const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    val SUPPORTED_ACTIONS = setOf(
        "open",
        "search",
        "read_page",
        "back",
        "reload",
        "scroll_down",
        "scroll_up"
    )

    fun normalizeAction(raw: String?): String? {
        val clean = raw?.trim()?.lowercase()?.replace(' ', '_') ?: return null
        return clean.takeIf { it in SUPPORTED_ACTIONS }
    }

    /**
     * Resolves a user/AI URL or search query into a safe `http://` or `https://` URL.
     * Blocks unsafe schemes (`javascript:`, `file:`, `content:`, `intent:`, `data:`).
     */
    fun resolveTargetUrl(rawInput: String?, forceSearch: Boolean = false): String? {
        val trimmed = rawInput?.trim().orEmpty()
        if (trimmed.isEmpty()) return null

        val lower = trimmed.lowercase()
        if (lower.startsWith("javascript:") ||
            lower.startsWith("file:") ||
            lower.startsWith("content:") ||
            lower.startsWith("intent:") ||
            lower.startsWith("data:")
        ) {
            return null
        }

        if (!forceSearch) {
            if (lower.startsWith("https://") || lower.startsWith("http://")) {
                return trimmed
            }
            // Reject other explicit custom schemes (e.g. "tel:", "mailto:", "ftp:")
            val colonIdx = trimmed.indexOf(':')
            val slashIdx = trimmed.indexOf('/')
            if (colonIdx > 0 && (slashIdx < 0 || colonIdx < slashIdx) && !trimmed.substring(0, colonIdx).all { it.isDigit() }) {
                return null
            }
            if (trimmed.contains('.') && !trimmed.contains(' ')) {
                return "https://$trimmed"
            }
        }

        val encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
        return "https://www.google.com/search?q=$encoded"
    }

    fun cleanWebExcerpt(rawJsResult: String?, maxChars: Int = MAX_EXCERPT_CHARS): String {
        val unescaped = rawJsResult
            ?.trim()
            ?.removeSurrounding("\"")
            ?.replace("\\n", "\n")
            ?.replace("\\t", " ")
            ?.replace("\\\"", "\"")
            ?.replace("\\\\", "\\")
            .orEmpty()
        val collapsed = unescaped
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
        val redacted = TerminalBackend.redactSecrets(collapsed)
        return if (redacted.length > maxChars) {
            redacted.take(maxChars) + "\n...[truncated]"
        } else {
            redacted
        }
    }
}

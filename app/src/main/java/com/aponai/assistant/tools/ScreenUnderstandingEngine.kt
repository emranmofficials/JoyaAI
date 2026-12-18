package com.aponai.assistant.tools

import com.google.gson.JsonObject
import com.aponai.assistant.data.MemorySensitiveFilter

data class ScreenUiItemSummary(
    val number: Int,
    val role: String,
    val label: String,
    val isPassword: Boolean,
    val isClickable: Boolean
)

sealed interface ScreenUnderstandingResult {
    data class Authorized(
        val appName: String,
        val packageName: String,
        val title: String,
        val sanitizedSummary: String,
        val redactedCount: Int,
        val isVisualScreenshotAvailable: Boolean = false
    ) : ScreenUnderstandingResult

    data class Blocked(
        val error: String,
        val hint: String
    ) : ScreenUnderstandingResult

    data class Unavailable(
        val error: String,
        val hint: String
    ) : ScreenUnderstandingResult
}

/**
 * Pure privacy, consent, and sensitive-content filtering guard for Screen Understanding.
 * Guarantees:
 * - Screen reading requires explicit user consent AND active Accessibility/session permission.
 * - Blocked financial/password apps are refused cleanly.
 * - Password fields, OTPs, PINs, API keys, and payment card numbers are redacted before leaving device context.
 * - Screen content is ephemeral (never saved to persistent memory or stored on disk).
 */
object ScreenUnderstandingPolicy {

    const val PERMISSION_DISCLOSURE_EN =
        "Screen Understanding reads visible UI text, active app name, and button labels via Android Accessibility only while you keep it enabled. Banking/wallet apps and password/OTP/card fields are blocked or redacted, and screenshots or screen contents are never stored in memory."

    const val PERMISSION_DISCLOSURE_BN =
        "Screen Understanding চালু থাকলে Android Accessibility-র মাধ্যমে শুধু বর্তমান স্ক্রিনের লেখা, অ্যাপের নাম ও বাটন লেবেল পড়া হয়। ব্যাংকিং/ওয়ালেট অ্যাপ এবং পাসওয়ার্ড, OTP বা কার্ড তথ্য গোপন/ব্লক করা হয় এবং কোনো স্ক্রিনশট বা স্ক্রিনের লেখা স্থায়ীভাবে সেভ করা হয় না।"

    fun evaluateAndSanitize(
        consentGranted: Boolean,
        accessibilityAvailable: Boolean,
        sessionActive: Boolean,
        packageName: String?,
        appName: String?,
        title: String?,
        items: List<ScreenUiItemSummary>,
        rawFormattedElements: String?,
        captureFailed: Boolean = false
    ): ScreenUnderstandingResult {
        if (!consentGranted) {
            return ScreenUnderstandingResult.Unavailable(
                error = "screen_understanding_disabled",
                hint = "Screen Understanding is turned off or revoked. Enable it in Settings → Screen Understanding first."
            )
        }
        if (!accessibilityAvailable) {
            return ScreenUnderstandingResult.Unavailable(
                error = "accessibility_unavailable",
                hint = "Android Accessibility permission is unavailable or revoked. Enable Apon AI in Accessibility settings to read the screen."
            )
        }
        if (!sessionActive) {
            return ScreenUnderstandingResult.Unavailable(
                error = "screen_session_inactive",
                hint = "Screen Understanding stopped because the voice/chat reading session ended."
            )
        }
        if (captureFailed || (packageName.isNullOrBlank() && rawFormattedElements.isNullOrBlank())) {
            return ScreenUnderstandingResult.Unavailable(
                error = "screen_capture_failed",
                hint = "Could not inspect the current window (the app may restrict screen reading or FLAG_SECURE is active). Do not guess screen contents."
            )
        }
        if (BlockedApps.isBlockedAppOrPackage(packageName, appName)) {
            return ScreenUnderstandingResult.Blocked(
                error = "blocked_app",
                hint = "Screen reading is blocked for sensitive banking, wallet, authenticator, or password-manager apps."
            )
        }

        var redactedCount = 0
        val sanitizedLines = mutableListOf<String>()
        for (item in items) {
            val sanitizedLabel = sanitizeTextField(item.label, forcePassword = item.isPassword)
            if (sanitizedLabel != item.label) {
                redactedCount++
            }
            if (sanitizedLabel.isNotBlank()) {
                val clickHint = if (item.isClickable) " (button)" else ""
                sanitizedLines.add("[${item.number}] ${item.role}$clickHint: $sanitizedLabel")
            }
        }

        val fallbackText = if (sanitizedLines.isEmpty() && !rawFormattedElements.isNullOrBlank()) {
            rawFormattedElements.lines().joinToString("\n") { line ->
                val cleaned = sanitizeTextField(line, forcePassword = false)
                if (cleaned != line) redactedCount++
                cleaned
            }
        } else {
            sanitizedLines.joinToString("\n")
        }

        val cleanTitle = title?.let {
            val c = sanitizeTextField(it, forcePassword = false)
            if (c != it) redactedCount++
            c
        }.orEmpty()

        return ScreenUnderstandingResult.Authorized(
            appName = appName.orEmpty(),
            packageName = packageName.orEmpty(),
            title = cleanTitle,
            sanitizedSummary = fallbackText.ifBlank { "(no readable labels found on this screen)" },
            redactedCount = redactedCount,
            isVisualScreenshotAvailable = false
        )
    }

    fun sanitizeTextField(text: String, forcePassword: Boolean): String {
        if (forcePassword) return "[REDACTED_PASSWORD]"
        if (text.isBlank()) return text
        if (MemorySensitiveFilter.isSensitive(text) || CONTAINS_OTP_OR_DIGITS.containsMatchIn(text)) {
            return "[REDACTED_SENSITIVE]"
        }
        return text
    }

    fun applyFilterToToolResult(
        resultJson: JsonObject,
        consentGranted: Boolean,
        sessionActive: Boolean
    ): JsonObject {
        if (!consentGranted) {
            return JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "screen_understanding_disabled")
                addProperty(
                    "hint",
                    "Screen Understanding is disabled or revoked in Settings. Ask the user to enable Screen Understanding in Settings before reading the screen."
                )
            }
        }
        if (!sessionActive) {
            return JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "screen_session_inactive")
                addProperty("hint", "Screen reading session ended; screen access stopped immediately.")
            }
        }
        val pkg = resultJson.get("package")?.asString
        val app = resultJson.get("app")?.asString
        if (BlockedApps.isBlockedAppOrPackage(pkg, app)) {
            return JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "blocked_app")
                addProperty("hint", "Foreground app is blocked for safety.")
            }
        }
        if (resultJson.has("elements") && resultJson.get("elements").isJsonPrimitive) {
            val rawElements = resultJson.get("elements").asString
            val filtered = rawElements.lines().joinToString("\n") { line ->
                if (line.contains("password", ignoreCase = true) && !line.contains("[REDACTED")) {
                    "[password field redacted]"
                } else if (MemorySensitiveFilter.isSensitive(line) || CONTAINS_OTP_OR_DIGITS.containsMatchIn(line)) {
                    "[REDACTED_SENSITIVE]"
                } else {
                    line
                }
            }
            resultJson.addProperty("elements", filtered)
        }
        if (resultJson.has("title") && resultJson.get("title").isJsonPrimitive) {
            val cleanTitle = sanitizeTextField(resultJson.get("title").asString, forcePassword = false)
            resultJson.addProperty("title", cleanTitle)
        }
        resultJson.addProperty("may_persist_to_memory", false)
        resultJson.addProperty("visual_screenshot_attached", false)
        return resultJson
    }

    private val CONTAINS_OTP_OR_DIGITS = Regex(
        """\b(?:otp|pin|cvv|cvc|verification\s*code|passcode)\b\s*[:=\-#is]*\s*\d{3,8}""",
        RegexOption.IGNORE_CASE
    )
}

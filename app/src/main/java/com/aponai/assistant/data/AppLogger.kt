package com.aponai.assistant.data

import com.aponai.assistant.tools.BlockedApps
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.ArrayDeque
import java.util.UUID

enum class LogLevel(val label: String) {
    ERROR("error"),
    WARN("warn"),
    INFO("info"),
    DEBUG("debug")
}

data class AppLogEntry(
    val id: String,
    val timestampMs: Long,
    val level: LogLevel,
    val tag: String,
    val message: String
)

/**
 * Redacted, bounded local in-memory application log store for the Settings Logs Viewer.
 * Never persists to unrestricted storage and strictly scrubs keys, tokens, OTPs, and phone numbers.
 */
class LogBuffer(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val entries = ArrayDeque<AppLogEntry>(maxEntries)
    private val _logs = MutableStateFlow<List<AppLogEntry>>(emptyList())
    val logs: StateFlow<List<AppLogEntry>> = _logs.asStateFlow()

    fun log(level: LogLevel, tag: String, message: String) {
        val cleanTag = tag.trim().ifEmpty { "AponAI" }.take(24)
        val safeMsg = redact(message)
        val entry = AppLogEntry(
            id = UUID.randomUUID().toString(),
            timestampMs = clock(),
            level = level,
            tag = cleanTag,
            message = safeMsg
        )
        synchronized(entries) {
            if (entries.size >= maxEntries) {
                entries.removeLast()
            }
            entries.addFirst(entry) // newest first
            _logs.value = entries.toList()
        }
    }

    fun snapshot(levelFilter: LogLevel? = null): List<AppLogEntry> {
        synchronized(entries) {
            return if (levelFilter == null) {
                entries.toList()
            } else {
                entries.filter { it.level == levelFilter }
            }
        }
    }

    fun groupedCounts(): Map<LogLevel, Int> {
        synchronized(entries) {
            return LogLevel.entries.associateWith { lvl -> entries.count { it.level == lvl } }
        }
    }

    fun clear(confirmed: Boolean): Boolean {
        if (!confirmed) return false
        synchronized(entries) {
            entries.clear()
            _logs.value = emptyList()
        }
        return true
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 200

        private val SECRET_PATTERNS = listOf(
            Regex("""AIza[0-9A-Za-z_\-]{12,}"""),
            Regex("""\bsk-[A-Za-z0-9_\-]{12,}\b"""),
            Regex("""\bgh[pousr]_[A-Za-z0-9]{16,}\b"""),
            Regex("""\bBearer\s+[A-Za-z0-9\-._~+/]+=*\b""", RegexOption.IGNORE_CASE),
            Regex("""\beyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\b"""),
            Regex("""([?&]key=)[^&\s]+""", RegexOption.IGNORE_CASE),
            Regex("""\b(password|passcode|pin|otp|cvv|cvc|api[_ ]?key|token)\s*[:=]\s*\S+""", RegexOption.IGNORE_CASE)
        )

        private val PHONE_LIKE_PATTERN = Regex("""(?<![\d.])(?:\+?\d[\d\s\-()]{6,}\d)(?![\d.])""")

        fun redact(raw: String): String {
            var out = raw.replace('\n', ' ').replace('\r', ' ').trim()
            if (out.isEmpty()) return ""

            for (regex in SECRET_PATTERNS) {
                out = out.replace(regex) { match ->
                    if (match.groupValues.size > 1 && match.value.lowercase().contains("key=")) {
                        "${match.groupValues[1]}[REDACTED]"
                    } else {
                        "[REDACTED]"
                    }
                }
            }

            if (BlockedApps.containsLuhnCardNumber(out)) {
                out = out.replace(Regex("""(?:\d[\d\s-]{11,}\d)"""), "[REDACTED_CARD]")
            }

            out = out.replace(PHONE_LIKE_PATTERN) { match ->
                val digits = match.value.filter { it.isDigit() }
                if (digits.length >= 7) {
                    "***${digits.takeLast(4)}"
                } else {
                    match.value
                }
            }

            return out.take(280)
        }
    }
}

object AppLogger {
    private val defaultBuffer = LogBuffer()

    val logs: StateFlow<List<AppLogEntry>>
        get() = defaultBuffer.logs

    fun d(tag: String, message: String) = defaultBuffer.log(LogLevel.DEBUG, tag, message)
    fun i(tag: String, message: String) = defaultBuffer.log(LogLevel.INFO, tag, message)
    fun w(tag: String, message: String) = defaultBuffer.log(LogLevel.WARN, tag, message)
    fun e(tag: String, message: String) = defaultBuffer.log(LogLevel.ERROR, tag, message)

    fun snapshot(levelFilter: LogLevel? = null): List<AppLogEntry> = defaultBuffer.snapshot(levelFilter)
    fun groupedCounts(): Map<LogLevel, Int> = defaultBuffer.groupedCounts()
    fun clear(confirmed: Boolean): Boolean = defaultBuffer.clear(confirmed)
}

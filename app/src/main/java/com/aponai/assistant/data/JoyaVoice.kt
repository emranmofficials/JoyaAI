package com.aponai.assistant.data

/**
 * Supported Gemini Live prebuilt voices.
 */
enum class JoyaVoice(
    val apiName: String,
    val isFemale: Boolean
) {
    AOEDE("Aoede", true),
    CHARON("Charon", false),
    KORE("Kore", true),
    FENRIR("Fenrir", false),
    PUCK("Puck", false),
    LEDA("Leda", true),
    ORUS("Orus", false),
    ZEPHYR("Zephyr", true);

    val displayName: String
        get() = apiName.lowercase()

    companion object {
        val DEFAULT = KORE

        fun findByName(name: String?): JoyaVoice? {
            if (name.isNullOrBlank()) return null
            val trimmed = name.trim()
            return entries.firstOrNull { it.apiName.equals(trimmed, ignoreCase = true) }
        }
    }
}

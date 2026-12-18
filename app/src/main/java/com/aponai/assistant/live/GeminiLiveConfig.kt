package com.aponai.assistant.live

/**
 * Central Gemini Live constants.
 */
object GeminiLiveConfig {
    const val MODEL_ID = "models/gemini-4-live"
    const val WS_BASE_URL =
        "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"

    const val TEST_TIMEOUT_MS = 9_000L
    const val INACTIVITY_TIMEOUT_MS = 25_000L
    const val MAX_RECONNECT_RETRIES = 2

    fun endpointUrl(apiKey: String): String = "$WS_BASE_URL?key=${apiKey.trim()}"
}

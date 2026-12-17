package com.joyaai.assistant.ui.orb

/**
 * Visual states of the monochrome 3D Fibonacci orb.
 */
enum class OrbState(val statusText: String) {
    STANDBY("ready"),
    CONNECTING("connecting..."),
    LISTENING("listening..."),
    THINKING("thinking..."),
    SPEAKING("speaking..."),
    MUTED("muted"),
    SLEEPING("sleeping"),
    DISCONNECTED("disconnected"),
    ERROR("error")
}

/**
 * Truthful Gemini Live WebSocket lifecycle state surfaced in the HUD.
 */
enum class GeminiConnectionState(val statusText: String) {
    DISCONNECTED("disconnected"),
    CONNECTING("connecting..."),
    CONNECTED("connected"),
    ERROR("connection error")
}

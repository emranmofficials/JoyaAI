package com.joyaai.assistant.ui.navigation

/**
 * Five-tab root navigation destinations: Chat -> Camera -> Microphone (center) -> Browser -> Settings.
 */
enum class NavigationDestination(val label: String) {
    CHAT("chat"),
    CAMERA("camera"),
    MICROPHONE("microphone"),
    BROWSER("browser"),
    SETTINGS("settings")
}

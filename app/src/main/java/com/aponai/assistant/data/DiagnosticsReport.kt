package com.aponai.assistant.data

enum class ReadinessSeverity {
    REQUIRED,
    RECOMMENDED
}

data class ReadinessProblem(
    val id: String,
    val title: String,
    val detail: String,
    val severity: ReadinessSeverity
)

data class ReadinessCheckSnapshot(
    val hasApiKey: Boolean,
    val micPermissionGranted: Boolean,
    val contactsPermissionGranted: Boolean,
    val notificationsPermissionGranted: Boolean,
    val accessibilitySettingEnabled: Boolean,
    val accessibilityLiveConnected: Boolean,
    val screenUnderstandingEnabled: Boolean,
    val wakeWordEnabled: Boolean,
    val wakeWordRunning: Boolean,
    val problems: List<ReadinessProblem>
) {
    val isReadyForVoice: Boolean get() = hasApiKey && micPermissionGranted
    val isReadyForAppControl: Boolean get() = accessibilitySettingEnabled && accessibilityLiveConnected && screenUnderstandingEnabled
}

data class DiagnosticReportFacts(
    val appVersion: String,
    val versionCode: Long,
    val androidSdk: Int,
    val deviceModel: String,
    val language: String,
    val personalityMode: String,
    val voiceName: String,
    val wakeWordEnabled: Boolean,
    val screenUnderstandingEnabled: Boolean,
    val memoryEnabled: Boolean,
    val appNotesCount: Int,
    val readiness: ReadinessCheckSnapshot
)

/**
 * Pure Readiness Checker & Sanitized Diagnostic Report builder (adapted from Freefall
 * InputReadiness + DiagnosticReport): verifies actual runtime permissions/connections and
 * builds a privacy-safe diagnostic summary with zero API keys, memories, or screen text.
 */
object DiagnosticsReport {

    fun evaluateReadiness(
        hasApiKey: Boolean,
        micPermissionGranted: Boolean,
        contactsPermissionGranted: Boolean,
        notificationsPermissionGranted: Boolean,
        accessibilitySettingEnabled: Boolean,
        accessibilityLiveConnected: Boolean,
        screenUnderstandingEnabled: Boolean,
        wakeWordEnabled: Boolean,
        wakeWordRunning: Boolean
    ): ReadinessCheckSnapshot {
        val problems = mutableListOf<ReadinessProblem>()

        if (!hasApiKey) {
            problems.add(
                ReadinessProblem(
                    id = "api_key_missing",
                    title = "Gemini API Key missing",
                    detail = "Add a Gemini API key in Settings → API Key to talk or chat with Apon AI.",
                    severity = ReadinessSeverity.REQUIRED
                )
            )
        }
        if (!micPermissionGranted) {
            problems.add(
                ReadinessProblem(
                    id = "mic_permission_missing",
                    title = "Microphone permission not granted",
                    detail = "Allow Microphone access so Gemini Live voice and wake word can listen.",
                    severity = ReadinessSeverity.REQUIRED
                )
            )
        }
        if (!accessibilitySettingEnabled) {
            problems.add(
                ReadinessProblem(
                    id = "accessibility_disabled",
                    title = "Phone Control Accessibility off",
                    detail = "Enable Apon AI in Android Accessibility Settings to open, read, tap, or type inside apps.",
                    severity = ReadinessSeverity.RECOMMENDED
                )
            )
        } else if (!accessibilityLiveConnected) {
            problems.add(
                ReadinessProblem(
                    id = "accessibility_not_bound",
                    title = "Accessibility enabled but service inactive",
                    detail = "Toggle Apon AI off and back on in Android Accessibility Settings to rebind the service.",
                    severity = ReadinessSeverity.RECOMMENDED
                )
            )
        }
        if (!screenUnderstandingEnabled) {
            problems.add(
                ReadinessProblem(
                    id = "screen_understanding_off",
                    title = "Screen Understanding off",
                    detail = "Enable Screen Understanding in Settings so the assistant can inspect buttons and text on screen.",
                    severity = ReadinessSeverity.RECOMMENDED
                )
            )
        }
        if (wakeWordEnabled && micPermissionGranted && !wakeWordRunning) {
            problems.add(
                ReadinessProblem(
                    id = "wake_listener_idle",
                    title = "Wake listener not active",
                    detail = "Wake listener pauses during live voice calls or awaits mic release; toggle Wake Word if stuck.",
                    severity = ReadinessSeverity.RECOMMENDED
                )
            )
        }
        if (!contactsPermissionGranted) {
            problems.add(
                ReadinessProblem(
                    id = "contacts_permission_missing",
                    title = "Contacts permission not granted",
                    detail = "Grant Contacts permission for WhatsApp and Call contact resolution.",
                    severity = ReadinessSeverity.RECOMMENDED
                )
            )
        }
        if (!notificationsPermissionGranted) {
            problems.add(
                ReadinessProblem(
                    id = "notifications_permission_missing",
                    title = "Notifications permission off",
                    detail = "Allow notifications so the foreground voice service stays active reliably.",
                    severity = ReadinessSeverity.RECOMMENDED
                )
            )
        }

        return ReadinessCheckSnapshot(
            hasApiKey = hasApiKey,
            micPermissionGranted = micPermissionGranted,
            contactsPermissionGranted = contactsPermissionGranted,
            notificationsPermissionGranted = notificationsPermissionGranted,
            accessibilitySettingEnabled = accessibilitySettingEnabled,
            accessibilityLiveConnected = accessibilityLiveConnected,
            screenUnderstandingEnabled = screenUnderstandingEnabled,
            wakeWordEnabled = wakeWordEnabled,
            wakeWordRunning = wakeWordRunning,
            problems = problems
        )
    }

    fun sanitizeLogLineForReport(line: String): String {
        val redacted = LogBuffer.redact(line)
        // Strip quoted user/screen fragments before exporting diagnostics
        return QUOTED_TEXT.replace(redacted, "\"[REDACTED_TEXT]\"").take(220)
    }

    fun buildSanitizedDiagnosticReport(
        facts: DiagnosticReportFacts,
        logs: List<AppLogEntry>
    ): String {
        val errorOrWarn = logs
            .filter { it.level == LogLevel.ERROR || it.level == LogLevel.WARN }
            .take(15)
        val omittedCount = (logs.size - errorOrWarn.size).coerceAtLeast(0)

        return buildString {
            appendLine("=== Apon AI Diagnostic Report (Sanitized) ===")
            appendLine("App: ${facts.appVersion} (code ${facts.versionCode})")
            appendLine("Device: ${facts.deviceModel} (Android API ${facts.androidSdk})")
            appendLine("Language: ${facts.language} | Personality: ${facts.personalityMode} | Voice: ${facts.voiceName}")
            appendLine(
                "Flags: apiKey=${facts.readiness.hasApiKey}, mic=${facts.readiness.micPermissionGranted}, " +
                    "accSetting=${facts.readiness.accessibilitySettingEnabled}, accLive=${facts.readiness.accessibilityLiveConnected}, " +
                    "screen=${facts.screenUnderstandingEnabled}, wake=${facts.wakeWordEnabled} (running=${facts.readiness.wakeWordRunning}), " +
                    "memory=${facts.memoryEnabled}, appNotes=${facts.appNotesCount}"
            )
            appendLine(
                "Readiness problems (${facts.readiness.problems.size}): " +
                    if (facts.readiness.problems.isEmpty()) "none" else facts.readiness.problems.joinToString(", ") { it.id }
            )
            appendLine("Recent WARN/ERROR logs (${errorOrWarn.size}; $omittedCount info/debug omitted):")
            if (errorOrWarn.isEmpty()) {
                appendLine("  (none)")
            } else {
                for (entry in errorOrWarn) {
                    appendLine("  [${entry.level.label}] ${entry.tag}: ${sanitizeLogLineForReport(entry.message)}")
                }
            }
            appendLine("=== No API keys, memories, chat text, or screen contents included ===")
        }.trimEnd()
    }

    private val QUOTED_TEXT = Regex(""""[^"]{1,160}"""")
}

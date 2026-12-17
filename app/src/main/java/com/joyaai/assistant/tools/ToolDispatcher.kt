package com.joyaai.assistant.tools

import android.content.Context
import com.google.gson.JsonObject
import com.joyaai.assistant.browser.InAppBrowserBridge
import com.joyaai.assistant.browser.InAppBrowserPolicy
import com.joyaai.assistant.chat.data.TaskStatus
import com.joyaai.assistant.chat.domain.ConversationEvent
import com.joyaai.assistant.data.AppLogger
import com.joyaai.assistant.data.AppNotesStore
import com.joyaai.assistant.data.JoyaPreferences
import com.joyaai.assistant.data.JoyaVoice
import com.joyaai.assistant.data.MemoryConfirmationGate
import com.joyaai.assistant.data.MemoryOpResult
import com.joyaai.assistant.data.MemoryStore
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

data class ToolAuditEntry(
    val timestampMs: Long,
    val tool: String,
    val ok: Boolean
)

/**
 * Dispatches all 27 Gemini Live tool calls while enforcing safety rules:
 * blocked apps/text, risky action confirmation, 25-step budget, 3-repeat stuck detection,
 * 5-second timeout, Stop cancellation flag, and a 50-entry in-memory audit ring buffer.
 */
class ToolDispatcher(
    context: Context,
    private val preferences: JoyaPreferences,
    private val onTaskStateChanged: (active: Boolean) -> Unit,
    private val onVoiceSwitchRequested: (JoyaVoice) -> Unit,
    private val onTaskEvent: (ConversationEvent.TaskEvent) -> Unit = {},
    private val memoryStore: MemoryStore? = null,
    private val confirmationGate: MemoryConfirmationGate? = null,
    private val onScreenReadingChanged: (Boolean) -> Unit = {},
    private val appNotesStore: AppNotesStore? = null,
    private val terminalBackend: TerminalBackend? = null,
    private val onCameraDirective: (String) -> Unit = {},
    private val browserBridge: InAppBrowserBridge? = null
) {
    private val inspector = ScreenInspector(context.applicationContext)
    private val screenTools = ScreenTools(inspector)
    private val directTools = DirectTools(context.applicationContext, inspector, memoryStore)
    private val resolvedTerminal by lazy {
        terminalBackend ?: TerminalBackend(
            homeDir = File(context.applicationContext.filesDir, "workspace"),
            tempDir = context.applicationContext.cacheDir
        )
    }

    private val cancelled = AtomicBoolean(false)
    private val auditLog = ArrayDeque<ToolAuditEntry>(MAX_AUDIT_ENTRIES)
    private val executedCallResults = ConcurrentHashMap<String, JsonObject>()
    private val inFlightCallIds = ConcurrentHashMap.newKeySet<String>()

    private var stepCount = 0
    private var lastActionSignature = ""
    private var repeatCount = 0

    fun resetSession() {
        cancelled.set(false)
        stepCount = 0
        lastActionSignature = ""
        repeatCount = 0
        executedCallResults.clear()
        inFlightCallIds.clear()
        onTaskStateChanged(false)
    }

    fun cancelActiveTask() {
        cancelled.set(true)
        onTaskStateChanged(false)
    }

    fun clearCancellation() {
        cancelled.set(false)
    }

    fun getAuditSnapshot(): List<ToolAuditEntry> = synchronized(auditLog) { auditLog.toList() }

    suspend fun dispatch(name: String, args: JsonObject, callId: String = ""): JsonObject {
        if (callId.isNotEmpty()) {
            executedCallResults[callId]?.let { return it }
            if (!inFlightCallIds.add(callId)) {
                return err("duplicate_call", "Tool call $callId is already running.")
            }
        }

        val taskId = callId.ifEmpty { UUID.randomUUID().toString() }
        val desc = describeToolTask(name, args)

        try {
            if (cancelled.get()) {
                onTaskEvent(
                    ConversationEvent.TaskEvent(
                        taskId = taskId,
                        toolName = name,
                        description = desc,
                        status = TaskStatus.CANCELLED,
                        detail = "cancelled by user"
                    )
                )
                return err("cancelled", "User cancelled the task.").also { recordAudit(name, false) }
            }

            if (name != "task_done" && name != "set_voice") {
                stepCount++
                if (stepCount > MAX_STEPS) {
                    onTaskStateChanged(false)
                    onTaskEvent(
                        ConversationEvent.TaskEvent(
                            taskId = taskId,
                            toolName = name,
                            description = desc,
                            status = TaskStatus.FAILED,
                            detail = "reached 25-step limit"
                        )
                    )
                    return err(
                        "step_limit",
                        "Reached the 25-step limit. Stop and explain what blocked you."
                    ).also { recordAudit(name, false) }
                }
            }

            val actionSig = "$name:${normalizeSignatureArgs(name, args)}"
            if (actionSig == lastActionSignature && name != "wait") {
                repeatCount++
                if (repeatCount >= 3) {
                    onTaskEvent(
                        ConversationEvent.TaskEvent(
                            taskId = taskId,
                            toolName = name,
                            description = desc,
                            status = TaskStatus.FAILED,
                            detail = "repeated 3 times without progress"
                        )
                    )
                    return err(
                        "stuck",
                        "Same action repeated 3 times. Try another approach or ask the user."
                    ).also { recordAudit(name, false) }
                }
            } else {
                lastActionSignature = actionSig
                repeatCount = 1
            }

            if (name in PHONE_TASK_TOOLS) {
                onTaskStateChanged(true)
            }

            if (name != "inspect_screen" && name != "wait") {
                onTaskEvent(
                    ConversationEvent.TaskEvent(
                        taskId = taskId,
                        toolName = name,
                        description = desc,
                        status = TaskStatus.STARTED
                    )
                )
            }

            val timeoutMs = when (name) {
                "whatsapp_message" -> WHATSAPP_TOOL_TIMEOUT_MS
                "run_terminal" -> TERMINAL_TOOL_TIMEOUT_MS
                "in_app_browser" -> BROWSER_TOOL_TIMEOUT_MS
                else -> TOOL_TIMEOUT_MS
            }
            val result = withTimeoutOrNull(timeoutMs) {
                executeTool(name, args)
            } ?: err("timeout", "Tool $name timed out after ${timeoutMs / 1000} seconds.")

            val ok = result.get("ok")?.asBoolean ?: false
            if (name == "scroll" && ok && result.get("screen_changed")?.asBoolean == true) {
                // Legitimate continuous scrolling that keeps advancing the screen is not stuck.
                repeatCount = 0
            }
            if (callId.isNotEmpty() && ok) {
                executedCallResults[callId] = result
            }
            recordAudit(name, ok)

            if (name != "inspect_screen" && name != "wait") {
                val status = when {
                    cancelled.get() -> TaskStatus.CANCELLED
                    ok -> TaskStatus.COMPLETED
                    else -> TaskStatus.FAILED
                }
                val detail = result.strOrNull("message")
                    ?: result.strOrNull("summary")
                    ?: result.strOrNull("voice")?.let { "switched to $it" }
                    ?: result.strOrNull("hint")
                    ?: result.strOrNull("error")
                onTaskEvent(
                    ConversationEvent.TaskEvent(
                        taskId = taskId,
                        toolName = name,
                        description = desc,
                        status = status,
                        detail = detail
                    )
                )
            }
            return result
        } finally {
            if (callId.isNotEmpty()) {
                inFlightCallIds.remove(callId)
            }
        }
    }

    private fun describeToolTask(name: String, args: JsonObject): String {
        return when (name) {
            "open_app" -> "Opening ${args.str("app_name", "app")}"
            "open_url" -> "Opening link"
            "get_time" -> "Checking current time"
            "get_battery" -> "Checking battery status"
            "media_control" -> "Media: ${args.str("action", "control")}"
            "set_volume" -> "Adjusting volume"
            "set_flashlight" -> {
                val on = args.get("on")?.let {
                    if (it.isJsonPrimitive && it.asJsonPrimitive.isBoolean) it.asBoolean else null
                }
                when (on) {
                    true -> "Turning flashlight on"
                    false -> "Turning flashlight off"
                    null -> "Updating flashlight"
                }
            }
            "set_alarm" -> "Setting alarm %02d:%02d".format(
                args.int("hour", 0).coerceIn(0, 23),
                args.int("minute", 0).coerceIn(0, 59)
            )
            "set_timer" -> "Setting timer (${args.int("seconds", 0)}s)"
            "call_contact" -> "Calling ${args.str("name", "contact")}"
            "whatsapp_message" -> "Preparing WhatsApp message"
            "youtube_search" -> "Searching YouTube"
            "youtube_play" -> "Opening YouTube media"
            "youtube_open" -> "Opening YouTube link"
            "youtube_control" -> "YouTube playback: ${args.str("action", "control")}"
            "set_voice" -> "Switching voice to ${args.str("name")}"
            "remember_fact" -> "Saving memory"
            "recall_memory" -> "Recalling memories"
            "list_memories" -> "Listing saved memories"
            "forget_memory" -> "Updating saved memories"
            "tap" -> "Tapping \"${args.str("label", "element")}\""
            "type_text" -> "Typing into \"${args.str("label", "field")}\""
            "scroll" -> "Scrolling ${args.str("direction", "down")}"
            "press_key" -> "Pressing ${args.str("key", "key")}"
            "run_terminal" -> "Terminal: ${args.str("command", "").take(44)}"
            "joya_eyes" -> "Joya Eyes: ${args.str("action", "open")}"
            "in_app_browser" -> "Browser: ${args.str("action", "open")} ${args.str("url_or_query").take(32)}".trim()
            "schedule_reminder" -> "Reminder: ${args.str("message", "").take(36)}"
            "task_done" -> args.str("summary", "Task completed")
            else -> name.replace('_', ' ')
        }
    }

    private suspend fun executeTool(name: String, args: JsonObject): JsonObject {
        if (name in SCREEN_MUTATION_TOOLS) {
            val currentPkg = inspector.lastSnapshot?.packageName
            val currentApp = inspector.lastSnapshot?.appName
            if (BlockedApps.isBlockedAppOrPackage(currentPkg, currentApp)) {
                return err(
                    "blocked_app",
                    "Foreground app is blocked for safety. Ask the user to handle it themselves."
                )
            }
        }

        return when (name) {
            "inspect_screen" -> {
                onScreenReadingChanged(true)
                try {
                    val raw = screenTools.inspectScreen()
                    val filtered = ScreenUnderstandingPolicy.applyFilterToToolResult(
                        resultJson = raw,
                        consentGranted = preferences.isScreenUnderstandingEnabled(),
                        sessionActive = !cancelled.get()
                    )
                    if (filtered.get("ok")?.asBoolean == true) {
                        val notes = appNotesStore?.notesFor(
                            filtered.get("package")?.asString,
                            filtered.get("app")?.asString
                        ).orEmpty()
                        if (notes.isNotEmpty()) {
                            filtered.addProperty("app_note", notes.joinToString("; "))
                        }
                    }
                    filtered
                } finally {
                    onScreenReadingChanged(false)
                }
            }
            "tap" -> screenTools.tap(
                number = args.int("number", -1),
                label = args.str("label"),
                mode = args.str("mode", "tap"),
                userConfirmed = args.bool("user_confirmed", false)
            )
            "type_text" -> screenTools.typeText(
                number = args.int("number", -1),
                label = args.str("label"),
                text = args.str("text"),
                submit = args.bool("submit", false),
                clearFirst = args.bool("clear_first", false)
            )
            "scroll" -> screenTools.scroll(
                direction = args.str("direction", "down"),
                amount = args.str("amount", "medium")
            )
            "press_key" -> screenTools.pressKey(args.str("key"))
            "wait" -> screenTools.waitMs(args.long("ms", 800L))
            "open_app" -> when (val parsed = DirectToolHelpers.parseRequiredNonBlankString(args, "app_name")) {
                is DirectToolHelpers.ArgParseResult.Valid -> {
                    val launched = directTools.openApp(parsed.value)
                    if (!preferences.isScreenUnderstandingEnabled()) {
                        launched.remove("elements")
                        launched.remove("title")
                    }
                    val notes = appNotesStore?.notesFor(
                        launched.get("package")?.asString,
                        launched.get("opened_app")?.asString ?: parsed.value
                    ).orEmpty()
                    if (notes.isNotEmpty()) {
                        launched.addProperty("app_note", notes.joinToString("; "))
                    }
                    launched
                }
                is DirectToolHelpers.ArgParseResult.Invalid -> err(parsed.errorCode, parsed.hint)
            }
            "open_url" -> when (val parsed = DirectToolHelpers.parseRequiredNonBlankString(args, "url")) {
                is DirectToolHelpers.ArgParseResult.Valid -> directTools.openUrl(parsed.value)
                is DirectToolHelpers.ArgParseResult.Invalid -> err(parsed.errorCode, parsed.hint)
            }
            "get_time" -> directTools.getTime()
            "get_battery" -> directTools.getBattery()
            "media_control" -> directTools.mediaControl(args.str("action"))
            "set_volume" -> when (val parsed = DirectToolHelpers.parseVolumeArgs(args)) {
                is DirectToolHelpers.ArgParseResult.Valid ->
                    directTools.setVolume(parsed.value.percent, parsed.value.direction)
                is DirectToolHelpers.ArgParseResult.Invalid -> err(parsed.errorCode, parsed.hint)
            }
            "set_flashlight" -> when (val parsed = DirectToolHelpers.parseRequiredBoolean(args, "on")) {
                is DirectToolHelpers.ArgParseResult.Valid -> directTools.setFlashlight(parsed.value)
                is DirectToolHelpers.ArgParseResult.Invalid -> err(parsed.errorCode, parsed.hint)
            }
            "set_alarm" -> directTools.setAlarm(
                hour = args.int("hour", -1),
                minute = args.int("minute", -1),
                label = args.strOrNull("label")
            )
            "set_timer" -> directTools.setTimer(
                seconds = args.int("seconds", -1),
                label = args.strOrNull("label")
            )
            "call_contact" -> directTools.callContact(
                name = args.str("name"),
                userConfirmed = args.bool("user_confirmed", false)
            )
            "whatsapp_message" -> {
                val recipient = when (val parsed = DirectToolHelpers.parseRequiredNonBlankString(args, "recipient")) {
                    is DirectToolHelpers.ArgParseResult.Valid -> parsed.value
                    is DirectToolHelpers.ArgParseResult.Invalid -> return err(parsed.errorCode, parsed.hint)
                }
                val message = when (val parsed = DirectToolHelpers.parseRequiredNonBlankString(args, "message")) {
                    is DirectToolHelpers.ArgParseResult.Valid -> parsed.value
                    is DirectToolHelpers.ArgParseResult.Invalid -> return err(parsed.errorCode, parsed.hint)
                }
                directTools.whatsappMessage(
                    recipient = recipient,
                    message = message,
                    userConfirmed = args.bool("user_confirmed", false),
                    phoneLast4 = args.strOrNull("phone_last4")
                )
            }
            "youtube_search" -> when (val parsed = DirectToolHelpers.parseRequiredNonBlankString(args, "query")) {
                is DirectToolHelpers.ArgParseResult.Valid -> directTools.youtubeSearch(
                    query = parsed.value,
                    contentType = args.strOrNull("content_type"),
                    preferredApp = args.strOrNull("preferred_app")
                )
                is DirectToolHelpers.ArgParseResult.Invalid -> err(parsed.errorCode, parsed.hint)
            }
            "youtube_play" -> when (val parsed = DirectToolHelpers.parseRequiredNonBlankString(args, "query")) {
                is DirectToolHelpers.ArgParseResult.Valid -> directTools.youtubePlay(
                    query = parsed.value,
                    contentType = args.strOrNull("content_type"),
                    preferredApp = args.strOrNull("preferred_app")
                )
                is DirectToolHelpers.ArgParseResult.Invalid -> err(parsed.errorCode, parsed.hint)
            }
            "youtube_open" -> when (val parsed = DirectToolHelpers.parseRequiredNonBlankString(args, "url")) {
                is DirectToolHelpers.ArgParseResult.Valid -> directTools.youtubeOpen(
                    url = parsed.value,
                    preferredApp = args.strOrNull("preferred_app")
                )
                is DirectToolHelpers.ArgParseResult.Invalid -> err(parsed.errorCode, parsed.hint)
            }
            "youtube_control" -> when (val parsed = DirectToolHelpers.parseRequiredNonBlankString(args, "action")) {
                is DirectToolHelpers.ArgParseResult.Valid -> directTools.youtubeControl(parsed.value)
                is DirectToolHelpers.ArgParseResult.Invalid -> err(parsed.errorCode, parsed.hint)
            }
            "set_voice" -> handleSetVoice(args.str("name"))
            "remember_fact" -> when (val parsed = DirectToolHelpers.parseRequiredNonBlankString(args, "fact")) {
                is DirectToolHelpers.ArgParseResult.Valid -> directTools.rememberFact(
                    fact = parsed.value,
                    category = args.strOrNull("category"),
                    memoryId = args.strOrNull("memory_id")
                )
                is DirectToolHelpers.ArgParseResult.Invalid -> err(parsed.errorCode, parsed.hint)
            }
            "recall_memory" -> when (val parsed = DirectToolHelpers.parseRequiredNonBlankString(args, "query")) {
                is DirectToolHelpers.ArgParseResult.Valid -> {
                    val limit = parseOptionalPositiveInt(args, "limit", 5)
                        ?: return err("invalid_arguments", "Argument 'limit' must be a positive integer.")
                    directTools.recallMemory(
                        query = parsed.value,
                        category = args.strOrNull("category"),
                        limit = limit
                    )
                }
                is DirectToolHelpers.ArgParseResult.Invalid -> err(parsed.errorCode, parsed.hint)
            }
            "list_memories" -> {
                val limit = parseOptionalPositiveInt(args, "limit", MemoryStore.MAX_ENTRIES)
                    ?: return err("invalid_arguments", "Argument 'limit' must be a positive integer.")
                directTools.listMemories(
                    category = args.strOrNull("category"),
                    limit = limit
                )
            }
            "forget_memory" -> {
                val memoryId = args.strOrNull("memory_id")?.trim()?.takeIf { it.isNotEmpty() }
                val query = args.strOrNull("query")?.trim()?.takeIf { it.isNotEmpty() }
                if (memoryId == null && query == null) {
                    err("invalid_arguments", "Provide 'memory_id' or 'query' to forget a memory.")
                } else if (confirmationGate != null && memoryStore != null) {
                    when (val lookup = memoryStore.findSingleMatch(memoryId, query)) {
                        is MemoryOpResult.NeedsConfirmation -> {
                            val target = lookup.entry
                            // Do NOT trust untrusted Gemini user_confirmed=true unless verified locally by gate
                            if (args.bool("user_confirmed", false) && confirmationGate.consumeConfirmedDelete(target.id)) {
                                directTools.forgetMemory(memoryId = target.id, query = null, userConfirmed = true)
                            } else {
                                confirmationGate.stageDeleteChallenge(target.id)
                                err(
                                    "confirmation_required",
                                    "Ask the user to explicitly confirm deleting memory '${target.id}' (${target.fact}). Local one-time verification is required."
                                )
                            }
                        }
                        is MemoryOpResult.Ambiguous -> err(
                            "ambiguous_memory",
                            "Multiple memories matched. Ask which specific memory_id to forget."
                        )
                        is MemoryOpResult.Error -> err(lookup.code, lookup.hint)
                        else -> err("memory_error", "Unable to resolve memory for deletion.")
                    }
                } else {
                    directTools.forgetMemory(
                        memoryId = memoryId,
                        query = query,
                        userConfirmed = false
                    )
                }
            }
            "run_terminal" -> when (val parsed = DirectToolHelpers.parseRequiredNonBlankString(args, "command")) {
                is DirectToolHelpers.ArgParseResult.Valid -> {
                    val timeoutSec = parseOptionalPositiveInt(args, "timeout_sec", TerminalBackend.DEFAULT_TIMEOUT_SEC)
                        ?: return err("invalid_arguments", "Argument 'timeout_sec' must be a positive integer.")
                    resolvedTerminal.execute(parsed.value, timeoutSec).toToolJson()
                }
                is DirectToolHelpers.ArgParseResult.Invalid -> err(parsed.errorCode, parsed.hint)
            }
            "joya_eyes" -> when (val parsed = DirectToolHelpers.parseRequiredNonBlankString(args, "action")) {
                is DirectToolHelpers.ArgParseResult.Valid -> {
                    val action = com.joyaai.assistant.camera.CameraFramePolicy.normalizeToolAction(parsed.value)
                    if (action == null) {
                        err(
                            "invalid_arguments",
                            "Unsupported action '${parsed.value}'. Use: open, start_live, stop_live, flip, flash_on, flash_off, or close."
                        )
                    } else {
                        onCameraDirective(action)
                        JsonObject().apply {
                            addProperty("ok", true)
                            addProperty("action", action)
                            addProperty("message", "Joya Eyes camera command '$action' dispatched.")
                        }
                    }
                }
                is DirectToolHelpers.ArgParseResult.Invalid -> err(parsed.errorCode, parsed.hint)
            }
            "in_app_browser" -> when (val parsed = DirectToolHelpers.parseRequiredNonBlankString(args, "action")) {
                is DirectToolHelpers.ArgParseResult.Valid -> {
                    val action = InAppBrowserPolicy.normalizeAction(parsed.value)
                    if (action == null) {
                        err(
                            "invalid_arguments",
                            "Unsupported browser action '${parsed.value}'. Use: open, search, read_page, back, reload, scroll_down, or scroll_up."
                        )
                    } else {
                        val bridge = browserBridge
                            ?: return err("browser_unavailable", "Joya's in-app browser bridge is unavailable in this context.")
                        bridge.executeAiCommand(
                            action = action,
                            urlOrQuery = args.strOrNull("url_or_query"),
                            showUi = args.bool("show_ui", true)
                        )
                    }
                }
                is DirectToolHelpers.ArgParseResult.Invalid -> err(parsed.errorCode, parsed.hint)
            }
            "schedule_reminder" -> {
                val secs = resolveReminderDelaySeconds(args)
                directTools.scheduleReminder(args.strOrNull("message"), secs)
            }
            "task_done" -> {
                stepCount = 0
                onTaskStateChanged(false)
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("summary", args.str("summary"))
                }
            }
            else -> err("unknown_tool", "Unknown tool: $name")
        }
    }

    private fun handleSetVoice(voiceName: String): JsonObject {
        val voice = JoyaVoice.findByName(voiceName)
            ?: return err(
                "invalid_voice",
                "Available voices: ${JoyaVoice.entries.joinToString { it.apiName }}."
            )
        preferences.setVoice(voice)
        onVoiceSwitchRequested(voice)
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("voice", voice.apiName)
        }
    }

    private fun normalizeSignatureArgs(name: String, args: JsonObject): String {
        // Never keep raw typed text, memory facts, WhatsApp data, or raw YouTube search queries in stuck-detector keys
        return when (name) {
            "type_text" -> "n=${args.int("number", -1)},len=${args.str("text").length}"
            "remember_fact" -> "id=${args.str("memory_id")},len=${args.str("fact").length}"
            "whatsapp_message" -> "confirmed=${args.bool("user_confirmed", false)},mlen=${args.str("message").length},rlen=${args.str("recipient").length}"
            "youtube_search", "youtube_play" -> "qlen=${args.str("query").length},app=${args.str("preferred_app")},type=${args.str("content_type")}"
            "youtube_open" -> "ulen=${args.str("url").length},app=${args.str("preferred_app")}"
            "run_terminal" -> "cmd=${args.str("command").hashCode()},len=${args.str("command").length}"
            else -> args.toString()
        }
    }

    private fun parseOptionalPositiveInt(args: JsonObject, key: String, default: Int): Int? {
        if (!args.has(key) || args.get(key).isJsonNull) return default
        val el = args.get(key)
        if (!el.isJsonPrimitive || !el.asJsonPrimitive.isNumber) return null
        val parsed = runCatching { el.asBigDecimal.intValueExact() }.getOrNull() ?: return null
        return if (parsed > 0) parsed else null
    }

    private fun resolveReminderDelaySeconds(args: JsonObject): Long? {
        if (args.has("delay_seconds") && !args.get("delay_seconds").isJsonNull) {
            val sec = runCatching { args.get("delay_seconds").asLong }.getOrNull()
            if (sec != null) return sec
        }
        if (args.has("delay_minutes") && !args.get("delay_minutes").isJsonNull) {
            val mins = runCatching { args.get("delay_minutes").asDouble }.getOrNull()
            if (mins != null) return (mins * 60.0).toLong()
        }
        return null
    }

    private fun recordAudit(tool: String, ok: Boolean) {
        synchronized(auditLog) {
            if (auditLog.size >= MAX_AUDIT_ENTRIES) {
                auditLog.removeFirst()
            }
            auditLog.addLast(ToolAuditEntry(System.currentTimeMillis(), tool, ok))
        }
        AppLogger.d("Tools", "Tool $tool -> ${if (ok) "ok" else "failed"}")
    }

    private fun JsonObject.str(key: String, default: String = ""): String {
        val el = get(key) ?: return default
        return if (el.isJsonNull) default else el.asString
    }

    private fun JsonObject.strOrNull(key: String): String? {
        val el = get(key) ?: return null
        return if (el.isJsonNull) null else el.asString
    }

    private fun JsonObject.int(key: String, default: Int): Int {
        val el = get(key) ?: return default
        return if (el.isJsonNull) default else runCatching { el.asInt }.getOrDefault(default)
    }

    private fun JsonObject.long(key: String, default: Long): Long {
        val el = get(key) ?: return default
        return if (el.isJsonNull) default else runCatching { el.asLong }.getOrDefault(default)
    }

    private fun JsonObject.bool(key: String, default: Boolean): Boolean {
        val el = get(key) ?: return default
        return if (el.isJsonNull) default else runCatching { el.asBoolean }.getOrDefault(default)
    }

    private fun err(code: String, hint: String): JsonObject = JsonObject().apply {
        addProperty("ok", false)
        addProperty("error", code)
        addProperty("hint", hint)
    }

    companion object {
        private const val MAX_STEPS = 25
        private const val TOOL_TIMEOUT_MS = 7_000L
        private const val WHATSAPP_TOOL_TIMEOUT_MS = 9_000L
        private const val BROWSER_TOOL_TIMEOUT_MS = 12_000L
        private const val TERMINAL_TOOL_TIMEOUT_MS = 16_000L
        private const val MAX_AUDIT_ENTRIES = 50
        private val SCREEN_MUTATION_TOOLS = setOf("tap", "type_text", "scroll")
        private val PHONE_TASK_TOOLS = setOf(
            "inspect_screen", "tap", "type_text", "scroll", "press_key", "wait",
            "open_app", "open_url", "call_contact", "whatsapp_message",
            "youtube_search", "youtube_play", "youtube_open"
        )
    }
}

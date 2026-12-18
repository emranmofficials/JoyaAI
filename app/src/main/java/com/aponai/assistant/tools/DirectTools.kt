package com.aponai.assistant.tools

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.view.KeyEvent
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.aponai.assistant.data.MemoryEntry
import com.aponai.assistant.data.MemoryOpResult
import com.aponai.assistant.data.MemoryStore
import com.aponai.assistant.notifications.NotificationCenterProvider
import com.aponai.assistant.notifications.NotificationPolicy
import com.aponai.assistant.notifications.ReminderScheduler
import com.aponai.assistant.notifications.ReminderValidationResult
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

/**
 * Implements direct Android tools that execute without screen tapping.
 */
class DirectTools(
    private val context: Context,
    private val inspector: ScreenInspector,
    private val memoryStore: MemoryStore? = null,
    private val whatsAppTransport: WhatsAppTransport = AndroidWhatsAppTransport(context.applicationContext),
    private val youTubeTransport: YouTubeTransport = AndroidYouTubeTransport(context.applicationContext)
) {
    private val calledNumbers = ConcurrentHashMap.newKeySet<String>()

    suspend fun openApp(appName: String): JsonObject {
        val query = appName.trim()
        if (query.isEmpty()) return err("missing_app", "Provide an app_name.")

        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(
                mainIntent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
        }
        val apps = resolveInfos.map { ri ->
            LaunchableApp(
                label = ri.loadLabel(pm)?.toString().orEmpty(),
                packageName = ri.activityInfo.packageName,
                activityName = ri.activityInfo.name
            )
        }

        val match = when (
            val resolved = DirectToolHelpers.resolveAppMatch(
                query = query,
                apps = apps,
                isBlocked = { pkg, label -> BlockedApps.isBlockedAppOrPackage(pkg, label) }
            )
        ) {
            is AppMatchResult.Launch -> resolved.app
            is AppMatchResult.Blocked ->
                return err("blocked_app", "Opening ${resolved.appLabel} is blocked for safety.")
            is AppMatchResult.Ambiguous -> {
                val names = resolved.candidates.joinToString(", ") { it.label }
                return JsonObject().apply {
                    addProperty("ok", false)
                    addProperty("error", "ambiguous_app")
                    addProperty("matches", names)
                    addProperty("hint", "Multiple apps match '$query': $names. Ask the user which one to open.")
                }
            }
            is AppMatchResult.Suggestions -> {
                val names = resolved.candidates.joinToString(", ") { it.label }
                return JsonObject().apply {
                    addProperty("ok", false)
                    addProperty("error", "app_not_found")
                    addProperty("suggestions", names)
                    addProperty("hint", "No exact match for '$query'. Did you mean: $names?")
                }
            }
            AppMatchResult.NotFound ->
                return err("app_not_found", "Could not find an installed app named $appName.")
        }

        val launch = (pm.getLaunchIntentForPackage(match.packageName) ?: if (match.activityName.isNotBlank()) {
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(ComponentName(match.packageName, match.activityName))
        } else {
            null
        })?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        } ?: return err("launch_failed", "No launcher activity for ${match.label}.")

        val launched = ActivityLauncher.launch(context, launch)
        if (launched.isFailure) {
            val exc = launched.exceptionOrNull()
            return err("launch_failed", exc?.message ?: "Could not launch ${match.label}.")
        }

        delay(450)
        var snap = inspector.captureNow()
        var waitElapsed = 450L
        while (
            waitElapsed < 1_650L &&
            (snap == null || snap.packageName.isBlank() || snap.packageName == context.packageName)
        ) {
            delay(250)
            waitElapsed += 250L
            snap = inspector.captureNow()
        }
        val settled = if (snap != null && snap.packageName.isNotBlank() && snap.packageName != context.packageName) {
            inspector.settleAndCapture(snap.signature) ?: snap
        } else {
            snap
        }
        return if (settled != null && settled.packageName.isNotBlank() && settled.packageName != context.packageName) {
            inspector.toResultJson(settled).apply {
                addProperty("opened_app", match.label)
                addProperty("message", "Opened ${match.label}.")
            }
        } else {
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("opened_app", match.label)
                addProperty("package", match.packageName)
                addProperty("message", "Opened ${match.label}.")
            }
        }
    }

    fun getTime(): JsonObject {
        return runCatching {
            DirectToolHelpers.formatTimeSnapshot(
                nowMs = System.currentTimeMillis(),
                timeZone = TimeZone.getDefault(),
                locale = Locale.getDefault()
            )
        }.getOrElse {
            err("time_unavailable", it.message ?: "Could not read device time.")
        }
    }

    fun getBattery(): JsonObject {
        return runCatching {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?: return err("battery_unavailable", "Battery status is unavailable.")
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            DirectToolHelpers.parseBatterySnapshot(level, scale, status, plugged)
        }.getOrElse {
            err("battery_unavailable", it.message ?: "Could not read battery status.")
        }
    }

    fun openUrl(url: String): JsonObject {
        val raw = url.trim()
        if (raw.isEmpty()) return err("invalid_url", "URL is empty.")
        val normalized = if (!raw.contains("://")) "https://$raw" else raw
        val parsed = runCatching { Uri.parse(normalized) }.getOrNull()
            ?: return err("invalid_url", "Malformed URL.")
        val scheme = parsed.scheme?.lowercase().orEmpty()
        if (scheme != "http" && scheme != "https") {
            return err("blocked_url", "Only http and https URLs are allowed.")
        }
        val intent = Intent(Intent.ACTION_VIEW, parsed).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return ActivityLauncher.launch(context, intent).fold(
            onSuccess = { ok("Opened $normalized") },
            onFailure = { err("open_url_failed", it.message ?: "Could not open URL.") }
        )
    }

    fun mediaControl(action: String): JsonObject {
        val keyCode = when (action.trim().lowercase()) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "toggle", "play_pause" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "next", "skip" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev", "back" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> return err("invalid_action", "Unsupported media action: $action")
        }
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return ok("Media $action sent.")
    }

    fun setVolume(percent: Int?, direction: String?): JsonObject {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val streams = listOf(
            AudioManager.STREAM_VOICE_CALL to "voice_call",
            AudioManager.STREAM_MUSIC to "music"
        )

        val dir = direction?.trim()?.lowercase()
        val adjustOp = if (percent == null) {
            when (dir) {
                "up" -> AudioManager.ADJUST_RAISE
                "down" -> AudioManager.ADJUST_LOWER
                "mute" -> AudioManager.ADJUST_MUTE
                else -> return err("invalid_volume", "Provide percent (0-100) or direction (up, down, mute).")
            }
        } else {
            null
        }

        val clampedRequest = percent?.coerceIn(0, 100)
        val streamResults = JsonArray()
        var anyApplied = false
        var anyMismatch = false
        var lastError: String? = null

        for ((streamId, streamName) in streams) {
            val minVol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { am.getStreamMinVolume(streamId) }.getOrDefault(0)
            } else {
                0
            }
            val maxVol = am.getStreamMaxVolume(streamId).coerceAtLeast(minVol)
            val targetStep = clampedRequest?.let {
                DirectToolHelpers.percentToVolumeStep(it, minVol, maxVol)
            }

            val applyResult = runCatching {
                if (targetStep != null) {
                    am.setStreamVolume(streamId, targetStep, 0)
                } else if (adjustOp != null) {
                    am.adjustStreamVolume(streamId, adjustOp, 0)
                }
            }

            val actualStep = runCatching { am.getStreamVolume(streamId) }.getOrDefault(-1)
            val actualPercent = if (actualStep >= 0) {
                DirectToolHelpers.volumeStepToPercent(actualStep, minVol, maxVol)
            } else {
                -1
            }

            val applied = applyResult.isSuccess && actualStep >= 0
            if (applied) {
                anyApplied = true
            } else {
                lastError = applyResult.exceptionOrNull()?.message ?: "restricted"
            }

            val mismatch = applied && targetStep != null && actualStep != targetStep
            if (mismatch) anyMismatch = true

            streamResults.add(JsonObject().apply {
                addProperty("stream", streamName)
                addProperty("applied", applied)
                addProperty("min", minVol)
                addProperty("max", maxVol)
                if (actualStep >= 0) {
                    addProperty("actual_step", actualStep)
                    addProperty("actual_percent", actualPercent)
                }
                if (targetStep != null) {
                    addProperty("target_step", targetStep)
                    addProperty("mismatch", mismatch)
                }
                if (!applied && lastError != null) {
                    addProperty("error", lastError)
                }
            })
        }

        if (!anyApplied) {
            return err(
                "volume_restricted",
                lastError ?: "System prevented changing volume."
            )
        }

        val musicEntry = streamResults.firstOrNull {
            it.asJsonObject.get("stream")?.asString == "music"
        }?.asJsonObject
        val voiceEntry = streamResults.firstOrNull {
            it.asJsonObject.get("stream")?.asString == "voice_call"
        }?.asJsonObject
        val musicPct = musicEntry?.get("actual_percent")?.asInt ?: -1
        val voicePct = voiceEntry?.get("actual_percent")?.asInt ?: -1

        val summary = buildString {
            if (clampedRequest != null) {
                append("Requested $clampedRequest%. ")
            } else {
                append("Volume $dir applied. ")
            }
            if (musicPct >= 0) append("Media is at $musicPct%. ")
            if (voicePct >= 0) append("Voice call is at $voicePct%.")
            if (anyMismatch) append(" Actual volume differs slightly due to device steps or limits.")
        }.trim()

        return JsonObject().apply {
            addProperty("ok", true)
            if (clampedRequest != null) addProperty("requested_percent", clampedRequest)
            if (musicPct >= 0) addProperty("actual_music_percent", musicPct)
            if (voicePct >= 0) addProperty("actual_voice_call_percent", voicePct)
            addProperty("mismatch", anyMismatch)
            add("streams", streamResults)
            addProperty("message", summary)
        }
    }

    fun setFlashlight(on: Boolean): JsonObject {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        return runCatching {
            val camId = cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBack = chars.get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
                hasFlash && isBack
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return err("no_flashlight", "No flashlight found on this device.")

            cm.setTorchMode(camId, on)
            ok(if (on) "Flashlight turned on." else "Flashlight turned off.")
        }.getOrElse {
            err("flashlight_failed", it.message ?: "Could not toggle flashlight.")
        }
    }

    fun setAlarm(hour: Int, minute: Int, label: String?): JsonObject {
        if (hour !in 0..23 || minute !in 0..59) {
            return err("invalid_time", "Hour must be 0..23 and minute 0..59.")
        }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            if (!label.isNullOrBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, label.trim())
            }
        }
        return ActivityLauncher.launch(context, intent).fold(
            onSuccess = { ok("Alarm set for %02d:%02d.".format(hour, minute)) },
            onFailure = { err("alarm_failed", "No alarm app available.") }
        )
    }

    fun setTimer(seconds: Int, label: String?): JsonObject {
        if (seconds <= 0) return err("invalid_duration", "Timer seconds must be positive.")
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            if (!label.isNullOrBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, label.trim())
            }
        }
        return ActivityLauncher.launch(context, intent).fold(
            onSuccess = { ok("Timer set for $seconds seconds.") },
            onFailure = { err("timer_failed", "No timer app available.") }
        )
    }

    fun scheduleReminder(message: String?, delaySeconds: Long?): JsonObject {
        return when (val validated = NotificationPolicy.validateReminderInput(message, delaySeconds)) {
            is ReminderValidationResult.Invalid -> err(validated.errorCode, validated.hint)
            is ReminderValidationResult.Valid -> runCatching {
                val store = NotificationCenterProvider.get(context.applicationContext)
                val scheduler = ReminderScheduler(context.applicationContext, store)
                val scheduled = scheduler.scheduleReminder(
                    message = validated.cleanMessage,
                    delaySeconds = validated.delaySeconds
                )
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("reminder_id", scheduled.id)
                    addProperty("message", "Reminder push notification scheduled in ${validated.delaySeconds} seconds.")
                    addProperty("trigger_at_ms", scheduled.triggerAtMs)
                }
            }.getOrElse { ex ->
                err("reminder_schedule_failed", ex.message ?: "Unable to schedule reminder notification.")
            }
        }
    }

    suspend fun callContact(name: String, userConfirmed: Boolean): JsonObject {
        val query = name.trim()
        if (query.isEmpty()) return err("missing_contact", "Provide a contact name or number.")

        val granted = PermissionProxyActivity.ensurePermissions(
            context,
            arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
        )
        if (!granted) {
            return err("permission_denied", "Contacts or call permission was denied.")
        }

        val resolvedNumber: String
        val resolvedName: String

        if (isPhoneNumber(query)) {
            resolvedNumber = query
            resolvedName = query
        } else {
            val matches = lookupContactNumbers(query)
            if (matches.isEmpty()) {
                return err("contact_not_found", "No contact found matching $query.")
            }
            val uniqueNames = matches.map { it.first }.distinct()
            if (uniqueNames.size > 1 && matches.none { it.first.equals(query, ignoreCase = true) }) {
                return JsonObject().apply {
                    addProperty("ok", false)
                    addProperty("error", "ambiguous_contact")
                    addProperty("matches", uniqueNames.take(5).joinToString(", "))
                    addProperty("hint", "Ask the user which contact they want to call.")
                }
            }
            val exact = matches.firstOrNull { it.first.equals(query, ignoreCase = true) } ?: matches.first()
            resolvedName = exact.first
            resolvedNumber = exact.second
        }

        val normalizedDigits = resolvedNumber.filter { it.isDigit() }
        if (normalizedDigits !in calledNumbers && !userConfirmed) {
            return JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "needs_confirmation")
                addProperty("contact", resolvedName)
                addProperty(
                    "hint",
                    "Ask the user to confirm calling $resolvedName before passing user_confirmed=true."
                )
            }
        }

        calledNumbers.add(normalizedDigits)
        val callIntent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$resolvedNumber")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return ActivityLauncher.launch(context, callIntent).fold(
            onSuccess = { ok("Calling $resolvedName.") },
            onFailure = { err("call_failed", it.message ?: "Could not place call.") }
        )
    }

    private fun lookupContactNumbers(query: String): List<Pair<String, String>> {
        val results = mutableListOf<Pair<String, String>>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("%$query%")
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            selection,
            args,
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
        )?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (cursor.moveToNext() && results.size < 10) {
                val n = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                val p = if (numIdx >= 0) cursor.getString(numIdx) else null
                if (!n.isNullOrBlank() && !p.isNullOrBlank()) {
                    results.add(n.trim() to p.trim())
                }
            }
        }
        return results
    }

    private fun isPhoneNumber(input: String): Boolean {
        val digits = input.count { it.isDigit() }
        return digits >= 3 && input.all { it.isDigit() || it in "+-() " }
    }

    suspend fun whatsappMessage(
        recipient: String,
        message: String,
        userConfirmed: Boolean,
        phoneLast4: String? = null
    ): JsonObject {
        return WhatsAppHelper.executeWhatsAppMessage(
            recipient = recipient,
            message = message,
            userConfirmed = userConfirmed,
            phoneLast4 = phoneLast4,
            transport = whatsAppTransport,
            ensureContactsPermission = {
                PermissionProxyActivity.ensurePermissions(
                    context,
                    arrayOf(Manifest.permission.READ_CONTACTS)
                )
            },
            queryContacts = { q -> queryAndroidWhatsAppContacts(context, q) }
        )
    }

    suspend fun youtubeSearch(
        query: String,
        contentType: String? = null,
        preferredApp: String? = null
    ): JsonObject {
        return YouTubeHelper.executeSearchOrPlay(
            isPlayRequest = false,
            query = query,
            contentTypeRaw = contentType,
            preferredAppRaw = preferredApp,
            transport = youTubeTransport
        )
    }

    suspend fun youtubePlay(
        query: String,
        contentType: String? = null,
        preferredApp: String? = null
    ): JsonObject {
        return YouTubeHelper.executeSearchOrPlay(
            isPlayRequest = true,
            query = query,
            contentTypeRaw = contentType,
            preferredAppRaw = preferredApp,
            transport = youTubeTransport
        )
    }

    fun youtubeOpen(url: String, preferredApp: String? = null): JsonObject {
        return YouTubeHelper.executeOpenUrl(
            rawUrl = url,
            preferredAppRaw = preferredApp,
            transport = youTubeTransport
        )
    }

    fun youtubeControl(action: String): JsonObject {
        return YouTubeHelper.executePlaybackControl(
            actionRaw = action,
            transport = youTubeTransport
        )
    }

    fun rememberFact(fact: String, category: String? = null, memoryId: String? = null): JsonObject {
        val store = memoryStore ?: return err("memory_unavailable", "Memory storage is not available.")
        return when (val result = store.rememberFact(fact = fact, category = category, memoryId = memoryId)) {
            is MemoryOpResult.Saved -> JsonObject().apply {
                addProperty("ok", true)
                addProperty("updated", result.updatedExisting)
                add("memory", memoryEntryToJson(result.entry))
                addProperty(
                    "message",
                    if (result.updatedExisting) "Updated saved memory." else "Saved to memory."
                )
            }
            is MemoryOpResult.Error -> err(result.code, result.hint)
            else -> err("memory_error", "Unexpected result saving memory.")
        }
    }

    fun recallMemory(query: String, category: String? = null, limit: Int = 5): JsonObject {
        val store = memoryStore ?: return err("memory_unavailable", "Memory storage is not available.")
        if (!store.isEnabled()) {
            return err("memory_disabled", "Memory is turned off in Settings.")
        }
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return err("invalid_arguments", "Missing required string argument 'query'.")
        }
        val matches = store.recall(query = trimmed, category = category, limit = limit)
        val arr = JsonArray().apply { matches.forEach { add(memoryEntryToJson(it)) } }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("count", matches.size)
            add("memories", arr)
            addProperty(
                "message",
                if (matches.isEmpty()) "No matching saved memories found." else "Found ${matches.size} matching memory entries."
            )
        }
    }

    fun listMemories(category: String? = null, limit: Int = MemoryStore.MAX_ENTRIES): JsonObject {
        val store = memoryStore ?: return err("memory_unavailable", "Memory storage is not available.")
        if (!store.isEnabled()) {
            return err("memory_disabled", "Memory is turned off in Settings.")
        }
        val list = store.listMemories(category = category, limit = limit)
        val arr = JsonArray().apply { list.forEach { add(memoryEntryToJson(it)) } }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("count", list.size)
            addProperty("max_entries", MemoryStore.MAX_ENTRIES)
            add("memories", arr)
            addProperty(
                "message",
                if (list.isEmpty()) "No saved memories." else "Listed ${list.size} saved memory entries."
            )
        }
    }

    fun forgetMemory(
        memoryId: String? = null,
        query: String? = null,
        userConfirmed: Boolean = false
    ): JsonObject {
        val store = memoryStore ?: return err("memory_unavailable", "Memory storage is not available.")
        return when (val result = store.forgetMemory(memoryId = memoryId, query = query, userConfirmed = userConfirmed)) {
            is MemoryOpResult.Deleted -> JsonObject().apply {
                addProperty("ok", true)
                addProperty("deleted", true)
                add("memory", memoryEntryToJson(result.entry))
                addProperty("message", "Forgot the selected memory.")
            }
            is MemoryOpResult.NeedsConfirmation -> JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "confirmation_required")
                addProperty(
                    "hint",
                    "Ask the user to confirm before forgetting memory '${result.entry.id}' (${result.entry.fact}), then call forget_memory again with user_confirmed=true."
                )
                add("candidate", memoryEntryToJson(result.entry))
            }
            is MemoryOpResult.Ambiguous -> JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "ambiguous_memory")
                addProperty("hint", "Multiple memories matched. Clarify which one to forget using its memory_id.")
                add("candidates", JsonArray().apply { result.candidates.forEach { add(memoryEntryToJson(it)) } })
            }
            is MemoryOpResult.Error -> err(result.code, result.hint)
            is MemoryOpResult.Saved -> err("memory_error", "Unexpected result deleting memory.")
        }
    }

    private fun memoryEntryToJson(entry: MemoryEntry): JsonObject = JsonObject().apply {
        addProperty("id", entry.id)
        addProperty("category", entry.category)
        addProperty("fact", entry.fact)
        addProperty("created_at", entry.createdAt)
        addProperty("updated_at", entry.updatedAt)
    }

    private fun ok(message: String): JsonObject = JsonObject().apply {
        addProperty("ok", true)
        addProperty("message", message)
    }

    private fun err(code: String, hint: String): JsonObject = JsonObject().apply {
        addProperty("ok", false)
        addProperty("error", code)
        addProperty("hint", hint)
    }
}

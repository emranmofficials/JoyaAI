package com.joyaai.assistant.tools

import android.os.BatteryManager
import com.google.gson.JsonObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

data class LaunchableApp(
    val label: String,
    val packageName: String,
    val activityName: String = ""
)

sealed interface AppMatchResult {
    data class Launch(val app: LaunchableApp) : AppMatchResult
    data class Blocked(val appLabel: String) : AppMatchResult
    data class Ambiguous(val candidates: List<LaunchableApp>) : AppMatchResult
    data class Suggestions(val candidates: List<LaunchableApp>) : AppMatchResult
    data object NotFound : AppMatchResult
}

/**
 * Pure, testable helpers for time formatting, battery parsing, app name resolution,
 * and volume step/percentage conversions.
 */
object DirectToolHelpers {

    fun formatTimeSnapshot(
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.US
    ): JsonObject {
        val now = Date(nowMs)
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", locale).apply { this.timeZone = timeZone }
        val time24Fmt = SimpleDateFormat("HH:mm:ss", locale).apply { this.timeZone = timeZone }
        val time12Fmt = SimpleDateFormat("h:mm a", locale).apply { this.timeZone = timeZone }
        val dayFmt = SimpleDateFormat("EEEE", locale).apply { this.timeZone = timeZone }

        val dateStr = dateFmt.format(now)
        val time24 = time24Fmt.format(now)
        val time12 = time12Fmt.format(now)
        val dayStr = dayFmt.format(now)
        val offset = formatOffset(timeZone.getOffset(nowMs))
        val tzId = timeZone.id

        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("date", dateStr)
            addProperty("time", time24)
            addProperty("time_12h", time12)
            addProperty("day_of_week", dayStr)
            addProperty("timezone", tzId)
            addProperty("timezone_offset", offset)
            addProperty("formatted", "$dayStr, $dateStr $time12 ($tzId, $offset)")
            addProperty("message", "Current time is $time12 on $dayStr, $dateStr ($tzId).")
        }
    }

    private fun formatOffset(offsetMs: Int): String {
        val sign = if (offsetMs >= 0) "+" else "-"
        val totalMinutes = abs(offsetMs) / 60_000
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return "%s%02d:%02d".format(Locale.US, sign, hours, minutes)
    }

    fun parseBatterySnapshot(
        level: Int,
        scale: Int,
        statusInt: Int,
        pluggedInt: Int
    ): JsonObject {
        if (level < 0 || scale <= 0) {
            return JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "battery_unavailable")
                addProperty("hint", "Could not read battery percentage from device.")
            }
        }

        val percentage = ((level * 100f) / scale).roundToInt().coerceIn(0, 100)
        val batteryStatus = when (statusInt) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "charging"
            BatteryManager.BATTERY_STATUS_FULL -> "full"
            BatteryManager.BATTERY_STATUS_DISCHARGING,
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "discharging"
            else -> "unknown"
        }

        val isCharging = statusInt == BatteryManager.BATTERY_STATUS_CHARGING
        val isFull = statusInt == BatteryManager.BATTERY_STATUS_FULL
        val pluggedIn = pluggedInt > 0

        val chargingSource = when {
            (pluggedInt and BatteryManager.BATTERY_PLUGGED_AC) != 0 -> "AC"
            (pluggedInt and BatteryManager.BATTERY_PLUGGED_USB) != 0 -> "USB"
            (pluggedInt and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0 -> "wireless"
            else -> "unknown"
        }

        val message = when {
            isFull && pluggedIn && chargingSource != "unknown" ->
                "Battery is $percentage%, full (plugged into $chargingSource)."
            isFull ->
                "Battery is $percentage%, full."
            isCharging && chargingSource != "unknown" ->
                "Battery is $percentage%, charging via $chargingSource."
            isCharging ->
                "Battery is $percentage%, charging."
            pluggedIn && chargingSource != "unknown" ->
                "Battery is $percentage%, plugged into $chargingSource, not charging."
            else ->
                "Battery is $percentage%, $batteryStatus."
        }

        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("percentage", percentage)
            addProperty("is_charging", isCharging)
            addProperty("is_full", isFull)
            addProperty("plugged_in", pluggedIn)
            addProperty("charging_source", chargingSource)
            addProperty("battery_status", batteryStatus)
            addProperty("message", message)
        }
    }

    private val BANGLA_APP_ALIASES = mapOf(
        "ফেসবুক" to "facebook",
        "হোয়াটসঅ্যাপ" to "whatsapp",
        "হোয়াটসঅ্যাপ" to "whatsapp",
        "ইউটিউব" to "youtube",
        "ইউটিউব মিউজিক" to "youtube music",
        "সেটিংস" to "settings",
        "সেটিং" to "settings",
        "ক্যামেরা" to "camera",
        "ক্রোম" to "chrome",
        "গ্যালারি" to "gallery",
        "ফোন" to "phone",
        "ডায়ালার" to "phone",
        "ডায়ালার" to "phone",
        "মেসেজ" to "messages",
        "মেসেজেস" to "messages",
        "ক্যালকুলেটর" to "calculator",
        "ক্যালেন্ডার" to "calendar",
        "ঘড়ি" to "clock",
        "ঘড়ি" to "clock",
        "অ্যালার্ম" to "clock",
        "ম্যাপস" to "maps",
        "জিমেইল" to "gmail",
        "প্লে স্টোর" to "play store",
        "টেলিগ্রাম" to "telegram",
        "ইনস্টাগ্রাম" to "instagram",
        "স্পটিফাই" to "spotify",
        "টিকটক" to "tiktok",
        "বিকাশ" to "bkash",
        "নগদ" to "nagad"
    )

    fun resolveAppMatch(
        query: String,
        apps: List<LaunchableApp>,
        isBlocked: (packageName: String, appLabel: String) -> Boolean
    ): AppMatchResult {
        val rawTrimmed = query.trim().replace("য়", "য়")
        if (rawTrimmed.isEmpty()) return AppMatchResult.NotFound
        val q = BANGLA_APP_ALIASES[rawTrimmed.lowercase()] ?: rawTrimmed
        if (isBlocked("", rawTrimmed) || isBlocked("", q)) return AppMatchResult.Blocked(rawTrimmed)

        val qLower = q.lowercase()
        val qNorm = normalizeAlnum(qLower)
        val uniqueApps = apps
            .filter { it.label.isNotBlank() && it.packageName.isNotBlank() }
            .distinctBy { it.packageName }

        // 1. Exact match (case-insensitive, normalized alphanumeric, or package match)
        val exactAll = uniqueApps.filter {
            it.label.trim().equals(q, ignoreCase = true) ||
                it.packageName.equals(q, ignoreCase = true) ||
                (qNorm.isNotEmpty() && normalizeAlnum(it.label) == qNorm)
        }
        if (exactAll.isNotEmpty()) {
            return classifyMatchedBucket(exactAll, isBlocked)
        }

        // 2. Prefix match
        if (qLower.length >= 2) {
            val prefixAll = uniqueApps.filter {
                it.label.trim().lowercase().startsWith(qLower) ||
                    (qNorm.length >= 2 && normalizeAlnum(it.label).startsWith(qNorm))
            }
            if (prefixAll.isNotEmpty()) {
                return classifyMatchedBucket(prefixAll, isBlocked)
            }
        }

        // 3. Contains match (label or package suffix)
        if (qLower.length >= 3) {
            val containsAll = uniqueApps.filter {
                it.label.trim().lowercase().contains(qLower) ||
                    (qNorm.length >= 3 && normalizeAlnum(it.label).contains(qNorm)) ||
                    (qNorm.length >= 4 && it.packageName.lowercase().substringAfterLast('.').contains(qNorm))
            }
            if (containsAll.isNotEmpty()) {
                return classifyMatchedBucket(containsAll, isBlocked)
            }
        }

        // 4. Fuzzy spelling-mistake suggestions (never auto-launch unrelated apps)
        if (qNorm.length >= 3) {
            val maxDist = when {
                qNorm.length <= 4 -> 1
                qNorm.length <= 8 -> 2
                else -> 3
            }
            val scored = uniqueApps.mapNotNull { app ->
                if (isBlocked(app.packageName, app.label)) return@mapNotNull null
                val fullNorm = normalizeAlnum(app.label)
                val wordNorms = app.label.trim().lowercase()
                    .split(Regex("""[\s_\-]+"""))
                    .map { normalizeAlnum(it) }
                    .filter { it.length >= 3 }
                val candidates = (listOf(fullNorm) + wordNorms).filter { it.isNotEmpty() }
                val best = candidates.minOfOrNull { target ->
                    val dist = levenshteinDistance(qNorm, target)
                    val sim = 1f - dist.toFloat() / maxOf(qNorm.length, target.length).toFloat()
                    if (dist <= maxDist && sim >= 0.68f) {
                        dist * 100 - (sim * 100).toInt()
                    } else {
                        Int.MAX_VALUE
                    }
                } ?: Int.MAX_VALUE
                if (best == Int.MAX_VALUE) null else app to best
            }.sortedWith(compareBy({ it.second }, { it.first.label.length }, { it.first.label }))
                .map { it.first }
                .take(4)

            if (scored.isNotEmpty()) {
                return AppMatchResult.Suggestions(scored)
            }
        }

        return AppMatchResult.NotFound
    }

    private fun classifyMatchedBucket(
        matches: List<LaunchableApp>,
        isBlocked: (String, String) -> Boolean
    ): AppMatchResult {
        val allowed = matches.filterNot { isBlocked(it.packageName, it.label) }
        if (allowed.isEmpty()) {
            return AppMatchResult.Blocked(matches.first().label)
        }
        return if (allowed.size == 1) {
            AppMatchResult.Launch(allowed.first())
        } else {
            AppMatchResult.Ambiguous(allowed.take(5))
        }
    }

    fun normalizeAlnum(input: String): String {
        return input.lowercase().filter { it.isLetterOrDigit() }
    }

    fun levenshteinDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(
                    curr[j - 1] + 1,
                    prev[j] + 1,
                    prev[j - 1] + cost
                )
            }
            curr.copyInto(prev)
        }
        return prev[b.length]
    }

    fun percentToVolumeStep(percent: Int, minVol: Int, maxVol: Int): Int {
        val clamped = percent.coerceIn(0, 100)
        if (maxVol <= minVol) return minVol
        return (minVol + ((clamped * (maxVol - minVol) + 50) / 100)).coerceIn(minVol, maxVol)
    }

    fun volumeStepToPercent(step: Int, minVol: Int, maxVol: Int): Int {
        if (maxVol <= minVol) return 100
        return (((step - minVol).coerceAtLeast(0) * 100f) / (maxVol - minVol))
            .roundToInt()
            .coerceIn(0, 100)
    }

    sealed interface ArgParseResult<out T> {
        data class Valid<T>(val value: T) : ArgParseResult<T>
        data class Invalid(val errorCode: String, val hint: String) : ArgParseResult<Nothing>
    }

    data class VolumeArgs(val percent: Int?, val direction: String?)

    fun parseRequiredBoolean(args: JsonObject, key: String): ArgParseResult<Boolean> {
        if (!args.has(key) || args.get(key).isJsonNull) {
            return ArgParseResult.Invalid(
                errorCode = "invalid_arguments",
                hint = "Missing required boolean argument '$key'."
            )
        }
        val el = args.get(key)
        if (!el.isJsonPrimitive || !el.asJsonPrimitive.isBoolean) {
            return ArgParseResult.Invalid(
                errorCode = "invalid_arguments",
                hint = "Argument '$key' must be a boolean (true or false)."
            )
        }
        return ArgParseResult.Valid(el.asBoolean)
    }

    fun parseRequiredNonBlankString(args: JsonObject, key: String): ArgParseResult<String> {
        if (!args.has(key) || args.get(key).isJsonNull) {
            return ArgParseResult.Invalid(
                errorCode = "invalid_arguments",
                hint = "Missing required string argument '$key'."
            )
        }
        val el = args.get(key)
        if (!el.isJsonPrimitive || !el.asJsonPrimitive.isString) {
            return ArgParseResult.Invalid(
                errorCode = "invalid_arguments",
                hint = "Argument '$key' must be a string."
            )
        }
        val trimmed = el.asString.trim()
        if (trimmed.isEmpty()) {
            return ArgParseResult.Invalid(
                errorCode = "invalid_arguments",
                hint = "Argument '$key' cannot be empty."
            )
        }
        return ArgParseResult.Valid(trimmed)
    }

    fun parseVolumeArgs(args: JsonObject): ArgParseResult<VolumeArgs> {
        val percent: Int? = if (args.has("percent") && !args.get("percent").isJsonNull) {
            val el = args.get("percent")
            if (!el.isJsonPrimitive || !el.asJsonPrimitive.isNumber) {
                return ArgParseResult.Invalid(
                    errorCode = "invalid_volume",
                    hint = "Argument 'percent' must be an integer between 0 and 100."
                )
            }
            val parsedInt = runCatching { el.asBigDecimal.intValueExact() }.getOrNull()
                ?: return ArgParseResult.Invalid(
                    errorCode = "invalid_volume",
                    hint = "Argument 'percent' must be an integer between 0 and 100."
                )
            parsedInt
        } else {
            null
        }

        val direction: String? = if (args.has("direction") && !args.get("direction").isJsonNull) {
            val el = args.get("direction")
            if (!el.isJsonPrimitive || !el.asJsonPrimitive.isString) {
                return ArgParseResult.Invalid(
                    errorCode = "invalid_volume",
                    hint = "Argument 'direction' must be one of: up, down, mute."
                )
            }
            val norm = el.asString.trim().lowercase()
            if (norm.isEmpty()) {
                null
            } else if (norm !in setOf("up", "down", "mute")) {
                return ArgParseResult.Invalid(
                    errorCode = "invalid_volume",
                    hint = "Argument 'direction' must be one of: up, down, mute."
                )
            } else {
                norm
            }
        } else {
            null
        }

        if (percent == null && direction == null) {
            return ArgParseResult.Invalid(
                errorCode = "invalid_volume",
                hint = "Provide 'percent' (0-100) or 'direction' (up, down, mute)."
            )
        }

        return ArgParseResult.Valid(VolumeArgs(percent = percent, direction = direction))
    }
}

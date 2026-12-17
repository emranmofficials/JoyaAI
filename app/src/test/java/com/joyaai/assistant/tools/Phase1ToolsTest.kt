package com.joyaai.assistant.tools

import android.os.BatteryManager
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import java.util.TimeZone

class Phase1ToolsTest {

    @Test
    fun timeSnapshotFormatsLocalDateDayAndTimezone() {
        // 2026-12-16 13:07:00 UTC -> 19:07:00 Asia/Dhaka (+06:00), Wednesday
        val utcMs = 1797426420000L
        val dhakaTz = TimeZone.getTimeZone("Asia/Dhaka")
        val json = DirectToolHelpers.formatTimeSnapshot(utcMs, dhakaTz, Locale.US)

        assertTrue(json.get("ok").asBoolean)
        assertEquals("2026-12-16", json.get("date").asString)
        assertEquals("19:07:00", json.get("time").asString)
        assertEquals("Wednesday", json.get("day_of_week").asString)
        assertEquals("Asia/Dhaka", json.get("timezone").asString)
        assertEquals("+06:00", json.get("timezone_offset").asString)
    }

    @Test
    fun batteryStatusDistinguishesChargingFullDischargingAndMissing() {
        val chargingUsb = DirectToolHelpers.parseBatterySnapshot(
            level = 45,
            scale = 100,
            statusInt = BatteryManager.BATTERY_STATUS_CHARGING,
            pluggedInt = BatteryManager.BATTERY_PLUGGED_USB
        )
        assertTrue(chargingUsb.get("ok").asBoolean)
        assertEquals(45, chargingUsb.get("percentage").asInt)
        assertTrue(chargingUsb.get("is_charging").asBoolean)
        assertFalse(chargingUsb.get("is_full").asBoolean)
        assertTrue(chargingUsb.get("plugged_in").asBoolean)
        assertEquals("USB", chargingUsb.get("charging_source").asString)
        assertEquals("charging", chargingUsb.get("battery_status").asString)

        val fullAc = DirectToolHelpers.parseBatterySnapshot(
            level = 100,
            scale = 100,
            statusInt = BatteryManager.BATTERY_STATUS_FULL,
            pluggedInt = BatteryManager.BATTERY_PLUGGED_AC
        )
        assertTrue(fullAc.get("is_full").asBoolean)
        assertFalse(fullAc.get("is_charging").asBoolean)
        assertEquals("AC", fullAc.get("charging_source").asString)
        assertEquals("full", fullAc.get("battery_status").asString)

        val wireless = DirectToolHelpers.parseBatterySnapshot(
            level = 70,
            scale = 100,
            statusInt = BatteryManager.BATTERY_STATUS_CHARGING,
            pluggedInt = BatteryManager.BATTERY_PLUGGED_WIRELESS
        )
        assertEquals("wireless", wireless.get("charging_source").asString)

        val discharging = DirectToolHelpers.parseBatterySnapshot(
            level = 30,
            scale = 100,
            statusInt = BatteryManager.BATTERY_STATUS_DISCHARGING,
            pluggedInt = 0
        )
        assertFalse(discharging.get("plugged_in").asBoolean)
        assertEquals("unknown", discharging.get("charging_source").asString)
        assertEquals("discharging", discharging.get("battery_status").asString)

        val unavailable = DirectToolHelpers.parseBatterySnapshot(
            level = -1,
            scale = 100,
            statusInt = BatteryManager.BATTERY_STATUS_UNKNOWN,
            pluggedInt = 0
        )
        assertFalse(unavailable.get("ok").asBoolean)
        assertEquals("battery_unavailable", unavailable.get("error").asString)
    }

    @Test
    fun appMatchingSupportsExactPrefixContainsFuzzyAndBlocksSensitiveApps() {
        val installed = listOf(
            LaunchableApp("YouTube", "com.google.android.youtube"),
            LaunchableApp("YouTube Music", "com.google.android.apps.youtube.music"),
            LaunchableApp("WhatsApp", "com.whatsapp"),
            LaunchableApp("Settings", "com.android.settings"),
            LaunchableApp("PayPal", "com.paypal.android.p2pmobile"),
            LaunchableApp("1Password", "com.agilebits.onepassword"),
            LaunchableApp("Camera", "com.android.camera2")
        )

        val exact = DirectToolHelpers.resolveAppMatch("youtube", installed, BlockedApps::isBlockedAppOrPackage)
        assertTrue(exact is AppMatchResult.Launch)
        assertEquals("YouTube", (exact as AppMatchResult.Launch).app.label)

        val prefixAmbiguous = DirectToolHelpers.resolveAppMatch("You", installed, BlockedApps::isBlockedAppOrPackage)
        assertTrue(prefixAmbiguous is AppMatchResult.Ambiguous)
        assertEquals(2, (prefixAmbiguous as AppMatchResult.Ambiguous).candidates.size)

        val partialYoutub = DirectToolHelpers.resolveAppMatch("Youtub", installed, BlockedApps::isBlockedAppOrPackage)
        assertTrue(partialYoutub is AppMatchResult.Ambiguous)
        assertTrue((partialYoutub as AppMatchResult.Ambiguous).candidates.any { it.label == "YouTube" })

        val typoSuggestsYouTube = DirectToolHelpers.resolveAppMatch("Youtbe", installed, BlockedApps::isBlockedAppOrPackage)
        assertTrue(typoSuggestsYouTube is AppMatchResult.Suggestions)
        val suggestionNames = (typoSuggestsYouTube as AppMatchResult.Suggestions).candidates.map { it.label }
        assertTrue("YouTube" in suggestionNames)
        assertFalse("PayPal" in suggestionNames)

        val typoSuggestsWhatsApp = DirectToolHelpers.resolveAppMatch("Watsap", installed, BlockedApps::isBlockedAppOrPackage)
        assertTrue(typoSuggestsWhatsApp is AppMatchResult.Suggestions)
        assertEquals("WhatsApp", (typoSuggestsWhatsApp as AppMatchResult.Suggestions).candidates.first().label)

        val blocked = DirectToolHelpers.resolveAppMatch("PayPal", installed, BlockedApps::isBlockedAppOrPackage)
        assertTrue(blocked is AppMatchResult.Blocked)

        val blockedPrefixStillBlocked = DirectToolHelpers.resolveAppMatch("PayPa", installed, BlockedApps::isBlockedAppOrPackage)
        assertTrue(blockedPrefixStillBlocked is AppMatchResult.Blocked)

        val blockedFuzzyNeverSuggest = DirectToolHelpers.resolveAppMatch("PayPzl", installed, BlockedApps::isBlockedAppOrPackage)
        assertTrue(blockedFuzzyNeverSuggest is AppMatchResult.NotFound)

        val unrelated = DirectToolHelpers.resolveAppMatch("Spotify", installed, BlockedApps::isBlockedAppOrPackage)
        assertTrue(unrelated is AppMatchResult.NotFound)

        // Bengali app alias & blocked mobile financial app resolution
        val bnYoutube = DirectToolHelpers.resolveAppMatch("ইউটিউব", installed, BlockedApps::isBlockedAppOrPackage)
        assertTrue(bnYoutube is AppMatchResult.Launch)
        assertEquals("YouTube", (bnYoutube as AppMatchResult.Launch).app.label)

        val bnWhatsapp = DirectToolHelpers.resolveAppMatch("হোয়াটসঅ্যাপ", installed, BlockedApps::isBlockedAppOrPackage)
        assertTrue(bnWhatsapp is AppMatchResult.Launch)
        assertEquals("WhatsApp", (bnWhatsapp as AppMatchResult.Launch).app.label)

        val bnBkashBlocked = DirectToolHelpers.resolveAppMatch("বিকাশ", installed, BlockedApps::isBlockedAppOrPackage)
        assertTrue(bnBkashBlocked is AppMatchResult.Blocked)
    }

    @Test
    fun volumeClampingAndReadbackPercentHandleMinAndMaxBounds() {
        // STREAM_VOICE_CALL typically has minVol = 1, maxVol = 15
        assertEquals(1, DirectToolHelpers.percentToVolumeStep(-20, 1, 15))
        assertEquals(1, DirectToolHelpers.percentToVolumeStep(0, 1, 15))
        assertEquals(8, DirectToolHelpers.percentToVolumeStep(50, 1, 15))
        assertEquals(15, DirectToolHelpers.percentToVolumeStep(100, 1, 15))
        assertEquals(15, DirectToolHelpers.percentToVolumeStep(180, 1, 15))

        assertEquals(0, DirectToolHelpers.volumeStepToPercent(1, 1, 15))
        assertEquals(50, DirectToolHelpers.volumeStepToPercent(8, 1, 15))
        assertEquals(100, DirectToolHelpers.volumeStepToPercent(15, 1, 15))
    }

    @Test
    fun toolSchemasAndPromptPreserveTorchAndRegisterPhase1ToolsWithoutDuplicates() {
        val toolsArray = ToolSchemas.buildToolsArray()
        val decls = toolsArray.get(0).asJsonObject.getAsJsonArray("functionDeclarations")
        val names = decls.map { it.asJsonObject.get("name").asString }

        assertEquals(30, names.size)
        assertEquals(names.size, names.distinct().size)
        assertTrue("run_terminal" in names)
        assertTrue("joya_eyes" in names)
        assertTrue("in_app_browser" in names)
        assertEquals(1, names.count { it == "set_flashlight" })
        assertFalse("set_torch" in names)
        assertTrue("get_time" in names)
        assertTrue("get_battery" in names)
        assertTrue("open_app" in names)
        assertTrue("set_volume" in names)
        assertTrue("whatsapp_message" in names)
        assertTrue("youtube_search" in names)
        assertTrue("youtube_play" in names)
        assertTrue("youtube_open" in names)
        assertTrue("youtube_control" in names)
        assertTrue("remember_fact" in names)
        assertTrue("recall_memory" in names)
        assertTrue("list_memories" in names)
        assertTrue("forget_memory" in names)
        assertTrue(decls.all { it.asJsonObject.get("behavior").asString == "BLOCKING" })

        val prompt = PromptBuilder.build("Joya User", "auto")
        assertTrue(prompt.contains("get_time"))
        assertTrue(prompt.contains("get_battery"))
        assertTrue(prompt.contains("set_flashlight"))
    }

    @Test
    fun flashlightArgumentValidationRejectsMissingAndInvalidTypes() {
        val validTrue = DirectToolHelpers.parseRequiredBoolean(
            JsonObject().apply { addProperty("on", true) },
            "on"
        )
        assertTrue(validTrue is DirectToolHelpers.ArgParseResult.Valid)
        assertEquals(true, (validTrue as DirectToolHelpers.ArgParseResult.Valid).value)

        val validFalse = DirectToolHelpers.parseRequiredBoolean(
            JsonObject().apply { addProperty("on", false) },
            "on"
        )
        assertTrue(validFalse is DirectToolHelpers.ArgParseResult.Valid)
        assertEquals(false, (validFalse as DirectToolHelpers.ArgParseResult.Valid).value)

        val missing = DirectToolHelpers.parseRequiredBoolean(JsonObject(), "on")
        assertTrue(missing is DirectToolHelpers.ArgParseResult.Invalid)
        assertEquals("invalid_arguments", (missing as DirectToolHelpers.ArgParseResult.Invalid).errorCode)

        val nullVal = DirectToolHelpers.parseRequiredBoolean(
            JsonObject().apply { add("on", JsonNull.INSTANCE) },
            "on"
        )
        assertTrue(nullVal is DirectToolHelpers.ArgParseResult.Invalid)

        val stringFalse = DirectToolHelpers.parseRequiredBoolean(
            JsonObject().apply { addProperty("on", "false") },
            "on"
        )
        assertTrue(stringFalse is DirectToolHelpers.ArgParseResult.Invalid)

        val numericOne = DirectToolHelpers.parseRequiredBoolean(
            JsonObject().apply { addProperty("on", 1) },
            "on"
        )
        assertTrue(numericOne is DirectToolHelpers.ArgParseResult.Invalid)
    }

    @Test
    fun openAppAndVolumeArgumentValidationHandleMissingInvalidAndOptionalDefaults() {
        assertTrue(
            DirectToolHelpers.parseRequiredNonBlankString(JsonObject(), "app_name")
                is DirectToolHelpers.ArgParseResult.Invalid
        )
        assertTrue(
            DirectToolHelpers.parseRequiredNonBlankString(
                JsonObject().apply { addProperty("app_name", "   ") },
                "app_name"
            ) is DirectToolHelpers.ArgParseResult.Invalid
        )
        assertTrue(
            DirectToolHelpers.parseRequiredNonBlankString(
                JsonObject().apply { addProperty("app_name", 123) },
                "app_name"
            ) is DirectToolHelpers.ArgParseResult.Invalid
        )
        val validApp = DirectToolHelpers.parseRequiredNonBlankString(
            JsonObject().apply { addProperty("app_name", " YouTube ") },
            "app_name"
        )
        assertTrue(validApp is DirectToolHelpers.ArgParseResult.Valid)
        assertEquals("YouTube", (validApp as DirectToolHelpers.ArgParseResult.Valid).value)

        // Volume: missing both optional params -> invalid_volume
        assertTrue(DirectToolHelpers.parseVolumeArgs(JsonObject()) is DirectToolHelpers.ArgParseResult.Invalid)

        // Volume: non-integer / string / boolean percent -> invalid_volume
        assertTrue(
            DirectToolHelpers.parseVolumeArgs(
                JsonObject().apply { addProperty("percent", "fifty") }
            ) is DirectToolHelpers.ArgParseResult.Invalid
        )
        assertTrue(
            DirectToolHelpers.parseVolumeArgs(
                JsonObject().apply { addProperty("percent", true) }
            ) is DirectToolHelpers.ArgParseResult.Invalid
        )
        assertTrue(
            DirectToolHelpers.parseVolumeArgs(
                JsonObject().apply { addProperty("percent", 50.5) }
            ) is DirectToolHelpers.ArgParseResult.Invalid
        )
        assertTrue(
            DirectToolHelpers.parseVolumeArgs(
                JsonObject().apply { addProperty("direction", "sideways") }
            ) is DirectToolHelpers.ArgParseResult.Invalid
        )

        // Volume: valid percent with omitted optional direction
        val pctOnly = DirectToolHelpers.parseVolumeArgs(
            JsonObject().apply { addProperty("percent", 50) }
        )
        assertTrue(pctOnly is DirectToolHelpers.ArgParseResult.Valid)
        assertEquals(50, (pctOnly as DirectToolHelpers.ArgParseResult.Valid).value.percent)
        assertEquals(null, pctOnly.value.direction)

        // Volume: valid direction with explicit null optional percent
        val dirOnly = DirectToolHelpers.parseVolumeArgs(
            JsonObject().apply {
                add("percent", JsonNull.INSTANCE)
                addProperty("direction", "mute")
            }
        )
        assertTrue(dirOnly is DirectToolHelpers.ArgParseResult.Valid)
        assertEquals(null, (dirOnly as DirectToolHelpers.ArgParseResult.Valid).value.percent)
        assertEquals("mute", dirOnly.value.direction)
    }
}

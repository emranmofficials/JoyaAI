package com.aponai.assistant.tools

import com.google.gson.JsonArray
import com.google.gson.JsonObject

/**
 * Defines all 30 Gemini Live functionDeclarations in one place.
 */
object ToolSchemas {

    fun buildToolsArray(): JsonArray {
        val declarations = JsonArray().apply {
            add(fn("inspect_screen", "Read the current screen as a numbered list of visible UI elements."))
            add(
                fn(
                    "tap",
                    "Tap or long-press a UI element from the latest inspect_screen result.",
                    props = mapOf(
                        "number" to prop("integer", "1-based element number from the latest screen list."),
                        "label" to prop("string", "Exact element label from the latest screen list."),
                        "mode" to prop("string", "Optional: tap or long_press. Default tap."),
                        "user_confirmed" to prop("boolean", "True only after the user explicitly confirmed a risky action.")
                    ),
                    required = listOf("number", "label")
                )
            )
            add(
                fn(
                    "type_text",
                    "Type text into an editable field from the latest inspect_screen result.",
                    props = mapOf(
                        "number" to prop("integer", "1-based element number from the latest screen list."),
                        "label" to prop("string", "Exact element label from the latest screen list."),
                        "text" to prop("string", "Text to type."),
                        "submit" to prop("boolean", "Optional: press search/enter after typing."),
                        "clear_first" to prop("boolean", "Optional: clear existing text before typing.")
                    ),
                    required = listOf("number", "label", "text")
                )
            )
            add(
                fn(
                    "scroll",
                    "Scroll the current screen in a direction.",
                    props = mapOf(
                        "direction" to prop("string", "up, down, left, or right."),
                        "amount" to prop("string", "Optional: short, medium, or long. Default medium.")
                    ),
                    required = listOf("direction")
                )
            )
            add(
                fn(
                    "press_key",
                    "Press a system navigation or action key.",
                    props = mapOf(
                        "key" to prop("string", "back, home, recents, notifications, quick_settings, or enter.")
                    ),
                    required = listOf("key")
                )
            )
            add(
                fn(
                    "wait",
                    "Wait briefly while the screen finishes loading.",
                    props = mapOf(
                        "ms" to prop("integer", "Milliseconds to wait (200 to 3000).")
                    ),
                    required = listOf("ms")
                )
            )
            add(
                fn(
                    "open_app",
                    "Open an installed app by its visible name.",
                    props = mapOf(
                        "app_name" to prop("string", "App name such as YouTube, Settings, WhatsApp, or Camera.")
                    ),
                    required = listOf("app_name")
                )
            )
            add(
                fn(
                    "open_url",
                    "Open an http or https URL directly.",
                    props = mapOf(
                        "url" to prop("string", "Full http or https URL.")
                    ),
                    required = listOf("url")
                )
            )
            add(
                fn(
                    "media_control",
                    "Control media playback without opening any app.",
                    props = mapOf(
                        "action" to prop("string", "play, pause, toggle, next, previous, or stop.")
                    ),
                    required = listOf("action")
                )
            )
            add(
                fn(
                    "set_volume",
                    "Adjust or set voice-call and media volume.",
                    props = mapOf(
                        "percent" to prop("integer", "Optional target volume 0 to 100."),
                        "direction" to prop("string", "Optional relative change: up, down, or mute.")
                    )
                )
            )
            add(fn("get_time", "Get the device's current local date, time, day of the week, and timezone."))
            add(fn("get_battery", "Get the device's current battery percentage, charging status, and power source."))
            add(
                fn(
                    "set_flashlight",
                    "Turn the rear camera flashlight on or off.",
                    props = mapOf(
                        "on" to prop("boolean", "True to turn on, false to turn off.")
                    ),
                    required = listOf("on")
                )
            )
            add(
                fn(
                    "set_alarm",
                    "Set an alarm for a specific hour and minute.",
                    props = mapOf(
                        "hour" to prop("integer", "24-hour clock hour 0 to 23."),
                        "minute" to prop("integer", "Minute 0 to 59."),
                        "label" to prop("string", "Optional alarm label.")
                    ),
                    required = listOf("hour", "minute")
                )
            )
            add(
                fn(
                    "set_timer",
                    "Start a countdown timer.",
                    props = mapOf(
                        "seconds" to prop("integer", "Duration in seconds."),
                        "label" to prop("string", "Optional timer label.")
                    ),
                    required = listOf("seconds")
                )
            )
            add(
                fn(
                    "call_contact",
                    "Call a contact by name or phone number.",
                    props = mapOf(
                        "name" to prop("string", "Contact name or phone number."),
                        "user_confirmed" to prop("boolean", "True only after the user explicitly confirmed calling an uncalled contact.")
                    ),
                    required = listOf("name")
                )
            )
            add(
                fn(
                    "set_voice",
                    "Switch the assistant's speaking voice.",
                    props = mapOf(
                        "name" to prop("string", "One of: Aoede, Charon, Kore, Fenrir, Puck, Leda, Orus, Zephyr.")
                    ),
                    required = listOf("name")
                )
            )
            add(
                fn(
                    "whatsapp_message",
                    "Resolve a WhatsApp recipient, ask explicit user confirmation with full name and last 4 digits first, and send a WhatsApp message only after confirmation.",
                    props = mapOf(
                        "recipient" to prop("string", "Contact full name, partial name, or phone number."),
                        "message" to prop("string", "Exact message text to send."),
                        "user_confirmed" to prop(
                            "boolean",
                            "True only after reading back the resolved full name, last 4 digits, and message and getting explicit user confirmation."
                        ),
                        "phone_last4" to prop(
                            "string",
                            "Optional last 4 digits if multiple distinct contacts share the same name."
                        )
                    ),
                    required = listOf("recipient", "message")
                )
            )
            add(
                fn(
                    "youtube_search",
                    "Search for music, videos, or playlists on YouTube Music or YouTube based on the query and open the search results safely.",
                    props = mapOf(
                        "query" to prop("string", "Exact Bangla or English search query preserved without altering titles."),
                        "content_type" to prop("string", "Content type: music, video, playlist, or auto."),
                        "preferred_app" to prop("string", "Preferred app: youtube, youtube_music, or auto.")
                    ),
                    required = listOf("query")
                )
            )
            add(
                fn(
                    "youtube_play",
                    "Open YouTube Music (for songs/music/artists/playlists) or YouTube (for videos/tutorials/waz/lectures) to search requested content.",
                    props = mapOf(
                        "query" to prop("string", "Exact Bangla or English song, artist, or video search query."),
                        "content_type" to prop("string", "Content type: music or video."),
                        "preferred_app" to prop("string", "Preferred app: youtube, youtube_music, or auto.")
                    ),
                    required = listOf("query")
                )
            )
            add(
                fn(
                    "youtube_open",
                    "Open a validated official youtube.com, music.youtube.com, or youtu.be URL in the appropriate app.",
                    props = mapOf(
                        "url" to prop("string", "Validated official YouTube or YouTube Music URL."),
                        "preferred_app" to prop("string", "Optional preferred app: youtube, youtube_music, or auto.")
                    ),
                    required = listOf("url")
                )
            )
            add(
                fn(
                    "youtube_control",
                    "Control active YouTube/YouTube Music playback conservatively via an authorized MediaSession when available.",
                    props = mapOf(
                        "action" to prop("string", "Playback action: play, pause, next, previous, or stop.")
                    ),
                    required = listOf("action")
                )
            )
            add(
                fn(
                    "remember_fact",
                    "Save or update a useful, non-sensitive persistent fact about the user across sessions. Never store passwords, PINs, OTPs, tokens, or API keys.",
                    props = mapOf(
                        "fact" to prop("string", "Concise fact to remember (max 300 characters)."),
                        "category" to prop("string", "Category: personal, preference, schedule, work, or general."),
                        "memory_id" to prop("string", "Optional existing memory ID to update instead of creating a new entry.")
                    ),
                    required = listOf("fact")
                )
            )
            add(
                fn(
                    "recall_memory",
                    "Search saved persistent memories matching a topic or query.",
                    props = mapOf(
                        "query" to prop("string", "Keywords or topic to search in saved memories."),
                        "category" to prop("string", "Optional category filter."),
                        "limit" to prop("integer", "Maximum number of matching memories to return (1-50).")
                    ),
                    required = listOf("query")
                )
            )
            add(
                fn(
                    "list_memories",
                    "List saved persistent memories, optionally filtered by category.",
                    props = mapOf(
                        "category" to prop("string", "Optional category filter: personal, preference, schedule, work, or general."),
                        "limit" to prop("integer", "Maximum number of memories to return (1-50).")
                    ),
                    required = emptyList()
                )
            )
            add(
                fn(
                    "forget_memory",
                    "Delete one saved memory by memory_id or query. Ask the user to confirm first and pass user_confirmed=true only after explicit confirmation.",
                    props = mapOf(
                        "memory_id" to prop("string", "Exact ID of the memory entry to forget."),
                        "query" to prop("string", "Fact text or keywords identifying a single memory to forget."),
                        "user_confirmed" to prop("boolean", "True only after the user explicitly confirms deleting this memory.")
                    ),
                    required = emptyList()
                )
            )
            add(
                fn(
                    "run_terminal",
                    "Execute a non-interactive Android sandbox shell command in the Apon AI workspace backend and return stdout/stderr/exit_code.",
                    props = mapOf(
                        "command" to prop("string", "Shell command to execute inside Apon AI's Android workspace (e.g. ls -la, pwd, cat file.txt, df -h, uname -a)."),
                        "timeout_sec" to prop("integer", "Optional timeout in seconds (1 to 15). Default 10.")
                    ),
                    required = listOf("command")
                )
            )
            add(
                fn(
                    "apon_eyes",
                    "Open or control Apon AI's live phone camera ('Apon Eyes') so the user can stream live camera video to you or flip lens / toggle flash.",
                    props = mapOf(
                        "action" to prop("string", "open, start_live, stop_live, flip, flash_on, flash_off, or close.")
                    ),
                    required = listOf("action")
                )
            )
            add(
                fn(
                    "in_app_browser",
                    "Use Apon AI's built-in smart browser tab to search Google, open webpages, read visible webpage text, or navigate.",
                    props = mapOf(
                        "action" to prop("string", "open, search, read_page, back, reload, scroll_down, or scroll_up."),
                        "url_or_query" to prop("string", "Required for 'open' or 'search': https URL, domain, or Google search query."),
                        "show_ui" to prop("boolean", "Optional: true to bring Apon AI's Browser tab onto the screen (default true).")
                    ),
                    required = listOf("action")
                )
            )
            add(
                fn(
                    "schedule_reminder",
                    "Schedule a timed Apon AI push notification reminder (e.g., remind the user in 10 minutes or 30 seconds).",
                    props = mapOf(
                        "message" to prop("string", "Clear reminder notification text in the user's language."),
                        "delay_seconds" to prop("integer", "Delay in seconds before firing the push notification (minimum 5 seconds)."),
                        "delay_minutes" to prop("number", "Optional convenience delay in minutes if delay_seconds is omitted.")
                    ),
                    required = listOf("message")
                )
            )
            add(
                fn(
                    "task_done",
                    "Mark the multi-step phone task complete once verified on screen.",
                    props = mapOf(
                        "summary" to prop("string", "Short factual summary of the verified outcome.")
                    ),
                    required = listOf("summary")
                )
            )
        }

        return JsonArray().apply {
            add(JsonObject().apply {
                add("functionDeclarations", declarations)
            })
        }
    }

    private fun fn(
        name: String,
        description: String,
        props: Map<String, JsonObject> = emptyMap(),
        required: List<String> = emptyList()
    ): JsonObject {
        return JsonObject().apply {
            addProperty("name", name)
            addProperty("description", description)
            addProperty("behavior", "BLOCKING")
            if (props.isNotEmpty()) {
                val params = JsonObject().apply {
                    addProperty("type", "object")
                    val properties = JsonObject()
                    props.forEach { (k, v) -> properties.add(k, v) }
                    add("properties", properties)
                    if (required.isNotEmpty()) {
                        val reqArray = JsonArray()
                        required.forEach { reqArray.add(it) }
                        add("required", reqArray)
                    }
                }
                add("parameters", params)
            }
        }
    }

    private fun prop(type: String, description: String): JsonObject {
        return JsonObject().apply {
            addProperty("type", type)
            addProperty("description", description)
        }
    }
}

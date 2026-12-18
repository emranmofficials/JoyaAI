package com.aponai.assistant.data

import androidx.annotation.StringRes
import com.aponai.assistant.R

/**
 * Conversation personality modes shaping the assistant's tone while preserving all safety,
 * tool permission, and accuracy rules.
 */
enum class PersonalityMode(
    val storageKey: String,
    @StringRes val titleRes: Int,
    @StringRes val descriptionRes: Int
) {
    ASSISTANT(
        storageKey = "assistant",
        titleRes = R.string.personality_assistant_title,
        descriptionRes = R.string.personality_assistant_desc
    ),
    GIRLFRIEND(
        storageKey = "girlfriend",
        titleRes = R.string.personality_girlfriend_title,
        descriptionRes = R.string.personality_girlfriend_desc
    ),
    FRIEND(
        storageKey = "friend",
        titleRes = R.string.personality_friend_title,
        descriptionRes = R.string.personality_friend_desc
    );

    companion object {
        val DEFAULT: PersonalityMode = ASSISTANT

        fun fromStorage(raw: String?): PersonalityMode {
            val clean = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.storageKey == clean } ?: DEFAULT
        }
    }
}

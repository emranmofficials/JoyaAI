package com.aponai.assistant.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.aponai.assistant.ui.orb.OrbStyle
import com.aponai.assistant.ui.theme.AponThemeMode
import com.aponai.assistant.ui.theme.AppThemeStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class JoyaSettingsState(
    val hasApiKey: Boolean = false,
    val maskedApiKey: String = "not set",
    val voice: JoyaVoice = JoyaVoice.DEFAULT,
    val wakeWordEnabled: Boolean = true,
    val isDarkTheme: Boolean = true,
    val themeMode: AponThemeMode = AponThemeMode.DEFAULT,
    val themeStyle: AppThemeStyle = AppThemeStyle.DEFAULT,
    val orbStyle: OrbStyle = OrbStyle.DEFAULT,
    val timeFormatMode: String = "auto",
    val userName: String = "",
    val language: String = "bn",
    val personalityMode: PersonalityMode = PersonalityMode.DEFAULT,
    val batteryPromptShown: Boolean = false,
    val memoryEnabled: Boolean = true,
    val adaptiveMemoryEnabled: Boolean = true,
    val screenUnderstandingEnabled: Boolean = true,
    val appNotesEnabled: Boolean = true,
    val speakerRecognitionEnabled: Boolean = false,
    val speakerProfileEnrolled: Boolean = false,
    val lastUpdateCheckMs: Long = 0L,
    val pushNotificationsEnabled: Boolean = true,
    val updateAlertsEnabled: Boolean = true,
    val notificationSoundEnabled: Boolean = true,
    val lastNotifiedUpdateTag: String = ""
)

/**
 * Stores non-secret preferences in plain SharedPreferences and the Gemini API key
 * strictly inside EncryptedSharedPreferences.
 */
class JoyaPreferences(context: Context) {

    private val appContext = context.applicationContext

    private val plainPrefs: SharedPreferences =
        appContext.getSharedPreferences(PLAIN_PREFS_NAME, Context.MODE_PRIVATE)

    private val encryptedPrefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            ENCRYPTED_PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    private val _state = MutableStateFlow(readState())
    val state: StateFlow<JoyaSettingsState> = _state.asStateFlow()

    fun getApiKey(): String? {
        val key = encryptedPrefs.getString(KEY_API_KEY, null)?.trim()
        return if (key.isNullOrEmpty()) null else key
    }

    fun setApiKey(rawKey: String) {
        val cleaned = rawKey.trim()
        if (cleaned.isEmpty()) {
            clearApiKey()
            return
        }
        encryptedPrefs.edit().putString(KEY_API_KEY, cleaned).apply()
        AppLogger.i("Security", "Updated Gemini API key in encrypted storage")
        refresh()
    }

    fun clearApiKey() {
        encryptedPrefs.edit().remove(KEY_API_KEY).apply()
        AppLogger.i("Security", "Cleared Gemini API key from encrypted storage")
        refresh()
    }

    fun getMaskedApiKey(): String {
        val key = getApiKey() ?: return "not set"
        return if (key.length <= 4) {
            "........"
        } else {
            "........" + key.takeLast(4)
        }
    }

    fun getVoice(): JoyaVoice {
        return JoyaVoice.findByName(plainPrefs.getString(KEY_VOICE, null)) ?: JoyaVoice.DEFAULT
    }

    fun setVoice(voice: JoyaVoice) {
        plainPrefs.edit().putString(KEY_VOICE, voice.apiName).apply()
        refresh()
    }

    fun isWakeWordEnabled(): Boolean = plainPrefs.getBoolean(KEY_WAKE_WORD, true)

    fun setWakeWordEnabled(enabled: Boolean) {
        plainPrefs.edit().putBoolean(KEY_WAKE_WORD, enabled).apply()
        refresh()
    }

    fun isDarkTheme(): Boolean = plainPrefs.getBoolean(KEY_DARK_THEME, true)

    fun setDarkTheme(dark: Boolean) {
        plainPrefs.edit()
            .putBoolean(KEY_DARK_THEME, dark)
            .putString(KEY_THEME_MODE, if (dark) AponThemeMode.DARK.storageKey else AponThemeMode.LIGHT.storageKey)
            .apply()
        refresh()
    }

    fun getThemeMode(): AponThemeMode {
        val raw = plainPrefs.getString(KEY_THEME_MODE, null)
        return AponThemeMode.fromStorage(raw, fallbackDark = isDarkTheme())
    }

    fun setThemeMode(mode: AponThemeMode) {
        val editor = plainPrefs.edit().putString(KEY_THEME_MODE, mode.storageKey)
        if (mode == AponThemeMode.DARK) editor.putBoolean(KEY_DARK_THEME, true)
        if (mode == AponThemeMode.LIGHT) editor.putBoolean(KEY_DARK_THEME, false)
        editor.apply()
        refresh()
    }

    fun getThemeStyle(): AppThemeStyle {
        return AppThemeStyle.fromStorage(plainPrefs.getString(KEY_THEME_STYLE, null))
    }

    fun setThemeStyle(style: AppThemeStyle) {
        plainPrefs.edit().putString(KEY_THEME_STYLE, style.storageKey).apply()
        refresh()
    }

    fun getOrbStyle(): OrbStyle {
        return OrbStyle.fromStorage(plainPrefs.getString(KEY_ORB_STYLE, null))
    }

    fun setOrbStyle(style: OrbStyle) {
        plainPrefs.edit().putString(KEY_ORB_STYLE, style.storageKey).apply()
        AppLogger.i("Prefs", "Updated orb style: ${style.storageKey}")
        refresh()
    }

    fun getTimeFormatMode(): String {
        val raw = plainPrefs.getString(KEY_TIME_FORMAT, "auto")?.trim()?.lowercase()
        return if (raw in listOf("auto", "12", "24")) raw!! else "auto"
    }

    fun setTimeFormatMode(mode: String) {
        val clean = if (mode in listOf("auto", "12", "24")) mode else "auto"
        plainPrefs.edit().putString(KEY_TIME_FORMAT, clean).apply()
        refresh()
    }

    fun getUserName(): String = plainPrefs.getString(KEY_USER_NAME, "")?.trim().orEmpty()

    fun setUserName(name: String) {
        val clean = name.trim().take(40)
        plainPrefs.edit().putString(KEY_USER_NAME, clean).apply()
        AppLogger.i("Prefs", if (clean.isEmpty()) "Cleared profile display name" else "Updated profile display name")
        refresh()
    }

    fun getLanguage(): String = plainPrefs.getString(KEY_LANGUAGE, DEFAULT_LANGUAGE)?.trim().orEmpty()
        .ifEmpty { DEFAULT_LANGUAGE }

    fun setLanguage(lang: String) {
        val clean = lang.trim().lowercase().ifEmpty { DEFAULT_LANGUAGE }
        plainPrefs.edit().putString(KEY_LANGUAGE, clean).apply()
        AppLogger.i("Prefs", "Updated response language: $clean")
        refresh()
    }

    fun getPersonalityMode(): PersonalityMode {
        return PersonalityMode.fromStorage(plainPrefs.getString(KEY_PERSONALITY_MODE, null))
    }

    fun setPersonalityMode(mode: PersonalityMode) {
        plainPrefs.edit().putString(KEY_PERSONALITY_MODE, mode.storageKey).apply()
        AppLogger.i("Prefs", "Updated personality mode: ${mode.storageKey}")
        refresh()
    }

    fun getLastUpdateCheckMs(): Long = plainPrefs.getLong(KEY_LAST_UPDATE_CHECK_MS, 0L)

    fun setLastUpdateCheckMs(timestampMs: Long) {
        plainPrefs.edit().putLong(KEY_LAST_UPDATE_CHECK_MS, timestampMs).apply()
        refresh()
    }

    fun isPushNotificationsEnabled(): Boolean = plainPrefs.getBoolean(KEY_PUSH_NOTIFICATIONS, true)

    fun setPushNotificationsEnabled(enabled: Boolean) {
        plainPrefs.edit().putBoolean(KEY_PUSH_NOTIFICATIONS, enabled).apply()
        AppLogger.i("Push", "Push notifications ${if (enabled) "enabled" else "disabled"}")
        refresh()
    }

    fun isUpdateAlertsEnabled(): Boolean = plainPrefs.getBoolean(KEY_UPDATE_ALERTS, true)

    fun setUpdateAlertsEnabled(enabled: Boolean) {
        plainPrefs.edit().putBoolean(KEY_UPDATE_ALERTS, enabled).apply()
        refresh()
    }

    fun isNotificationSoundEnabled(): Boolean = plainPrefs.getBoolean(KEY_NOTIFICATION_SOUND, true)

    fun setNotificationSoundEnabled(enabled: Boolean) {
        plainPrefs.edit().putBoolean(KEY_NOTIFICATION_SOUND, enabled).apply()
        refresh()
    }

    fun getLastNotifiedUpdateTag(): String =
        plainPrefs.getString(KEY_LAST_NOTIFIED_UPDATE_TAG, "")?.trim().orEmpty()

    fun setLastNotifiedUpdateTag(tag: String) {
        plainPrefs.edit().putString(KEY_LAST_NOTIFIED_UPDATE_TAG, tag.trim()).apply()
        refresh()
    }

    fun isBatteryPromptShown(): Boolean = plainPrefs.getBoolean(KEY_BATTERY_PROMPT_SHOWN, false)

    fun setBatteryPromptShown(shown: Boolean) {
        plainPrefs.edit().putBoolean(KEY_BATTERY_PROMPT_SHOWN, shown).apply()
        refresh()
    }

    fun isMemoryEnabled(): Boolean = plainPrefs.getBoolean(KEY_MEMORY_ENABLED, true)

    fun setMemoryEnabled(enabled: Boolean) {
        plainPrefs.edit().putBoolean(KEY_MEMORY_ENABLED, enabled).apply()
        refresh()
    }

    fun isAdaptiveMemoryEnabled(): Boolean = plainPrefs.getBoolean(KEY_ADAPTIVE_MEMORY, true)

    fun setAdaptiveMemoryEnabled(enabled: Boolean) {
        plainPrefs.edit().putBoolean(KEY_ADAPTIVE_MEMORY, enabled).apply()
        AppLogger.i("Memory", "Adaptive learning ${if (enabled) "enabled" else "disabled"}")
        refresh()
    }

    fun isScreenUnderstandingEnabled(): Boolean = plainPrefs.getBoolean(KEY_SCREEN_UNDERSTANDING, true)

    fun setScreenUnderstandingEnabled(enabled: Boolean) {
        plainPrefs.edit().putBoolean(KEY_SCREEN_UNDERSTANDING, enabled).apply()
        AppLogger.i("Privacy", "Screen understanding consent ${if (enabled) "granted" else "revoked"}")
        refresh()
    }

    fun isAppNotesEnabled(): Boolean = plainPrefs.getBoolean(KEY_APP_NOTES_ENABLED, true)

    fun setAppNotesEnabled(enabled: Boolean) {
        plainPrefs.edit().putBoolean(KEY_APP_NOTES_ENABLED, enabled).apply()
        AppLogger.i("Prefs", "Per-app notes ${if (enabled) "enabled" else "disabled"}")
        refresh()
    }

    fun isSpeakerRecognitionEnabled(): Boolean = plainPrefs.getBoolean(KEY_SPEAKER_RECOGNITION, false)

    fun setSpeakerRecognitionEnabled(enabled: Boolean) {
        plainPrefs.edit().putBoolean(KEY_SPEAKER_RECOGNITION, enabled).apply()
        AppLogger.i("Privacy", "Speaker recognition ${if (enabled) "enabled" else "disabled"}")
        refresh()
    }

    fun getEncryptedSpeakerProfileJson(): String? {
        return runCatching { encryptedPrefs.getString(KEY_SPEAKER_PROFILE_JSON, null) }.getOrNull()
    }

    fun setEncryptedSpeakerProfileJson(json: String?) {
        runCatching {
            val editor = encryptedPrefs.edit()
            if (json.isNullOrBlank()) {
                editor.remove(KEY_SPEAKER_PROFILE_JSON)
            } else {
                editor.putString(KEY_SPEAKER_PROFILE_JSON, json)
            }
            editor.apply()
        }
        refresh()
    }

    private fun refresh() {
        _state.value = readState()
    }

    private fun readState(): JoyaSettingsState {
        val apiKey = runCatching { getApiKey() }.getOrNull()
        val masked = if (apiKey.isNullOrEmpty()) {
            "not set"
        } else if (apiKey.length <= 4) {
            "........"
        } else {
            "........" + apiKey.takeLast(4)
        }
        return JoyaSettingsState(
            hasApiKey = !apiKey.isNullOrEmpty(),
            maskedApiKey = masked,
            voice = getVoice(),
            wakeWordEnabled = isWakeWordEnabled(),
            isDarkTheme = isDarkTheme(),
            themeMode = getThemeMode(),
            themeStyle = getThemeStyle(),
            orbStyle = getOrbStyle(),
            timeFormatMode = getTimeFormatMode(),
            userName = getUserName(),
            language = getLanguage(),
            personalityMode = getPersonalityMode(),
            batteryPromptShown = isBatteryPromptShown(),
            memoryEnabled = isMemoryEnabled(),
            adaptiveMemoryEnabled = isAdaptiveMemoryEnabled(),
            screenUnderstandingEnabled = isScreenUnderstandingEnabled(),
            appNotesEnabled = isAppNotesEnabled(),
            speakerRecognitionEnabled = isSpeakerRecognitionEnabled(),
            speakerProfileEnrolled = !getEncryptedSpeakerProfileJson().isNullOrBlank(),
            lastUpdateCheckMs = getLastUpdateCheckMs(),
            pushNotificationsEnabled = isPushNotificationsEnabled(),
            updateAlertsEnabled = isUpdateAlertsEnabled(),
            notificationSoundEnabled = isNotificationSoundEnabled(),
            lastNotifiedUpdateTag = getLastNotifiedUpdateTag()
        )
    }

    companion object {
        const val DEFAULT_LANGUAGE = "bn"
        private const val PLAIN_PREFS_NAME = "jaya_prefs"
        private const val ENCRYPTED_PREFS_NAME = "jaya_secure_prefs"
        private const val KEY_API_KEY = "gemini_api_key"
        private const val KEY_VOICE = "voice_name"
        private const val KEY_WAKE_WORD = "wake_word_enabled"
        private const val KEY_DARK_THEME = "dark_theme"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_THEME_STYLE = "theme_style"
        private const val KEY_ORB_STYLE = "orb_style"
        private const val KEY_TIME_FORMAT = "time_format_mode"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_PERSONALITY_MODE = "personality_mode"
        private const val KEY_BATTERY_PROMPT_SHOWN = "battery_prompt_shown"
        private const val KEY_MEMORY_ENABLED = "memory_enabled"
        private const val KEY_ADAPTIVE_MEMORY = "adaptive_memory_enabled"
        private const val KEY_SCREEN_UNDERSTANDING = "screen_understanding_enabled"
        private const val KEY_APP_NOTES_ENABLED = "app_notes_enabled"
        private const val KEY_SPEAKER_RECOGNITION = "speaker_recognition_enabled"
        private const val KEY_SPEAKER_PROFILE_JSON = "speaker_profile_encrypted_json"
        private const val KEY_LAST_UPDATE_CHECK_MS = "last_update_check_ms"
        private const val KEY_PUSH_NOTIFICATIONS = "push_notifications_enabled"
        private const val KEY_UPDATE_ALERTS = "update_alerts_enabled"
        private const val KEY_NOTIFICATION_SOUND = "notification_sound_enabled"
        private const val KEY_LAST_NOTIFIED_UPDATE_TAG = "last_notified_update_tag"
    }
}

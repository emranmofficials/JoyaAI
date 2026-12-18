package com.aponai.assistant.features.assistant

import com.aponai.assistant.core.firebase.CloudUserRoot
import com.aponai.assistant.data.JoyaVoice
import com.aponai.assistant.tools.PromptBuilder
import com.aponai.assistant.ui.orb.OrbStyle
import com.aponai.assistant.ui.theme.AppThemeStyle
import com.aponai.assistant.ui.theme.AponThemeMode

/**
 * Stable assistant identity generation.
 *
 * Phase 2 schema (`users/{uid}/assistant/main`), `CloudUserRoot.activeAssistantId`
 * and the deployed Firestore rules all mandate the explicit default reference
 * `"main"`. The primary assistant therefore uses that stable, explicit ID.
 * A future multi-assistant expansion can mint additional IDs under
 * `users/{uid}/assistants/{assistantId}` without changing this seam.
 */
object AssistantIds {
    val DEFAULT_ASSISTANT_ID: String = CloudUserRoot.DEFAULT_ASSISTANT_ID

    fun generateAssistantId(): String = DEFAULT_ASSISTANT_ID

    fun isValidAssistantId(raw: String?): Boolean {
        val clean = raw?.trim().orEmpty()
        return clean.isNotEmpty() && clean.length <= 64 &&
            clean.matches(Regex("""^[a-zA-Z0-9_-]{1,64}$"""))
    }
}

/** How the assistant is presented. Descriptive only; never inferred from voice or profile data. */
enum class AssistantPresentation(
    val key: String,
    val labelEn: String,
    val labelBn: String,
    val promptHint: String
) {
    FEMININE("feminine", "Feminine", "মেয়েলি উপস্থাপনা", "presented with a feminine presentation"),
    MASCULINE("masculine", "Masculine", "ছেলেলি উপস্থাপনা", "presented with a masculine presentation"),
    NEUTRAL("neutral", "Neutral", "নিরপেক্ষ উপস্থাপনা", "presented neutrally");

    companion object {
        fun fromKey(raw: String?): AssistantPresentation? =
            entries.firstOrNull { it.key == raw?.trim()?.lowercase().orEmpty() }
    }
}

/** User-selectable personality traits. Combinations are capped at five (Phase 2 rules). */
enum class PersonalityTrait(
    val key: String,
    val labelEn: String,
    val labelBn: String,
    val promptHint: String
) {
    FRIENDLY("friendly", "Friendly", "বন্ধুসুলভ", "warm and friendly"),
    CARING("caring", "Caring", "যত্নশীল", "caring and attentive to how the user feels"),
    ROMANTIC("romantic", "Romantic", "রোমান্টিক", "romantically inclined, only within respectful boundaries the user sets"),
    LOVING("loving", "Loving", "স্নেহময়", "loving and affectionate in a respectful way"),
    AFFECTIONATE("affectionate", "Affectionate", "স্নেহশীল", "affectionate and warm"),
    PROFESSIONAL("professional", "Professional", "পেশাদার", "professional, precise and task-focused"),
    CALM("calm", "Calm", "শান্ত", "calm and reassuring"),
    HUMOROUS("humorous", "Humorous", "রসিক", "playfully humorous when it fits naturally"),
    INTELLIGENT("intelligent", "Intelligent", "বুদ্ধিমান", "sharp, thoughtful and intelligent"),
    SUPPORTIVE("supportive", "Supportive", "সহায়ক", "supportive and encouraging"),
    CREATIVE("creative", "Creative", "সৃজনশীল", "creative and imaginative"),
    MINIMAL_DIRECT("minimal_direct", "Minimal & Direct", "সংক্ষিপ্ত ও সরাসরি", "minimal and direct; few words, no small talk"),
    CUSTOM("custom", "Custom", "কাস্টম", "guided by the user's own personality description below");

    companion object {
        fun fromKey(raw: String?): PersonalityTrait? =
            entries.firstOrNull { it.key == raw?.trim()?.lowercase().orEmpty() }
    }
}

enum class AssistantFormality(val key: String, val labelEn: String, val labelBn: String) {
    FORMAL("formal", "Formal", "আনুষ্ঠানিক"),
    INFORMAL("informal", "Informal", "অনানুষ্ঠানিক"),
    BALANCED("balanced", "Balanced", "সামঞ্জস্যপূর্ণ");

    companion object {
        fun fromKey(raw: String?): AssistantFormality? =
            entries.firstOrNull { it.key == raw?.trim()?.lowercase().orEmpty() }
    }
}

enum class AssistantResponseLength(val key: String, val labelEn: String, val labelBn: String) {
    SHORT("short", "Short", "সংক্ষিপ্ত"),
    BALANCED("balanced", "Balanced", "সামঞ্জস্যপূর্ণ"),
    DETAILED("detailed", "Detailed", "বিস্তারিত");

    companion object {
        fun fromKey(raw: String?): AssistantResponseLength? =
            entries.firstOrNull { it.key == raw?.trim()?.lowercase().orEmpty() }
    }
}

enum class AssistantInitiative(val key: String, val labelEn: String, val labelBn: String) {
    REACTIVE("reactive", "Reactive", "প্রতিক্রিয়াশীল"),
    BALANCED("balanced", "Balanced", "সামঞ্জস্যপূর্ণ"),
    PROACTIVE("proactive", "Proactive", "সক্রিয়");

    companion object {
        fun fromKey(raw: String?): AssistantInitiative? =
            entries.firstOrNull { it.key == raw?.trim()?.lowercase().orEmpty() }
    }
}

enum class AssistantHumorLevel(val key: String, val labelEn: String, val labelBn: String) {
    NONE("none", "None", "একদম না"),
    LIGHT("light", "Light", "হালকা"),
    PLAYFUL("playful", "Playful", "প্রাণবন্ত");

    companion object {
        fun fromKey(raw: String?): AssistantHumorLevel? =
            entries.firstOrNull { it.key == raw?.trim()?.lowercase().orEmpty() }
    }
}

enum class AssistantEmotionalExpression(val key: String, val labelEn: String, val labelBn: String) {
    LOW("low", "Low", "কম"),
    MODERATE("moderate", "Moderate", "মাঝারি"),
    WARM("warm", "Warm", "উষ্ণ");

    companion object {
        fun fromKey(raw: String?): AssistantEmotionalExpression? =
            entries.firstOrNull { it.key == raw?.trim()?.lowercase().orEmpty() }
    }
}

enum class AssistantToneStyle(val key: String, val labelEn: String, val labelBn: String) {
    FRIENDLY("friendly", "Friendly", "বন্ধুসুলভ"),
    PROFESSIONAL("professional", "Professional", "পেশাদার");

    companion object {
        fun fromKey(raw: String?): AssistantToneStyle? =
            entries.firstOrNull { it.key == raw?.trim()?.lowercase().orEmpty() }
    }
}

/**
 * Conversation language for one channel (spoken / text / voice).
 * [AUTO] means match the user's language on that channel.
 * Each channel is independent; channels are never forced to match each other.
 */
enum class AssistantLanguage(val key: String, val labelEn: String, val labelBn: String) {
    BENGALI("bn", "Bengali", "বাংলা"),
    ENGLISH("en", "English", "English"),
    HINDI("hi", "Hindi", "हिन्दी"),
    AUTO("auto", "Automatic", "স্বয়ংক্রিয়"),
    NONE("none", "None", "কোনোটিই নয়");

    companion object {
        fun fromKey(raw: String?): AssistantLanguage? =
            entries.firstOrNull { it.key == raw?.trim()?.lowercase().orEmpty() }

        fun normalizeChannel(raw: String?, fallback: AssistantLanguage = BENGALI): AssistantLanguage {
            val parsed = fromKey(raw) ?: return fallback
            return if (parsed == NONE) fallback else parsed
        }
    }
}

enum class AssistantExpressiveStyle(val key: String, val labelEn: String, val labelBn: String) {
    NATURAL("natural", "Natural", "স্বাভাবিক"),
    CALM("calm", "Calm", "শান্ত"),
    EXPRESSIVE("expressive", "Expressive", "অভিব্যক্তিপূর্ণ");

    companion object {
        fun fromKey(raw: String?): AssistantExpressiveStyle? =
            entries.firstOrNull { it.key == raw?.trim()?.lowercase().orEmpty() }
    }
}

enum class OrbColorPreset(val key: String, val labelEn: String, val labelBn: String) {
    EMERALD_CYAN("emerald_cyan", "Emerald & Cyan", "এমারল্ড ও সায়ান"),
    OCEAN_BLUE("ocean_blue", "Ocean Blue", "ওশান ব্লু"),
    VIOLET_GLOW("violet_glow", "Violet Glow", "ভায়োলেট গ্লো"),
    GOLD_ONYX("gold_onyx", "Gold Onyx", "গোল্ড ওনিক্স"),
    MONOCHROME("monochrome", "Monochrome", "মনোক্রোম");

    companion object {
        fun fromKey(raw: String?): OrbColorPreset? =
            entries.firstOrNull { it.key == raw?.trim()?.lowercase().orEmpty() }
    }
}

enum class AssistantAnimationStyle(val key: String, val labelEn: String, val labelBn: String) {
    CALM("calm", "Calm", "শান্ত"),
    BALANCED("balanced", "Balanced", "সামঞ্জস্যপূর্ণ"),
    ENERGETIC("energetic", "Energetic", "প্রাণবন্ত");

    companion object {
        fun fromKey(raw: String?): AssistantAnimationStyle? =
            entries.firstOrNull { it.key == raw?.trim()?.lowercase().orEmpty() }
    }
}

data class AssistantBehavior(
    val formality: AssistantFormality = AssistantFormality.BALANCED,
    val responseLength: AssistantResponseLength = AssistantResponseLength.BALANCED,
    val toneStyle: AssistantToneStyle = AssistantToneStyle.FRIENDLY,
    val emotionalExpression: AssistantEmotionalExpression = AssistantEmotionalExpression.MODERATE,
    val humorLevel: AssistantHumorLevel = AssistantHumorLevel.LIGHT,
    val initiative: AssistantInitiative = AssistantInitiative.BALANCED,
    /** Whether the assistant may greet/initiate when the user opens a session. Prompt-level only. */
    val mayInitiateOnOpen: Boolean = false,
    /** Preferred name the assistant should use when addressing the user. Separate from the user profile name. */
    val preferredUserAddressName: String? = null,
    /** User-defined conversation boundaries / topics to avoid. Sanitized before prompt use. */
    val boundaries: String? = null
)

data class AssistantLanguages(
    val spoken: AssistantLanguage = AssistantLanguage.BENGALI,
    val text: AssistantLanguage = AssistantLanguage.BENGALI,
    val voice: AssistantLanguage = AssistantLanguage.BENGALI
)

data class AssistantVoiceConfig(
    /** Must be one of the genuinely supported Gemini Live prebuilt voices ([JoyaVoice]). */
    val voiceName: String = JoyaVoice.DEFAULT.apiName,
    val expressiveStyle: AssistantExpressiveStyle = AssistantExpressiveStyle.NATURAL,
    /** Optional prompt accent hint key; null means no accent preference. */
    val accentKey: String? = null
)

data class AssistantAppearance(
    val orbStyleKey: String = OrbStyle.DEFAULT.storageKey,
    val orbColorPreset: OrbColorPreset = OrbColorPreset.EMERALD_CYAN,
    val animationStyle: AssistantAnimationStyle = AssistantAnimationStyle.BALANCED,
    val themeMode: AponThemeMode = AponThemeMode.SYSTEM,
    val themeStyleKey: String = AppThemeStyle.DEFAULT.storageKey
)

data class AssistantMemoryPreference(
    val enabled: Boolean = true,
    /** Ask for explicit confirmation before saving important personal information. */
    val askBeforeSavingImportant: Boolean = true,
    val personalEnabled: Boolean = true,
    val conversationEnabled: Boolean = true,
    val preferenceEnabled: Boolean = true,
    val longTermEnabled: Boolean = true,
    val adaptiveLearningEnabled: Boolean = true
)

/**
 * The user's own personalized assistant identity and preferences.
 * Strictly separate from [com.aponai.assistant.features.profile.UserProfile]
 * (the human user's profile) and from Google authentication identity.
 *
 * Local-only fields (not part of the approved Firestore schema yet):
 * [greetingMessage], [AssistantBehavior.mayInitiateOnOpen] and
 * [AssistantMemoryPreference.askBeforeSavingImportant]. They are stored in the
 * local JSON document and used by the prompt, but omitted from cloud payloads
 * so Firestore rules (`hasOnly` field lists) are never violated.
 */
data class AssistantProfile(
    val assistantId: String = AssistantIds.DEFAULT_ASSISTANT_ID,
    val assistantName: String = "",
    val assistantNameBn: String? = null,
    val wakeAliases: List<String> = emptyList(),
    val presentation: AssistantPresentation = AssistantPresentation.NEUTRAL,
    val avatarId: String = AVATAR_ORB_DEFAULT,
    val personalities: List<PersonalityTrait> = listOf(
        PersonalityTrait.FRIENDLY,
        PersonalityTrait.SUPPORTIVE
    ),
    val customPersonality: String? = null,
    val introduction: String? = null,
    val greetingMessage: String? = null,
    val behavior: AssistantBehavior = AssistantBehavior(),
    val languages: AssistantLanguages = AssistantLanguages(),
    val voice: AssistantVoiceConfig = AssistantVoiceConfig(),
    val appearance: AssistantAppearance = AssistantAppearance(),
    val memory: AssistantMemoryPreference = AssistantMemoryPreference(),
    val version: Int = 1,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
) {
    companion object {
        const val AVATAR_ORB_DEFAULT = "orb_default"
        const val AVATAR_BRAND_LOGO = "brand_logo"
        const val AVATAR_FIBONACCI = "orb_fibonacci"
    }
}

data class AssistantValidationOutcome(
    val isValid: Boolean,
    val normalizedProfile: AssistantProfile? = null,
    val fieldErrors: Map<String, String> = emptyMap()
)

/**
 * Pure JVM-testable validation, sanitization and Phase 2 Firestore
 * (`assistant/main`, `assistant/settings`, `assistant/voice`) serialization.
 */
object AssistantProfileValidator {

    const val FIELD_NAME = "assistantName"
    const val FIELD_NAME_BN = "assistantNameBn"
    const val FIELD_AVATAR = "avatarId"
    const val FIELD_TRAITS = "personalities"
    const val FIELD_CUSTOM_PERSONALITY = "customPersonality"
    const val FIELD_INTRODUCTION = "introduction"
    const val FIELD_GREETING = "greetingMessage"
    const val FIELD_ADDRESS_NAME = "preferredUserAddressName"
    const val FIELD_BOUNDARIES = "boundaries"
    const val FIELD_VOICE = "voiceName"
    const val FIELD_ORB = "orbStyle"
    const val FIELD_THEME_STYLE = "themeStyle"
    const val FIELD_LANGUAGES = "languages"

    const val MAX_NAME = 40
    const val MAX_NAME_BN = 40
    const val MAX_CUSTOM_PERSONALITY = 300
    const val MAX_INTRODUCTION = 250
    const val MAX_GREETING = 250
    const val MAX_ADDRESS_NAME = 40
    const val MAX_BOUNDARIES = 500
    const val MAX_TRAITS = 5
    const val MAX_AVATAR_REF = 256

    val ALLOWED_ACCENT_KEYS = setOf("bangladeshi_bengali", "indian_bengali", "neutral_english")

    private val SENSITIVE_CREDENTIAL_PATTERN = Regex(
        """AIza[0-9A-Za-z_\-]{12,}|\bsk-[A-Za-z0-9_\-]{12,}\b|\b(password|passcode|pin|otp|cvv|secret[_ ]?key)\s*[:=]\s*\S+""",
        RegexOption.IGNORE_CASE
    )

    private val PRESET_AVATAR_REGEX = Regex("""^[a-zA-Z0-9_.-]{1,64}$""")

    /** Supported Gemini voices for the wizard: exactly the implemented [JoyaVoice] set. */
    fun supportedVoices(): List<JoyaVoice> = JoyaVoice.entries.toList()

    fun isSupportedVoice(raw: String?): Boolean = JoyaVoice.findByName(raw) != null

    fun deriveWakeAliases(name: String, nameBn: String? = null): List<String> {
        val tokens = mutableListOf<String>()
        fun addToken(raw: String) {
            val clean = raw.trim().lowercase()
            if (clean.length in 2..40 && clean !in tokens) tokens += clean
        }
        val cleanName = sanitizeSingleLine(name, MAX_NAME)
        cleanName.split(Regex("""[^\p{L}\p{N}_]+""")).firstOrNull()?.let { addToken(it) }
        addToken(cleanName)
        nameBn?.let { bn ->
            val cleanBn = sanitizeSingleLine(bn, MAX_NAME_BN)
            cleanBn.split(Regex("""[^\p{L}\p{N}_]+""")).firstOrNull()?.let { addToken(it) }
            addToken(cleanBn)
        }
        return tokens.take(8)
    }

    fun isSafeAvatarRef(raw: String?): Boolean {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty() || clean.length > MAX_AVATAR_REF || clean.contains("..")) return false
        return clean.matches(PRESET_AVATAR_REGEX) || clean.startsWith("https://")
    }

    fun validateForCreate(draft: AssistantProfile): AssistantValidationOutcome {
        val errors = linkedMapOf<String, String>()

        val cleanName = sanitizeSingleLine(draft.assistantName, MAX_NAME + 1)
        when {
            cleanName.isEmpty() -> errors[FIELD_NAME] = "assistant_name_required"
            cleanName.length > MAX_NAME -> errors[FIELD_NAME] = "assistant_name_too_long"
            SENSITIVE_CREDENTIAL_PATTERN.containsMatchIn(cleanName) ->
                errors[FIELD_NAME] = "sensitive_text_not_allowed"
        }

        val cleanNameBn = optionalBoundedSanitized(
            draft.assistantNameBn, MAX_NAME_BN, FIELD_NAME_BN, errors
        )

        val cleanAvatar = draft.avatarId.trim()
        if (!isSafeAvatarRef(cleanAvatar)) errors[FIELD_AVATAR] = "invalid_avatar"

        val distinctTraits = draft.personalities.distinct()
        when {
            distinctTraits.isEmpty() -> errors[FIELD_TRAITS] = "personality_required"
            distinctTraits.size > MAX_TRAITS -> errors[FIELD_TRAITS] = "too_many_personality_traits"
        }

        val cleanCustom = optionalBoundedSanitized(
            draft.customPersonality, MAX_CUSTOM_PERSONALITY, FIELD_CUSTOM_PERSONALITY, errors
        )
        if (PersonalityTrait.CUSTOM in distinctTraits && cleanCustom.isNullOrBlank()) {
            errors[FIELD_CUSTOM_PERSONALITY] = "custom_personality_required"
        }

        val cleanIntro = optionalBoundedSanitized(draft.introduction, MAX_INTRODUCTION, FIELD_INTRODUCTION, errors)
        val cleanGreeting = optionalBoundedSanitized(draft.greetingMessage, MAX_GREETING, FIELD_GREETING, errors)
        val cleanAddress = optionalBoundedSanitized(
            draft.behavior.preferredUserAddressName, MAX_ADDRESS_NAME, FIELD_ADDRESS_NAME, errors
        )
        val cleanBoundaries = optionalBoundedSanitized(
            draft.behavior.boundaries, MAX_BOUNDARIES, FIELD_BOUNDARIES, errors
        )

        if (draft.languages.spoken == AssistantLanguage.NONE ||
            draft.languages.text == AssistantLanguage.NONE ||
            draft.languages.voice == AssistantLanguage.NONE
        ) {
            errors[FIELD_LANGUAGES] = "language_selection_required"
        }

        val resolvedVoice = JoyaVoice.findByName(draft.voice.voiceName)
        if (resolvedVoice == null) {
            errors[FIELD_VOICE] = "supported_voice_required"
        }

        val accentKey = draft.voice.accentKey?.trim()?.lowercase()
        if (!accentKey.isNullOrBlank() && accentKey !in ALLOWED_ACCENT_KEYS) {
            errors[FIELD_VOICE] = "unsupported_accent_preference"
        }

        if (OrbStyle.entries.none { it.storageKey == draft.appearance.orbStyleKey }) {
            errors[FIELD_ORB] = "unsupported_orb_style"
        }
        if (AppThemeStyle.entries.none { it.storageKey == draft.appearance.themeStyleKey }) {
            errors[FIELD_THEME_STYLE] = "unsupported_theme_style"
        }

        if (errors.isNotEmpty()) {
            return AssistantValidationOutcome(isValid = false, fieldErrors = errors)
        }

        return AssistantValidationOutcome(
            isValid = true,
            normalizedProfile = draft.copy(
                assistantId = AssistantIds.generateAssistantId(),
                assistantName = cleanName,
                assistantNameBn = cleanNameBn,
                wakeAliases = deriveWakeAliases(cleanName, cleanNameBn),
                avatarId = cleanAvatar,
                personalities = distinctTraits,
                customPersonality = cleanCustom,
                introduction = cleanIntro,
                greetingMessage = cleanGreeting,
                behavior = draft.behavior.copy(
                    preferredUserAddressName = cleanAddress,
                    boundaries = cleanBoundaries
                ),
                languages = AssistantLanguages(
                    spoken = AssistantLanguage.normalizeChannel(draft.languages.spoken.key),
                    text = AssistantLanguage.normalizeChannel(draft.languages.text.key),
                    voice = AssistantLanguage.normalizeChannel(draft.languages.voice.key)
                ),
                voice = draft.voice.copy(
                    voiceName = resolvedVoice!!.apiName,
                    accentKey = accentKey?.takeIf { it.isNotBlank() }
                ),
                version = draft.version.coerceAtLeast(1)
            )
        )
    }

    // ------------------------------------------------------------------ cloud maps

    /**
     * `users/{uid}/assistant/main` payload. Timestamp fields are added by the
     * repository (server timestamps / preserved creation time) so update
     * immutability rules hold. Optional fields are omitted when blank.
     */
    fun toCloudMainMap(profile: AssistantProfile, nextVersion: Int): Map<String, Any?> = buildMap {
        put("assistantId", AssistantIds.DEFAULT_ASSISTANT_ID)
        put("assistantName", sanitizeSingleLine(profile.assistantName, MAX_NAME))
        profile.assistantNameBn?.takeIf { it.isNotBlank() }?.let {
            put("assistantNameBn", sanitizeSingleLine(it, MAX_NAME_BN))
        }
        val aliases = profile.wakeAliases.map { sanitizeSingleLine(it, 40) }
            .filter { it.length in 1..40 }.distinct().take(8)
        if (aliases.isNotEmpty()) put("wakeAliases", aliases)
        put("presentation", profile.presentation.key)
        put("avatarId", profile.avatarId.takeIf { isSafeAvatarRef(it) } ?: AssistantProfile.AVATAR_ORB_DEFAULT)
        put(
            "personalities",
            profile.personalities.distinct().take(MAX_TRAITS).map { it.key }
                .ifEmpty { listOf(PersonalityTrait.FRIENDLY.key) }
        )
        profile.customPersonality?.takeIf { it.isNotBlank() }?.let {
            put("customPersonality", PromptBuilder.sanitizePromptNote(it).take(MAX_CUSTOM_PERSONALITY))
        }
        profile.introduction?.takeIf { it.isNotBlank() }?.let {
            put("introduction", PromptBuilder.sanitizePromptNote(it).take(MAX_INTRODUCTION))
        }
        put("version", nextVersion.coerceAtLeast(1))
    }

    /** `users/{uid}/assistant/settings` payload (rules-required fields only plus safe optionals). */
    fun toCloudSettingsMap(profile: AssistantProfile, nextVersion: Int): Map<String, Any?> = buildMap {
        put("formality", profile.behavior.formality.key)
        put("responseLength", profile.behavior.responseLength.key)
        put("toneStyle", profile.behavior.toneStyle.key)
        put("emotionalExpression", profile.behavior.emotionalExpression.key)
        put("humorLevel", profile.behavior.humorLevel.key)
        put("conversationInitiative", profile.behavior.initiative.key)
        profile.behavior.boundaries?.takeIf { it.isNotBlank() }?.let {
            put("customInstructions", PromptBuilder.sanitizePromptNote(it).take(MAX_BOUNDARIES))
        }
        profile.behavior.preferredUserAddressName?.takeIf { it.isNotBlank() }?.let {
            put("userAddressing", sanitizeSingleLine(it, MAX_ADDRESS_NAME))
        }
        put("primaryLanguage", profile.languages.text.key)
        put(
            "secondaryLanguage",
            if (profile.languages.spoken == profile.languages.text) "none" else profile.languages.spoken.key
        )
        put("orbStyle", profile.appearance.orbStyleKey)
        put("orbColorPreset", profile.appearance.orbColorPreset.key)
        put("animationStyle", profile.appearance.animationStyle.key)
        put("themeMode", profile.appearance.themeMode.storageKey)
        put("themeStyle", profile.appearance.themeStyleKey)
        val mem = profile.memory
        put("personalMemoryEnabled", mem.enabled && mem.personalEnabled)
        put("conversationMemoryEnabled", mem.enabled && mem.conversationEnabled)
        put("preferenceMemoryEnabled", mem.enabled && mem.preferenceEnabled)
        put("longTermMemoryEnabled", mem.enabled && mem.longTermEnabled)
        put("adaptiveLearningEnabled", mem.enabled && mem.adaptiveLearningEnabled)
        put("version", nextVersion.coerceAtLeast(1))
    }

    /** `users/{uid}/assistant/voice` payload. No speed/pitch fields exist in the API or rules. */
    fun toCloudVoiceMap(profile: AssistantProfile, nextVersion: Int): Map<String, Any?> = buildMap {
        val voice = JoyaVoice.findByName(profile.voice.voiceName) ?: JoyaVoice.DEFAULT
        put("voiceName", voice.apiName)
        put("voicePresentation", profile.presentation.key)
        put("speakingLanguage", profile.languages.voice.key)
        profile.voice.accentKey?.takeIf { it in ALLOWED_ACCENT_KEYS }?.let {
            put("accentPreference", it)
        }
        put("expressiveStyle", profile.voice.expressiveStyle.key)
        put("version", nextVersion.coerceAtLeast(1))
    }

    fun fromFirestoreMaps(
        main: Map<String, Any?>?,
        settings: Map<String, Any?>?,
        voiceDoc: Map<String, Any?>?
    ): AssistantProfile? {
        if (main == null) return null
        val name = sanitizeSingleLine((main["assistantName"] as? String).orEmpty(), MAX_NAME)
        if (name.isEmpty()) return null

        val traits = ((main["personalities"] as? List<*>)?.mapNotNull { item ->
            (item as? String)?.let { PersonalityTrait.fromKey(it) }
        } ?: emptyList()).distinct().take(MAX_TRAITS)
        val aliases = ((main["wakeAliases"] as? List<*>)?.mapNotNull { item ->
            (item as? String)?.trim()?.lowercase()?.takeIf { it.length in 1..40 }
        } ?: emptyList()).distinct().take(8)

        val mainLang = AssistantLanguage.normalizeChannel(main["primaryLanguage"] as? String)
        val textLang = if (settings != null) {
            AssistantLanguage.normalizeChannel(settings["primaryLanguage"] as? String, mainLang)
        } else {
            mainLang
        }
        val secondaryRaw = (settings?.get("secondaryLanguage") as? String)?.trim()?.lowercase()
        val spokenLang = when {
            secondaryRaw.isNullOrBlank() || secondaryRaw == "none" -> textLang
            else -> AssistantLanguage.normalizeChannel(secondaryRaw, textLang)
        }
        val voiceLang = AssistantLanguage.normalizeChannel(
            voiceDoc?.get("speakingLanguage") as? String, textLang
        )

        val resolvedVoice = JoyaVoice.findByName(voiceDoc?.get("voiceName") as? String) ?: JoyaVoice.DEFAULT
        val orbKey = (settings?.get("orbStyle") as? String)?.trim()?.lowercase()
        val themeKey = (settings?.get("themeStyle") as? String)?.trim()?.lowercase()

        fun boolField(key: String, default: Boolean): Boolean =
            (settings?.get(key) as? Boolean) ?: default

        val personalMem = boolField("personalMemoryEnabled", true)
        val conversationMem = boolField("conversationMemoryEnabled", true)
        val preferenceMem = boolField("preferenceMemoryEnabled", true)
        val longTermMem = boolField("longTermMemoryEnabled", true)
        val adaptiveMem = boolField("adaptiveLearningEnabled", true)
        val anyMemoryLayerEnabled = personalMem || conversationMem || preferenceMem || longTermMem || adaptiveMem
        return AssistantProfile(
            assistantId = AssistantIds.DEFAULT_ASSISTANT_ID,
            assistantName = name,
            assistantNameBn = (main["assistantNameBn"] as? String)?.trim()?.take(MAX_NAME_BN)?.takeIf { it.isNotEmpty() },
            wakeAliases = aliases,
            presentation = AssistantPresentation.fromKey(main["presentation"] as? String)
                ?: AssistantPresentation.NEUTRAL,
            avatarId = (main["avatarId"] as? String)?.trim()
                ?.takeIf { isSafeAvatarRef(it) } ?: AssistantProfile.AVATAR_ORB_DEFAULT,
            personalities = traits.ifEmpty { listOf(PersonalityTrait.FRIENDLY) },
            customPersonality = (main["customPersonality"] as? String)?.trim()
                ?.take(MAX_CUSTOM_PERSONALITY)?.takeIf { it.isNotEmpty() },
            introduction = (main["introduction"] as? String)?.trim()
                ?.take(MAX_INTRODUCTION)?.takeIf { it.isNotEmpty() },
            behavior = AssistantBehavior(
                formality = AssistantFormality.fromKey(settings?.get("formality") as? String)
                    ?: AssistantFormality.BALANCED,
                responseLength = AssistantResponseLength.fromKey(settings?.get("responseLength") as? String)
                    ?: AssistantResponseLength.BALANCED,
                toneStyle = AssistantToneStyle.fromKey(settings?.get("toneStyle") as? String)
                    ?: AssistantToneStyle.FRIENDLY,
                emotionalExpression = AssistantEmotionalExpression.fromKey(
                    settings?.get("emotionalExpression") as? String
                ) ?: AssistantEmotionalExpression.MODERATE,
                humorLevel = AssistantHumorLevel.fromKey(settings?.get("humorLevel") as? String)
                    ?: AssistantHumorLevel.LIGHT,
                initiative = AssistantInitiative.fromKey(settings?.get("conversationInitiative") as? String)
                    ?: AssistantInitiative.BALANCED,
                preferredUserAddressName = (settings?.get("userAddressing") as? String)?.trim()
                    ?.take(MAX_ADDRESS_NAME)?.takeIf { it.isNotEmpty() },
                boundaries = (settings?.get("customInstructions") as? String)?.trim()
                    ?.take(MAX_BOUNDARIES)?.takeIf { it.isNotEmpty() }
            ),
            languages = AssistantLanguages(spoken = spokenLang, text = textLang, voice = voiceLang),
            voice = AssistantVoiceConfig(
                voiceName = resolvedVoice.apiName,
                expressiveStyle = AssistantExpressiveStyle.fromKey(
                    voiceDoc?.get("expressiveStyle") as? String
                ) ?: AssistantExpressiveStyle.NATURAL,
                accentKey = (voiceDoc?.get("accentPreference") as? String)?.trim()?.lowercase()
                    ?.takeIf { it in ALLOWED_ACCENT_KEYS }
            ),
            appearance = AssistantAppearance(
                orbStyleKey = OrbStyle.entries.firstOrNull { it.storageKey == orbKey }?.storageKey
                    ?: OrbStyle.DEFAULT.storageKey,
                orbColorPreset = OrbColorPreset.fromKey(settings?.get("orbColorPreset") as? String)
                    ?: OrbColorPreset.EMERALD_CYAN,
                animationStyle = AssistantAnimationStyle.fromKey(settings?.get("animationStyle") as? String)
                    ?: AssistantAnimationStyle.BALANCED,
                themeMode = when ((settings?.get("themeMode") as? String)?.trim()?.lowercase()) {
                    "dark" -> AponThemeMode.DARK
                    "light" -> AponThemeMode.LIGHT
                    else -> AponThemeMode.SYSTEM
                },
                themeStyleKey = AppThemeStyle.entries.firstOrNull { it.storageKey == themeKey }?.storageKey
                    ?: AppThemeStyle.DEFAULT.storageKey
            ),
            memory = AssistantMemoryPreference(
                enabled = anyMemoryLayerEnabled,
                personalEnabled = personalMem,
                conversationEnabled = conversationMem,
                preferenceEnabled = preferenceMem,
                longTermEnabled = longTermMem,
                adaptiveLearningEnabled = adaptiveMem
            ),
            version = ((main["version"] as? Number)?.toInt() ?: 1).coerceAtLeast(1),
            createdAtMs = extractTimestampMs(main["createdAt"]) ?: 0L,
            updatedAtMs = extractTimestampMs(main["updatedAt"]) ?: 0L
        )
    }

    private fun extractTimestampMs(value: Any?): Long? = when (value) {
        is Number -> value.toLong()
        is com.google.firebase.Timestamp -> value.toDate().time
        is java.util.Date -> value.time
        else -> null
    }

    private fun optionalBoundedSanitized(
        raw: String?,
        maxLen: Int,
        field: String,
        errors: MutableMap<String, String>
    ): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        if (trimmed.length > maxLen) {
            errors[field] = "text_too_long"
            return null
        }
        if (SENSITIVE_CREDENTIAL_PATTERN.containsMatchIn(trimmed)) {
            errors[field] = "sensitive_text_not_allowed"
            return null
        }
        return PromptBuilder.sanitizePromptNote(trimmed).take(maxLen).ifEmpty { null }
    }

    private fun sanitizeSingleLine(raw: String, maxLen: Int): String {
        return PromptBuilder.sanitizePromptNote(raw)
            .replace('\n', ' ')
            .replace('\r', ' ')
            .trim()
            .take(maxLen)
    }
}

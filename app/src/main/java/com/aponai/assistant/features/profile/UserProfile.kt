package com.aponai.assistant.features.profile

import androidx.annotation.StringRes
import com.aponai.assistant.R
import com.aponai.assistant.core.firebase.AuthenticatedUser
import com.aponai.assistant.tools.PromptBuilder
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

/**
 * Explicitly user-selected gender / identity options.
 * Never inferred automatically from Google Account metadata.
 */
enum class GenderIdentity(
    val key: String,
    @StringRes val labelRes: Int
) {
    FEMALE("female", R.string.profile_gender_female),
    MALE("male", R.string.profile_gender_male),
    NON_BINARY("non_binary", R.string.profile_gender_non_binary),
    CUSTOM("custom", R.string.profile_gender_custom),
    PREFER_NOT_TO_SAY("prefer_not_to_say", R.string.profile_gender_prefer_not_to_say);

    companion object {
        fun fromKey(raw: String?): GenderIdentity? {
            val clean = raw?.trim()?.lowercase().orEmpty()
            if (clean.isEmpty()) return null
            return entries.firstOrNull { it.key == clean }
        }
    }
}

enum class StorageUploadStatus {
    NONE,
    GOOGLE_PHOTO_LINKED,
    LOCAL_PREVIEW_ONLY_STORAGE_BLOCKED,
    VALIDATION_FAILED
}

data class UserProfile(
    val fullName: String = "",
    val genderIdentity: GenderIdentity? = null,
    val customGenderLabel: String? = null,
    val photoUrl: String? = null,
    val localPhotoUri: String? = null,
    val dateOfBirth: String? = null,
    val preferredLanguage: String = "bn",
    val country: String? = null,
    val timezone: String? = null,
    val bioNote: String? = null,
    val version: Int = 1,
    val updatedAtMs: Long = 0L
)

data class ProfileValidationOutcome(
    val isValid: Boolean,
    val normalizedProfile: UserProfile? = null,
    val fieldErrors: Map<String, String> = emptyMap()
)

/**
 * Pure JVM-testable validation, sanitization, Google-prefill rules,
 * and Firestore `users/{uid}/profile/main` serialization.
 */
object UserProfileValidator {

    const val FIELD_FULL_NAME = "fullName"
    const val FIELD_GENDER = "genderIdentity"
    const val FIELD_CUSTOM_GENDER = "customGenderLabel"
    const val FIELD_DOB = "dateOfBirth"
    const val FIELD_COUNTRY = "country"
    const val FIELD_TIMEZONE = "timezone"
    const val FIELD_BIO = "bioNote"
    const val FIELD_PHOTO = "photoUrl"

    const val MAX_FULL_NAME = 80
    const val MAX_CUSTOM_GENDER = 40
    const val MAX_COUNTRY = 64
    const val MAX_TIMEZONE = 64
    const val MAX_BIO = 200
    const val MAX_PHOTO_URL = 512
    const val MAX_PHOTO_BYTES = 2L * 1024L * 1024L // 2 MB

    private val ALLOWED_PHOTO_MIMES = setOf("image/jpeg", "image/jpg", "image/png", "image/webp")
    private val ALLOWED_LANGUAGES = setOf("bn", "en", "hi")
    private val ISO_DATE_REGEX = Regex("""^(\d{4})-(\d{2})-(\d{2})$""")
    private val SENSITIVE_CREDENTIAL_PATTERN = Regex(
        """AIza[0-9A-Za-z_\-]{12,}|\bsk-[A-Za-z0-9_\-]{12,}\b|\b(password|passcode|pin|otp|cvv|secret[_ ]?key)\s*[:=]\s*\S+""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Prefills ONLY name and optional Google photo URL from Google auth.
     * Deliberately leaves genderIdentity, dateOfBirth, and bioNote unset/null so
     * personal attributes are never inferred from Google identity.
     */
    fun prefillFromGoogle(
        user: AuthenticatedUser?,
        preferredLanguage: String = "bn",
        defaultTimezone: String = TimeZone.getDefault().id
    ): UserProfile {
        val safeName = sanitizeSingleLine(user?.displayName.orEmpty(), MAX_FULL_NAME)
        val safePhoto = sanitizePhotoUrl(user?.photoUrl)
        val safeLang = normalizeLanguage(preferredLanguage)
        val safeTz = sanitizeSingleLine(defaultTimezone, MAX_TIMEZONE).ifEmpty { null }
        return UserProfile(
            fullName = safeName,
            genderIdentity = null,
            customGenderLabel = null,
            photoUrl = safePhoto,
            localPhotoUri = null,
            dateOfBirth = null,
            preferredLanguage = safeLang,
            country = null,
            timezone = safeTz,
            bioNote = null,
            version = 1,
            updatedAtMs = 0L
        )
    }

    fun validateForSave(
        draft: UserProfile,
        skipGenderWithPreferNotToSay: Boolean = false,
        currentYear: Int = Calendar.getInstance().get(Calendar.YEAR),
        requireGender: Boolean = true
    ): ProfileValidationOutcome {
        val errors = linkedMapOf<String, String>()

        val cleanName = sanitizeSingleLine(draft.fullName, MAX_FULL_NAME + 1)
        if (cleanName.isEmpty()) {
            errors[FIELD_FULL_NAME] = "full_name_required"
        } else if (cleanName.length > MAX_FULL_NAME) {
            errors[FIELD_FULL_NAME] = "full_name_too_long"
        } else if (SENSITIVE_CREDENTIAL_PATTERN.containsMatchIn(cleanName)) {
            errors[FIELD_FULL_NAME] = "sensitive_text_not_allowed"
        }

        val resolvedGender = draft.genderIdentity ?: if (skipGenderWithPreferNotToSay) {
            GenderIdentity.PREFER_NOT_TO_SAY
        } else {
            null
        }
        if (resolvedGender == null && requireGender) {
            errors[FIELD_GENDER] = "gender_selection_required"
        }

        val cleanCustomGender = if (resolvedGender == GenderIdentity.CUSTOM) {
            val rawCustom = sanitizeSingleLine(draft.customGenderLabel.orEmpty(), MAX_CUSTOM_GENDER + 1)
            if (rawCustom.isEmpty()) {
                errors[FIELD_CUSTOM_GENDER] = "custom_gender_required"
                null
            } else if (rawCustom.length > MAX_CUSTOM_GENDER) {
                errors[FIELD_CUSTOM_GENDER] = "custom_gender_too_long"
                null
            } else {
                rawCustom
            }
        } else {
            null
        }

        val rawDob = draft.dateOfBirth?.trim().orEmpty()
        val cleanDob = if (rawDob.isEmpty()) {
            null
        } else if (!isValidIsoBirthDate(rawDob, currentYear)) {
            errors[FIELD_DOB] = "invalid_date_of_birth"
            null
        } else {
            rawDob
        }

        val rawCountry = draft.country?.trim().orEmpty()
        val cleanCountry = when {
            rawCountry.isEmpty() -> null
            rawCountry.length > MAX_COUNTRY -> {
                errors[FIELD_COUNTRY] = "country_too_long"
                null
            }
            else -> sanitizeSingleLine(rawCountry, MAX_COUNTRY)
        }

        val rawTz = draft.timezone?.trim().orEmpty()
        val cleanTz = when {
            rawTz.isEmpty() -> null
            rawTz.length > MAX_TIMEZONE -> {
                errors[FIELD_TIMEZONE] = "timezone_too_long"
                null
            }
            else -> sanitizeSingleLine(rawTz, MAX_TIMEZONE)
        }

        val rawBio = draft.bioNote?.trim().orEmpty()
        val cleanBio = when {
            rawBio.isEmpty() -> null
            rawBio.length > MAX_BIO -> {
                errors[FIELD_BIO] = "bio_too_long"
                null
            }
            SENSITIVE_CREDENTIAL_PATTERN.containsMatchIn(rawBio) -> {
                errors[FIELD_BIO] = "sensitive_text_not_allowed"
                null
            }
            else -> PromptBuilder.sanitizePromptNote(rawBio).take(MAX_BIO).ifEmpty { null }
        }

        val cleanPhotoUrl = if (draft.photoUrl.isNullOrBlank()) {
            null
        } else {
            sanitizePhotoUrl(draft.photoUrl).also {
                if (it == null) errors[FIELD_PHOTO] = "invalid_photo_url"
            }
        }

        if (errors.isNotEmpty()) {
            return ProfileValidationOutcome(isValid = false, fieldErrors = errors)
        }

        return ProfileValidationOutcome(
            isValid = true,
            normalizedProfile = UserProfile(
                fullName = cleanName,
                genderIdentity = resolvedGender,
                customGenderLabel = cleanCustomGender,
                photoUrl = cleanPhotoUrl,
                localPhotoUri = draft.localPhotoUri?.takeIf { it.isNotBlank() },
                dateOfBirth = cleanDob,
                preferredLanguage = normalizeLanguage(draft.preferredLanguage),
                country = cleanCountry,
                timezone = cleanTz,
                bioNote = cleanBio,
                version = draft.version.coerceAtLeast(1),
                updatedAtMs = draft.updatedAtMs
            )
        )
    }

    fun validateLocalPhotoCandidate(mimeType: String?, sizeBytes: Long): Result<Unit> {
        val normMime = mimeType?.trim()?.lowercase().orEmpty()
        if (normMime !in ALLOWED_PHOTO_MIMES) {
            return Result.failure(IllegalArgumentException("unsupported_image_type"))
        }
        if (sizeBytes <= 0L) {
            return Result.failure(IllegalArgumentException("empty_image_file"))
        }
        if (sizeBytes > MAX_PHOTO_BYTES) {
            return Result.failure(IllegalArgumentException("image_too_large_max_2mb"))
        }
        return Result.success(Unit)
    }

    fun isValidIsoBirthDate(raw: String, currentYear: Int = Calendar.getInstance().get(Calendar.YEAR)): Boolean {
        val match = ISO_DATE_REGEX.matchEntire(raw.trim()) ?: return false
        val year = match.groupValues[1].toIntOrNull() ?: return false
        val month = match.groupValues[2].toIntOrNull() ?: return false
        val day = match.groupValues[3].toIntOrNull() ?: return false
        if (year !in 1900..currentYear) return false
        if (month !in 1..12) return false
        val cal = GregorianCalendar(year, month - 1, 1)
        val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        if (day !in 1..maxDay) return false
        if (year == currentYear) {
            val now = Calendar.getInstance()
            val curMonth = now.get(Calendar.MONTH) + 1
            val curDay = now.get(Calendar.DAY_OF_MONTH)
            if (month > curMonth || (month == curMonth && day > curDay)) return false
        }
        return true
    }

    fun normalizeLanguage(raw: String?): String {
        val clean = raw?.trim()?.lowercase().orEmpty()
        return if (clean in ALLOWED_LANGUAGES) clean else "bn"
    }

    fun sanitizePhotoUrl(raw: String?, ownerUid: String? = null): String? {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty() || clean.length > MAX_PHOTO_URL || clean.contains("..")) return null
        if (clean.startsWith("https://")) return clean
        if (!ownerUid.isNullOrBlank() && clean.startsWith("users/$ownerUid/avatars/")) return clean
        return null
    }

    fun toCloudPayloadMap(
        profile: UserProfile,
        ownerUid: String,
        nextVersion: Int
    ): Map<String, Any?> {
        return buildMap {
            put("fullName", sanitizeSingleLine(profile.fullName, MAX_FULL_NAME))
            put("preferredLanguage", normalizeLanguage(profile.preferredLanguage))
            put("genderIdentity", profile.genderIdentity?.key ?: GenderIdentity.PREFER_NOT_TO_SAY.key)
            if (profile.genderIdentity == GenderIdentity.CUSTOM && !profile.customGenderLabel.isNullOrBlank()) {
                put("customGenderLabel", sanitizeSingleLine(profile.customGenderLabel, MAX_CUSTOM_GENDER))
            } else {
                put("customGenderLabel", null)
            }
            put("photoUrl", sanitizePhotoUrl(profile.photoUrl, ownerUid))
            put("dateOfBirth", profile.dateOfBirth?.takeIf { isValidIsoBirthDate(it) })
            put("country", profile.country?.trim()?.take(MAX_COUNTRY)?.ifEmpty { null })
            put("timezone", profile.timezone?.trim()?.take(MAX_TIMEZONE)?.ifEmpty { null })
            put("bioNote", profile.bioNote?.let { PromptBuilder.sanitizePromptNote(it).take(MAX_BIO).ifEmpty { null } })
            put("version", nextVersion.coerceAtLeast(1))
        }
    }

    fun fromFirestoreMap(authenticatedUid: String, data: Map<String, Any?>?): UserProfile? {
        if (authenticatedUid.isBlank() || data == null) return null
        val fullName = (data["fullName"] as? String)?.trim().orEmpty()
        if (fullName.isEmpty()) return null

        val gender = GenderIdentity.fromKey(data["genderIdentity"] as? String)
        val rawCustomGender = (data["customGenderLabel"] as? String)?.trim()?.take(MAX_CUSTOM_GENDER)
        val rawPhoto = sanitizePhotoUrl(data["photoUrl"] as? String, ownerUid = authenticatedUid)
        val rawDob = (data["dateOfBirth"] as? String)?.trim()?.takeIf { isValidIsoBirthDate(it) }
        val lang = normalizeLanguage(data["preferredLanguage"] as? String)
        val country = (data["country"] as? String)?.trim()?.take(MAX_COUNTRY)?.ifEmpty { null }
        val tz = (data["timezone"] as? String)?.trim()?.take(MAX_TIMEZONE)?.ifEmpty { null }
        val bio = (data["bioNote"] as? String)?.trim()?.take(MAX_BIO)?.ifEmpty { null }
        val ver = (data["version"] as? Number)?.toInt()?.coerceAtLeast(1) ?: 1
        val updatedAtMs = when (val ts = data["updatedAt"]) {
            is Number -> ts.toLong()
            is com.google.firebase.Timestamp -> ts.toDate().time
            is java.util.Date -> ts.time
            else -> (data["updatedAtMs"] as? Number)?.toLong() ?: 0L
        }

        return UserProfile(
            fullName = fullName.take(MAX_FULL_NAME),
            genderIdentity = gender,
            customGenderLabel = if (gender == GenderIdentity.CUSTOM) rawCustomGender else null,
            photoUrl = rawPhoto,
            localPhotoUri = null,
            dateOfBirth = rawDob,
            preferredLanguage = lang,
            country = country,
            timezone = tz,
            bioNote = bio,
            version = ver,
            updatedAtMs = updatedAtMs
        )
    }

    private fun sanitizeSingleLine(raw: String, maxLen: Int): String {
        return PromptBuilder.sanitizePromptNote(raw)
            .replace('\n', ' ')
            .replace('\r', ' ')
            .trim()
            .take(maxLen)
    }
}

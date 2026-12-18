package com.aponai.assistant.features.onboarding

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Gemini API key setup state for the combined onboarding step.
 *
 * The key is only ever handed to [GeminiSetupController]'s save callback, which the app
 * wires to the existing `JoyaPreferences` EncryptedSharedPreferences entry. It is never
 * kept in onboarding state, logs or error messages.
 */
data class GeminiSetupUiState(
    val keyInput: String = "",
    val keyVisible: Boolean = false,
    val testing: Boolean = false,
    val testPassed: Boolean? = null,
    val savedKeyConfigured: Boolean = false,
    val errorCode: String? = null
) {
    val maskedSavedKey: String
        get() = GeminiSetupPolicy.maskApiKey(keyInput)

    /** Never include the raw key in logs or diagnostics. */
    override fun toString(): String =
        "GeminiSetupUiState(keyConfigured=${keyInput.isNotEmpty()}, keyVisible=$keyVisible, " +
            "testing=$testing, testPassed=$testPassed, savedKeyConfigured=$savedKeyConfigured, errorCode=$errorCode)"
}

/** Pure validation / masking rules for the Gemini key setup. */
object GeminiSetupPolicy {
    const val ERROR_EMPTY_KEY = "empty_key"
    const val ERROR_TEST_FAILED = "test_failed"

    /** Returns an error code, or null when the key can be tested. Validity is decided by the live test. */
    fun validateApiKey(raw: String?): String? =
        if (raw?.trim().isNullOrEmpty()) ERROR_EMPTY_KEY else null

    /** Shows only a fixed number of dots and the last four characters, mirroring existing settings UX. */
    fun maskApiKey(raw: String?): String {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return ""
        if (clean.length <= 4) return "•".repeat(clean.length)
        return "•".repeat(8) + clean.takeLast(4)
    }
}

/**
 * Test-and-save coordinator for the Gemini key.
 *
 * @param savedKeyProvider reads the existing encrypted key (never writes it anywhere else).
 * @param saveKey persists the key through the existing encrypted preference store.
 * @param testConnection performs the real Gemini Live setup check.
 */
class GeminiSetupController(
    private val savedKeyProvider: () -> String? = { null },
    private val saveKey: (String) -> Unit = {},
    private val testConnection: suspend (String) -> Boolean = { false },
    private val scope: CoroutineScope
) {
    private val savedKey: String = savedKeyProvider()?.trim().orEmpty()

    private val _state = MutableStateFlow(
        GeminiSetupUiState(
            keyInput = savedKey,
            savedKeyConfigured = savedKey.isNotEmpty()
        )
    )
    val state: StateFlow<GeminiSetupUiState> = _state.asStateFlow()

    fun updateKeyInput(raw: String) {
        _state.value = _state.value.copy(
            keyInput = raw,
            testPassed = null,
            errorCode = null
        )
    }

    fun toggleVisibility() {
        _state.value = _state.value.copy(keyVisible = !_state.value.keyVisible)
    }

    /** Validates, tests once at a time, and saves only after a successful connection test. */
    fun testAndSave() {
        val current = _state.value
        if (current.testing) return
        val validationError = GeminiSetupPolicy.validateApiKey(current.keyInput)
        if (validationError != null) {
            _state.value = current.copy(errorCode = validationError, testPassed = null)
            return
        }
        val candidate = current.keyInput.trim()
        _state.value = current.copy(testing = true, errorCode = null, testPassed = null)
        scope.launch {
            val ok = try {
                testConnection(candidate)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                false
            }
            if (ok) saveKey(candidate)
            _state.value = _state.value.copy(
                testing = false,
                testPassed = ok,
                savedKeyConfigured = ok || _state.value.savedKeyConfigured,
                errorCode = if (ok) null else GeminiSetupPolicy.ERROR_TEST_FAILED
            )
        }
    }
}

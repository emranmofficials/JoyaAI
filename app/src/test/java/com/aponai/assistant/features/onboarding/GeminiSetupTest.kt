package com.aponai.assistant.features.onboarding

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GeminiSetupTest {

    @Test
    fun emptyKeyIsRejectedWithoutTestingOrSaving() = runTest {
        var tested = 0
        var saved: String? = null
        val controller = GeminiSetupController(
            savedKeyProvider = { null },
            saveKey = { saved = it },
            testConnection = { tested++; true },
            scope = this
        )
        controller.updateKeyInput("   ")
        controller.testAndSave()
        assertEquals(GeminiSetupPolicy.ERROR_EMPTY_KEY, controller.state.value.errorCode)
        assertEquals(0, tested)
        assertNull(saved)
        assertNull(controller.state.value.testPassed)
    }

    @Test
    fun successfulTestSavesKeyAndReportsSuccess() = runTest {
        var saved: String? = null
        val controller = GeminiSetupController(
            savedKeyProvider = { null },
            saveKey = { saved = it },
            testConnection = { it == "AIza-good-key" },
            scope = this
        )
        controller.updateKeyInput("AIza-good-key")
        controller.testAndSave()
        advanceUntilIdle()
        assertEquals("AIza-good-key", saved)
        assertEquals(true, controller.state.value.testPassed)
        assertNull(controller.state.value.errorCode)
        assertTrue(controller.state.value.savedKeyConfigured)
        assertFalse(controller.state.value.testing)
    }

    @Test
    fun failedTestDoesNotSaveAndShowsAnError() = runTest {
        var saved: String? = null
        val controller = GeminiSetupController(
            savedKeyProvider = { null },
            saveKey = { saved = it },
            testConnection = { false },
            scope = this
        )
        controller.updateKeyInput("AIza-bad-key")
        controller.testAndSave()
        advanceUntilIdle()
        assertNull(saved)
        assertEquals(false, controller.state.value.testPassed)
        assertEquals(GeminiSetupPolicy.ERROR_TEST_FAILED, controller.state.value.errorCode)
    }

    @Test
    fun duplicateTestRequestsAreIgnoredWhileTesting() = runTest {
        var tested = 0
        val gate = CompletableDeferred<Boolean>()
        val controller = GeminiSetupController(
            savedKeyProvider = { null },
            saveKey = {},
            testConnection = { tested++; gate.await() },
            scope = this
        )
        controller.updateKeyInput("AIza-key")
        controller.testAndSave()
        controller.testAndSave()
        controller.testAndSave()
        runCurrent()
        assertEquals(1, tested)
        gate.complete(true)
        advanceUntilIdle()
        assertEquals(1, tested)
        assertEquals(true, controller.state.value.testPassed)
    }

    @Test
    fun existingSavedKeyIsRestoredMaskedAndNeverLeaked() = runTest {
        val existing = "AIzaExistingSecretKey1234"
        val controller = GeminiSetupController(
            savedKeyProvider = { existing },
            saveKey = {},
            testConnection = { false },
            scope = this
        )
        assertEquals(existing, controller.state.value.keyInput)
        assertTrue(controller.state.value.savedKeyConfigured)

        val masked = GeminiSetupPolicy.maskApiKey(existing)
        assertFalse(masked.contains("ExistingSecret"))
        assertTrue(masked.endsWith("1234"))

        controller.testAndSave()
        advanceUntilIdle()
        assertEquals(GeminiSetupPolicy.ERROR_TEST_FAILED, controller.state.value.errorCode)
        // State rendering for logs/diagnostics must never contain the key.
        assertFalse(controller.state.value.toString().contains(existing))
        assertFalse(controller.state.value.toString().contains("ExistingSecret"))
    }

    @Test
    fun exceptionDuringTestIsTreatedAsFailure() = runTest {
        val controller = GeminiSetupController(
            testConnection = { throw IllegalStateException("boom") },
            scope = this
        )
        controller.updateKeyInput("AIza-key")
        controller.testAndSave()
        advanceUntilIdle()
        assertEquals(false, controller.state.value.testPassed)
        assertEquals(GeminiSetupPolicy.ERROR_TEST_FAILED, controller.state.value.errorCode)
    }

    @Test
    fun visibilityToggleKeepsTheKeyAndEditingResetsStatus() = runTest {
        val controller = GeminiSetupController(scope = this)
        controller.updateKeyInput("AIza-key")
        controller.toggleVisibility()
        assertTrue(controller.state.value.keyVisible)
        assertEquals("AIza-key", controller.state.value.keyInput)
        controller.toggleVisibility()
        assertFalse(controller.state.value.keyVisible)

        controller.updateKeyInput("AIza-key-2")
        assertNull(controller.state.value.testPassed)
        assertNull(controller.state.value.errorCode)
    }
}

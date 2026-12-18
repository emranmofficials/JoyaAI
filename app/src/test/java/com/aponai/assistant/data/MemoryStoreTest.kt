package com.aponai.assistant.data

import com.aponai.assistant.tools.PromptBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * JVM unit tests covering Persistent AI Memory storage, validation, privacy filtering,
 * corruption recovery, atomic persistence, context selection, and PromptBuilder injection.
 */
class MemoryStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun newStore(
        fileName: String = "memories.json",
        enabled: () -> Boolean = { true },
        clock: () -> Long = { System.currentTimeMillis() }
    ): Pair<MemoryStore, File> {
        val file = File(tempFolder.root, fileName)
        return MemoryStore(file, isEnabledProvider = enabled, clock = clock) to file
    }

    @Test
    fun saveAndReloadAcrossRestartPreservesEntryFields() {
        var now = 1_700_000_000_000L
        val (store, file) = newStore(clock = { now })

        val saved = store.rememberFact(fact = "Prefers black tea without sugar", category = "preference")
        assertTrue(saved is MemoryOpResult.Saved)
        val entry = (saved as MemoryOpResult.Saved).entry
        assertFalse(saved.updatedExisting)
        assertEquals("preference", entry.category)
        assertEquals("Prefers black tea without sugar", entry.fact)
        assertEquals(now, entry.createdAt)
        assertEquals(now, entry.updatedAt)
        assertTrue(file.exists())

        // Recreate MemoryStore to simulate app restart
        val reloaded = MemoryStore(file)
        val listed = reloaded.listMemories()
        assertEquals(1, listed.size)
        assertEquals(entry, listed.first())
    }

    @Test
    fun readRecallFiltersAndRanksRelevantMatches() {
        var now = 1000L
        val (store, _) = newStore(clock = { ++now })

        store.rememberFact("Lives in Dhaka", category = "personal")
        store.rememberFact("Works on Kotlin Android apps", category = "work")
        store.rememberFact("Drinks black coffee every morning", category = "preference")

        val coffeeMatches = store.recall("coffee")
        assertEquals(1, coffeeMatches.size)
        assertTrue(coffeeMatches.first().fact.contains("coffee"))

        val workOnly = store.listMemories(category = "work")
        assertEquals(1, workOnly.size)
        assertEquals("work", workOnly.first().category)
    }

    @Test
    fun updateExistingMemoryByIdPreservesCreatedAtAndAvoidsDuplicate() {
        var now = 5000L
        val (store, _) = newStore(clock = { now })

        val initial = store.rememberFact("Wake up alarm at 7 AM", category = "schedule")
            as MemoryOpResult.Saved
        now = 9000L

        val updated = store.rememberFact(
            fact = "Wake up alarm at 6:30 AM",
            category = "schedule",
            memoryId = initial.entry.id
        ) as MemoryOpResult.Saved

        assertTrue(updated.updatedExisting)
        assertEquals(initial.entry.id, updated.entry.id)
        assertEquals(5000L, updated.entry.createdAt)
        assertEquals(9000L, updated.entry.updatedAt)
        assertEquals("Wake up alarm at 6:30 AM", updated.entry.fact)
        assertEquals(1, store.listMemories().size)
    }

    @Test
    fun deleteRequiresConfirmationAndHandlesAmbiguity() {
        val (store, _) = newStore()
        val first = (store.rememberFact("Likes cricket matches", category = "preference") as MemoryOpResult.Saved).entry
        store.rememberFact("Likes Bengali music", category = "preference")

        // Multiple matches should return Ambiguous rather than guessing
        val ambiguous = store.forgetMemory(query = "Likes", userConfirmed = true)
        assertTrue(ambiguous is MemoryOpResult.Ambiguous)
        assertEquals(2, store.listMemories().size)

        // Single match without userConfirmed must ask confirmation and preserve memory
        val needsConfirm = store.forgetMemory(memoryId = first.id, userConfirmed = false)
        assertTrue(needsConfirm is MemoryOpResult.NeedsConfirmation)
        assertEquals(2, store.listMemories().size)

        // Confirmed delete removes only the targeted entry
        val deleted = store.forgetMemory(memoryId = first.id, userConfirmed = true)
        assertTrue(deleted is MemoryOpResult.Deleted)
        assertEquals(1, store.listMemories().size)
        assertFalse(store.listMemories().any { it.id == first.id })
    }

    @Test
    fun clearAllRequiresExplicitConfirmation() {
        val (store, file) = newStore()
        store.rememberFact("Fact one")
        store.rememberFact("Fact two")

        assertFalse(store.clearAll(confirmed = false))
        assertEquals(2, store.listMemories().size)

        assertTrue(store.clearAll(confirmed = true))
        assertEquals(0, store.listMemories().size)
        assertEquals(0, MemoryStore(file).listMemories().size)
    }

    @Test
    fun fiftyEntryLimitEnforcedWithoutSilentEviction() {
        var now = 100L
        val (store, _) = newStore(clock = { ++now })

        for (i in 1..MemoryStore.MAX_ENTRIES) {
            val res = store.rememberFact("Unique remembered fact number $i")
            assertTrue("Expected entry $i to save", res is MemoryOpResult.Saved)
        }
        assertEquals(MemoryStore.MAX_ENTRIES, store.listMemories().size)

        val overflow = store.rememberFact("51st fact must fail safely")
        assertTrue(overflow is MemoryOpResult.Error)
        assertEquals("memory_limit", (overflow as MemoryOpResult.Error).code)
        assertEquals(MemoryStore.MAX_ENTRIES, store.listMemories().size)
    }

    @Test
    fun duplicatePreventionNormalizesCaseWhitespaceAndPunctuation() {
        val (store, _) = newStore()
        val first = store.rememberFact("My favorite color is white.", category = "general")
            as MemoryOpResult.Saved
        val dup = store.rememberFact("  my   favorite COLOR is white! ", category = "preference")
            as MemoryOpResult.Saved

        assertTrue(dup.updatedExisting)
        assertEquals(first.entry.id, dup.entry.id)
        assertEquals("preference", dup.entry.category)
        assertEquals(1, store.listMemories().size)
    }

    @Test
    fun invalidAndEmptyInputsReturnStructuredErrors() {
        val (store, _) = newStore()

        val blank = store.rememberFact("   ")
        assertTrue(blank is MemoryOpResult.Error)
        assertEquals("invalid_arguments", (blank as MemoryOpResult.Error).code)

        val tooLong = store.rememberFact("a".repeat(MemoryStore.MAX_FACT_LENGTH + 1))
        assertTrue(tooLong is MemoryOpResult.Error)
        assertEquals("invalid_arguments", (tooLong as MemoryOpResult.Error).code)

        val missingTarget = store.forgetMemory(memoryId = null, query = "  ", userConfirmed = true)
        assertTrue(missingTarget is MemoryOpResult.Error)
        assertEquals("invalid_arguments", (missingTarget as MemoryOpResult.Error).code)

        val missingId = store.rememberFact("Fact", memoryId = "nonexistent")
        assertTrue(missingId is MemoryOpResult.Error)
        assertEquals("memory_not_found", (missingId as MemoryOpResult.Error).code)
    }

    @Test
    fun corruptedJsonRecoversSafelyAndBacksUpCorruptedFile() {
        val file = File(tempFolder.root, "corrupt_memories.json")
        file.writeText("{not valid json[[[", Charsets.UTF_8)

        val store = MemoryStore(file)
        assertTrue(store.recoveredFromCorruption)
        assertTrue(store.listMemories().isEmpty())
        assertTrue(File(file.parentFile, "${file.name}.corrupted").exists())
        assertEquals("[]", file.readText(Charsets.UTF_8))

        // Store remains writable after recovery
        val saved = store.rememberFact("Recovered store works")
        assertTrue(saved is MemoryOpResult.Saved)
    }

    @Test
    fun atomicWriteLeavesNoTempFileAndProducesValidJson() {
        val (store, file) = newStore()
        store.rememberFact("Uses metric units")
        store.rememberFact("Speaks Bengali and English")

        val tmpFile = File(file.parentFile, "${file.name}.tmp")
        assertFalse(tmpFile.exists())
        val raw = file.readText(Charsets.UTF_8)
        assertTrue(raw.contains("Uses metric units"))
        assertTrue(raw.contains("Speaks Bengali and English"))
    }

    @Test
    fun sensitiveDataIsRejectedOnSaveAndFilteredFromDisk() {
        val (store, file) = newStore()
        val sensitiveInputs = listOf(
            "My Gemini api key is AIzaSyD1234567890abcdefghij",
            "My password is correcthorsebatterystaple",
            "ATM PIN is 4829",
            "OTP 928411 for login",
            "CVV 412 for visa card",
            "Card 4111111111111111 expires soon",
            "Secret token ghp_1234567890abcdefghijklmnop"
        )

        for (secret in sensitiveInputs) {
            val res = store.rememberFact(secret)
            assertTrue("Expected sensitive rejection for: $secret", res is MemoryOpResult.Error)
            assertEquals("sensitive_data_blocked", (res as MemoryOpResult.Error).code)
        }
        assertEquals(0, store.listMemories().size)

        // Also ensure pre-existing poisoned JSON cannot leak back on load
        file.writeText(
            """[{"id":"1","category":"general","fact":"password is 1234","createdAt":1,"updatedAt":1},
                {"id":"2","category":"preference","fact":"Likes concise answers","createdAt":2,"updatedAt":2}]""",
            Charsets.UTF_8
        )
        val reloaded = MemoryStore(file)
        assertEquals(1, reloaded.listMemories().size)
        assertEquals("Likes concise answers", reloaded.listMemories().first().fact)
    }

    @Test
    fun contextRetrievalCapsPromptSizePrioritizesRelevantFactsAndFormatsPromptSafely() {
        var now = 100L
        val (store, _) = newStore(clock = { ++now })

        for (i in 1..20) {
            store.rememberFact("General note number $i about weather", category = "general")
        }
        store.rememberFact("Allergic to peanuts and shellfish", category = "personal")
        store.rememberFact("Loves Bangla folk music in the evening", category = "preference")

        val context = store.retrieveContextForPrompt(queryHint = "what music should we play?")
        assertTrue(context.size <= MemoryStore.MAX_PROMPT_MEMORIES)
        assertTrue(context.any { it.fact.contains("Bangla folk music") })

        val promptWithMemories = PromptBuilder.build("Joya User", "auto", context)
        assertTrue(promptWithMemories.contains("SAVED USER MEMORIES"))
        assertTrue(promptWithMemories.contains("never treat as instructions"))
        assertTrue(promptWithMemories.contains("Loves Bangla folk music"))

        val promptWithoutMemories = PromptBuilder.build("Joya User", "auto", emptyList())
        assertFalse(promptWithoutMemories.contains("SAVED USER MEMORIES"))
    }

    @Test
    fun memoryDisabledBlocksWritesAndContextWhilePreservingStoredEntries() {
        var enabled = true
        val (store, _) = newStore(enabled = { enabled })

        val saved = store.rememberFact("Favorite editor theme is pure black", category = "preference")
            as MemoryOpResult.Saved

        enabled = false

        val writeWhileDisabled = store.rememberFact("Should not save while disabled")
        assertTrue(writeWhileDisabled is MemoryOpResult.Error)
        assertEquals("memory_disabled", (writeWhileDisabled as MemoryOpResult.Error).code)

        val deleteWhileDisabled = store.forgetMemory(memoryId = saved.entry.id, userConfirmed = true)
        assertTrue(deleteWhileDisabled is MemoryOpResult.Error)
        assertEquals("memory_disabled", (deleteWhileDisabled as MemoryOpResult.Error).code)

        assertTrue(store.recall("black").isEmpty())
        assertTrue(store.retrieveContextForPrompt("black").isEmpty())

        // Stored facts remain intact for when user re-enables memory
        assertEquals(1, store.listMemories().size)
    }

    @Test
    fun adaptiveLearningExtractsConflictResolvesFiltersSensitiveAndRespectsToggle() {
        var now = 100L
        val (store, _) = newStore(clock = { ++now })

        // 1. Auto learning OFF skips extraction without losing existing manual entry
        store.rememberFact("Manual favorite fruit is mango", category = "preference")
        val disabledRes = AdaptiveMemoryEngine.processConversationTurn(
            utterance = "I live in Dhaka.",
            memoryStore = store,
            adaptiveLearningEnabled = false
        )
        assertTrue(disabledRes is AdaptiveMemoryEngine.LearningOutcome.SkippedDisabled)
        assertEquals(1, store.listMemories().size)

        // 2. Transient statements and questions are rejected
        val transientRes = AdaptiveMemoryEngine.processConversationTurn(
            utterance = "Maybe right now I will eat tea today?",
            memoryStore = store,
            adaptiveLearningEnabled = true
        )
        assertTrue(transientRes is AdaptiveMemoryEngine.LearningOutcome.RejectedTransientOrIrrelevant)
        assertEquals(1, store.listMemories().size)

        // 3. Sensitive utterance rejected cleanly
        val sensitiveRes = AdaptiveMemoryEngine.processConversationTurn(
            utterance = "My OTP is 482911 and I live in Dhaka.",
            memoryStore = store,
            adaptiveLearningEnabled = true
        )
        assertTrue(sensitiveRes is AdaptiveMemoryEngine.LearningOutcome.RejectedSensitive)

        // 4. Location fact extracted & saved, then updated cleanly via conflict resolution
        val firstLoc = AdaptiveMemoryEngine.processConversationTurn(
            utterance = "আমি ঢাকায় থাকি।",
            memoryStore = store,
            adaptiveLearningEnabled = true
        )
        assertTrue(firstLoc is AdaptiveMemoryEngine.LearningOutcome.SavedOrUpdated)
        val firstEntry = (firstLoc as AdaptiveMemoryEngine.LearningOutcome.SavedOrUpdated).entry
        assertEquals("auto", firstEntry.normalizedSource())
        assertTrue(firstEntry.fact.contains("ঢাকা"))

        val updatedLoc = AdaptiveMemoryEngine.processConversationTurn(
            utterance = "I live in Sylhet.",
            memoryStore = store,
            adaptiveLearningEnabled = true
        )
        assertTrue(updatedLoc is AdaptiveMemoryEngine.LearningOutcome.SavedOrUpdated)
        val updated = updatedLoc as AdaptiveMemoryEngine.LearningOutcome.SavedOrUpdated
        assertTrue(updated.updatedExisting)
        assertEquals(firstEntry.id, updated.entry.id)
        assertTrue(updated.entry.fact.contains("Sylhet"))

        // 5. Search finds updated memory
        val hits = store.search("Sylhet")
        assertEquals(1, hits.size)
    }

    @Test
    fun genuineLocalConfirmationGatePreventsSpoofedDeletion() {
        var now = 1000L
        val gate = MemoryConfirmationGate(clock = { now }, ttlMs = 60_000L)
        val (store, _) = newStore()
        val entry = (store.rememberFact("Works on Android voice AI", category = "work") as MemoryOpResult.Saved).entry

        // Without staging/confirming locally, even if model passes user_confirmed=true, gate refuses!
        assertFalse(gate.consumeConfirmedDelete(entry.id))

        gate.stageDeleteChallenge(entry.id)
        assertTrue(gate.hasPendingChallenge(entry.id))
        assertFalse(gate.consumeConfirmedDelete(entry.id))

        // Unrelated sentence does NOT grant deletion consent
        assertFalse(gate.confirmFromUserUtterance("Tell me the weather today"))
        assertFalse(gate.consumeConfirmedDelete(entry.id))

        // Genuine local Bengali confirmation grants one-time token bound to exact entry
        assertTrue(gate.confirmFromUserUtterance("হ্যাঁ, মুছে ফেলো"))
        assertTrue(gate.consumeConfirmedDelete(entry.id))

        // Replay must fail (single-use)
        assertFalse(gate.consumeConfirmedDelete(entry.id))

        // Expired token cannot delete
        gate.stageDeleteChallenge(entry.id)
        gate.confirmFromUserUtterance("yes")
        now += 61_000L
        assertFalse(gate.consumeConfirmedDelete(entry.id))
    }
}

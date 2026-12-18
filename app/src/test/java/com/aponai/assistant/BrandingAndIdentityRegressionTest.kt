package com.aponai.assistant

import com.aponai.assistant.core.database.LegacyDataDetector
import com.aponai.assistant.core.firebase.AccountStatus
import com.aponai.assistant.core.firebase.AuthGateway
import com.aponai.assistant.core.firebase.AuthState
import com.aponai.assistant.core.firebase.AuthenticatedUser
import com.aponai.assistant.core.firebase.CloudUserRepository
import com.aponai.assistant.core.firebase.CloudUserRoot
import com.aponai.assistant.core.firebase.FirebaseConfigStatus
import com.aponai.assistant.data.AppNotesStore
import com.aponai.assistant.data.MemoryEntry
import com.aponai.assistant.data.MemoryOpResult
import com.aponai.assistant.data.MemoryStore
import com.aponai.assistant.features.assistant.AssistantController
import com.aponai.assistant.features.assistant.AssistantLanguage
import com.aponai.assistant.features.assistant.AssistantLanguages
import com.aponai.assistant.features.assistant.AssistantMemoryPreference
import com.aponai.assistant.features.assistant.AssistantPresentation
import com.aponai.assistant.features.assistant.AssistantProfile
import com.aponai.assistant.features.assistant.AssistantSaveResult
import com.aponai.assistant.features.assistant.AssistantWizardStep
import com.aponai.assistant.features.assistant.HybridAssistantRepository
import com.aponai.assistant.features.assistant.PersonalityTrait
import com.aponai.assistant.features.auth.AuthSessionManager
import com.aponai.assistant.live.VoicePreviewPlayer
import com.aponai.assistant.tools.PromptBuilder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class BrandingAndIdentityRegressionTest {

    private fun resolveResourceFile(relativePath: String): File {
        return listOf(
            File("src/main/$relativePath"),
            File("app/src/main/$relativePath")
        ).first { it.exists() }
    }

    @Test
    fun noLegacyAssistantBrandingInUserFacingResources() {
        val enFile = resolveResourceFile("res/values/strings.xml")
        val bnFile = resolveResourceFile("res/values-bn/strings.xml")
        val manifestFile = resolveResourceFile("AndroidManifest.xml")

        fun parseStrings(file: File): Map<String, String> {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val nodes = doc.getElementsByTagName("string")
            return buildMap {
                for (i in 0 until nodes.length) {
                    val el = nodes.item(i)
                    put(el.attributes.getNamedItem("name").nodeValue, el.textContent)
                }
            }
        }

        val en = parseStrings(enFile)
        val bn = parseStrings(bnFile)
        assertEquals(en.keys, bn.keys)
        assertEquals("Apon AI", en["app_name"])
        assertEquals("আপন AI", bn["app_name"])
        assertEquals("Your AI Assistant", en["assistant_neutral_name"])
        assertEquals("আপনার AI সহকারী", bn["assistant_neutral_name"])

        val forbidden = listOf("joya", "jaya", "জয়া", "জোয়া", "জয়া", "জোয়া")
        for ((key, value) in en + bn) {
            val lower = value.lowercase()
            for (token in forbidden) {
                assertFalse("Legacy token '$token' found in string '$key': $value", lower.contains(token))
            }
        }

        val manifestText = manifestFile.readText(Charsets.UTF_8)
        assertTrue(manifestText.contains("android:label=\"@string/app_name\""))
        assertFalse(manifestText.contains("Joya AI"))
        assertFalse(manifestText.contains("জয়া"))
    }

    @Test
    fun noHardcodedLegacyAssistantIdentityInPromptBuilder() {
        val prompt = PromptBuilder.build(userName = "Arif", language = "bn")
        val forbidden = listOf("joya", "jaya", "জয়া", "জোয়া", "জয়া", "জোয়া")
        val lower = prompt.lowercase()
        for (token in forbidden) {
            assertFalse("Legacy assistant token '$token' found in PromptBuilder", lower.contains(token))
        }
        assertFalse(prompt.contains("You are Apon"))
    }

    @Test
    fun neutralFallbackUsedWhenAssistantNameIsMissing() {
        val withoutAssistant = PromptBuilder.build(userName = "Arif", assistant = null)
        assertTrue(withoutAssistant.contains("You are Your AI Assistant (আপনার AI সহকারী)"))
        assertTrue(withoutAssistant.contains("Apon AI platform"))

        val blankNamedAssistant = PromptBuilder.build(
            userName = "Arif",
            assistant = AssistantProfile(assistantName = "   ")
        )
        assertTrue(blankNamedAssistant.contains("You are Your AI Assistant (আপনার AI সহকারী)"))
    }

    @Test
    fun customAssistantNamePropagatesToPromptAndVoicePreview() {
        val custom = AssistantProfile(
            assistantName = "Maya",
            assistantNameBn = "মায়া",
            presentation = AssistantPresentation.FEMININE,
            personalities = listOf(PersonalityTrait.FRIENDLY, PersonalityTrait.INTELLIGENT),
            languages = AssistantLanguages(
                spoken = AssistantLanguage.BENGALI,
                text = AssistantLanguage.ENGLISH,
                voice = AssistantLanguage.BENGALI
            )
        )
        val prompt = PromptBuilder.build(userName = "Arif", assistant = custom)
        assertTrue(prompt.contains("You are Maya (মায়া)"))
        assertTrue(prompt.contains("Apon AI is the platform name and Maya is your own name"))

        val namedPreview = VoicePreviewPlayer.buildPreviewInstruction("Maya")
        assertTrue(namedPreview.contains("You are Maya."))
        assertFalse(namedPreview.contains("Joya", ignoreCase = true))
    }

    @Test
    fun voicePreviewInstructionIsNeutralWithoutAssistantName() {
        val neutralPreview = VoicePreviewPlayer.buildPreviewInstruction(null)
        assertEquals("Speak only the exact sentence requested.", neutralPreview)
        assertFalse(neutralPreview.contains("Joya", ignoreCase = true))
        assertFalse(VoicePreviewPlayer.buildPreviewInstruction("   ").contains("Joya", ignoreCase = true))
    }

    @Test
    fun existingLegacyLocalDataPreservedWithoutForcibleDeletionOrAlteration() {
        val tempRoot = kotlin.io.path.createTempDirectory("apon_legacy_preserve_test").toFile()
        try {
            val filesDir = File(tempRoot, "files").apply { mkdirs() }
            val prefsDir = File(tempRoot, "shared_prefs").apply { mkdirs() }
            File(prefsDir, "jaya_prefs.xml").writeText("<map><string name=\"user_name\">Arif</string></map>")
            File(prefsDir, "jaya_secure_prefs.xml").writeText("<map/>")
            val memDir = File(filesDir, "memories").apply { mkdirs() }
            val memFile = File(memDir, "memories.json").apply {
                writeText("""[{"id":"m1","category":"general","fact":"User used Joya v1","createdAt":1,"updatedAt":1}]""")
            }
            val notesFile = File(filesDir, "joya_app_notes.json").apply {
                writeText("""{"YouTube":["Open Bangla songs"]}""")
            }

            val snapshot = LegacyDataDetector.inspectDirectories(filesDir = filesDir, sharedPrefsDir = prefsDir)
            assertTrue(snapshot.hasAnyLegacyData)
            assertTrue(snapshot.hasLegacyPlainPrefs)
            assertTrue(snapshot.hasMemoriesFile)
            assertTrue(snapshot.hasAppNotesFile)

            val store = MemoryStore(storageFile = memFile, isEnabledProvider = { true })
            val entries = store.memories.value
            assertEquals(1, entries.size)
            // Historical user fact mentioning "Joya" is intentionally preserved intact!
            assertEquals("User used Joya v1", entries.first().fact)

            val notesStore = AppNotesStore(storageFile = notesFile, isEnabledProvider = { true })
            assertEquals(listOf("Open Bangla songs"), notesStore.notesFor("", "YouTube"))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun googleSignInAndMemorySettingsRegressionStayIntact() = runTest {
        val gateway = object : AuthGateway {
            private var user: AuthenticatedUser? = null
            override fun currentUser(): AuthenticatedUser? = user
            override fun authStateFlow(): Flow<AuthenticatedUser?> = flowOf(user)
            override suspend fun signInWithGoogleIdToken(idToken: String): Result<AuthenticatedUser> {
                return AuthenticatedUser("uid_reg", "Test User", "test@example.com", null, true)
                    .also { user = it }
                    .let { Result.success(it) }
            }
            override suspend fun reloadAndValidateCurrentUser(): Result<AuthenticatedUser?> = Result.success(user)
            override suspend fun signOut() { user = null }
        }
        val repo = object : CloudUserRepository {
            override suspend fun fetchOrInitializeUserRoot(user: AuthenticatedUser): Result<CloudUserRoot> =
                Result.success(CloudUserRoot(uid = user.uid, onboardingCompleted = true, accountStatus = AccountStatus.ACTIVE))
            override suspend fun updateLastSeen(uid: String): Result<Unit> = Result.success(Unit)
            override suspend fun updateOnboardingState(
                uid: String,
                completed: Boolean?,
                lastStep: String?
            ): Result<Unit> = Result.success(Unit)
        }
        val ready = FirebaseConfigStatus(true, true, true, false, emptyList())
        val manager = AuthSessionManager({ ready }, gateway, repo, scope = this)
        manager.completeSignInWithGoogleToken("eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiJ1aWRfcmVnIn0.c2lnbmF0dXJlX2FiY2RlZmdoaWprbG1ub3A")
        assertTrue(manager.authState.value is AuthState.AuthenticatedReady)

        // Memory toggle blocks rememberFact cleanly when disabled without wiping prior facts
        val tempMem = kotlin.io.path.createTempFile("apon_mem_reg", ".json").toFile()
        try {
            var enabled = true
            val store = MemoryStore(storageFile = tempMem, isEnabledProvider = { enabled })
            assertTrue(store.rememberFact("Likes black coffee", category = "preference") is MemoryOpResult.Saved)
            enabled = false
            val blocked = store.rememberFact("Lives in Dhaka", category = "personal")
            assertTrue(blocked is MemoryOpResult.Error)
            assertEquals("memory_disabled", (blocked as MemoryOpResult.Error).code)
            assertTrue(store.retrieveContextForPrompt("coffee").isEmpty())
            enabled = true
            assertEquals(1, store.retrieveContextForPrompt("coffee").size)
        } finally {
            tempMem.delete()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun assistantCreationAndGeminiContextRefreshRegressionWorkTogether() = runTest {
        val tempRoot = kotlin.io.path.createTempDirectory("apon_wizard_context_reg").toFile()
        try {
            val repo = HybridAssistantRepository(
                context = null,
                localFilesRoot = tempRoot,
                liveFirebaseCheck = { false },
                authenticatedUidProvider = { null }
            )
            val refreshedPrompts = mutableListOf<String>()
            val controller = AssistantController(
                repository = repo,
                scope = this,
                onAssistantCommitted = { profile ->
                    refreshedPrompts += PromptBuilder.build(
                        userName = "Arif",
                        memories = listOf(MemoryEntry("m1", "preference", "Drinks green tea", 1L, 1L)),
                        assistant = profile
                    )
                }
            )

            controller.loadForUserSuspend("uid_ctx_1")
            controller.updateAssistantName("Arian")
            controller.togglePersonalityTrait(PersonalityTrait.FRIENDLY) // now empty -> check add
            controller.togglePersonalityTrait(PersonalityTrait.CALM)
            controller.setMemoryEnabled(false)
            val firstSave = controller.createAssistantSuspend()
            assertTrue(firstSave is AssistantSaveResult.SavedLocalCloudUnavailable)
            advanceUntilIdle()

            assertEquals(1, refreshedPrompts.size)
            val p1 = refreshedPrompts.last()
            assertTrue(p1.contains("You are Arian"))
            assertFalse(p1.contains("Drinks green tea"))
            assertFalse(p1.contains("Joya", ignoreCase = true))

            // Simulate user editing assistant & enabling memory -> prompt refreshes dynamically
            controller.goToStep(AssistantWizardStep.NAME)
            controller.updateAssistantName("Maya")
            controller.setMemoryEnabled(true)
            controller.createAssistantSuspend()
            advanceUntilIdle()

            assertEquals(2, refreshedPrompts.size)
            val p2 = refreshedPrompts.last()
            assertTrue(p2.contains("You are Maya"))
            assertTrue(p2.contains("Drinks green tea"))
            assertNotEquals(p1, p2)
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}

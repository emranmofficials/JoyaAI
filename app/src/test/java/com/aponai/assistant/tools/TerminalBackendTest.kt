package com.aponai.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class TerminalBackendTest {

    @Test
    fun directCommandParsingHandlesTerminalModeAndPrefixes() {
        assertNull(TerminalBackend.parseDirectTerminalCommand("hello joya", isTerminalMode = false))
        assertEquals("ls -la", TerminalBackend.parseDirectTerminalCommand("!ls -la", isTerminalMode = false))
        assertEquals("pwd", TerminalBackend.parseDirectTerminalCommand("/sh pwd", isTerminalMode = false))
        assertEquals("uname -a", TerminalBackend.parseDirectTerminalCommand("uname -a", isTerminalMode = true))
        assertNull(TerminalBackend.parseDirectTerminalCommand("   ", isTerminalMode = true))
    }

    @Test
    fun safetyChecksBlockDangerousAndCredentialCommands() {
        assertNotNull(TerminalBackend.checkCommandSafety("rm -rf /"))
        assertNotNull(TerminalBackend.checkCommandSafety("su -c id"))
        assertNotNull(TerminalBackend.checkCommandSafety("cat /data/user/0/pkg/shared_prefs/joya_secure_prefs.xml"))
        assertNotNull(TerminalBackend.checkCommandSafety("grep gemini_api_key files"))
        assertNull(TerminalBackend.checkCommandSafety("ls -la"))
        assertNull(TerminalBackend.checkCommandSafety("echo 'safe'"))
    }

    @Test
    fun redactsApiKeysAndBearerTokensFromOutput() {
        val raw = "key=AIzaSyDummySecretToken123456789012345 and Authorization: Bearer superSecretTokenValue123"
        val redacted = TerminalBackend.redactSecrets(raw)
        assertFalse(redacted.contains("AIzaSyDummySecretToken"))
        assertFalse(redacted.contains("superSecretTokenValue123"))
        assertTrue(redacted.contains("[REDACTED]"))
    }

    @Test
    fun executesEchoAndMaintainsStatefulCdInWorkspace() = runBlocking {
        val root = Files.createTempDirectory("joya_term_test").toFile()
        val sub = File(root, "sub").apply { mkdirs() }
        try {
            val backend = TerminalBackend(homeDir = root, tempDir = root, shellPath = "sh")

            val pwdRes = backend.execute("pwd")
            assertTrue(pwdRes.ok)
            assertEquals(root.canonicalPath, pwdRes.stdout.trim())

            val cdRes = backend.execute("cd sub")
            assertTrue(cdRes.ok)
            assertEquals(sub.canonicalPath, backend.currentWorkingDirectory())

            val echoRes = backend.execute("echo joya_terminal_ok")
            assertTrue(echoRes.ok)
            assertEquals(0, echoRes.exitCode)
            assertEquals("joya_terminal_ok", echoRes.stdout.trim())

            val md = echoRes.toMarkdownBlock()
            assertTrue(md.startsWith("```terminal"))
            assertTrue(md.contains("joya_terminal_ok"))
            assertTrue(md.endsWith("```"))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun terminalToolSchemaIsRegisteredCorrectly() {
        val decls = ToolSchemas.buildToolsArray().get(0).asJsonObject.getAsJsonArray("functionDeclarations")
        val terminalDecl = decls.firstOrNull { it.asJsonObject.get("name").asString == "run_terminal" }?.asJsonObject
        assertNotNull(terminalDecl)
        val required = terminalDecl!!.getAsJsonObject("parameters").getAsJsonArray("required").map { it.asString }
        assertEquals(listOf("command"), required)
    }
}

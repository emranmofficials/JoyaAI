package com.aponai.assistant.browser

import com.aponai.assistant.tools.PromptBuilder
import com.aponai.assistant.tools.ToolSchemas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InAppBrowserTest {

    @Test
    fun resolveTargetUrlHandlesUrlsDomainsSearchQueriesAndBlocksUnsafeSchemes() {
        assertEquals("https://www.prothomalo.com", InAppBrowserPolicy.resolveTargetUrl("https://www.prothomalo.com"))
        assertEquals("http://example.com/news", InAppBrowserPolicy.resolveTargetUrl("http://example.com/news"))
        assertEquals("https://bn.wikipedia.org", InAppBrowserPolicy.resolveTargetUrl("bn.wikipedia.org"))

        val searchUrl = InAppBrowserPolicy.resolveTargetUrl("আজকের আবহাওয়া")
        assertNotNull(searchUrl)
        assertTrue(searchUrl!!.startsWith("https://www.google.com/search?q="))

        val forcedSearch = InAppBrowserPolicy.resolveTargetUrl("prothomalo.com", forceSearch = true)
        assertTrue(forcedSearch!!.startsWith("https://www.google.com/search?q="))

        assertNull(InAppBrowserPolicy.resolveTargetUrl("javascript:alert(1)"))
        assertNull(InAppBrowserPolicy.resolveTargetUrl("file:///etc/passwd"))
        assertNull(InAppBrowserPolicy.resolveTargetUrl("intent://foo"))
        assertNull(InAppBrowserPolicy.resolveTargetUrl("   "))
    }

    @Test
    fun normalizeActionValidatesSupportedBrowserActions() {
        assertEquals("read_page", InAppBrowserPolicy.normalizeAction(" read page "))
        assertEquals("search", InAppBrowserPolicy.normalizeAction("SEARCH"))
        assertEquals("scroll_down", InAppBrowserPolicy.normalizeAction("scroll_down"))
        assertNull(InAppBrowserPolicy.normalizeAction("clear_cookies"))
    }

    @Test
    fun cleanWebExcerptCollapsesWhitespaceAndRedactsTokens() {
        val raw = "\"Line 1\\n\\n   Line 2\\twith Bearer secretBearerTokenValue12345 and AIzaSyDummySecret1234567890123456\""
        val cleaned = InAppBrowserPolicy.cleanWebExcerpt(raw)
        assertTrue(cleaned.contains("Line 1\nLine 2 with"))
        assertFalse(cleaned.contains("secretBearerTokenValue12345"))
        assertFalse(cleaned.contains("AIzaSyDummySecret"))
        assertTrue(cleaned.contains("[REDACTED]"))
    }

    @Test
    fun browserToolSchemaAndPromptAreRegisteredCorrectly() {
        val decls = ToolSchemas.buildToolsArray().get(0).asJsonObject.getAsJsonArray("functionDeclarations")
        val browserDecl = decls.firstOrNull { it.asJsonObject.get("name").asString == "in_app_browser" }?.asJsonObject
        assertNotNull(browserDecl)
        val required = browserDecl!!.getAsJsonObject("parameters").getAsJsonArray("required").map { it.asString }
        assertEquals(listOf("action"), required)

        val prompt = PromptBuilder.build("Joya User", "bn")
        assertTrue(prompt.contains("in_app_browser"))
    }

    @Test
    fun desktopUserAgentIsConfiguredCleanly() {
        assertTrue(InAppBrowserPolicy.DESKTOP_USER_AGENT.contains("X11; Linux"))
        assertTrue(InAppBrowserPolicy.DESKTOP_USER_AGENT.contains("Chrome/"))
    }
}

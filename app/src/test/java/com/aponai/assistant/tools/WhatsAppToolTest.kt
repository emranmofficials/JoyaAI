package com.aponai.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM unit tests covering WhatsApp contact resolution (normalization, deduplication,
 * WhatsApp/mobile priority, ambiguity, exact-name selection) and end-to-end messaging safety.
 */
class WhatsAppToolTest {

    private class FakeWhatsAppTransport(
        var installedPkg: String? = WhatsAppHelper.WHATSAPP_PACKAGE,
        var launchResult: Boolean = true,
        var sendStatus: WhatsAppSendStatus = WhatsAppSendStatus.SentVerified
    ) : WhatsAppTransport {
        var launchCalls = 0
        var lastDeepLinkDigits: String? = null
        var lastMessage: String? = null

        override fun installedWhatsAppPackage(): String? = installedPkg

        override fun launchWhatsAppChat(
            packageName: String,
            deepLinkDigits: String,
            message: String
        ): Boolean {
            launchCalls++
            lastDeepLinkDigits = deepLinkDigits
            lastMessage = message
            return launchResult
        }

        override suspend fun verifyAndSendInWhatsApp(
            packageName: String,
            expectedMessage: String,
            timeoutMs: Long
        ): WhatsAppSendStatus = sendStatus
    }

    @Test
    fun exactFullNameMatchTakesPriorityOverPartialMatches() {
        val rows = listOf(
            RawPhoneCandidate("1", "Rahim", "+8801711111111", WhatsAppHelper.MOBILE_PHONE_TYPE, null),
            RawPhoneCandidate("2", "Rahim Uddin", "+8801722222222", WhatsAppHelper.MOBILE_PHONE_TYPE, WhatsAppHelper.WHATSAPP_ACCOUNT_TYPE),
            RawPhoneCandidate("3", "Rahim Uddin Khan", "+8801733333333", WhatsAppHelper.MOBILE_PHONE_TYPE, null)
        )

        val res = WhatsAppHelper.resolveContact("Rahim Uddin", rows)
        assertTrue(res is WhatsAppResolutionResult.Resolved)
        val resolved = res as WhatsAppResolutionResult.Resolved
        assertEquals("Rahim Uddin", resolved.displayName)
        assertEquals("2222", resolved.lastFourDigits)
    }

    @Test
    fun duplicatePhoneNumbersAndMultipleRowsForSamePersonDeduplicateCleanly() {
        val rows = listOf(
            RawPhoneCandidate("c1", "Karim Hasan", "01712-345678", WhatsAppHelper.MOBILE_PHONE_TYPE, "com.google"),
            RawPhoneCandidate("c2", "Karim Hasan", "+880 (1712) 345-678", 0, WhatsAppHelper.WHATSAPP_ACCOUNT_TYPE),
            RawPhoneCandidate("c1", "Karim Hasan", "+8801712345678", WhatsAppHelper.MOBILE_PHONE_TYPE, null)
        )

        val res = WhatsAppHelper.resolveContact("Karim Hasan", rows)
        assertTrue(res is WhatsAppResolutionResult.Resolved)
        val resolved = res as WhatsAppResolutionResult.Resolved
        assertEquals("Karim Hasan", resolved.displayName)
        assertEquals("5678", resolved.lastFourDigits)
        assertTrue(resolved.isWhatsAppNumber)
    }

    @Test
    fun prefersWhatsAppAccountOverMobileAndFallsBackToMobileNotHomeOrWork() {
        val withWhatsApp = listOf(
            RawPhoneCandidate("1", "Tariq", "0291112222", 1, null), // HOME
            RawPhoneCandidate("1", "Tariq", "+8801811001122", WhatsAppHelper.MOBILE_PHONE_TYPE, null),
            RawPhoneCandidate("1", "Tariq", "+8801911003344", 0, WhatsAppHelper.WHATSAPP_ACCOUNT_TYPE)
        )
        val waChosen = WhatsAppHelper.resolveContact("Tariq", withWhatsApp) as WhatsAppResolutionResult.Resolved
        assertEquals("3344", waChosen.lastFourDigits)
        assertTrue(waChosen.isWhatsAppNumber)

        val mobileFallback = listOf(
            RawPhoneCandidate("2", "Nadia", "0295556666", 3, null), // WORK
            RawPhoneCandidate("2", "Nadia", "+8801715998877", WhatsAppHelper.MOBILE_PHONE_TYPE, null)
        )
        val mobileChosen = WhatsAppHelper.resolveContact("Nadia", mobileFallback) as WhatsAppResolutionResult.Resolved
        assertEquals("8877", mobileChosen.lastFourDigits)
        assertFalse(mobileChosen.isWhatsAppNumber)

        // Does not arbitrarily pick HOME/WORK when neither WhatsApp nor mobile exists
        val onlyLandline = listOf(
            RawPhoneCandidate("3", "Office Desk", "0295556666", 3, null),
            RawPhoneCandidate("3", "Office Desk", "0295557777", 1, null)
        )
        val noMobile = WhatsAppHelper.resolveContact("Office Desk", onlyLandline)
        assertTrue(noMobile is WhatsAppResolutionResult.NoPhoneNumber)
    }

    @Test
    fun countryCodePunctuationNormalizationAndLast10DigitsMatchAndFormat() {
        assertEquals("1712345678", WhatsAppHelper.normalizeLast10("+880 1712-345678"))
        assertEquals("1712345678", WhatsAppHelper.normalizeLast10("(017) 1234-5678"))
        assertEquals("8801712345678", WhatsAppHelper.formatForWhatsAppDeepLink("01712-345678"))
        assertEquals("8801712345678", WhatsAppHelper.formatForWhatsAppDeepLink("+880 1712 345678"))
        assertEquals("14155552671", WhatsAppHelper.formatForWhatsAppDeepLink("+1 (415) 555-2671"))
        assertEquals("2671", WhatsAppHelper.lastFourDigits("+1 (415) 555-2671"))
    }

    @Test
    fun multipleDistinctPeopleReturnAmbiguousAndUserClarificationResolves() {
        val rows = listOf(
            RawPhoneCandidate("10", "Sadia Akter", "+8801711112222", WhatsAppHelper.MOBILE_PHONE_TYPE, null),
            RawPhoneCandidate("20", "Sadia Islam", "+8801833334444", WhatsAppHelper.MOBILE_PHONE_TYPE, null)
        )

        val ambiguous = WhatsAppHelper.resolveContact("Sadia", rows)
        assertTrue(ambiguous is WhatsAppResolutionResult.Ambiguous)
        val names = (ambiguous as WhatsAppResolutionResult.Ambiguous).candidates.map { it.displayName }
        assertTrue("Sadia Akter" in names)
        assertTrue("Sadia Islam" in names)

        // After user clarifies exact full name, resolves directly without re-asking
        val clarified = WhatsAppHelper.resolveContact("Sadia Islam", rows)
        assertTrue(clarified is WhatsAppResolutionResult.Resolved)
        assertEquals("4444", (clarified as WhatsAppResolutionResult.Resolved).lastFourDigits)

        // Same full name with genuinely distinct contactIds & numbers -> ambiguous; phone_last4 clarifies
        val sameFullNameRows = listOf(
            RawPhoneCandidate("31", "Rahim Mia", "+8801700001111", WhatsAppHelper.MOBILE_PHONE_TYPE, null),
            RawPhoneCandidate("32", "Rahim Mia", "+8801700009999", WhatsAppHelper.MOBILE_PHONE_TYPE, null)
        )
        assertTrue(WhatsAppHelper.resolveContact("Rahim Mia", sameFullNameRows) is WhatsAppResolutionResult.Ambiguous)
        val clarifiedByDigits = WhatsAppHelper.resolveContact("Rahim Mia", sameFullNameRows, phoneLast4Hint = "9999")
        assertTrue(clarifiedByDigits is WhatsAppResolutionResult.Resolved)
        assertEquals("9999", (clarifiedByDigits as WhatsAppResolutionResult.Resolved).lastFourDigits)

        assertTrue(WhatsAppHelper.resolveContact("Unknown Person", rows) is WhatsAppResolutionResult.NotFound)
    }

    @Test
    fun messagingWorkflowHandlesMissingAppInvalidArgsMissingNumberAndConfirmation() = runBlocking {
        val noAppTransport = FakeWhatsAppTransport(installedPkg = null)
        val noAppRes = WhatsAppHelper.executeWhatsAppMessage(
            recipient = "Rahim",
            message = "Hello",
            userConfirmed = false,
            phoneLast4 = null,
            transport = noAppTransport,
            ensureContactsPermission = { true },
            queryContacts = { emptyList() }
        )
        assertEquals("whatsapp_not_installed", noAppRes.get("error").asString)
        assertFalse(noAppRes.get("sent").asBoolean)

        val transport = FakeWhatsAppTransport()
        val blankRecipient = WhatsAppHelper.executeWhatsAppMessage(
            recipient = " ",
            message = "Hi",
            userConfirmed = true,
            phoneLast4 = null,
            transport = transport,
            ensureContactsPermission = { true },
            queryContacts = { emptyList() }
        )
        assertEquals("invalid_arguments", blankRecipient.get("error").asString)

        val missingPhoneRes = WhatsAppHelper.executeWhatsAppMessage(
            recipient = "Landline",
            message = "Hi",
            userConfirmed = true,
            phoneLast4 = null,
            transport = transport,
            ensureContactsPermission = { true },
            queryContacts = { listOf(RawPhoneCandidate("9", "Landline", "0299112233", 1, null)) }
        )
        assertEquals("no_whatsapp_or_mobile_number", missingPhoneRes.get("error").asString)
        assertEquals(0, transport.launchCalls)
    }

    @Test
    fun confirmationGateNeverSendsWithoutConfirmAndNeverClaimsFalseSuccess() = runBlocking {
        val fullNumber = "+8801712345678"
        val contacts = listOf(
            RawPhoneCandidate("1", "Rahim Ahmed", fullNumber, WhatsAppHelper.MOBILE_PHONE_TYPE, WhatsAppHelper.WHATSAPP_ACCOUNT_TYPE)
        )

        // 1. Confirmation denied / missing: must return needs_confirmation and NEVER launch intent or leak full number
        val transport = FakeWhatsAppTransport()
        val unconfirmed = WhatsAppHelper.executeWhatsAppMessage(
            recipient = "Rahim Ahmed",
            message = "আমি ১০ মিনিট পরে আসছি",
            userConfirmed = false,
            phoneLast4 = null,
            transport = transport,
            ensureContactsPermission = { true },
            queryContacts = { contacts }
        )
        assertFalse(unconfirmed.get("ok").asBoolean)
        assertFalse(unconfirmed.get("sent").asBoolean)
        assertEquals("needs_confirmation", unconfirmed.get("error").asString)
        assertEquals("Rahim Ahmed", unconfirmed.get("contact").asString)
        assertEquals("5678", unconfirmed.get("last_four_digits").asString)
        assertFalse(unconfirmed.toString().contains(fullNumber))
        assertEquals(0, transport.launchCalls)

        // 2. Confirmed + intent launch failure -> sent=false
        val failedLaunch = FakeWhatsAppTransport(launchResult = false)
        val launchErr = WhatsAppHelper.executeWhatsAppMessage(
            recipient = "Rahim Ahmed",
            message = "Hello",
            userConfirmed = true,
            phoneLast4 = null,
            transport = failedLaunch,
            ensureContactsPermission = { true },
            queryContacts = { contacts }
        )
        assertFalse(launchErr.get("ok").asBoolean)
        assertFalse(launchErr.get("sent").asBoolean)
        assertEquals("intent_launch_failed", launchErr.get("error").asString)

        // 3. Confirmed + opened chat without Accessibility verification -> must NOT claim sent=true
        val manualOnly = FakeWhatsAppTransport(
            sendStatus = WhatsAppSendStatus.ChatOpenedManualSendRequired("Accessibility disabled")
        )
        val manualRes = WhatsAppHelper.executeWhatsAppMessage(
            recipient = "Rahim Ahmed",
            message = "Hello",
            userConfirmed = true,
            phoneLast4 = null,
            transport = manualOnly,
            ensureContactsPermission = { true },
            queryContacts = { contacts }
        )
        assertFalse(manualRes.get("ok").asBoolean)
        assertFalse(manualRes.get("sent").asBoolean)
        assertEquals("manual_send_required", manualRes.get("error").asString)
        assertFalse(manualRes.toString().contains(fullNumber))

        // 4. Confirmed + Accessibility send verification failed -> must report failure
        val sendFailed = FakeWhatsAppTransport(
            sendStatus = WhatsAppSendStatus.SendFailed("Send button click failed")
        )
        val failedRes = WhatsAppHelper.executeWhatsAppMessage(
            recipient = "Rahim Ahmed",
            message = "Hello",
            userConfirmed = true,
            phoneLast4 = null,
            transport = sendFailed,
            ensureContactsPermission = { true },
            queryContacts = { contacts }
        )
        assertFalse(failedRes.get("ok").asBoolean)
        assertFalse(failedRes.get("sent").asBoolean)
        assertEquals("send_not_verified", failedRes.get("error").asString)

        // 5. Confirmed + verified send -> reports full name + last 4 digits only, never full phone number
        val okTransport = FakeWhatsAppTransport(sendStatus = WhatsAppSendStatus.SentVerified)
        val sentRes = WhatsAppHelper.executeWhatsAppMessage(
            recipient = "Rahim Ahmed",
            message = "আমি ১০ মিনিট পরে আসছি",
            userConfirmed = true,
            phoneLast4 = null,
            transport = okTransport,
            ensureContactsPermission = { true },
            queryContacts = { contacts }
        )
        assertTrue(sentRes.get("ok").asBoolean)
        assertTrue(sentRes.get("sent").asBoolean)
        assertEquals("8801712345678", okTransport.lastDeepLinkDigits)
        assertEquals("আমি ১০ মিনিট পরে আসছি", okTransport.lastMessage)
        assertTrue(sentRes.get("message").asString.contains("Rahim Ahmed"))
        assertTrue(sentRes.get("message").asString.contains("5678"))
        assertFalse(sentRes.toString().contains(fullNumber))
    }
}

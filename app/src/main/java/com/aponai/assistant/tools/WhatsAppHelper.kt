package com.aponai.assistant.tools

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.ContactsContract
import android.view.accessibility.AccessibilityNodeInfo
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.aponai.assistant.service.JoyaAccessibilityService
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicBoolean

data class RawPhoneCandidate(
    val contactId: String,
    val displayName: String,
    val rawNumber: String,
    val phoneType: Int,
    val accountType: String?
)

data class ContactCandidateSummary(
    val displayName: String,
    val lastFourDigits: String,
    val normalizedLast10: String,
    val isWhatsAppBacked: Boolean,
    val isMobile: Boolean
)

sealed interface WhatsAppResolutionResult {
    data class Resolved(
        val displayName: String,
        val dialNumber: String,
        val lastFourDigits: String,
        val isWhatsAppNumber: Boolean
    ) : WhatsAppResolutionResult

    data class Ambiguous(val candidates: List<ContactCandidateSummary>) : WhatsAppResolutionResult
    data class NotFound(val query: String) : WhatsAppResolutionResult
    data class NoPhoneNumber(val displayName: String) : WhatsAppResolutionResult
}

sealed interface WhatsAppSendStatus {
    data object SentVerified : WhatsAppSendStatus
    data class ChatOpenedManualSendRequired(val reason: String) : WhatsAppSendStatus
    data class SendFailed(val reason: String) : WhatsAppSendStatus
}

interface WhatsAppTransport {
    fun installedWhatsAppPackage(): String?
    fun launchWhatsAppChat(packageName: String, deepLinkDigits: String, message: String): Boolean
    suspend fun verifyAndSendInWhatsApp(
        packageName: String,
        expectedMessage: String,
        timeoutMs: Long = 3_800L
    ): WhatsAppSendStatus
}

/**
 * Pure WhatsApp contact normalization, deduplication, prioritization, and deep-link helpers.
 */
object WhatsAppHelper {

    const val WHATSAPP_PACKAGE = "com.whatsapp"
    const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"
    const val WHATSAPP_ACCOUNT_TYPE = "com.whatsapp"
    const val WHATSAPP_PROFILE_MIME = "vnd.android.cursor.item/vnd.com.whatsapp.profile"
    const val MOBILE_PHONE_TYPE = ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE

    private val SPACE_REGEX = Regex("""\s+""")

    fun digitsOnly(raw: String): String = raw.filter { it.isDigit() }

    fun normalizeLast10(raw: String): String {
        val digits = digitsOnly(raw)
        return if (digits.length > 10) digits.takeLast(10) else digits
    }

    fun lastFourDigits(raw: String): String {
        val digits = digitsOnly(raw)
        return if (digits.length >= 4) digits.takeLast(4) else digits
    }

    fun normalizeName(name: String): String {
        return name.trim().replace(SPACE_REGEX, " ").lowercase()
    }

    fun looksLikePhoneNumber(input: String): Boolean {
        val trimmed = input.trim()
        val digits = digitsOnly(trimmed)
        return digits.length >= 7 && trimmed.all { it.isDigit() || it in "+-() " }
    }

    /**
     * Converts a phone number string to digits suitable for WhatsApp deep links (`wa.me` / `api.whatsapp.com`),
     * handling international `+` numbers as well as local Bangladesh `01XXXXXXXXX` numbers cleanly.
     */
    fun formatForWhatsAppDeepLink(rawNumber: String): String {
        val trimmed = rawNumber.trim()
        val digits = digitsOnly(trimmed)
        if (digits.isEmpty()) return ""
        if (trimmed.startsWith("+")) return digits
        if (digits.startsWith("00") && digits.length > 4) return digits.drop(2)
        if (digits.length == 11 && digits.startsWith("01")) return "88$digits"
        if (digits.length == 10 && digits.startsWith("1")) return "880$digits"
        return digits
    }

    private data class NormalizedRow(
        val row: RawPhoneCandidate,
        val normName: String,
        val norm10: String,
        val isWhatsApp: Boolean,
        val isWhatsAppPrimary: Boolean,
        val isMobile: Boolean
    )

    private data class NumberChoice(
        val rawNumber: String,
        val norm10: String,
        val isWhatsApp: Boolean,
        val isWhatsAppPrimary: Boolean,
        val isMobile: Boolean
    )

    fun resolveContact(
        query: String,
        rows: List<RawPhoneCandidate>,
        phoneLast4Hint: String? = null
    ): WhatsAppResolutionResult {
        val cleanQuery = normalizeName(query)
        if (cleanQuery.isEmpty()) return WhatsAppResolutionResult.NotFound(query)

        val queryTokens = cleanQuery.split(' ').filter { it.isNotEmpty() }
        val nonEmptyRows = rows.filter { it.displayName.isNotBlank() }

        val exactMatches = nonEmptyRows.filter { normalizeName(it.displayName) == cleanQuery }
        val candidateRows = if (exactMatches.isNotEmpty()) {
            exactMatches
        } else {
            nonEmptyRows.filter { row ->
                val normDisplay = normalizeName(row.displayName)
                normDisplay.contains(cleanQuery) || queryTokens.all { tok -> normDisplay.contains(tok) }
            }
        }

        if (candidateRows.isEmpty()) {
            return WhatsAppResolutionResult.NotFound(query.trim())
        }

        val hintDigits = phoneLast4Hint?.let(::digitsOnly)?.takeIf { it.isNotEmpty() }
        val filteredByHint = if (hintDigits != null) {
            val narrow = candidateRows.filter { digitsOnly(it.rawNumber).endsWith(hintDigits) }
            if (narrow.isEmpty()) {
                return WhatsAppResolutionResult.NotFound(query.trim())
            }
            narrow
        } else {
            candidateRows
        }

        val normalized = filteredByHint.map { r ->
            val acct = r.accountType?.trim()?.lowercase().orEmpty()
            val isWaPrimary = acct == WHATSAPP_ACCOUNT_TYPE
            val isWa = isWaPrimary || acct == "$WHATSAPP_ACCOUNT_TYPE.w4b"
            val isMob = r.phoneType == MOBILE_PHONE_TYPE
            NormalizedRow(
                row = r,
                normName = normalizeName(r.displayName),
                norm10 = normalizeLast10(r.rawNumber),
                isWhatsApp = isWa,
                isWhatsAppPrimary = isWaPrimary,
                isMobile = isMob
            )
        }

        val groups = groupIntoDistinctPeople(normalized)
        if (groups.isEmpty()) {
            return WhatsAppResolutionResult.NotFound(query.trim())
        }

        val personSelections = groups.map { group ->
            val displayName = group.first().row.displayName.trim()
            val uniqueNumbers = deduplicateNumbers(group)
            val eligible = pickBestEligibleNumber(uniqueNumbers)
            Triple(displayName, uniqueNumbers, eligible)
        }

        val withEligible = personSelections.filter { it.third != null }
        if (withEligible.isEmpty()) {
            val firstGroupName = personSelections.first().first
            return WhatsAppResolutionResult.NoPhoneNumber(firstGroupName)
        }

        if (withEligible.size == 1) {
            val (displayName, _, chosen) = withEligible.first()
            val choice = chosen!!
            return WhatsAppResolutionResult.Resolved(
                displayName = displayName,
                dialNumber = choice.rawNumber.trim(),
                lastFourDigits = lastFourDigits(choice.rawNumber),
                isWhatsAppNumber = choice.isWhatsApp
            )
        }

        val summaries = withEligible.map { (displayName, _, chosen) ->
            val choice = chosen!!
            ContactCandidateSummary(
                displayName = displayName,
                lastFourDigits = lastFourDigits(choice.rawNumber),
                normalizedLast10 = choice.norm10,
                isWhatsAppBacked = choice.isWhatsApp,
                isMobile = choice.isMobile
            )
        }.distinctBy { "${normalizeName(it.displayName)}|${it.normalizedLast10}" }

        if (summaries.size == 1) {
            val sole = summaries.first()
            val matchingChoice = withEligible.first().third!!
            return WhatsAppResolutionResult.Resolved(
                displayName = sole.displayName,
                dialNumber = matchingChoice.rawNumber.trim(),
                lastFourDigits = sole.lastFourDigits,
                isWhatsAppNumber = sole.isWhatsAppBacked
            )
        }

        return WhatsAppResolutionResult.Ambiguous(summaries)
    }

    private fun groupIntoDistinctPeople(rows: List<NormalizedRow>): List<List<NormalizedRow>> {
        val n = rows.size
        val parent = IntArray(n) { it }

        fun find(x: Int): Int {
            var cur = x
            while (parent[cur] != cur) {
                parent[cur] = parent[parent[cur]]
                cur = parent[cur]
            }
            return cur
        }

        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[rb] = ra
        }

        for (i in 0 until n) {
            for (j in i + 1 until n) {
                val a = rows[i]
                val b = rows[j]
                val sameContactId = a.row.contactId.isNotBlank() && a.row.contactId == b.row.contactId
                val sameDuplicatePersonAndNumber =
                    a.normName == b.normName && a.norm10.isNotEmpty() && a.norm10 == b.norm10
                if (sameContactId || sameDuplicatePersonAndNumber) {
                    union(i, j)
                }
            }
        }

        val grouped = LinkedHashMap<Int, MutableList<NormalizedRow>>()
        for (i in 0 until n) {
            grouped.getOrPut(find(i)) { mutableListOf() }.add(rows[i])
        }
        return grouped.values.toList()
    }

    private fun deduplicateNumbers(group: List<NormalizedRow>): List<NumberChoice> {
        val byNorm10 = LinkedHashMap<String, MutableList<NormalizedRow>>()
        for (item in group) {
            if (item.norm10.isEmpty()) continue
            byNorm10.getOrPut(item.norm10) { mutableListOf() }.add(item)
        }
        return byNorm10.map { (norm10, matchingRows) ->
            val anyWa = matchingRows.any { it.isWhatsApp }
            val anyWaPrimary = matchingRows.any { it.isWhatsAppPrimary }
            val anyMobile = matchingRows.any { it.isMobile }
            // Preserve the cleanest dialable raw number representation
            val bestRaw = matchingRows
                .sortedWith(
                    compareByDescending<NormalizedRow> { it.row.rawNumber.trim().startsWith("+") }
                        .thenByDescending { it.isWhatsAppPrimary }
                        .thenByDescending { it.isMobile }
                        .thenByDescending { digitsOnly(it.row.rawNumber).length }
                )
                .first()
                .row.rawNumber
            NumberChoice(
                rawNumber = bestRaw,
                norm10 = norm10,
                isWhatsApp = anyWa,
                isWhatsAppPrimary = anyWaPrimary,
                isMobile = anyMobile
            )
        }
    }

    private fun pickBestEligibleNumber(numbers: List<NumberChoice>): NumberChoice? {
        if (numbers.isEmpty()) return null
        return numbers.firstOrNull { it.isWhatsAppPrimary }
            ?: numbers.firstOrNull { it.isWhatsApp }
            ?: numbers.firstOrNull { it.isMobile }
    }

    /**
     * Pure, unit-testable end-to-end WhatsApp messaging workflow enforcing:
     * installation check, contact permission & resolution, ambiguity reporting,
     * pre-send confirmation with full name + last 4 digits, intent launch,
     * accessibility verification, and zero false-success reporting.
     */
    suspend fun executeWhatsAppMessage(
        recipient: String,
        message: String,
        userConfirmed: Boolean,
        phoneLast4: String?,
        transport: WhatsAppTransport,
        ensureContactsPermission: suspend () -> Boolean,
        queryContacts: (String) -> List<RawPhoneCandidate>
    ): JsonObject {
        val cleanRecipient = recipient.trim()
        val cleanMessage = message.trim()
        if (cleanRecipient.isEmpty()) {
            return errJson("invalid_arguments", "Missing required string argument 'recipient'.")
        }
        if (cleanMessage.isEmpty()) {
            return errJson("invalid_arguments", "Missing required string argument 'message'.")
        }

        val whatsappPkg = transport.installedWhatsAppPackage()
            ?: return errJson(
                "whatsapp_not_installed",
                "WhatsApp is not installed on this device."
            )

        val resolved: WhatsAppResolutionResult.Resolved = if (looksLikePhoneNumber(cleanRecipient)) {
            val digits = digitsOnly(cleanRecipient)
            if (digits.length < 7) {
                return errJson("invalid_recipient", "Phone number '$cleanRecipient' is too short.")
            }
            val last4 = lastFourDigits(cleanRecipient)
            WhatsAppResolutionResult.Resolved(
                displayName = "number ending $last4",
                dialNumber = cleanRecipient,
                lastFourDigits = last4,
                isWhatsAppNumber = false
            )
        } else {
            val granted = ensureContactsPermission()
            if (!granted) {
                return errJson(
                    "permission_denied",
                    "Contacts permission is required to find $cleanRecipient."
                )
            }
            val rows = queryContacts(cleanRecipient)
            when (val res = resolveContact(cleanRecipient, rows, phoneLast4)) {
                is WhatsAppResolutionResult.Resolved -> res
                is WhatsAppResolutionResult.NotFound -> {
                    return errJson(
                        "contact_not_found",
                        "No contact found matching '$cleanRecipient'."
                    )
                }
                is WhatsAppResolutionResult.NoPhoneNumber -> {
                    return errJson(
                        "no_whatsapp_or_mobile_number",
                        "No WhatsApp or mobile number found for ${res.displayName}."
                    )
                }
                is WhatsAppResolutionResult.Ambiguous -> {
                    val candidateArr = JsonArray()
                    val namesForHint = res.candidates.joinToString(", ") {
                        "${it.displayName} (ending ${it.lastFourDigits})"
                    }
                    res.candidates.forEach { c ->
                        candidateArr.add(JsonObject().apply {
                            addProperty("name", c.displayName)
                            addProperty("last_four_digits", c.lastFourDigits)
                            addProperty("whatsapp_backed", c.isWhatsAppBacked)
                        })
                    }
                    return JsonObject().apply {
                        addProperty("ok", false)
                        addProperty("sent", false)
                        addProperty("error", "ambiguous_contact")
                        add("candidates", candidateArr)
                        addProperty(
                            "hint",
                            "Multiple distinct contacts matched: $namesForHint. Ask the user to confirm the exact full name."
                        )
                    }
                }
            }
        }

        if (!userConfirmed) {
            return JsonObject().apply {
                addProperty("ok", false)
                addProperty("sent", false)
                addProperty("error", "needs_confirmation")
                addProperty("contact", resolved.displayName)
                addProperty("last_four_digits", resolved.lastFourDigits)
                addProperty("message_preview", cleanMessage)
                addProperty(
                    "hint",
                    "Confirm with the user before sending: \"${resolved.displayName}, নম্বরের শেষ চার ডিজিট ${resolved.lastFourDigits} — এই নম্বরে WhatsApp মেসেজ পাঠাব: \\\"$cleanMessage\\\"?\""
                )
            }
        }

        val deepLinkDigits = formatForWhatsAppDeepLink(resolved.dialNumber)
        if (deepLinkDigits.isEmpty()) {
            return errJson(
                "invalid_recipient",
                "Could not format a valid phone number for ${resolved.displayName}."
            )
        }

        val launched = transport.launchWhatsAppChat(whatsappPkg, deepLinkDigits, cleanMessage)
        if (!launched) {
            return errJson(
                "intent_launch_failed",
                "Failed to open WhatsApp chat for ${resolved.displayName} (number ending ${resolved.lastFourDigits})."
            ).apply { addProperty("sent", false) }
        }

        return when (val sendStatus = transport.verifyAndSendInWhatsApp(whatsappPkg, cleanMessage)) {
            is WhatsAppSendStatus.SentVerified -> JsonObject().apply {
                addProperty("ok", true)
                addProperty("sent", true)
                addProperty("contact", resolved.displayName)
                addProperty("last_four_digits", resolved.lastFourDigits)
                addProperty(
                    "message",
                    "WhatsApp message sent to ${resolved.displayName} (number ending ${resolved.lastFourDigits})."
                )
            }
            is WhatsAppSendStatus.ChatOpenedManualSendRequired -> JsonObject().apply {
                addProperty("ok", false)
                addProperty("sent", false)
                addProperty("error", "manual_send_required")
                addProperty("contact", resolved.displayName)
                addProperty("last_four_digits", resolved.lastFourDigits)
                addProperty(
                    "hint",
                    "Opened WhatsApp chat for ${resolved.displayName} (number ending ${resolved.lastFourDigits}) with your message ready, but did not send automatically (${sendStatus.reason}). Ask the user to tap Send manually."
                )
            }
            is WhatsAppSendStatus.SendFailed -> JsonObject().apply {
                addProperty("ok", false)
                addProperty("sent", false)
                addProperty("error", "send_not_verified")
                addProperty("contact", resolved.displayName)
                addProperty("last_four_digits", resolved.lastFourDigits)
                addProperty(
                    "hint",
                    "Could not verify WhatsApp message delivery to ${resolved.displayName} (number ending ${resolved.lastFourDigits}): ${sendStatus.reason}"
                )
            }
        }
    }

    private fun errJson(code: String, hint: String): JsonObject = JsonObject().apply {
        addProperty("ok", false)
        addProperty("sent", false)
        addProperty("error", code)
        addProperty("hint", hint)
    }
}

class AndroidWhatsAppTransport(context: Context) : WhatsAppTransport {

    private val appContext = context.applicationContext
    private val sendAuthorizationActive = AtomicBoolean(false)

    override fun installedWhatsAppPackage(): String? {
        val pm = appContext.packageManager
        for (pkg in listOf(WhatsAppHelper.WHATSAPP_PACKAGE, WhatsAppHelper.WHATSAPP_BUSINESS_PACKAGE)) {
            if (isPackageInstalled(pm, pkg)) return pkg
        }
        return null
    }

    private fun isPackageInstalled(pm: PackageManager, pkg: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, 0)
            }
        }.isSuccess
    }

    override fun launchWhatsAppChat(
        packageName: String,
        deepLinkDigits: String,
        message: String
    ): Boolean {
        if (deepLinkDigits.isEmpty()) return false
        val encodedText = Uri.encode(message)
        val candidates = listOf(
            Uri.parse("https://api.whatsapp.com/send?phone=$deepLinkDigits&text=$encodedText"),
            Uri.parse("whatsapp://send?phone=$deepLinkDigits&text=$encodedText")
        )
        for (uri in candidates) {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage(packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val started = ActivityLauncher.launch(appContext, intent).isSuccess
            if (started) return true
        }
        return false
    }

    override suspend fun verifyAndSendInWhatsApp(
        packageName: String,
        expectedMessage: String,
        timeoutMs: Long
    ): WhatsAppSendStatus {
        val service = JoyaAccessibilityService.instance
            ?: return WhatsAppSendStatus.ChatOpenedManualSendRequired(
                "Phone control (Accessibility) is disabled."
            )

        if (!sendAuthorizationActive.compareAndSet(false, true)) {
            return WhatsAppSendStatus.SendFailed("Another WhatsApp send is already in progress.")
        }

        try {
            val deadline = SystemClock.elapsedRealtime() + timeoutMs
            var clickAttempted = false

            while (SystemClock.elapsedRealtime() < deadline) {
                delay(280)
                val stepOutcome = service.runOnInspectorThread { svc ->
                    val root = svc.rootInActiveWindow ?: return@runOnInspectorThread "waiting"
                    val activePkg = root.packageName?.toString().orEmpty()
                    if (activePkg != packageName) {
                        return@runOnInspectorThread "wrong_app:$activePkg"
                    }

                    val entryNode = findComposeBox(root, packageName)
                    val sendNode = findSendButton(root, packageName)

                    if (sendNode == null && entryNode != null) {
                        val currentText = entryNode.text?.toString().orEmpty().trim()
                        if (currentText.isEmpty() && !clickAttempted) {
                            val args = Bundle().apply {
                                putCharSequence(
                                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                                    expectedMessage
                                )
                            }
                            entryNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                            return@runOnInspectorThread "populated"
                        }
                    }

                    if (sendNode != null && sendNode.isEnabled) {
                        val clicked = performClick(sendNode)
                        return@runOnInspectorThread if (clicked) "clicked" else "click_failed"
                    }

                    if (clickAttempted) {
                        val stillHasText = entryNode?.text?.toString()?.trim().orEmpty() == expectedMessage.trim()
                        if (sendNode == null && !stillHasText) {
                            return@runOnInspectorThread "verified"
                        }
                    }

                    "waiting"
                } ?: return WhatsAppSendStatus.SendFailed("Accessibility inspector was interrupted.")

                when (stepOutcome) {
                    "clicked" -> {
                        clickAttempted = true
                        delay(350)
                        val verified = service.runOnInspectorThread { svc ->
                            val root = svc.rootInActiveWindow ?: return@runOnInspectorThread false
                            if (root.packageName?.toString() != packageName) return@runOnInspectorThread false
                            val postSend = findSendButton(root, packageName)
                            val postEntry = findComposeBox(root, packageName)
                            val remaining = postEntry?.text?.toString()?.trim().orEmpty()
                            postSend == null || remaining != expectedMessage.trim()
                        } ?: false
                        if (verified) {
                            return WhatsAppSendStatus.SentVerified
                        }
                    }
                    "verified" -> return WhatsAppSendStatus.SentVerified
                    "click_failed" -> return WhatsAppSendStatus.SendFailed("Failed to activate WhatsApp Send button.")
                }
            }

            return if (clickAttempted) {
                WhatsAppSendStatus.SendFailed("Tapped Send, but delivery could not be verified on screen.")
            } else {
                WhatsAppSendStatus.ChatOpenedManualSendRequired(
                    "WhatsApp chat did not expose the Send button within timeout."
                )
            }
        } finally {
            sendAuthorizationActive.set(false)
        }
    }

    private fun performClick(node: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = node
        repeat(4) {
            val target = cur ?: return false
            if (target.isClickable && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            cur = target.parent
        }
        return false
    }

    private fun findSendButton(root: AccessibilityNodeInfo, packageName: String): AccessibilityNodeInfo? {
        val byId = root.findAccessibilityNodeInfosByViewId("$packageName:id/send").orEmpty()
        byId.firstOrNull { it.isVisibleToUser }?.let { return it }

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val n = queue.removeFirst()
            if (n.isVisibleToUser && n.isClickable) {
                val desc = n.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
                val text = n.text?.toString()?.trim()?.lowercase().orEmpty()
                if (desc == "send" || text == "send" || desc == "পাঠান" || text == "পাঠান") {
                    return n
                }
            }
            for (i in 0 until n.childCount) {
                n.getChild(i)?.let(queue::addLast)
            }
        }
        return null
    }

    private fun findComposeBox(root: AccessibilityNodeInfo, packageName: String): AccessibilityNodeInfo? {
        val byId = root.findAccessibilityNodeInfosByViewId("$packageName:id/entry").orEmpty()
        byId.firstOrNull { it.isVisibleToUser }?.let { return it }

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val n = queue.removeFirst()
            if (n.isVisibleToUser && n.isEditable) {
                return n
            }
            for (i in 0 until n.childCount) {
                n.getChild(i)?.let(queue::addLast)
            }
        }
        return null
    }
}

internal fun queryAndroidWhatsAppContacts(context: Context, query: String): List<RawPhoneCandidate> {
    val cleanQuery = WhatsAppHelper.normalizeName(query)
    if (cleanQuery.isEmpty()) return emptyList()

    val rows = mutableListOf<RawPhoneCandidate>()
    val projection = arrayOf(
        ContactsContract.Data.CONTACT_ID,
        ContactsContract.Data.DISPLAY_NAME,
        ContactsContract.Data.MIMETYPE,
        ContactsContract.Data.DATA1,
        ContactsContract.CommonDataKinds.Phone.TYPE,
        ContactsContract.RawContacts.ACCOUNT_TYPE
    )
    val selection =
        "${ContactsContract.Data.DISPLAY_NAME} LIKE ? AND (${ContactsContract.Data.MIMETYPE} = ? OR ${ContactsContract.Data.MIMETYPE} = ?)"
    val args = arrayOf(
        "%${cleanQuery.split(' ').first()}%",
        ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
        WhatsAppHelper.WHATSAPP_PROFILE_MIME
    )

    context.contentResolver.query(
        ContactsContract.Data.CONTENT_URI,
        projection,
        selection,
        args,
        "${ContactsContract.Data.DISPLAY_NAME} ASC"
    )?.use { cursor ->
        val idIdx = cursor.getColumnIndex(ContactsContract.Data.CONTACT_ID)
        val nameIdx = cursor.getColumnIndex(ContactsContract.Data.DISPLAY_NAME)
        val mimeIdx = cursor.getColumnIndex(ContactsContract.Data.MIMETYPE)
        val data1Idx = cursor.getColumnIndex(ContactsContract.Data.DATA1)
        val typeIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
        val acctIdx = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_TYPE)

        while (cursor.moveToNext() && rows.size < 200) {
            val contactId = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else ""
            val name = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim().orEmpty() else ""
            val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
            val rawData1 = if (data1Idx >= 0) cursor.getString(data1Idx)?.trim().orEmpty() else ""
            val phoneType = if (typeIdx >= 0) cursor.getInt(typeIdx) else 0
            val accountType = if (acctIdx >= 0) cursor.getString(acctIdx) else null

            if (name.isEmpty() || rawData1.isEmpty()) continue

            val number = if (mime == WhatsAppHelper.WHATSAPP_PROFILE_MIME && rawData1.contains("@")) {
                "+" + WhatsAppHelper.digitsOnly(rawData1.substringBefore("@"))
            } else {
                rawData1
            }

            if (WhatsAppHelper.digitsOnly(number).length >= 7) {
                rows.add(
                    RawPhoneCandidate(
                        contactId = contactId,
                        displayName = name,
                        rawNumber = number,
                        phoneType = phoneType,
                        accountType = accountType
                    )
                )
            }
        }
    }
    return rows
}

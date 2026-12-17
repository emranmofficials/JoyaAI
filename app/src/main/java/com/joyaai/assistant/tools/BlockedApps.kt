package com.joyaai.assistant.tools

/**
 * Code-enforced safety rules for blocked sensitive apps, sensitive text input,
 * and risky tap labels requiring explicit user confirmation.
 */
object BlockedApps {

    private val BLOCKED_KEYWORDS = setOf(
        "bank", "banking", "payment", "payments", "wallet", "gpay", "googlepay",
        "paytm", "phonepe", "bhim", "upi", "paypal", "venmo", "cashapp", "zelle",
        "bkash", "nagad", "nexuspay",
        "stripe", "revolut", "wise", "monzo", "chase", "citibank", "wellsfargo",
        "bankofamerica", "hsbc", "barclays", "hdfc", "icici", "sbi", "axis", "kotak",
        "authenticator", "authy", "totp", "2fa", "duo", "okta",
        "password", "passwords", "1password", "bitwarden", "lastpass", "keepass",
        "dashlane", "nordpass", "enpass", "protonpass", "keychain",
        "coinbase", "binance", "metamask", "phantom", "trustwallet", "ledger"
    )

    private val BLOCKED_PACKAGE_PREFIXES = listOf(
        "com.google.android.apps.walletnfcrel",
        "com.google.android.apps.nbu.paisa.user",
        "com.bkash.",
        "com.konasl.nagad",
        "com.dbbl.nexuspay",
        "com.phonepe.app",
        "net.one97.paytm",
        "com.paypal.android.p2pmobile",
        "com.venmo",
        "com.squareup.cash",
        "com.google.android.apps.authenticator2",
        "com.authy.authy",
        "com.azure.authenticator",
        "com.agilebits.onepassword",
        "com.x8bit.bitwarden",
        "com.lastpass.lpandroid",
        "keepass2android.keepass2android",
        "com.dashlane"
    )

    private val SENSITIVE_LABEL_TERMS = setOf(
        "password", "passcode", "pin", "cvv", "cvc", "security code", "card number",
        "ssn", "social security", "secret key", "recovery phrase", "seed phrase"
    )

    private val RISKY_TAP_LABELS = setOf(
        "send", "post", "publish", "pay", "buy", "purchase", "order",
        "place order", "book", "checkout", "confirm payment", "transfer",
        "delete", "remove", "unsend",
        "পাঠান", "সেন্ড", "পোস্ট করুন", "পোস্ট", "পে করুন", "পে",
        "কিনুন", "অর্ডার করুন", "নিশ্চিত করুন", "মুছুন", "মুছে ফেলুন", "ট্রান্সফার"
    )

    private val DIALOG_AFFIRM_LABELS = setOf(
        "ok", "yes", "confirm", "continue", "allow", "done", "proceed", "accept",
        "ওকে", "হ্যাঁ", "নিশ্চিত", "নিশ্চিত করুন", "চালিয়ে যান", "চালিয়ে যান", "ঠিক আছে", "অনুমতি দিন"
    )

    private val RISKY_DIALOG_CONTEXT_TERMS = listOf(
        "delete", "remove", "erase", "clear", "reset", "uninstall",
        "pay", "payment", "purchase", "buy", "send", "transfer", "sign out", "log out",
        "মুছ", "ডিলিট", "পেমেন্ট", "পাঠা", "রিসেট", "আনইনস্টল", "কিন", "ট্রান্সফার"
    )

    fun isBlockedAppOrPackage(packageName: String?, appLabel: String? = null): Boolean {
        val pkg = packageName?.lowercase().orEmpty()
        val label = appLabel?.lowercase().orEmpty()
        if (pkg.isEmpty() && label.isEmpty()) return false

        if (BLOCKED_PACKAGE_PREFIXES.any { pkg.startsWith(it) }) return true

        val pkgTokens = pkg.split('.', '_', '-', ' ').filter { it.isNotEmpty() }
        val labelTokens = label.split(' ', '_', '-', '.').filter { it.isNotEmpty() }
        val combined = "$pkg $label"

        if (pkgTokens.any { it in BLOCKED_KEYWORDS } || labelTokens.any { it in BLOCKED_KEYWORDS }) {
            return true
        }
        return BLOCKED_KEYWORDS.any { kw -> kw.length >= 5 && combined.contains(kw) }
    }

    fun isBlockedTextInput(
        isPasswordField: Boolean,
        fieldLabel: String,
        textToType: String
    ): Boolean {
        if (isPasswordField) return true
        val lowerLabel = fieldLabel.lowercase()
        if (SENSITIVE_LABEL_TERMS.any { lowerLabel.contains(it) }) return true
        if (containsLuhnCardNumber(textToType)) return true
        return false
    }

    fun requiresConfirmationForTap(label: String, dialogContext: String = ""): Boolean {
        val norm = label.trim().lowercase()
        if (norm.isEmpty()) return false
        if (norm in RISKY_TAP_LABELS) return true
        val words = norm.split(' ', '_', '-', '/', ':').filter { it.isNotEmpty() }
        if (words.any { it in RISKY_TAP_LABELS }) return true
        if (RISKY_TAP_LABELS.any { risky -> risky.contains(' ') && norm.contains(risky) }) {
            return true
        }
        val ctx = dialogContext.trim().lowercase()
        if (ctx.isNotEmpty() && (norm in DIALOG_AFFIRM_LABELS || words.any { it in DIALOG_AFFIRM_LABELS })) {
            return RISKY_DIALOG_CONTEXT_TERMS.any { term -> ctx.contains(term) }
        }
        return false
    }

    fun containsLuhnCardNumber(input: String): Boolean {
        val digitRuns = Regex("""[\d][\d\s\-]{11,22}[\d]""").findAll(input)
        for (match in digitRuns) {
            val digits = match.value.filter { it.isDigit() }
            if (digits.length in 13..19 && passesLuhn(digits)) {
                return true
            }
        }
        val pureDigits = input.filter { it.isDigit() }
        if (pureDigits.length in 13..19 && passesLuhn(pureDigits)) {
            return true
        }
        return false
    }

    private fun passesLuhn(digits: String): Boolean {
        var sum = 0
        var doubleIt = false
        for (i in digits.length - 1 downTo 0) {
            var d = digits[i] - '0'
            if (doubleIt) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
            doubleIt = !doubleIt
        }
        return sum % 10 == 0
    }
}

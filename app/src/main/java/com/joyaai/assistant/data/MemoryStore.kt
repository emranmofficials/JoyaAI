package com.joyaai.assistant.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import com.google.gson.reflect.TypeToken
import com.joyaai.assistant.tools.BlockedApps
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.UUID

data class MemoryEntry(
    val id: String,
    val category: String,
    val fact: String,
    val createdAt: Long,
    val updatedAt: Long,
    val source: String? = "manual"
) {
    fun normalizedSource(): String = source?.takeIf { it.isNotBlank() } ?: "manual"
}

/**
 * Short-lived, single-use local confirmation gate for destructive model-initiated memory actions.
 * Prevents untrusted Gemini arguments (`user_confirmed=true`) from deleting memories without
 * genuine user confirmation captured locally from an actual user utterance or UI tap.
 */
class MemoryConfirmationGate(
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val ttlMs: Long = 60_000L
) {
    private data class PendingChallenge(
        val memoryId: String,
        val createdAtMs: Long,
        var locallyConfirmed: Boolean = false
    )

    private val lock = Any()
    private val challenges = LinkedHashMap<String, PendingChallenge>()

    fun stageDeleteChallenge(memoryId: String): String {
        val cleanId = memoryId.trim()
        synchronized(lock) {
            pruneExpiredLocked()
            challenges[cleanId] = PendingChallenge(
                memoryId = cleanId,
                createdAtMs = clock(),
                locallyConfirmed = false
            )
            return cleanId
        }
    }

    fun confirmFromUserUtterance(userText: String): Boolean {
        val norm = userText.trim().lowercase().replace(Regex("""[।.,!?]+"""), "").trim()
        if (norm.isEmpty()) return false
        val affirmativeTokens = setOf(
            "হ্যাঁ", "হ্যা", "হুম", "জি", "জ্বি", "ঠিক আছে", "করো", "মুছে দাও", "মুছে ফেলো", "ডিলিট করো",
            "yes", "yeah", "yep", "confirm", "ok", "okay", "delete", "delete it", "confirm delete"
        )
        val matched = norm in affirmativeTokens ||
            affirmativeTokens.any { tok -> norm.startsWith("$tok ") || norm.endsWith(" $tok") }
        if (!matched) return false

        synchronized(lock) {
            pruneExpiredLocked()
            val latest = challenges.values.lastOrNull() ?: return false
            latest.locallyConfirmed = true
            return true
        }
    }

    fun confirmDirectByUi(memoryId: String) {
        synchronized(lock) {
            pruneExpiredLocked()
            val cleanId = memoryId.trim()
            challenges[cleanId] = PendingChallenge(
                memoryId = cleanId,
                createdAtMs = clock(),
                locallyConfirmed = true
            )
        }
    }

    fun consumeConfirmedDelete(memoryId: String): Boolean {
        val cleanId = memoryId.trim()
        synchronized(lock) {
            pruneExpiredLocked()
            val challenge = challenges[cleanId] ?: return false
            if (!challenge.locallyConfirmed) return false
            challenges.remove(cleanId)
            return true
        }
    }

    fun hasPendingChallenge(memoryId: String): Boolean {
        synchronized(lock) {
            pruneExpiredLocked()
            return challenges.containsKey(memoryId.trim())
        }
    }

    private fun pruneExpiredLocked() {
        val now = clock()
        val iter = challenges.entries.iterator()
        while (iter.hasNext()) {
            if (now - iter.next().value.createdAtMs > ttlMs) {
                iter.remove()
            }
        }
    }
}

sealed interface MemoryOpResult {
    data class Saved(val entry: MemoryEntry, val updatedExisting: Boolean) : MemoryOpResult
    data class Deleted(val entry: MemoryEntry) : MemoryOpResult
    data class NeedsConfirmation(val entry: MemoryEntry) : MemoryOpResult
    data class Ambiguous(val candidates: List<MemoryEntry>) : MemoryOpResult
    data class Error(val code: String, val hint: String) : MemoryOpResult
}

/**
 * Rejects secrets, credentials, OTPs, payment numbers, and API keys before any memory is saved.
 */
object MemorySensitiveFilter {

    private val SECRET_VALUE_PATTERNS = listOf(
        Regex("""AIza[0-9A-Za-z_\-]{20,}"""),
        Regex("""\bsk-[A-Za-z0-9_\-]{16,}\b"""),
        Regex("""\bgh[pousr]_[A-Za-z0-9]{20,}\b"""),
        Regex("""\bBearer\s+[A-Za-z0-9\-._~+/]+=*\b""", RegexOption.IGNORE_CASE),
        Regex("""\beyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\b"""),
        Regex("""-----BEGIN [A-Z ]*PRIVATE KEY-----""")
    )

    private val SENSITIVE_KEYWORDS = listOf(
        "password", "passcode", "passphrase", "pin code", "atm pin", "mpin", "tpin",
        "otp", "one-time code", "one time code", "verification code",
        "cvv", "cvc", "security code", "api key", "apikey", "secret key", "access token",
        "refresh token", "auth token", "private key", "seed phrase", "recovery phrase",
        "credit card", "debit card", "card number", "bank account", "routing number",
        "iban", "swift code", "social security", "ssn"
    )

    private val STANDALONE_PIN_OR_OTP = Regex(
        """\b(pin|otp|cvv|cvc)\b\s*(is|:|=)?\s*\d{3,8}\b""",
        RegexOption.IGNORE_CASE
    )

    fun isSensitive(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        if (SECRET_VALUE_PATTERNS.any { it.containsMatchIn(trimmed) }) return true
        if (BlockedApps.containsLuhnCardNumber(trimmed)) return true
        if (STANDALONE_PIN_OR_OTP.containsMatchIn(trimmed)) return true
        val lower = trimmed.lowercase()
        return SENSITIVE_KEYWORDS.any { kw -> lower.contains(kw) }
    }
}

/**
 * Local app-private JSON persistent memory store (max 50 entries, atomic writes,
 * duplicate prevention, sensitive-data rejection, and corrupted-file recovery).
 */
class MemoryStore(
    private val storageFile: File,
    private val isEnabledProvider: () -> Boolean = { true },
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    constructor(context: Context, preferences: JoyaPreferences) : this(
        storageFile = File(File(context.applicationContext.filesDir, "memories"), "memories.json"),
        isEnabledProvider = { preferences.isMemoryEnabled() }
    )

    private val gson = Gson()
    private val lock = Any()
    private val entries = mutableListOf<MemoryEntry>()

    private val _memories = MutableStateFlow<List<MemoryEntry>>(emptyList())
    val memories: StateFlow<List<MemoryEntry>> = _memories.asStateFlow()

    @Volatile
    var recoveredFromCorruption: Boolean = false
        private set

    init {
        loadFromDisk()
    }

    fun isEnabled(): Boolean = isEnabledProvider()

    fun rememberFact(
        fact: String,
        category: String? = null,
        memoryId: String? = null,
        source: String = "manual"
    ): MemoryOpResult {
        if (!isEnabledProvider()) {
            return MemoryOpResult.Error("memory_disabled", "Memory is turned off in Settings.")
        }
        val cleanFact = fact.trim().replace(Regex("""\s+"""), " ")
        if (cleanFact.isEmpty()) {
            return MemoryOpResult.Error("invalid_arguments", "Fact cannot be empty.")
        }
        if (cleanFact.length > MAX_FACT_LENGTH) {
            return MemoryOpResult.Error(
                "invalid_arguments",
                "Fact is too long (max $MAX_FACT_LENGTH characters)."
            )
        }
        if (MemorySensitiveFilter.isSensitive(cleanFact)) {
            return MemoryOpResult.Error(
                "sensitive_data_blocked",
                "Never store passwords, PINs, OTPs, API keys, tokens, or card details in memory."
            )
        }

        val cleanCategory = normalizeCategory(category)
        val now = clock()

        synchronized(lock) {
            if (!memoryId.isNullOrBlank()) {
                val idx = entries.indexOfFirst { it.id == memoryId.trim() }
                if (idx < 0) {
                    return MemoryOpResult.Error("memory_not_found", "No memory found with ID $memoryId.")
                }
                val updated = entries[idx].copy(
                    category = if (category.isNullOrBlank()) entries[idx].category else cleanCategory,
                    fact = cleanFact,
                    updatedAt = now,
                    source = if (source == "auto") "auto" else entries[idx].normalizedSource()
                )
                entries[idx] = updated
                sortAndPersistLocked()
                return MemoryOpResult.Saved(updated, updatedExisting = true)
            }

            val normNew = normalizeForDuplicate(cleanFact)
            val dupIdx = entries.indexOfFirst { normalizeForDuplicate(it.fact) == normNew }
            if (dupIdx >= 0) {
                val existing = entries[dupIdx]
                val updated = existing.copy(
                    category = if (category.isNullOrBlank()) existing.category else cleanCategory,
                    fact = cleanFact,
                    updatedAt = now,
                    source = existing.normalizedSource()
                )
                entries[dupIdx] = updated
                sortAndPersistLocked()
                return MemoryOpResult.Saved(updated, updatedExisting = true)
            }

            if (entries.size >= MAX_ENTRIES) {
                return MemoryOpResult.Error(
                    "memory_limit",
                    "Memory limit of $MAX_ENTRIES entries reached. Forget an existing memory before saving a new one."
                )
            }

            val created = MemoryEntry(
                id = UUID.randomUUID().toString().take(8),
                category = cleanCategory,
                fact = cleanFact,
                createdAt = now,
                updatedAt = now,
                source = source.ifBlank { "manual" }
            )
            entries.add(created)
            sortAndPersistLocked()
            return MemoryOpResult.Saved(created, updatedExisting = false)
        }
    }

    fun recall(query: String, category: String? = null, limit: Int = 5): List<MemoryEntry> {
        if (!isEnabledProvider()) return emptyList()
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val maxItems = limit.coerceIn(1, MAX_ENTRIES)
        val catFilter = category?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val qLower = q.lowercase()
        val tokens = tokenize(qLower)

        synchronized(lock) {
            return entries
                .asSequence()
                .filter { catFilter == null || it.category.equals(catFilter, ignoreCase = true) }
                .mapNotNull { entry ->
                    val factLower = entry.fact.lowercase()
                    val catLower = entry.category.lowercase()
                    val exactSubstring = factLower.contains(qLower) || catLower.contains(qLower)
                    val matchedTokens = tokens.count { tok ->
                        factLower.contains(tok) || catLower.contains(tok)
                    }
                    if (!exactSubstring && matchedTokens == 0) {
                        null
                    } else {
                        val score = (if (exactSubstring) 100 else 0) + matchedTokens * 10
                        entry to score
                    }
                }
                .sortedWith(
                    compareByDescending<Pair<MemoryEntry, Int>> { it.second }
                        .thenByDescending { it.first.updatedAt }
                )
                .take(maxItems)
                .map { it.first }
                .toList()
        }
    }

    fun listMemories(category: String? = null, limit: Int = MAX_ENTRIES): List<MemoryEntry> {
        val catFilter = category?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val maxItems = limit.coerceIn(1, MAX_ENTRIES)
        synchronized(lock) {
            return entries
                .asSequence()
                .filter { catFilter == null || it.category.equals(catFilter, ignoreCase = true) }
                .take(maxItems)
                .toList()
        }
    }

    fun forgetMemory(
        memoryId: String? = null,
        query: String? = null,
        userConfirmed: Boolean = false
    ): MemoryOpResult {
        if (!isEnabledProvider()) {
            return MemoryOpResult.Error("memory_disabled", "Memory is turned off in Settings.")
        }
        val idClean = memoryId?.trim().orEmpty()
        val queryClean = query?.trim().orEmpty()
        if (idClean.isEmpty() && queryClean.isEmpty()) {
            return MemoryOpResult.Error(
                "invalid_arguments",
                "Provide memory_id or query to identify which memory to forget."
            )
        }

        synchronized(lock) {
            val matched = if (idClean.isNotEmpty()) {
                entries.filter { it.id == idClean }
            } else {
                val qLower = queryClean.lowercase()
                val tokens = tokenize(qLower)
                val exact = entries.filter { normalizeForDuplicate(it.fact) == normalizeForDuplicate(queryClean) }
                if (exact.isNotEmpty()) {
                    exact
                } else {
                    val substringMatches = entries.filter { it.fact.lowercase().contains(qLower) }
                    if (substringMatches.isNotEmpty()) {
                        substringMatches
                    } else if (tokens.isNotEmpty()) {
                        entries.filter { e ->
                            val fl = e.fact.lowercase()
                            tokens.all { fl.contains(it) }
                        }
                    } else {
                        emptyList()
                    }
                }
            }

            if (matched.isEmpty()) {
                return MemoryOpResult.Error("memory_not_found", "No matching memory found.")
            }
            if (matched.size > 1) {
                return MemoryOpResult.Ambiguous(matched.take(5))
            }

            val target = matched.first()
            if (!userConfirmed) {
                return MemoryOpResult.NeedsConfirmation(target)
            }

            entries.removeAll { it.id == target.id }
            sortAndPersistLocked()
            return MemoryOpResult.Deleted(target)
        }
    }

    fun search(query: String): List<MemoryEntry> {
        val q = query.trim().lowercase()
        synchronized(lock) {
            if (q.isEmpty()) return entries.toList()
            return entries.filter {
                it.fact.lowercase().contains(q) ||
                    it.category.lowercase().contains(q) ||
                    it.normalizedSource().lowercase().contains(q)
            }
        }
    }

    fun findSingleMatch(memoryId: String? = null, query: String? = null): MemoryOpResult {
        val idClean = memoryId?.trim().orEmpty()
        val queryClean = query?.trim().orEmpty()
        if (idClean.isEmpty() && queryClean.isEmpty()) {
            return MemoryOpResult.Error(
                "invalid_arguments",
                "Provide memory_id or query to identify which memory to forget."
            )
        }
        synchronized(lock) {
            val matched = if (idClean.isNotEmpty()) {
                entries.filter { it.id == idClean }
            } else {
                val qLower = queryClean.lowercase()
                val tokens = tokenize(qLower)
                val exact = entries.filter { normalizeForDuplicate(it.fact) == normalizeForDuplicate(queryClean) }
                when {
                    exact.isNotEmpty() -> exact
                    else -> {
                        val substringMatches = entries.filter { it.fact.lowercase().contains(qLower) }
                        when {
                            substringMatches.isNotEmpty() -> substringMatches
                            tokens.isNotEmpty() -> entries.filter { e ->
                                val fl = e.fact.lowercase()
                                tokens.all { fl.contains(it) }
                            }
                            else -> emptyList()
                        }
                    }
                }
            }
            return when {
                matched.isEmpty() -> MemoryOpResult.Error("memory_not_found", "No matching memory found.")
                matched.size > 1 -> MemoryOpResult.Ambiguous(matched.take(5))
                else -> MemoryOpResult.NeedsConfirmation(matched.first())
            }
        }
    }

    fun deleteByIdDirect(memoryId: String): Boolean {
        synchronized(lock) {
            val removed = entries.removeAll { it.id == memoryId }
            if (removed) {
                sortAndPersistLocked()
            }
            return removed
        }
    }

    fun clearAll(confirmed: Boolean): Boolean {
        if (!confirmed) return false
        synchronized(lock) {
            entries.clear()
            sortAndPersistLocked()
            return true
        }
    }

    /**
     * Retrieves a concise subset of relevant memories (never all 50) for system-prompt injection.
     */
    fun retrieveContextForPrompt(queryHint: String? = null, maxItems: Int = MAX_PROMPT_MEMORIES): List<MemoryEntry> {
        if (!isEnabledProvider()) return emptyList()
        val cap = maxItems.coerceIn(1, MAX_PROMPT_MEMORIES)

        return runCatching {
            val query = queryHint?.trim().orEmpty()
            if (query.isNotEmpty()) {
                val matched = recall(query, limit = cap)
                if (matched.size >= cap) return matched
                val selectedIds = matched.map { it.id }.toSet()
                val coreExtras = synchronized(lock) {
                    entries.filter {
                        it.id !in selectedIds &&
                            (it.category == "personal" || it.category == "preference")
                    }.take(cap - matched.size)
                }
                return matched + coreExtras
            }

            synchronized(lock) {
                val core = entries.filter { it.category == "personal" || it.category == "preference" }
                val remainder = entries.filter { it.category != "personal" && it.category != "preference" }
                (core + remainder).take(cap)
            }
        }.getOrDefault(emptyList())
    }

    private fun loadFromDisk() {
        synchronized(lock) {
            entries.clear()
            if (!storageFile.exists()) {
                _memories.value = emptyList()
                return
            }
            try {
                val raw = storageFile.readText(Charsets.UTF_8)
                if (raw.isBlank()) {
                    _memories.value = emptyList()
                    return
                }
                val listType = object : TypeToken<List<MemoryEntry>>() {}.type
                val parsed: List<MemoryEntry>? = gson.fromJson(raw, listType)
                if (parsed == null) {
                    handleCorruptionLocked()
                    return
                }
                val sanitized = parsed
                    .asSequence()
                    .filter {
                        it.id.isNotBlank() &&
                            it.fact.isNotBlank() &&
                            !MemorySensitiveFilter.isSensitive(it.fact)
                    }
                    .map { it.copy(source = it.normalizedSource()) }
                    .distinctBy { it.id }
                    .distinctBy { normalizeForDuplicate(it.fact) }
                    .sortedByDescending { it.updatedAt }
                    .take(MAX_ENTRIES)
                    .toList()
                entries.addAll(sanitized)
                _memories.value = entries.toList()
            } catch (_: JsonSyntaxException) {
                handleCorruptionLocked()
            } catch (_: Throwable) {
                handleCorruptionLocked()
            }
        }
    }

    private fun handleCorruptionLocked() {
        recoveredFromCorruption = true
        entries.clear()
        _memories.value = emptyList()
        runCatching {
            val backup = File(storageFile.parentFile, "${storageFile.name}.corrupted")
            if (storageFile.exists()) {
                storageFile.copyTo(backup, overwrite = true)
            }
            writeAtomicLocked("[]")
        }
    }

    private fun sortAndPersistLocked() {
        entries.sortByDescending { it.updatedAt }
        _memories.value = entries.toList()
        runCatching {
            val json = gson.toJson(entries)
            writeAtomicLocked(json)
        }
    }

    private fun writeAtomicLocked(content: String) {
        val parent = storageFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val tmp = File(parent, "${storageFile.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(storageFile)) {
            storageFile.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun normalizeCategory(raw: String?): String {
        val cleaned = raw?.trim()?.lowercase()?.replace(Regex("""[^a-z0-9_-]"""), "").orEmpty()
        return if (cleaned.isEmpty()) "general" else cleaned.take(24)
    }

    private fun normalizeForDuplicate(fact: String): String {
        return fact.trim()
            .lowercase()
            .replace(Regex("""\s+"""), " ")
            .trimEnd('.', '!', '?')
    }

    private fun tokenize(text: String): List<String> {
        return text.lowercase()
            .split(Regex("""[^a-z0-9]+"""))
            .filter { it.length >= 2 }
            .distinct()
    }

    companion object {
        const val MAX_ENTRIES = 50
        const val MAX_FACT_LENGTH = 300
        const val MAX_PROMPT_MEMORIES = 5
    }
}

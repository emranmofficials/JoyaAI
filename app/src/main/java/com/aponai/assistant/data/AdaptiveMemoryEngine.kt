package com.aponai.assistant.data

/**
 * Adaptive Learning Memory pipeline:
 * Conversation -> Candidate Fact Extraction -> Relevance Check -> Privacy/Sensitivity Filter
 * -> Duplicate Check -> Conflict Resolution -> Memory Save -> Future Recall.
 */
object AdaptiveMemoryEngine {

    data class CandidateFact(
        val fact: String,
        val category: String,
        val conflictSlot: String? = null
    )

    sealed interface LearningOutcome {
        data object SkippedDisabled : LearningOutcome
        data object RejectedTransientOrIrrelevant : LearningOutcome
        data object RejectedSensitive : LearningOutcome
        data class SavedOrUpdated(val entry: MemoryEntry, val updatedExisting: Boolean) : LearningOutcome
        data class Failed(val code: String, val hint: String) : LearningOutcome
    }

    private val TRANSIENT_MARKERS = listOf(
        "maybe", "perhaps", "probably", "right now", "today", "tonight", "this morning",
        "হয়তো", "হয়তো", "সম্ভবত", "বোধহয়", "এখনই", "আজকে ", "আজ "
    )

    private val QUESTION_MARKERS = listOf("?", "কি ", "কী ", "কেন ", "কোথায় ", "কখন ", "what ", "why ", "how ", "who ")

    private val EXTRACTION_RULES: List<Pair<Regex, (MatchResult) -> CandidateFact?>> = listOf(
        // English explicit location: "I live in <city>"
        Regex("""\bi\s+(?:live|stay)\s+in\s+([a-zA-Z\u0980-\u09FF\s,.-]{2,40})""", RegexOption.IGNORE_CASE) to { m ->
            val place = cleanCaptured(m.groupValues[1])
            if (place.length < 2) null else CandidateFact("User lives in $place", "personal", conflictSlot = "location")
        },
        // Bengali location: "আমি <place> এ/তে থাকি"
        Regex("""আমি\s+([a-zA-Z\u0980-\u09FF\s.-]{2,35}?)(?:-?[এতেয়য়]|\s+এ|\s+তে)?\s+থাকি""") to { m ->
            val place = cleanCaptured(m.groupValues[1])
            if (place.length < 2) null else CandidateFact("User lives in $place", "personal", conflictSlot = "location")
        },
        // English preference: "I prefer / like / love <thing>"
        Regex("""\bi\s+(?:always\s+)?(?:prefer|really\s+like|like|love)\s+([a-zA-Z0-9\u0980-\u09FF\s,.'-]{3,80})""", RegexOption.IGNORE_CASE) to { m ->
            val pref = cleanCaptured(m.groupValues[1])
            val slot = inferPreferenceSlot(pref)
            if (pref.length < 3) null else CandidateFact("User prefers $pref", "preference", conflictSlot = slot)
        },
        // Bengali preference: "আমি ... পছন্দ করি" / "আমার প্রিয় ..."
        Regex("""আমি\s+([a-zA-Z0-9\u0980-\u09FF\s,.'-]{2,70}?)\s+পছন্দ\s+করি""") to { m ->
            val pref = cleanCaptured(m.groupValues[1])
            val slot = inferPreferenceSlot(pref)
            if (pref.length < 2) null else CandidateFact("User prefers $pref", "preference", conflictSlot = slot)
        },
        Regex("""আমার\s+প্রি[য়য]\s+([a-zA-Z0-9\u0980-\u09FF\s,.'-]{3,70})""") to { m ->
            val pref = cleanCaptured(m.groupValues[1])
            val slot = inferPreferenceSlot(pref)
            if (pref.length < 3) null else CandidateFact("Favorite: $pref", "preference", conflictSlot = slot)
        },
        // Ongoing project: "I am working on <project>" / "আমি ... প্রজেক্টে কাজ করছি"
        Regex("""\bi(?:'m|\s+am)\s+working\s+on\s+([a-zA-Z0-9\u0980-\u09FF\s_.-]{3,80})""", RegexOption.IGNORE_CASE) to { m ->
            val proj = cleanCaptured(m.groupValues[1])
            if (proj.length < 3) null else CandidateFact("Working on project: $proj", "work", conflictSlot = "ongoing_project")
        },
        Regex("""আমি\s+([a-zA-Z0-9\u0980-\u09FF\s_.-]{3,70}?)\s+(?:প্রজেক্টে|অ্যাপে|নিয়ে)\s+কাজ\s+করছি""") to { m ->
            val proj = cleanCaptured(m.groupValues[1])
            if (proj.length < 3) null else CandidateFact("Working on project: $proj", "work", conflictSlot = "ongoing_project")
        },
        // Language / style preference
        Regex("""\b(?:always\s+)?(?:reply|talk|speak)\s+(?:to\s+me\s+)?in\s+(bengali|bangla|english|banglish)\b""", RegexOption.IGNORE_CASE) to { m ->
            val lang = m.groupValues[1].trim().replaceFirstChar { it.uppercase() }
            CandidateFact("Preferred reply language: $lang", "preference", conflictSlot = "reply_language")
        }
    )

    fun extractCandidateFacts(utterance: String): List<CandidateFact> {
        val cleaned = utterance.trim().replace(Regex("""\s+"""), " ")
        if (cleaned.length < 6 || cleaned.length > 260) return emptyList()

        val lower = cleaned.lowercase()
        if (QUESTION_MARKERS.any { q -> lower.contains(q) }) return emptyList()
        if (TRANSIENT_MARKERS.any { t -> lower.contains(t) }) return emptyList()

        val candidates = mutableListOf<CandidateFact>()
        for ((pattern, builder) in EXTRACTION_RULES) {
            val match = pattern.find(cleaned) ?: continue
            val candidate = builder(match) ?: continue
            if (candidates.none { it.fact.equals(candidate.fact, ignoreCase = true) }) {
                candidates.add(candidate)
            }
        }
        return candidates
    }

    fun processConversationTurn(
        utterance: String,
        memoryStore: MemoryStore,
        adaptiveLearningEnabled: Boolean
    ): LearningOutcome {
        if (!memoryStore.isEnabled() || !adaptiveLearningEnabled) {
            return LearningOutcome.SkippedDisabled
        }
        if (MemorySensitiveFilter.isSensitive(utterance)) {
            return LearningOutcome.RejectedSensitive
        }

        val candidates = extractCandidateFacts(utterance)
        if (candidates.isEmpty()) {
            return LearningOutcome.RejectedTransientOrIrrelevant
        }

        var lastOutcome: LearningOutcome = LearningOutcome.RejectedTransientOrIrrelevant
        val existing = memoryStore.listMemories()

        for (candidate in candidates) {
            if (MemorySensitiveFilter.isSensitive(candidate.fact)) {
                lastOutcome = LearningOutcome.RejectedSensitive
                continue
            }

            // Conflict resolution: supersede existing entry matching the same semantic slot or prefix
            val conflicting = findConflictingEntry(candidate, existing)
            val result = memoryStore.rememberFact(
                fact = candidate.fact,
                category = candidate.category,
                memoryId = conflicting?.id,
                source = "auto"
            )
            lastOutcome = when (result) {
                is MemoryOpResult.Saved -> LearningOutcome.SavedOrUpdated(result.entry, result.updatedExisting)
                is MemoryOpResult.Error -> LearningOutcome.Failed(result.code, result.hint)
                else -> LearningOutcome.RejectedTransientOrIrrelevant
            }
        }
        return lastOutcome
    }

    private fun findConflictingEntry(candidate: CandidateFact, existing: List<MemoryEntry>): MemoryEntry? {
        val slot = candidate.conflictSlot ?: return null
        return when (slot) {
            "location" -> existing.firstOrNull {
                it.category == "personal" && it.fact.startsWith("User lives in ", ignoreCase = true)
            }
            "ongoing_project" -> existing.firstOrNull {
                it.category == "work" && it.fact.startsWith("Working on project: ", ignoreCase = true)
            }
            "reply_language" -> existing.firstOrNull {
                it.category == "preference" && it.fact.startsWith("Preferred reply language: ", ignoreCase = true)
            }
            "beverage" -> existing.firstOrNull {
                it.category == "preference" && (
                    it.fact.contains("tea", ignoreCase = true) ||
                        it.fact.contains("coffee", ignoreCase = true) ||
                        it.fact.contains("চা") ||
                        it.fact.contains("কফি")
                    )
            }
            else -> null
        }
    }

    private fun inferPreferenceSlot(pref: String): String? {
        val lower = pref.lowercase()
        return when {
            lower.contains("tea") || lower.contains("coffee") || lower.contains("চা") || lower.contains("কফি") -> "beverage"
            else -> null
        }
    }

    private fun cleanCaptured(raw: String): String {
        return raw.trim()
            .trimEnd('.', '।', ',', '!', '?')
            .replace(Regex("""\s+"""), " ")
            .take(120)
    }
}

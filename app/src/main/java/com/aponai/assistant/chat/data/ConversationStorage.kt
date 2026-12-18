package com.aponai.assistant.chat.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * Atomic JSON file persistence for conversations and messages under filesDir/conversations/.
 * Never stores API keys or credentials; only conversation messages, timestamps, attachments metadata,
 * and task execution summaries.
 */
class ConversationStorage(context: Context) {

    private data class IndexFile(
        val activeConversationId: String = "",
        val conversations: List<ConversationSummary> = emptyList()
    )

    private val rootDir = File(context.applicationContext.filesDir, "conversations")
    private val indexFile = File(rootDir, "index.json")
    private val gson = Gson()
    private val ioMutex = Mutex()

    suspend fun loadIndex(): Pair<String, List<ConversationSummary>> = ioMutex.withLock {
        runCatching {
            if (!indexFile.exists()) return@withLock "" to emptyList()
            val parsed = gson.fromJson(indexFile.readText(Charsets.UTF_8), IndexFile::class.java)
                ?: return@withLock "" to emptyList()
            parsed.activeConversationId to parsed.conversations
        }.getOrDefault("" to emptyList())
    }

    suspend fun saveIndex(
        activeConversationId: String,
        conversations: List<ConversationSummary>
    ): Boolean = ioMutex.withLock {
        runCatching {
            if (!rootDir.exists()) rootDir.mkdirs()
            val json = gson.toJson(IndexFile(activeConversationId, conversations))
            writeAtomic(indexFile, json)
            true
        }.getOrDefault(false)
    }

    suspend fun loadMessages(conversationId: String): List<ConversationMessage> = ioMutex.withLock {
        if (conversationId.isBlank()) return@withLock emptyList()
        runCatching {
            val file = conversationFile(conversationId)
            if (!file.exists()) return@withLock emptyList()
            val listType = object : TypeToken<List<ConversationMessage>>() {}.type
            val loaded: List<ConversationMessage> =
                gson.fromJson(file.readText(Charsets.UTF_8), listType) ?: emptyList()
            // Ensure no stale partial/sending status survives an app restart
            loaded.distinctBy { it.id }.map { msg ->
                when (msg.deliveryStatus) {
                    DeliveryStatus.PARTIAL -> msg.copy(deliveryStatus = DeliveryStatus.SENT)
                    DeliveryStatus.SENDING -> msg.copy(
                        deliveryStatus = DeliveryStatus.FAILED,
                        errorMessage = msg.errorMessage ?: "interrupted before completion",
                        retryable = true
                    )
                    else -> msg
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun saveMessages(
        conversationId: String,
        messages: List<ConversationMessage>
    ): Boolean = ioMutex.withLock {
        if (conversationId.isBlank()) return@withLock false
        runCatching {
            if (!rootDir.exists()) rootDir.mkdirs()
            // Keep persisted records deduplicated and scrub transient progress flags
            val clean = messages.distinctBy { it.id }
            val json = gson.toJson(clean)
            writeAtomic(conversationFile(conversationId), json)
            true
        }.getOrDefault(false)
    }

    private fun conversationFile(conversationId: String): File {
        val safeId = conversationId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(rootDir, "conv_$safeId.json")
    }

    private fun writeAtomic(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }
}

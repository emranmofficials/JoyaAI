package com.aponai.assistant.chat.data

import com.aponai.assistant.chat.domain.ConversationEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/**
 * Single source of truth for unified voice + text conversation history,
 * live partial/final transcripts, local task progress items, and error banners.
 */
class ConversationRepository(
    private val storage: ConversationStorage
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateMutex = Mutex()

    private val _uiState = MutableStateFlow(ConversationUiState())
    val uiState: StateFlow<ConversationUiState> = _uiState.asStateFlow()

    private var activeUserTurnId: String? = null
    private var confirmedUserTranscript = StringBuilder()
    private var interimUserTranscript = ""

    private var activeAssistantTurnId: String? = null
    private var assistantTranscriptBuffer = StringBuilder()

    private var persistJob: Job? = null

    init {
        scope.launch {
            initializeFromStorage()
        }
    }

    private suspend fun initializeFromStorage() = stateMutex.withLock {
        val (savedActiveId, savedList) = storage.loadIndex()
        val now = System.currentTimeMillis()
        if (savedList.isEmpty()) {
            val initialId = UUID.randomUUID().toString()
            val initialSummary = ConversationSummary(
                id = initialId,
                title = "new conversation",
                createdAtMs = now,
                updatedAtMs = now
            )
            storage.saveIndex(initialId, listOf(initialSummary))
            _uiState.value = ConversationUiState(
                activeConversationId = initialId,
                conversations = listOf(initialSummary),
                messages = emptyList()
            )
        } else {
            val resolvedId = savedActiveId.takeIf { id -> savedList.any { it.id == id } }
                ?: savedList.first().id
            val msgs = storage.loadMessages(resolvedId)
            _uiState.value = ConversationUiState(
                activeConversationId = resolvedId,
                conversations = savedList,
                messages = msgs
            )
        }
    }

    fun startNewConversation() {
        scope.launch {
            stateMutex.withLock {
                finalizeActiveTurnsLocked(interrupted = false)
                val current = _uiState.value
                // If current conversation is already empty, reuse it cleanly
                if (current.messages.isEmpty() && current.activeConversationId.isNotEmpty()) {
                    _uiState.value = current.copy(activeError = null)
                    return@withLock
                }
                val now = System.currentTimeMillis()
                val newId = UUID.randomUUID().toString()
                val newSummary = ConversationSummary(
                    id = newId,
                    title = "new conversation",
                    createdAtMs = now,
                    updatedAtMs = now
                )
                val updatedList = (listOf(newSummary) + current.conversations).take(MAX_SAVED_CONVERSATIONS)
                storage.saveIndex(newId, updatedList)
                _uiState.value = current.copy(
                    activeConversationId = newId,
                    conversations = updatedList,
                    messages = emptyList(),
                    activeError = null,
                    isAssistantResponding = false
                )
            }
        }
    }

    fun switchConversation(conversationId: String) {
        scope.launch {
            stateMutex.withLock {
                if (conversationId == _uiState.value.activeConversationId) return@withLock
                finalizeActiveTurnsLocked(interrupted = false)
                val current = _uiState.value
                val loaded = storage.loadMessages(conversationId)
                storage.saveIndex(conversationId, current.conversations)
                _uiState.value = current.copy(
                    activeConversationId = conversationId,
                    messages = loaded,
                    activeError = null,
                    isAssistantResponding = false
                )
            }
        }
    }

    fun onEvent(event: ConversationEvent) {
        scope.launch {
            stateMutex.withLock {
                when (event) {
                    is ConversationEvent.UserTranscript -> handleUserTranscriptLocked(event)
                    is ConversationEvent.AssistantTranscript -> handleAssistantTranscriptLocked(event)
                    is ConversationEvent.UserTextMessage -> handleUserTextMessageLocked(event)
                    is ConversationEvent.TaskEvent -> handleTaskEventLocked(event)
                    is ConversationEvent.SessionError -> handleSessionErrorLocked(event)
                    ConversationEvent.SessionEnded -> {
                        finalizeActiveTurnsLocked(interrupted = false)
                    }
                }
            }
        }
    }

    fun markMessageSending(
        messageId: String,
        text: String,
        attachments: List<ChatAttachment>
    ) {
        onEvent(ConversationEvent.UserTextMessage(messageId, text, attachments))
    }

    fun markMessageSent(messageId: String, statusNote: String? = null) {
        scope.launch {
            stateMutex.withLock {
                updateMessageLocked(messageId) { msg ->
                    msg.copy(
                        deliveryStatus = DeliveryStatus.SENT,
                        errorMessage = null,
                        retryable = false,
                        statusNote = statusNote
                    )
                }
                schedulePersistLocked()
            }
        }
    }

    fun markMessageFailed(messageId: String, errorMessage: String, retryable: Boolean = true) {
        scope.launch {
            stateMutex.withLock {
                updateMessageLocked(messageId) { msg ->
                    msg.copy(
                        deliveryStatus = DeliveryStatus.FAILED,
                        errorMessage = errorMessage,
                        retryable = retryable,
                        statusNote = null
                    )
                }
                _uiState.value = _uiState.value.copy(
                    isAssistantResponding = false,
                    activeError = ConversationErrorBanner(
                        id = UUID.randomUUID().toString(),
                        message = errorMessage,
                        retryable = retryable,
                        relatedMessageId = messageId
                    )
                )
                schedulePersistLocked()
            }
        }
    }

    fun dismissError() {
        _uiState.value = _uiState.value.copy(activeError = null)
    }

    fun getRecentMessagesForContext(limit: Int = 8): List<ConversationMessage> {
        return _uiState.value.messages
            .filter { it.type != MessageType.TASK_STATUS && it.deliveryStatus == DeliveryStatus.SENT && it.content.isNotBlank() }
            .takeLast(limit)
    }

    private fun handleUserTranscriptLocked(event: ConversationEvent.UserTranscript) {
        val convId = ensureActiveConversationIdLocked()
        val incoming = event.text
        if (incoming.isBlank() && !event.isFinal) return

        // If the assistant was responding before, close that turn cleanly
        if (activeAssistantTurnId != null && !event.isFinal) {
            finalizeAssistantTurnLocked(interrupted = false)
        }

        val turnId = activeUserTurnId ?: UUID.randomUUID().toString().also {
            activeUserTurnId = it
            confirmedUserTranscript.clear()
            interimUserTranscript = ""
        }

        if (event.isFinal) {
            // Input transcription from Gemini Live can arrive as incremental chunks
            mergeIncrementalText(confirmedUserTranscript, incoming)
        } else {
            interimUserTranscript = incoming.trim()
        }

        val combined = buildCombinedUserTranscript()
        if (combined.isBlank()) return

        upsertMessageLocked(
            ConversationMessage(
                id = turnId,
                conversationId = convId,
                role = MessageRole.USER,
                content = combined,
                type = MessageType.VOICE_TRANSCRIPT,
                timestampMs = event.timestampMs,
                deliveryStatus = DeliveryStatus.PARTIAL
            )
        )
        schedulePersistLocked()
    }

    private fun handleAssistantTranscriptLocked(event: ConversationEvent.AssistantTranscript) {
        val convId = ensureActiveConversationIdLocked()

        // Finalize any open user voice utterance once the assistant starts replying
        if (activeUserTurnId != null) {
            finalizeUserTurnLocked()
        }

        if (event.textChunk.isNotBlank()) {
            val turnId = activeAssistantTurnId ?: UUID.randomUUID().toString().also {
                activeAssistantTurnId = it
                assistantTranscriptBuffer.clear()
            }
            mergeIncrementalText(assistantTranscriptBuffer, event.textChunk)
            val content = assistantTranscriptBuffer.toString().trim()
            if (content.isNotEmpty()) {
                upsertMessageLocked(
                    ConversationMessage(
                        id = turnId,
                        conversationId = convId,
                        role = MessageRole.ASSISTANT,
                        content = content,
                        type = MessageType.VOICE_TRANSCRIPT,
                        timestampMs = event.timestampMs,
                        deliveryStatus = if (event.isFinal) DeliveryStatus.SENT else DeliveryStatus.PARTIAL,
                        interrupted = event.interrupted,
                        statusNote = if (event.interrupted) "interrupted" else null
                    )
                )
            }
        }

        if (event.isFinal) {
            finalizeAssistantTurnLocked(interrupted = event.interrupted)
        } else {
            _uiState.value = _uiState.value.copy(isAssistantResponding = true)
        }
        schedulePersistLocked()
    }

    private fun handleUserTextMessageLocked(event: ConversationEvent.UserTextMessage) {
        finalizeActiveTurnsLocked(interrupted = false)
        val convId = ensureActiveConversationIdLocked()
        upsertMessageLocked(
            ConversationMessage(
                id = event.messageId,
                conversationId = convId,
                role = MessageRole.USER,
                content = event.text,
                type = MessageType.TEXT,
                timestampMs = event.timestampMs,
                deliveryStatus = DeliveryStatus.SENDING,
                attachments = event.attachments
            )
        )
        _uiState.value = _uiState.value.copy(
            activeError = null,
            isAssistantResponding = true
        )
        updateConversationTitleIfNeededLocked(event.text)
        schedulePersistLocked()
    }

    private fun handleTaskEventLocked(event: ConversationEvent.TaskEvent) {
        val convId = event.conversationId ?: ensureActiveConversationIdLocked()
        val msgId = "task_${event.taskId}"
        val delivery = when (event.status) {
            TaskStatus.STARTED, TaskStatus.IN_PROGRESS -> DeliveryStatus.SENDING
            TaskStatus.COMPLETED, TaskStatus.CANCELLED -> DeliveryStatus.SENT
            TaskStatus.FAILED -> DeliveryStatus.FAILED
        }
        upsertMessageLocked(
            ConversationMessage(
                id = msgId,
                conversationId = convId,
                role = MessageRole.ASSISTANT,
                content = event.description,
                type = MessageType.TASK_STATUS,
                timestampMs = event.timestampMs,
                deliveryStatus = delivery,
                errorMessage = if (event.status == TaskStatus.FAILED) event.detail else null,
                taskInfo = TaskItemInfo(
                    taskId = event.taskId,
                    toolName = event.toolName,
                    description = event.description,
                    status = event.status,
                    detail = event.detail
                )
            )
        )
        schedulePersistLocked()
    }

    private fun handleSessionErrorLocked(event: ConversationEvent.SessionError) {
        finalizeActiveTurnsLocked(interrupted = true)
        _uiState.value = _uiState.value.copy(
            isAssistantResponding = false,
            activeError = ConversationErrorBanner(
                id = event.errorId,
                message = event.message,
                retryable = event.retryable,
                relatedMessageId = event.relatedMessageId
            )
        )
    }

    private fun finalizeActiveTurnsLocked(interrupted: Boolean) {
        finalizeUserTurnLocked()
        finalizeAssistantTurnLocked(interrupted)
        _uiState.value = _uiState.value.copy(isAssistantResponding = false)
        schedulePersistLocked()
    }

    private fun finalizeUserTurnLocked() {
        val turnId = activeUserTurnId ?: return
        val finalContent = buildCombinedUserTranscript()
        if (finalContent.isNotBlank()) {
            updateMessageLocked(turnId) { msg ->
                msg.copy(
                    content = finalContent,
                    deliveryStatus = DeliveryStatus.SENT
                )
            }
            updateConversationTitleIfNeededLocked(finalContent)
        } else {
            removeMessageLocked(turnId)
        }
        activeUserTurnId = null
        confirmedUserTranscript.clear()
        interimUserTranscript = ""
    }

    private fun finalizeAssistantTurnLocked(interrupted: Boolean) {
        val turnId = activeAssistantTurnId ?: return
        val finalContent = assistantTranscriptBuffer.toString().trim()
        if (finalContent.isNotBlank()) {
            updateMessageLocked(turnId) { msg ->
                msg.copy(
                    content = finalContent,
                    deliveryStatus = DeliveryStatus.SENT,
                    interrupted = interrupted || msg.interrupted,
                    statusNote = if (interrupted || msg.interrupted) "interrupted" else null
                )
            }
        } else {
            removeMessageLocked(turnId)
        }
        activeAssistantTurnId = null
        assistantTranscriptBuffer.clear()
        _uiState.value = _uiState.value.copy(isAssistantResponding = false)
    }

    private fun buildCombinedUserTranscript(): String {
        val confirmed = confirmedUserTranscript.toString().trim()
        val interim = interimUserTranscript.trim()
        return when {
            confirmed.isEmpty() -> interim
            interim.isEmpty() -> confirmed
            confirmed.endsWith(interim, ignoreCase = true) ||
                interim.startsWith(confirmed, ignoreCase = true) -> {
                if (interim.length >= confirmed.length) interim else confirmed
            }
            else -> "$confirmed $interim"
        }.trim()
    }

    private fun mergeIncrementalText(buffer: StringBuilder, incoming: String) {
        if (incoming.isEmpty()) return
        val current = buffer.toString()
        if (current.isEmpty()) {
            buffer.append(incoming)
            return
        }
        // Handle both delta chunks and cumulative re-emissions safely
        if (incoming.startsWith(current) && incoming.length >= current.length) {
            buffer.clear()
            buffer.append(incoming)
        } else if (!current.endsWith(incoming)) {
            if (!current.last().isWhitespace() && !incoming.first().isWhitespace() &&
                incoming.first() !in listOf('.', ',', '!', '?', ':', ';', '\'')
            ) {
                buffer.append(' ')
            }
            buffer.append(incoming)
        }
    }

    private fun ensureActiveConversationIdLocked(): String {
        val existing = _uiState.value.activeConversationId
        if (existing.isNotEmpty()) return existing
        val now = System.currentTimeMillis()
        val newId = UUID.randomUUID().toString()
        val summary = ConversationSummary(
            id = newId,
            title = "new conversation",
            createdAtMs = now,
            updatedAtMs = now
        )
        _uiState.value = _uiState.value.copy(
            activeConversationId = newId,
            conversations = listOf(summary) + _uiState.value.conversations
        )
        return newId
    }

    private fun upsertMessageLocked(message: ConversationMessage) {
        val list = _uiState.value.messages.toMutableList()
        val idx = list.indexOfFirst { it.id == message.id }
        if (idx >= 0) {
            list[idx] = message.copy(timestampMs = list[idx].timestampMs)
        } else {
            list.add(message)
        }
        _uiState.value = _uiState.value.copy(messages = list)
    }

    private fun updateMessageLocked(
        messageId: String,
        transform: (ConversationMessage) -> ConversationMessage
    ) {
        val list = _uiState.value.messages.toMutableList()
        val idx = list.indexOfFirst { it.id == messageId }
        if (idx >= 0) {
            list[idx] = transform(list[idx])
            _uiState.value = _uiState.value.copy(messages = list)
        }
    }

    private fun removeMessageLocked(messageId: String) {
        val list = _uiState.value.messages.filterNot { it.id == messageId }
        _uiState.value = _uiState.value.copy(messages = list)
    }

    private fun updateConversationTitleIfNeededLocked(firstText: String) {
        val clean = firstText.trim().replace(Regex("""\s+"""), " ")
        if (clean.isEmpty()) return
        val convId = _uiState.value.activeConversationId
        val now = System.currentTimeMillis()
        val updated = _uiState.value.conversations.map { summary ->
            if (summary.id == convId) {
                val newTitle = if (summary.title == "new conversation") {
                    clean.take(36)
                } else {
                    summary.title
                }
                summary.copy(title = newTitle, updatedAtMs = now)
            } else {
                summary
            }
        }
        _uiState.value = _uiState.value.copy(conversations = updated)
    }

    private fun schedulePersistLocked() {
        val snapshotId = _uiState.value.activeConversationId
        val snapshotMessages = _uiState.value.messages
        val snapshotConvs = _uiState.value.conversations
        persistJob?.cancel()
        persistJob = scope.launch {
            storage.saveMessages(snapshotId, snapshotMessages)
            storage.saveIndex(snapshotId, snapshotConvs)
        }
    }

    companion object {
        private const val MAX_SAVED_CONVERSATIONS = 25
    }
}

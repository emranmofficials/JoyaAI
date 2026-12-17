package com.joyaai.assistant.chat.domain

import com.joyaai.assistant.chat.data.ChatAttachment
import com.joyaai.assistant.chat.data.TaskStatus

/**
 * Backend-agnostic conversation and task events.
 * Designed so both local Gemini Live / ToolDispatcher and a future Mika Gateway
 * can emit updates without changing Chat UI code.
 */
sealed interface ConversationEvent {

    data class UserTranscript(
        val text: String,
        val isFinal: Boolean,
        val timestampMs: Long = System.currentTimeMillis()
    ) : ConversationEvent

    data class AssistantTranscript(
        val textChunk: String,
        val isFinal: Boolean,
        val interrupted: Boolean = false,
        val timestampMs: Long = System.currentTimeMillis()
    ) : ConversationEvent

    data class UserTextMessage(
        val messageId: String,
        val text: String,
        val attachments: List<ChatAttachment> = emptyList(),
        val timestampMs: Long = System.currentTimeMillis()
    ) : ConversationEvent

    data class TaskEvent(
        val taskId: String,
        val conversationId: String? = null,
        val toolName: String,
        val description: String,
        val status: TaskStatus,
        val detail: String? = null,
        val timestampMs: Long = System.currentTimeMillis()
    ) : ConversationEvent

    data class SessionError(
        val errorId: String,
        val message: String,
        val retryable: Boolean = false,
        val relatedMessageId: String? = null,
        val timestampMs: Long = System.currentTimeMillis()
    ) : ConversationEvent

    data object SessionEnded : ConversationEvent
}

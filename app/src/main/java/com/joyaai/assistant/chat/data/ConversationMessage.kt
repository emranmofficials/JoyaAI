package com.joyaai.assistant.chat.data

import java.util.UUID

enum class MessageRole {
    USER,
    ASSISTANT
}

enum class MessageType {
    TEXT,
    VOICE_TRANSCRIPT,
    TASK_STATUS
}

enum class DeliveryStatus {
    SENDING,
    PARTIAL,
    SENT,
    FAILED
}

enum class TaskStatus {
    STARTED,
    IN_PROGRESS,
    COMPLETED,
    FAILED,
    CANCELLED
}

enum class AttachmentType(val badge: String) {
    IMAGE("IMG"),
    PDF("PDF"),
    DOCUMENT("DOC"),
    CODE("CODE"),
    FILE("FILE")
}

data class ChatAttachment(
    val id: String = UUID.randomUUID().toString(),
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val type: AttachmentType,
    val codePreview: String? = null,
    val progress: Float = 1f,
    val error: String? = null
)

data class TaskItemInfo(
    val taskId: String,
    val toolName: String,
    val description: String,
    val status: TaskStatus,
    val detail: String? = null
)

data class ConversationMessage(
    val id: String = UUID.randomUUID().toString(),
    val conversationId: String,
    val role: MessageRole,
    val content: String,
    val type: MessageType = MessageType.TEXT,
    val timestampMs: Long = System.currentTimeMillis(),
    val deliveryStatus: DeliveryStatus = DeliveryStatus.SENT,
    val errorMessage: String? = null,
    val retryable: Boolean = false,
    val interrupted: Boolean = false,
    val statusNote: String? = null,
    val attachments: List<ChatAttachment> = emptyList(),
    val taskInfo: TaskItemInfo? = null
)

data class ConversationSummary(
    val id: String,
    val title: String,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

data class ConversationErrorBanner(
    val id: String,
    val message: String,
    val retryable: Boolean = false,
    val relatedMessageId: String? = null
)

data class ConversationUiState(
    val activeConversationId: String = "",
    val conversations: List<ConversationSummary> = emptyList(),
    val messages: List<ConversationMessage> = emptyList(),
    val activeError: ConversationErrorBanner? = null,
    val isAssistantResponding: Boolean = false
)

sealed interface TextSegment {
    data class Plain(val text: String) : TextSegment
    data class CodeBlock(val language: String, val code: String) : TextSegment
}

/**
 * Splits markdown-style fenced code blocks (```lang ... ```) into readable segments.
 */
fun parseMessageSegments(input: String): List<TextSegment> {
    if (input.isEmpty()) return emptyList()
    val fenceRegex = Regex("""```([a-zA-Z0-9_+-]*)\n?([\s\S]*?)```""")
    val segments = mutableListOf<TextSegment>()
    var cursor = 0

    for (match in fenceRegex.findAll(input)) {
        if (match.range.first > cursor) {
            val plain = input.substring(cursor, match.range.first).trim()
            if (plain.isNotEmpty()) segments.add(TextSegment.Plain(plain))
        }
        val lang = match.groupValues[1].trim()
        val code = match.groupValues[2].trimEnd()
        if (code.isNotEmpty()) {
            segments.add(TextSegment.CodeBlock(lang, code))
        }
        cursor = match.range.last + 1
    }

    if (cursor < input.length) {
        val tail = input.substring(cursor).trim()
        if (tail.isNotEmpty()) segments.add(TextSegment.Plain(tail))
    }

    return segments
}

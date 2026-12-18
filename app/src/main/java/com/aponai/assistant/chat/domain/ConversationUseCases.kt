package com.aponai.assistant.chat.domain

import com.aponai.assistant.chat.data.ChatAttachment
import com.aponai.assistant.chat.data.ConversationMessage
import com.aponai.assistant.chat.data.ConversationRepository

/**
 * Clean UI-facing use cases over the shared ConversationRepository and transport controller.
 */
class ConversationUseCases(
    private val repository: ConversationRepository,
    private val sendTextDispatch: (
        messageId: String,
        text: String,
        attachments: List<ChatAttachment>,
        recentHistory: List<ConversationMessage>
    ) -> Unit
) {
    fun sendMessage(
        messageId: String,
        text: String,
        attachments: List<ChatAttachment>
    ) {
        val history = repository.getRecentMessagesForContext()
        repository.markMessageSending(messageId, text, attachments)
        sendTextDispatch(messageId, text, attachments, history)
    }

    fun retryMessage(failed: ConversationMessage) {
        if (!failed.retryable) return
        val history = repository.getRecentMessagesForContext()
        repository.markMessageSending(failed.id, failed.content, failed.attachments)
        sendTextDispatch(failed.id, failed.content, failed.attachments, history)
    }

    fun startNewConversation() {
        repository.startNewConversation()
    }

    fun switchConversation(conversationId: String) {
        repository.switchConversation(conversationId)
    }

    fun dismissError() {
        repository.dismissError()
    }
}

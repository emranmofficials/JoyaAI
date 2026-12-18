package com.aponai.assistant.chat.presentation

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.aponai.assistant.chat.data.AttachmentType
import com.aponai.assistant.chat.data.ChatAttachment
import com.aponai.assistant.chat.data.ConversationErrorBanner
import com.aponai.assistant.chat.data.ConversationMessage
import com.aponai.assistant.chat.data.ConversationRepository
import com.aponai.assistant.chat.data.ConversationUiState
import com.aponai.assistant.chat.domain.ConversationUseCases
import com.aponai.assistant.tools.TerminalBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Presentation state holder bridging ConversationRepository (single source of truth)
 * and ChatScreen UI interactions (input draft, SAF attachments, error retry/dismiss).
 */
class ChatViewModel(
    private val repository: ConversationRepository,
    sendTextDispatch: (
        messageId: String,
        text: String,
        attachments: List<ChatAttachment>,
        recentHistory: List<ConversationMessage>
    ) -> Unit,
    private val runTerminalDispatch: (
        messageId: String,
        command: String
    ) -> Unit = { _, _ -> }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val useCases = ConversationUseCases(repository, sendTextDispatch)

    val uiState: StateFlow<ConversationUiState> = repository.uiState

    var inputText by mutableStateOf("")
    val pendingAttachments = mutableStateListOf<ChatAttachment>()
    var localError by mutableStateOf<ConversationErrorBanner?>(null)
    var historyPanelOpen by mutableStateOf(false)
    var isTerminalMode by mutableStateOf(false)

    fun toggleTerminalMode() {
        isTerminalMode = !isTerminalMode
    }

    fun onAttachUri(context: Context, uri: Uri, placeholderType: AttachmentType) {
        scope.launch {
            val placeholderId = UUID.randomUUID().toString()
            pendingAttachments.add(
                ChatAttachment(
                    id = placeholderId,
                    uriString = uri.toString(),
                    displayName = "loading ${placeholderType.badge.lowercase()}...",
                    mimeType = "*/*",
                    sizeBytes = -1L,
                    type = placeholderType,
                    progress = 0.25f
                )
            )
            runCatching {
                AttachmentHelper.loadAttachment(context, uri)
            }.onSuccess { loaded ->
                val idx = pendingAttachments.indexOfFirst { it.id == placeholderId }
                if (idx >= 0) pendingAttachments[idx] = loaded
            }.onFailure { err ->
                pendingAttachments.removeAll { it.id == placeholderId }
                localError = ConversationErrorBanner(
                    id = UUID.randomUUID().toString(),
                    message = err.message ?: "failed to read attachment",
                    retryable = false
                )
            }
        }
    }

    fun removeAttachment(id: String) {
        pendingAttachments.removeAll { it.id == id }
    }

    fun openAttachment(context: Context, attachment: ChatAttachment) {
        val err = AttachmentHelper.openAttachment(context, attachment)
        if (err != null) {
            localError = ConversationErrorBanner(
                id = UUID.randomUUID().toString(),
                message = err,
                retryable = false
            )
        }
    }

    fun send() {
        val text = inputText.trim()
        val atts = pendingAttachments.toList()
        if (text.isEmpty() && atts.isEmpty()) return

        val terminalCmd = if (atts.isEmpty()) {
            TerminalBackend.parseDirectTerminalCommand(text, isTerminalMode)
        } else {
            null
        }
        if (terminalCmd != null) {
            inputText = ""
            localError = null
            sendTerminalCommand(terminalCmd)
            return
        }

        if (uiState.value.isAssistantResponding) return

        inputText = ""
        pendingAttachments.clear()
        localError = null
        useCases.sendMessage(
            messageId = UUID.randomUUID().toString(),
            text = text,
            attachments = atts
        )
    }

    fun sendTerminalCommand(rawCommand: String) {
        val clean = rawCommand.trim()
        if (clean.isEmpty()) return
        val id = UUID.randomUUID().toString()
        repository.markMessageSending(id, "$ $clean", emptyList())
        runTerminalDispatch(id, clean)
    }

    fun sendPrompt(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty() || uiState.value.isAssistantResponding) return
        localError = null
        useCases.sendMessage(
            messageId = UUID.randomUUID().toString(),
            text = clean,
            attachments = emptyList()
        )
    }

    fun sendCapturedBitmap(context: Context, bitmap: Bitmap, prompt: String) {
        if (uiState.value.isAssistantResponding) return
        val cleanPrompt = prompt.trim().ifEmpty { "Analyze this image." }
        localError = null
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val file = File(context.cacheDir, "apon_vision_${System.currentTimeMillis()}.jpg")
                    FileOutputStream(file).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                    }
                    ChatAttachment(
                        id = UUID.randomUUID().toString(),
                        uriString = Uri.fromFile(file).toString(),
                        displayName = file.name,
                        mimeType = "image/jpeg",
                        sizeBytes = file.length(),
                        type = AttachmentType.IMAGE,
                        progress = 1f
                    )
                }
            }.onSuccess { attachment ->
                useCases.sendMessage(
                    messageId = UUID.randomUUID().toString(),
                    text = cleanPrompt,
                    attachments = listOf(attachment)
                )
            }.onFailure { err ->
                localError = ConversationErrorBanner(
                    id = UUID.randomUUID().toString(),
                    message = err.message ?: "failed to process captured image",
                    retryable = false
                )
            }
        }
    }

    fun sendGalleryImage(context: Context, uri: Uri, prompt: String) {
        if (uiState.value.isAssistantResponding) return
        val cleanPrompt = prompt.trim().ifEmpty { "Analyze this image." }
        localError = null
        scope.launch {
            runCatching {
                AttachmentHelper.loadAttachment(context, uri)
            }.onSuccess { attachment ->
                useCases.sendMessage(
                    messageId = UUID.randomUUID().toString(),
                    text = cleanPrompt,
                    attachments = listOf(attachment)
                )
            }.onFailure { err ->
                localError = ConversationErrorBanner(
                    id = UUID.randomUUID().toString(),
                    message = err.message ?: "failed to read image",
                    retryable = false
                )
            }
        }
    }

    fun retryMessage(failed: ConversationMessage) {
        if (uiState.value.isAssistantResponding) return
        localError = null
        useCases.retryMessage(failed)
    }

    fun retryFromBanner(banner: ConversationErrorBanner) {
        val msgId = banner.relatedMessageId ?: return
        val failedMsg = uiState.value.messages.firstOrNull { it.id == msgId } ?: return
        retryMessage(failedMsg)
    }

    fun dismissBanner() {
        localError = null
        useCases.dismissError()
    }

    fun startNewConversation() {
        historyPanelOpen = false
        localError = null
        useCases.startNewConversation()
    }

    fun switchConversation(conversationId: String) {
        historyPanelOpen = false
        localError = null
        useCases.switchConversation(conversationId)
    }

    fun dispose() {
        scope.cancel()
    }
}

package com.aponai.assistant.chat.presentation

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aponai.assistant.R
import com.aponai.assistant.chat.data.AttachmentType
import com.aponai.assistant.chat.data.ConversationSummary
import com.aponai.assistant.ui.theme.JoyaTextStyles
import com.aponai.assistant.ui.theme.LocalJoyaColors
import kotlinx.coroutines.launch

/**
 * Unified Chat screen styled with the Cyan/Purple Midnight prototype:
 * - Indigo user / Cyan AI conversation bubbles with formatted timestamps + copy icon
 * - Animated 3-dot assistant typing bubble & floating scroll-to-bottom button
 * - Horizontal quick suggestions + single clean pill input bar + SAF attachments/code snippets
 * - Conversation history & contextual Clear/New Chat dialog triggered from header
 */
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    isVoiceSessionActive: Boolean,
    hasApiKey: Boolean,
    timeFormatMode: String = "auto",
    terminalCwd: String = "",
    assistantName: String? = null,
    clearPromptOpen: Boolean = false,
    onDismissClearPrompt: () -> Unit = {},
    onNavigateToMic: () -> Unit,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val hairline = with(LocalDensity.current) { 1.toDp() }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.onAttachUri(context, uri, AttachmentType.IMAGE)
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.onAttachUri(context, uri, AttachmentType.PDF)
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        uris.forEach { uri ->
            viewModel.onAttachUri(context, uri, AttachmentType.FILE)
        }
    }

    BackHandler(enabled = viewModel.historyPanelOpen) {
        viewModel.historyPanelOpen = false
    }

    val nearBottom by remember {
        derivedStateOf {
            val layout = listState.layoutInfo
            val total = layout.totalItemsCount
            if (total == 0) {
                true
            } else if (!listState.canScrollForward) {
                true
            } else {
                val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= total - 2
            }
        }
    }

    val totalListItems = uiState.messages.size + if (uiState.isAssistantResponding) 1 else 0
    val lastMsg = uiState.messages.lastOrNull()
    val lastMessageSignature = lastMsg?.let { "${it.id}:${it.content.length}:${it.deliveryStatus}" }
    val hasPerformedInitialScroll = remember(uiState.activeConversationId) {
        androidx.compose.runtime.mutableStateOf(false)
    }

    suspend fun scrollToAbsoluteBottom(animate: Boolean) {
        val lastIdx = (uiState.messages.size + if (uiState.isAssistantResponding) 1 else 0) - 1
        if (lastIdx < 0) return
        if (animate) {
            listState.animateScrollToItem(index = lastIdx, scrollOffset = 100_000)
        } else {
            listState.scrollToItem(index = lastIdx, scrollOffset = 100_000)
        }
    }

    androidx.compose.runtime.LaunchedEffect(
        uiState.activeConversationId,
        uiState.messages.size,
        lastMessageSignature,
        uiState.isAssistantResponding
    ) {
        if (totalListItems > 0) {
            val shouldForceScroll = !hasPerformedInitialScroll.value ||
                lastMsg?.role == com.aponai.assistant.chat.data.MessageRole.USER ||
                uiState.isAssistantResponding
            if (shouldForceScroll || nearBottom) {
                scrollToAbsoluteBottom(animate = hasPerformedInitialScroll.value)
                hasPerformedInitialScroll.value = true
            }
        }
    }

    val bannerError = viewModel.localError ?: uiState.activeError

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .imePadding()
    ) {
        AnimatedVisibility(
            visible = viewModel.historyPanelOpen,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150))
        ) {
            ConversationHistoryPanel(
                conversations = uiState.conversations,
                activeConversationId = uiState.activeConversationId,
                onSelect = { viewModel.switchConversation(it) },
                onNewChat = { viewModel.startNewConversation() },
                onClose = { viewModel.historyPanelOpen = false }
            )
        }

        if (bannerError != null) {
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                ErrorMessageItem(
                    error = bannerError,
                    onRetry = if (bannerError.retryable && bannerError.relatedMessageId != null) {
                        { viewModel.retryFromBanner(bannerError) }
                    } else {
                        null
                    },
                    onDismiss = { viewModel.dismissBanner() }
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (uiState.messages.isEmpty()) {
                EmptyChatState(
                    hasApiKey = hasApiKey,
                    isVoiceSessionActive = isVoiceSessionActive,
                    onOpenSettings = onNavigateToSettings,
                    onOpenMic = onNavigateToMic,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(uiState.messages, key = { it.id }) { msg ->
                        ChatMessageBubble(
                            message = msg,
                            assistantName = assistantName,
                            onOpenAttachment = { att -> viewModel.openAttachment(context, att) },
                            onRetry = { failed -> viewModel.retryMessage(failed) },
                            onGoToSettings = onNavigateToSettings,
                            timeFormatMode = timeFormatMode
                        )
                    }

                    if (uiState.isAssistantResponding) {
                        item(key = "responding_indicator") {
                            TypingIndicatorBubble(assistantName = assistantName)
                        }
                    }
                }

                // Prototype Floating Scroll-to-Bottom Button
                androidx.compose.animation.AnimatedVisibility(
                    visible = !nearBottom,
                    enter = fadeIn(tween(160)),
                    exit = fadeOut(tween(140)),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1A2234).copy(alpha = 0.95f))
                            .border(hairline, colors.accentCyan.copy(alpha = 0.40f), CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) {
                                scope.launch {
                                    scrollToAbsoluteBottom(animate = true)
                                }
                            }
                            .semantics { contentDescription = "Scroll to latest message" },
                        contentAlignment = Alignment.Center
                    ) {
                        ChevronDownIcon(color = colors.accentCyan)
                    }
                }
            }
        }

        ChatInputBar(
            inputText = viewModel.inputText,
            pendingAttachments = viewModel.pendingAttachments,
            isSending = uiState.isAssistantResponding,
            hasHistory = uiState.conversations.size > 1,
            isTerminalMode = viewModel.isTerminalMode,
            terminalCwd = terminalCwd,
            assistantName = assistantName,
            onToggleTerminalMode = { viewModel.toggleTerminalMode() },
            onRunTerminalChip = { cmd -> viewModel.sendTerminalCommand(cmd) },
            onInputChanged = { viewModel.inputText = it },
            onSendSuggestion = { prompt -> viewModel.sendPrompt(prompt) },
            onPickImage = {
                imagePicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onPickPdf = {
                pdfPicker.launch(arrayOf("application/pdf"))
            },
            onPickAnyFile = {
                filePicker.launch(arrayOf("*/*"))
            },
            onNewChat = { viewModel.startNewConversation() },
            onToggleHistory = { viewModel.historyPanelOpen = !viewModel.historyPanelOpen },
            onRemoveAttachment = { viewModel.removeAttachment(it) },
            onOpenAttachment = { viewModel.openAttachment(context, it) },
            onSend = { viewModel.send() }
        )
    }

    if (clearPromptOpen) {
        AlertDialog(
            onDismissRequest = onDismissClearPrompt,
            containerColor = colors.elevated,
            title = {
                Text(
                    text = "নতুন কথোপকথন শুরু করবেন?",
                    style = JoyaTextStyles.rowTitle.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.foreground
                )
            },
            text = {
                Text(
                    text = "নতুন পরিষ্কার চ্যাট থ্রেড শুরু হবে (আগের কথোপকথন হিস্ট্রিতে সংরক্ষিত থাকবে)।",
                    style = JoyaTextStyles.bodyLight,
                    color = colors.secondary
                )
            },
            confirmButton = {
                Text(
                    text = "নতুন চ্যাট",
                    style = JoyaTextStyles.actionLink,
                    color = colors.accentCyan,
                    modifier = Modifier
                        .clickable {
                            viewModel.startNewConversation()
                            onDismissClearPrompt()
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            },
            dismissButton = {
                Text(
                    text = stringResource(R.string.action_cancel),
                    style = JoyaTextStyles.actionLink,
                    color = colors.secondary,
                    modifier = Modifier
                        .clickable { onDismissClearPrompt() }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        )
    }
}

@Composable
private fun TypingIndicatorBubble(assistantName: String? = null) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    val shape = RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
    val infiniteTransition = rememberInfiniteTransition(label = "typing_dots")

    val d0 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = -4f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
        label = "d0"
    )
    val d1 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = -4f,
        animationSpec = infiniteRepeatable(tween(420, delayMillis = 140), RepeatMode.Reverse),
        label = "d1"
    )
    val d2 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = -4f,
        animationSpec = infiniteRepeatable(tween(420, delayMillis = 280), RepeatMode.Reverse),
        label = "d2"
    )

    Row(
        modifier = Modifier
            .clip(shape)
            .background(colors.aiBubble)
            .border(hairline, colors.accentCyan.copy(alpha = 0.22f), shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val cleanAssistant = assistantName?.trim()?.takeIf { it.isNotEmpty() }
        Text(
            text = if (cleanAssistant != null) {
                stringResource(R.string.chat_responding_named, cleanAssistant)
            } else {
                stringResource(R.string.chat_responding)
            },
            style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp),
            color = colors.accentCyan
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(d0, d1, d2).forEach { yOff ->
                Box(
                    modifier = Modifier
                        .offset(y = yOff.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(colors.accentCyan)
                )
            }
        }
    }
}

@Composable
private fun ChevronDownIcon(color: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val stroke = 2.dp.toPx()
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.25f, h * 0.38f)
            lineTo(w * 0.50f, h * 0.64f)
            lineTo(w * 0.75f, h * 0.38f)
        }
        drawPath(path, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun ConversationHistoryPanel(
    conversations: List<ConversationSummary>,
    activeConversationId: String,
    onSelect: (String) -> Unit,
    onNewChat: () -> Unit,
    onClose: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(hairline, colors.cardBorder, RoundedCornerShape(16.dp))
            .background(colors.elevated, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "conversations",
                style = JoyaTextStyles.statusLabel.copy(fontSize = 11.sp),
                color = colors.accentCyan
            )
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = "new",
                    style = JoyaTextStyles.actionLink.copy(fontSize = 10.sp),
                    color = colors.foreground,
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onNewChat
                        )
                        .padding(4.dp)
                )
                Text(
                    text = "close",
                    style = JoyaTextStyles.actionLink.copy(fontSize = 10.sp),
                    color = colors.secondary,
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onClose
                        )
                        .padding(4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(thickness = hairline, color = colors.divider)

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 180.dp)
        ) {
            items(conversations, key = { it.id }) { summary ->
                val isCurrent = summary.id == activeConversationId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(summary.id) }
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isCurrent) "> ${summary.title}" else summary.title,
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 13.sp),
                        color = if (isCurrent) colors.accentCyan else colors.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                HorizontalDivider(thickness = hairline, color = colors.divider)
            }
        }
    }
}

@Composable
private fun EmptyChatState(
    hasApiKey: Boolean,
    isVoiceSessionActive: Boolean,
    onOpenSettings: () -> Unit,
    onOpenMic: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.accentCyan.copy(alpha = 0.10f))
                .border(hairline, colors.accentCyan.copy(alpha = 0.25f), RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "✦",
                color = colors.accentCyan,
                fontSize = 18.sp
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = stringResource(R.string.chat_empty_title),
            style = JoyaTextStyles.rowTitle.copy(fontWeight = FontWeight.Medium),
            color = colors.foreground,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = if (isVoiceSessionActive) {
                stringResource(R.string.chat_empty_active)
            } else {
                stringResource(R.string.chat_empty_idle)
            },
            style = JoyaTextStyles.bodyLight,
            color = colors.secondary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(20.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(R.string.chat_cta_microphone),
                style = JoyaTextStyles.actionLink.copy(fontSize = 11.sp),
                color = colors.accentCyan,
                modifier = Modifier
                    .defaultMinSize(minHeight = 46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.accentCyan.copy(alpha = 0.12f))
                    .border(hairline, colors.accentCyan.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = onOpenMic
                    )
                    .padding(horizontal = 16.dp, vertical = 13.dp)
            )

            if (!hasApiKey) {
                Text(
                    text = stringResource(R.string.chat_cta_api_key),
                    style = JoyaTextStyles.actionLink.copy(fontSize = 11.sp),
                    color = colors.foreground,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface)
                        .border(hairline, colors.cardBorder, RoundedCornerShape(12.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = onOpenSettings
                        )
                        .padding(horizontal = 16.dp, vertical = 13.dp)
                )
            }
        }
    }
}

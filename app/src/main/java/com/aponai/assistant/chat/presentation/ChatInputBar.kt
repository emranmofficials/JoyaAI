package com.aponai.assistant.chat.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aponai.assistant.R
import com.aponai.assistant.chat.data.ChatAttachment
import com.aponai.assistant.ui.theme.JoyaTextStyles
import com.aponai.assistant.ui.theme.LocalJoyaColors

private val chatQuickSuggestions = listOf(
    "🕒 এখন কয়টা বাজে?",
    "📱 তুমি আমার কন্টাক্ট লিস্ট দেখতে পারবা?",
    "📝 আজকের কাজের তালিকা তৈরি করো"
)

private val terminalQuickCommands = listOf(
    "pwd",
    "ls -la",
    "uname -a",
    "df -h",
    "date",
    "help"
)

/**
 * Prototype-inspired Chat Composer with:
 * - circular '+' button opening attachments (image/PDF/file/code) & chat actions (new chat/history),
 * - '$_' Terminal Mode toggle connecting the Chat frontend directly to Joya's TerminalBackend,
 * - clean pill input field, and gradient circular Send button.
 */
@Composable
fun ChatInputBar(
    inputText: String,
    pendingAttachments: List<ChatAttachment>,
    isSending: Boolean,
    hasHistory: Boolean,
    onInputChanged: (String) -> Unit,
    onSendSuggestion: (String) -> Unit,
    onPickImage: () -> Unit,
    onPickPdf: () -> Unit,
    onPickAnyFile: () -> Unit,
    onNewChat: () -> Unit,
    onToggleHistory: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onOpenAttachment: (ChatAttachment) -> Unit,
    onSend: () -> Unit,
    isTerminalMode: Boolean = false,
    terminalCwd: String = "",
    assistantName: String? = null,
    onToggleTerminalMode: () -> Unit = {},
    onRunTerminalChip: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    var attachMenuOpen by remember { mutableStateOf(false) }
    var codeComposerOpen by remember { mutableStateOf(false) }
    var codeLang by remember { mutableStateOf("kotlin") }
    var codeBody by remember { mutableStateOf("") }

    val canSend = if (isTerminalMode) {
        inputText.isNotBlank()
    } else {
        !isSending && (inputText.isNotBlank() || pendingAttachments.isNotEmpty())
    }

    BackHandler(enabled = codeComposerOpen || attachMenuOpen) {
        if (codeComposerOpen) codeComposerOpen = false
        if (attachMenuOpen) attachMenuOpen = false
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.background.copy(alpha = 0.96f))
    ) {
        AnimatedVisibility(
            visible = codeComposerOpen,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.elevated)
                    .border(hairline, colors.borderHighlight, RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "code snippet",
                        style = JoyaTextStyles.statusLabel.copy(fontSize = 11.sp),
                        color = colors.accentCyan
                    )
                    Text(
                        text = "cancel",
                        style = JoyaTextStyles.actionLink.copy(fontSize = 10.sp),
                        color = colors.secondary,
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { codeComposerOpen = false }
                            .padding(4.dp)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.background)
                        .border(hairline, colors.cardBorder, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    if (codeLang.isEmpty()) {
                        Text(
                            text = "language (e.g. kotlin, python)",
                            style = JoyaTextStyles.rowValue.copy(fontSize = 11.sp),
                            color = colors.secondary
                        )
                    }
                    BasicTextField(
                        value = codeLang,
                        onValueChange = { codeLang = it },
                        singleLine = true,
                        textStyle = JoyaTextStyles.rowValue.copy(
                            color = colors.foreground,
                            fontSize = 12.sp
                        ),
                        cursorBrush = SolidColor(colors.accentCyan),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp, max = 140.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.background)
                        .border(hairline, colors.cardBorder, RoundedCornerShape(10.dp))
                        .padding(10.dp)
                ) {
                    if (codeBody.isEmpty()) {
                        Text(
                            text = "paste or type code...",
                            style = JoyaTextStyles.rowValue.copy(fontSize = 12.sp),
                            color = colors.secondary
                        )
                    }
                    BasicTextField(
                        value = codeBody,
                        onValueChange = { codeBody = it },
                        textStyle = JoyaTextStyles.rowValue.copy(
                            color = colors.foreground,
                            fontSize = 12.sp,
                            letterSpacing = 0.2.sp
                        ),
                        cursorBrush = SolidColor(colors.accentCyan),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Text(
                        text = "insert code",
                        style = JoyaTextStyles.actionLink.copy(fontSize = 11.sp),
                        color = if (codeBody.isNotBlank()) colors.accentCyan else colors.secondary,
                        modifier = Modifier
                            .clickable(
                                enabled = codeBody.isNotBlank(),
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                val fenced = "```${codeLang.trim()}\n${codeBody.trimEnd()}\n```"
                                val merged = if (inputText.isBlank()) {
                                    fenced
                                } else {
                                    "${inputText.trimEnd()}\n\n$fenced"
                                }
                                onInputChanged(merged)
                                codeBody = ""
                                codeComposerOpen = false
                            }
                            .padding(6.dp)
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = attachMenuOpen,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.elevated)
                    .border(hairline, colors.cardBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AttachOption("image") {
                        attachMenuOpen = false
                        onPickImage()
                    }
                    AttachOption("pdf") {
                        attachMenuOpen = false
                        onPickPdf()
                    }
                    AttachOption("file") {
                        attachMenuOpen = false
                        onPickAnyFile()
                    }
                    AttachOption("code") {
                        attachMenuOpen = false
                        codeComposerOpen = true
                    }
                }
                HorizontalDivider(thickness = hairline, color = colors.divider)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AttachOption("new chat") {
                        attachMenuOpen = false
                        onNewChat()
                    }
                    if (hasHistory) {
                        AttachOption("history") {
                            attachMenuOpen = false
                            onToggleHistory()
                        }
                    }
                }
            }
        }

        if (pendingAttachments.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 152.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                pendingAttachments.forEach { att ->
                    AttachmentPreviewCard(
                        attachment = att,
                        onOpen = { onOpenAttachment(att) },
                        onRemove = { onRemoveAttachment(att.id) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = isTerminalMode,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = ">_ ${stringResource(R.string.chat_terminal_badge)}",
                        style = JoyaTextStyles.statusLabel.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = colors.accentCyan
                    )
                    if (terminalCwd.isNotBlank()) {
                        Text(
                            text = terminalCwd,
                            style = JoyaTextStyles.statusLabel.copy(fontSize = 10.sp),
                            color = colors.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 10.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    terminalQuickCommands.forEach { cmd ->
                        Text(
                            text = "$ $cmd",
                            style = JoyaTextStyles.statusLabel.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp
                            ),
                            color = colors.foreground.copy(alpha = 0.88f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.055f))
                                .border(hairline, colors.accentCyan.copy(alpha = 0.25f), RoundedCornerShape(999.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button
                                ) { onRunTerminalChip(cmd) }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        // Single Clean Input Bar Row (Plus + $_ Terminal + Input + Gradient Send)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 12.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(
                    if (isTerminalMode) Color(0xFF070C15)
                    else Color.White.copy(alpha = 0.045f)
                )
                .border(
                    width = hairline,
                    color = when {
                        isTerminalMode -> colors.accentCyan.copy(alpha = 0.45f)
                        inputText.isNotEmpty() -> colors.borderHighlight
                        else -> Color.White.copy(alpha = 0.13f)
                    },
                    shape = RoundedCornerShape(28.dp)
                )
                .padding(start = 8.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.055f))
                    .semantics { contentDescription = "Attach file, code, or chat actions" }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button
                    ) {
                        attachMenuOpen = !attachMenuOpen
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (attachMenuOpen) "×" else "+",
                    style = JoyaTextStyles.rowTitle.copy(fontSize = 19.sp),
                    color = if (attachMenuOpen) colors.accentCyan else colors.secondary
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            val terminalToggleCd = stringResource(R.string.chat_terminal_cd)
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(
                        if (isTerminalMode) colors.accentCyan.copy(alpha = 0.22f)
                        else Color.White.copy(alpha = 0.045f)
                    )
                    .border(
                        hairline,
                        if (isTerminalMode) colors.accentCyan else Color.Transparent,
                        CircleShape
                    )
                    .semantics { contentDescription = terminalToggleCd }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = onToggleTerminalMode
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "\$_",
                    style = JoyaTextStyles.statusLabel.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (isTerminalMode) colors.accentCyan else colors.secondary
                )
            }

            Spacer(modifier = Modifier.width(9.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 36.dp, max = 120.dp)
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (inputText.isEmpty()) {
                    val cleanAssistant = assistantName?.trim()?.takeIf { it.isNotEmpty() }
                    val hintText = when {
                        isTerminalMode -> stringResource(R.string.chat_terminal_hint)
                        cleanAssistant != null -> stringResource(R.string.chat_message_hint_named, cleanAssistant)
                        else -> stringResource(R.string.chat_message_hint)
                    }
                    Text(
                        text = hintText,
                        style = if (isTerminalMode) {
                            JoyaTextStyles.statusLabel.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        } else {
                            JoyaTextStyles.bodyLight
                        },
                        color = colors.secondary.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = inputText,
                    onValueChange = onInputChanged,
                    maxLines = if (isTerminalMode) 2 else 5,
                    singleLine = isTerminalMode,
                    textStyle = if (isTerminalMode) {
                        JoyaTextStyles.statusLabel.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            color = Color(0xFFA7F3D0)
                        )
                    } else {
                        JoyaTextStyles.bodyLight.copy(color = colors.foreground)
                    },
                    cursorBrush = SolidColor(colors.accentCyan),
                    keyboardOptions = KeyboardOptions(
                        imeAction = if (isTerminalMode) ImeAction.Send else ImeAction.Default
                    ),
                    keyboardActions = KeyboardActions(
                        onSend = { if (canSend) onSend() }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            if (canSend) {
                                listOf(
                                    Color(0xFFBAE6FD),
                                    Color(0xFF7DD3FC),
                                    Color(0xFF818CF8)
                                )
                            } else {
                                listOf(
                                    Color.White.copy(alpha = 0.09f),
                                    Color.White.copy(alpha = 0.09f)
                                )
                            }
                        )
                    )
                    .semantics { contentDescription = "Send message" }
                    .clickable(
                        enabled = canSend,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = onSend
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "↑",
                    style = JoyaTextStyles.rowTitle.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold
                    ),
                    color = if (canSend) Color(0xFF050810) else colors.mutedControl
                )
            }
        }
    }
}

@Composable
private fun AttachOption(
    label: String,
    onClick: () -> Unit
) {
    val colors = LocalJoyaColors.current
    Text(
        text = label,
        style = JoyaTextStyles.actionLink.copy(fontSize = 11.sp),
        color = colors.accentCyan,
        modifier = Modifier
            .defaultMinSize(minHeight = 40.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 10.dp)
    )
}

@Composable
private fun SendPlaneIcon(color: Color) {
    Canvas(modifier = Modifier.size(17.dp)) {
        val stroke = 1.7.dp.toPx()
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.88f, h * 0.12f)
            lineTo(w * 0.44f, h * 0.56f)
            moveTo(w * 0.88f, h * 0.12f)
            lineTo(w * 0.60f, h * 0.88f)
            lineTo(w * 0.44f, h * 0.56f)
            lineTo(w * 0.12f, h * 0.40f)
            close()
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

package com.aponai.assistant.chat.presentation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aponai.assistant.R
import com.aponai.assistant.chat.data.ChatAttachment
import com.aponai.assistant.chat.data.ConversationMessage
import com.aponai.assistant.chat.data.DeliveryStatus
import com.aponai.assistant.chat.data.MessageRole
import com.aponai.assistant.chat.data.MessageType
import com.aponai.assistant.chat.data.TextSegment
import com.aponai.assistant.chat.data.parseMessageSegments
import com.aponai.assistant.ui.theme.JoyaTextStyles
import com.aponai.assistant.ui.theme.LocalJoyaColors
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun formatChatTimestamp(timestampMs: Long, timeFormatMode: String): String {
    val date = Date(timestampMs)
    return when (timeFormatMode) {
        "12" -> SimpleDateFormat("hh:mm a", Locale.getDefault()).format(date)
        "24" -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)
        else -> DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(date)
    }
}

/**
 * Renders prototype-styled unified conversation items:
 * Indigo gradient user bubbles, cyan-accent assistant bubbles, copy-message & copy-code actions,
 * attachment cards, task progress items, and retryable errors.
 */
@Composable
fun ChatMessageBubble(
    message: ConversationMessage,
    assistantName: String? = null,
    onOpenAttachment: (ChatAttachment) -> Unit,
    onRetry: (ConversationMessage) -> Unit,
    onGoToSettings: () -> Unit,
    timeFormatMode: String = "auto",
    modifier: Modifier = Modifier
) {
    if (message.type == MessageType.TASK_STATUS && message.taskInfo != null) {
        TaskProgressItem(
            task = message.taskInfo,
            timestampMs = message.timestampMs,
            modifier = modifier
        )
        return
    }

    val colors = LocalJoyaColors.current
    val clipboard = LocalClipboardManager.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    val isUser = message.role == MessageRole.USER
    val segments = remember(message.content) { parseMessageSegments(message.content) }
    val timeText = remember(message.timestampMs, timeFormatMode) {
        formatChatTimestamp(message.timestampMs, timeFormatMode)
    }
    var msgCopied by remember { mutableStateOf(false) }

    LaunchedEffect(msgCopied) {
        if (msgCopied) {
            delay(1_400L)
            msgCopied = false
        }
    }

    val userShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)
    val userBrush = Brush.linearGradient(
        colors = listOf(
            colors.accentCyan.copy(alpha = 0.20f),
            colors.accentPurple.copy(alpha = 0.18f)
        )
    )
    val userBorder = colors.accentCyan.copy(alpha = 0.26f)

    if (isUser) {
        Column(
            modifier = modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.End
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 318.dp)
                    .clip(userShape)
                    .background(userBrush)
                    .border(width = hairline, color = userBorder, shape = userShape)
                    .padding(horizontal = 15.dp, vertical = 11.dp)
            ) {
                if (segments.isNotEmpty()) {
                    segments.forEachIndexed { idx, seg ->
                        if (idx > 0) Spacer(modifier = Modifier.height(8.dp))
                        when (seg) {
                            is TextSegment.Plain -> {
                                Text(
                                    text = seg.text,
                                    style = JoyaTextStyles.bodyLight.copy(
                                        fontSize = 14.5.sp,
                                        lineHeight = 22.sp
                                    ),
                                    color = colors.foreground
                                )
                            }
                            is TextSegment.CodeBlock -> {
                                CodeBlockView(language = seg.language, code = seg.code)
                            }
                        }
                    }
                }

                if (message.attachments.isNotEmpty()) {
                    if (segments.isNotEmpty()) Spacer(modifier = Modifier.height(8.dp))
                    message.attachments.forEachIndexed { idx, att ->
                        if (idx > 0) Spacer(modifier = Modifier.height(6.dp))
                        AttachmentPreviewCard(
                            attachment = att,
                            onOpen = { onOpenAttachment(att) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (message.deliveryStatus == DeliveryStatus.FAILED) {
                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider(thickness = hairline, color = colors.divider)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = message.errorMessage ?: "could not send message",
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp),
                        color = colors.accentDanger
                    )
                    if (message.retryable) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "retry",
                            style = JoyaTextStyles.actionLink.copy(fontSize = 11.sp),
                            color = colors.accentCyan,
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { onRetry(message) }
                                .padding(vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 4.dp)
            ) {
                if (message.deliveryStatus == DeliveryStatus.SENDING) {
                    Text(
                        text = "sending…",
                        style = JoyaTextStyles.statusLabel.copy(fontSize = 10.sp),
                        color = colors.accentCyan.copy(alpha = 0.75f)
                    )
                } else if (message.deliveryStatus == DeliveryStatus.PARTIAL) {
                    Text(
                        text = "listening…",
                        style = JoyaTextStyles.statusLabel.copy(fontSize = 10.sp),
                        color = colors.accentCyan
                    )
                }
                Text(
                    text = timeText,
                    style = JoyaTextStyles.bodyLight.copy(fontSize = 10.5.sp),
                    color = colors.mutedControl
                )
            }
        }
        return
    }

    // AI Assistant open-flow message bubble
    val bubbleSenderName = assistantName?.trim()?.takeIf { it.isNotEmpty() }
        ?: stringResource(R.string.assistant_neutral_name)
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(19.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .border(hairline, colors.accentCyan.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.apon_brand_logo),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Text(
                    text = bubbleSenderName,
                    style = JoyaTextStyles.bodyLight.copy(
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = colors.accentCyan
                )
            }

            if (message.content.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (msgCopied) {
                        Text(
                            text = "copied",
                            style = JoyaTextStyles.statusLabel.copy(fontSize = 9.5.sp),
                            color = colors.accentCyan,
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }
                    SmallCopyIcon(
                        color = if (msgCopied) colors.accentCyan else colors.secondary.copy(alpha = 0.7f),
                        onClick = {
                            clipboard.setText(AnnotatedString(message.content))
                            msgCopied = true
                        }
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 26.dp, top = 4.dp)
        ) {
            if (segments.isNotEmpty()) {
                segments.forEachIndexed { idx, seg ->
                    if (idx > 0) Spacer(modifier = Modifier.height(8.dp))
                    when (seg) {
                        is TextSegment.Plain -> {
                            Text(
                                text = seg.text,
                                style = JoyaTextStyles.bodyLight.copy(
                                    fontSize = 14.5.sp,
                                    lineHeight = 23.sp
                                ),
                                color = colors.foreground
                            )
                        }
                        is TextSegment.CodeBlock -> {
                            CodeBlockView(language = seg.language, code = seg.code)
                        }
                    }
                }
            }

            if (message.attachments.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                message.attachments.forEachIndexed { idx, att ->
                    if (idx > 0) Spacer(modifier = Modifier.height(6.dp))
                    AttachmentPreviewCard(
                        attachment = att,
                        onOpen = { onOpenAttachment(att) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            when (message.deliveryStatus) {
                DeliveryStatus.SENDING -> {
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = "sending…",
                        style = JoyaTextStyles.statusLabel.copy(fontSize = 10.sp),
                        color = colors.accentCyan.copy(alpha = 0.7f)
                    )
                }
                DeliveryStatus.PARTIAL -> {
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = "speaking…",
                        style = JoyaTextStyles.statusLabel.copy(fontSize = 10.sp),
                        color = colors.accentCyan
                    )
                }
                DeliveryStatus.SENT -> {
                    val note = message.statusNote
                    if (!note.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(5.dp))
                        Text(
                            text = note,
                            style = JoyaTextStyles.statusLabel.copy(fontSize = 10.sp, letterSpacing = 0.6.sp),
                            color = colors.secondary
                        )
                    }
                }
                DeliveryStatus.FAILED -> {
                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider(thickness = hairline, color = colors.divider)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = message.errorMessage ?: "could not send message",
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp),
                        color = colors.accentDanger
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (message.retryable) {
                            Text(
                                text = "retry",
                                style = JoyaTextStyles.actionLink.copy(fontSize = 11.sp),
                                color = colors.accentCyan,
                                modifier = Modifier
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { onRetry(message) }
                                    .padding(vertical = 4.dp)
                            )
                        }
                        if (message.errorMessage?.contains("api key", ignoreCase = true) == true) {
                            Text(
                                text = "settings",
                                style = JoyaTextStyles.actionLink.copy(fontSize = 11.sp),
                                color = colors.secondary,
                                modifier = Modifier
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = onGoToSettings
                                    )
                                    .padding(vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = timeText,
                style = JoyaTextStyles.bodyLight.copy(fontSize = 10.5.sp),
                color = colors.mutedControl
            )
        }
    }
}

@Composable
private fun CodeBlockView(
    language: String,
    code: String
) {
    val colors = LocalJoyaColors.current
    val clipboard = LocalClipboardManager.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500L)
            copied = false
        }
    }

    val isTerminalBlock = language.equals("terminal", ignoreCase = true) ||
        language.equals("bash", ignoreCase = true) ||
        language.equals("sh", ignoreCase = true)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(
                hairline,
                if (isTerminalBlock) colors.accentCyan.copy(alpha = 0.30f) else colors.cardBorder,
                RoundedCornerShape(12.dp)
            )
            .background(if (isTerminalBlock) Color(0xFF04070D) else colors.elevated, RoundedCornerShape(12.dp))
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isTerminalBlock) ">_ terminal" else language.ifEmpty { "code" }.lowercase(),
                style = JoyaTextStyles.statusLabel.copy(fontSize = 10.sp),
                color = if (isTerminalBlock) colors.accentCyan else colors.secondary
            )
            Text(
                text = if (copied) "copied" else "copy",
                style = JoyaTextStyles.actionLink.copy(fontSize = 10.sp),
                color = colors.accentCyan,
                modifier = Modifier
                    .semantics { contentDescription = "Copy code snippet" }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        clipboard.setText(AnnotatedString(code))
                        copied = true
                    }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
        HorizontalDivider(thickness = hairline, color = colors.divider)
        Spacer(modifier = Modifier.height(6.dp))

        Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            Text(
                text = code,
                style = JoyaTextStyles.rowValue.copy(fontSize = 12.sp, letterSpacing = 0.2.sp),
                color = if (isTerminalBlock) Color(0xFFA7F3D0) else colors.foreground
            )
        }
    }
}

@Composable
private fun SmallUserIcon(color: Color) {
    Canvas(modifier = Modifier.size(11.dp)) {
        val stroke = 1.4.dp.toPx()
        val w = size.width
        val h = size.height
        drawCircle(color = color, radius = w * 0.20f, center = Offset(w * 0.5f, h * 0.32f), style = Stroke(stroke))
        val path = Path().apply {
            moveTo(w * 0.16f, h * 0.88f)
            cubicTo(w * 0.16f, h * 0.62f, w * 0.84f, h * 0.62f, w * 0.84f, h * 0.88f)
        }
        drawPath(path, color, style = Stroke(width = stroke, cap = StrokeCap.Round))
    }
}

@Composable
private fun SmallCopyIcon(color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .semantics { contentDescription = "Copy message" },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(13.dp)) {
            val stroke = 1.3.dp.toPx()
            val w = size.width
            val h = size.height
            drawRoundRect(
                color = color,
                topLeft = Offset(w * 0.35f, h * 0.35f),
                size = Size(w * 0.55f, h * 0.55f),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                style = Stroke(width = stroke)
            )
            val back = Path().apply {
                moveTo(w * 0.28f, h * 0.65f)
                lineTo(w * 0.16f, h * 0.65f)
                lineTo(w * 0.16f, h * 0.16f)
                lineTo(w * 0.65f, h * 0.16f)
                lineTo(w * 0.65f, h * 0.28f)
            }
            drawPath(back, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

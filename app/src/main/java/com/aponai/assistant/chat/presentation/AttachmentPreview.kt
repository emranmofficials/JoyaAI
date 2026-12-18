package com.aponai.assistant.chat.presentation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aponai.assistant.chat.data.AttachmentType
import com.aponai.assistant.chat.data.ChatAttachment
import com.aponai.assistant.ui.theme.JoyaTextStyles
import com.aponai.assistant.ui.theme.LocalJoyaColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Monochrome attachment card supporting image thumbnails, code snippets, PDFs, and general files.
 */
@Composable
fun AttachmentPreviewCard(
    attachment: ChatAttachment,
    onOpen: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val hairline = with(LocalDensity.current) { 1.toDp() }

    val thumbnail by produceState<Bitmap?>(initialValue = null, attachment.uriString, attachment.type) {
        value = if (attachment.type == AttachmentType.IMAGE) {
            withContext(Dispatchers.IO) {
                loadSampledBitmap(context, attachment.uriString)
            }
        } else {
            null
        }
    }

    Column(
        modifier = modifier
            .border(hairline, colors.divider, RoundedCornerShape(6.dp))
            .background(colors.background, RoundedCornerShape(6.dp))
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail!!.asImageBitmap(),
                        contentDescription = "Image attachment ${attachment.displayName}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .border(hairline, colors.divider, RoundedCornerShape(4.dp))
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                } else {
                    Box(
                        modifier = Modifier
                            .border(hairline, colors.divider, RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = attachment.type.badge,
                            style = JoyaTextStyles.statusLabel.copy(fontSize = 10.sp, letterSpacing = 1.4.sp),
                            color = colors.foreground
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = attachment.displayName,
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 13.sp),
                        color = colors.foreground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${attachment.mimeType} · ${AttachmentHelper.formatBytes(attachment.sizeBytes)}",
                        style = JoyaTextStyles.statusLabel.copy(fontSize = 10.sp, letterSpacing = 0.8.sp),
                        color = colors.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (attachment.codePreview != null) {
                    Text(
                        text = "copy",
                        style = JoyaTextStyles.actionLink.copy(fontSize = 10.sp),
                        color = colors.foreground,
                        modifier = Modifier
                            .semantics { contentDescription = "Copy code from ${attachment.displayName}" }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                clipboard.setText(AnnotatedString(attachment.codePreview))
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }

                if (onOpen != null) {
                    Text(
                        text = "open",
                        style = JoyaTextStyles.actionLink.copy(fontSize = 10.sp),
                        color = colors.foreground,
                        modifier = Modifier
                            .semantics { contentDescription = "Open ${attachment.displayName}" }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onOpen
                            )
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }

                if (onRemove != null) {
                    Text(
                        text = "remove",
                        style = JoyaTextStyles.actionLink.copy(fontSize = 10.sp),
                        color = colors.secondary,
                        modifier = Modifier
                            .semantics { contentDescription = "Remove ${attachment.displayName}" }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onRemove
                            )
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    )
                }
            }
        }

        if (attachment.progress < 1f) {
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { attachment.progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = colors.foreground,
                trackColor = colors.divider
            )
        }

        if (!attachment.codePreview.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(thickness = hairline, color = colors.divider)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = attachment.codePreview.lines().take(6).joinToString("\n"),
                style = JoyaTextStyles.rowValue.copy(fontSize = 11.sp, letterSpacing = 0.2.sp),
                color = colors.secondary,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (attachment.error != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = attachment.error,
                style = JoyaTextStyles.statusLabel.copy(fontSize = 10.sp, letterSpacing = 0.8.sp),
                color = colors.foreground
            )
        }
    }
}

private fun loadSampledBitmap(context: Context, uriString: String): Bitmap? {
    val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
    return runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        }
        val maxSide = 256
        var sample = 1
        while (opts.outWidth / sample > maxSide || opts.outHeight / sample > maxSide) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }.getOrNull()
}

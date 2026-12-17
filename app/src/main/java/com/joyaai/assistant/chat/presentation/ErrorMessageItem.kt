package com.joyaai.assistant.chat.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.joyaai.assistant.chat.data.ConversationErrorBanner
import com.joyaai.assistant.ui.theme.JoyaTextStyles
import com.joyaai.assistant.ui.theme.LocalJoyaColors

/**
 * Monochrome error banner for session, attachment, or message errors with safe Retry / Dismiss.
 */
@Composable
fun ErrorMessageItem(
    error: ConversationErrorBanner,
    onRetry: (() -> Unit)?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .border(hairline, colors.foreground, RoundedCornerShape(6.dp))
            .background(colors.background, RoundedCornerShape(6.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = error.message,
            style = JoyaTextStyles.bodyLight.copy(fontSize = 13.sp),
            color = colors.foreground
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (error.retryable && onRetry != null) {
                Text(
                    text = "retry",
                    style = JoyaTextStyles.actionLink.copy(fontSize = 11.sp),
                    color = colors.foreground,
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onRetry
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            Text(
                text = "dismiss",
                style = JoyaTextStyles.actionLink.copy(fontSize = 11.sp),
                color = colors.secondary,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}

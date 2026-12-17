package com.joyaai.assistant.chat.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.joyaai.assistant.chat.data.TaskItemInfo
import com.joyaai.assistant.chat.data.TaskStatus
import com.joyaai.assistant.ui.theme.JoyaTextStyles
import com.joyaai.assistant.ui.theme.LocalJoyaColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Displays truthful local tool/task execution status without fabricated percentages.
 */
@Composable
fun TaskProgressItem(
    task: TaskItemInfo,
    timestampMs: Long,
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    val timeText = remember(timestampMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestampMs))
    }

    val statusLabel = when (task.status) {
        TaskStatus.STARTED -> "started"
        TaskStatus.IN_PROGRESS -> "running"
        TaskStatus.COMPLETED -> "done"
        TaskStatus.FAILED -> "failed"
        TaskStatus.CANCELLED -> "cancelled"
    }

    val isRunning = task.status == TaskStatus.STARTED || task.status == TaskStatus.IN_PROGRESS

    Column(
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = hairline,
                color = if (task.status == TaskStatus.FAILED) colors.foreground else colors.divider,
                shape = RoundedCornerShape(6.dp)
            )
            .background(colors.background, RoundedCornerShape(6.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "task · ${task.toolName.lowercase()} · $timeText",
                style = JoyaTextStyles.statusLabel.copy(fontSize = 10.sp, letterSpacing = 1.2.sp),
                color = colors.secondary
            )
            Text(
                text = statusLabel,
                style = JoyaTextStyles.statusLabel.copy(fontSize = 10.sp, letterSpacing = 1.4.sp),
                color = if (task.status == TaskStatus.COMPLETED || task.status == TaskStatus.CANCELLED) {
                    colors.secondary
                } else {
                    colors.foreground
                }
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = task.description,
            style = JoyaTextStyles.bodyLight.copy(fontSize = 13.sp),
            color = colors.foreground
        )

        if (!task.detail.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = task.detail,
                style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp),
                color = colors.secondary
            )
        }

        if (isRunning) {
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = colors.foreground,
                trackColor = colors.divider
            )
        }
    }
}

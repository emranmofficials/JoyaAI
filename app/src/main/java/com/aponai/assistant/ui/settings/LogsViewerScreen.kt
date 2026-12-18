package com.aponai.assistant.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aponai.assistant.R
import com.aponai.assistant.data.AppLogEntry
import com.aponai.assistant.data.AppLogger
import com.aponai.assistant.data.LogLevel
import com.aponai.assistant.ui.theme.JoyaTextStyles
import com.aponai.assistant.ui.theme.LocalJoyaColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Monochrome redacted Logs Viewer with severity grouping/filtering, timestamps,
 * manual refresh, and confirmation-gated log clearing.
 */
@Composable
fun LogsViewerScreen(
    buildReport: (() -> String)? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    val allLogs by AppLogger.logs.collectAsStateWithLifecycle()

    var selectedLevel by remember { mutableStateOf<LogLevel?>(null) }
    var refreshNonce by remember { mutableStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    var reportCopied by remember { mutableStateOf(false) }

    val counts = remember(allLogs, refreshNonce) {
        LogLevel.entries.associateWith { lvl -> allLogs.count { it.level == lvl } }
    }
    val visibleLogs = remember(allLogs, selectedLevel, refreshNonce) {
        val base = if (refreshNonce > 0) AppLogger.snapshot(selectedLevel) else {
            if (selectedLevel == null) allLogs else allLogs.filter { it.level == selectedLevel }
        }
        base
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.settings_logs),
                style = JoyaTextStyles.statusLabel,
                color = colors.foreground
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (buildReport != null) {
                    Text(
                        text = if (reportCopied) {
                            stringResource(R.string.logs_report_copied)
                        } else {
                            stringResource(R.string.logs_copy_report)
                        },
                        style = JoyaTextStyles.actionLink,
                        color = colors.accentCyan,
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) {
                                val text = buildReport()
                                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cb?.setPrimaryClip(ClipData.newPlainText("Apon AI Diagnostic Report", text))
                                reportCopied = true
                            }
                            .padding(horizontal = 4.dp, vertical = 8.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.action_refresh),
                    style = JoyaTextStyles.actionLink,
                    color = colors.foreground,
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button
                        ) { refreshNonce++ }
                        .padding(horizontal = 6.dp, vertical = 8.dp)
                )
                if (allLogs.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.action_clear),
                        style = JoyaTextStyles.actionLink,
                        color = colors.secondary,
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) { confirmClear = true }
                            .padding(horizontal = 6.dp, vertical = 8.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.action_back),
                    style = JoyaTextStyles.actionLink,
                    color = colors.secondary,
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = onBack
                        )
                        .padding(horizontal = 6.dp, vertical = 8.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LogFilterChip(
                label = "all (${allLogs.size})",
                selected = selectedLevel == null,
                onClick = { selectedLevel = null }
            )
            LogLevel.entries.forEach { lvl ->
                LogFilterChip(
                    label = "${lvl.label} (${counts[lvl] ?: 0})",
                    selected = selectedLevel == lvl,
                    onClick = { selectedLevel = lvl }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(thickness = hairline, color = colors.divider)

        if (visibleLogs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.logs_empty),
                    style = JoyaTextStyles.bodyLight,
                    color = colors.secondary
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                items(visibleLogs, key = { it.id }) { entry ->
                    LogEntryRow(entry = entry)
                    HorizontalDivider(thickness = hairline, color = colors.divider)
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = colors.background,
            titleContentColor = colors.foreground,
            textContentColor = colors.secondary,
            modifier = Modifier.border(hairline, colors.divider, RoundedCornerShape(12.dp)),
            shape = RoundedCornerShape(12.dp),
            title = {
                Text(
                    text = stringResource(R.string.logs_clear_title),
                    style = JoyaTextStyles.statusLabel,
                    color = colors.foreground
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.logs_clear_body, allLogs.size),
                    style = JoyaTextStyles.bodyLight,
                    color = colors.secondary
                )
            },
            confirmButton = {
                Text(
                    text = stringResource(R.string.action_clear),
                    style = JoyaTextStyles.actionLink,
                    color = colors.foreground,
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button
                        ) {
                            AppLogger.clear(confirmed = true)
                            confirmClear = false
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                )
            },
            dismissButton = {
                Text(
                    text = stringResource(R.string.action_cancel),
                    style = JoyaTextStyles.actionLink,
                    color = colors.secondary,
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button
                        ) { confirmClear = false }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        )
    }
}

@Composable
private fun LogFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    Text(
        text = label,
        style = JoyaTextStyles.statusLabel.copy(fontSize = 10.sp, letterSpacing = 1.2.sp),
        color = if (selected) colors.background else colors.secondary,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) colors.foreground else colors.surface)
            .border(
                hairline,
                if (selected) colors.foreground else colors.divider,
                RoundedCornerShape(999.dp)
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 7.dp)
    )
}

@Composable
private fun LogEntryRow(entry: AppLogEntry) {
    val colors = LocalJoyaColors.current
    val timeText = remember(entry.timestampMs) {
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(entry.timestampMs))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${entry.level.label} · ${entry.tag.lowercase()}",
                style = JoyaTextStyles.statusLabel.copy(fontSize = 10.sp, letterSpacing = 1.3.sp),
                color = if (entry.level == LogLevel.ERROR || entry.level == LogLevel.WARN) {
                    colors.foreground
                } else {
                    colors.secondary
                }
            )
            Text(
                text = timeText,
                style = JoyaTextStyles.statusLabel.copy(fontSize = 10.sp, letterSpacing = 1.0.sp),
                color = colors.secondary
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = entry.message,
            style = JoyaTextStyles.bodyLight,
            color = colors.foreground
        )
    }
}

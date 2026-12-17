package com.joyaai.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.joyaai.assistant.R
import com.joyaai.assistant.data.MemoryEntry
import com.joyaai.assistant.data.MemoryOpResult
import com.joyaai.assistant.data.MemoryStore
import com.joyaai.assistant.ui.theme.JoyaTextStyles
import com.joyaai.assistant.ui.theme.LocalJoyaColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Memory Control Center sub-screen:
 * - Persistent Memory toggle & Automatic Learning ON/OFF toggle
 * - Search/filter box, status & last updated readout
 * - Individual memory Edit, Delete, and Clear All with explicit confirmation dialogs
 */
@Composable
fun MemorySettingsView(
    memoryEnabled: Boolean,
    adaptiveMemoryEnabled: Boolean = true,
    memoryStore: MemoryStore,
    onToggleEnabled: () -> Unit,
    onToggleAdaptive: () -> Unit = {},
    onBack: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    val memories by memoryStore.memories.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var pendingClearAllConfirm by remember { mutableStateOf(false) }
    var pendingDeleteItem by remember { mutableStateOf<MemoryEntry?>(null) }
    var editingItem by remember { mutableStateOf<MemoryEntry?>(null) }
    var editDraft by remember { mutableStateOf("") }
    var editError by remember { mutableStateOf<String?>(null) }

    val filteredMemories = remember(memories, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) memories else memories.filter {
            it.fact.lowercase().contains(q) ||
                it.category.lowercase().contains(q) ||
                it.normalizedSource().lowercase().contains(q)
        }
    }

    val lastUpdatedLabel = remember(memories) {
        val latest = memories.maxOfOrNull { it.updatedAt } ?: 0L
        if (latest <= 0L) "Never"
        else SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(latest))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.settings_memory),
                style = JoyaTextStyles.statusLabel,
                color = colors.accentCyan
            )
            Text(
                text = stringResource(R.string.action_back),
                style = JoyaTextStyles.actionLink,
                color = colors.secondary,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onBack
                    )
                    .padding(vertical = 8.dp, horizontal = 4.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.card)
                .border(hairline, colors.cardBorder, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggleEnabled
                    )
                    .padding(vertical = 14.dp)
                    .semantics {
                        contentDescription = if (memoryEnabled) {
                            "Persistent memory enabled. Tap to disable."
                        } else {
                            "Persistent memory disabled. Tap to enable."
                        }
                    },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.memory_persistent_title),
                        style = JoyaTextStyles.rowTitle,
                        color = colors.foreground
                    )
                    Text(
                        text = if (memoryEnabled) {
                            stringResource(R.string.memory_persistent_on_desc)
                        } else {
                            stringResource(R.string.memory_persistent_off_desc)
                        },
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 11.5.sp),
                        color = colors.secondary
                    )
                }
                MonochromeSwitch(checked = memoryEnabled)
            }

            HorizontalDivider(thickness = hairline, color = colors.divider)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        enabled = memoryEnabled,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggleAdaptive
                    )
                    .padding(vertical = 14.dp)
                    .semantics {
                        contentDescription = "Automatic adaptive learning toggle"
                    },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.memory_adaptive_title),
                        style = JoyaTextStyles.rowTitle,
                        color = if (memoryEnabled) colors.foreground else colors.secondary
                    )
                    Text(
                        text = stringResource(R.string.memory_adaptive_desc),
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 11.5.sp),
                        color = colors.secondary
                    )
                }
                MonochromeSwitch(checked = memoryEnabled && adaptiveMemoryEnabled)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Search box + count/last-updated header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(999.dp))
                .background(colors.surface)
                .border(hairline, colors.cardBorder, RoundedCornerShape(999.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            if (searchQuery.isEmpty()) {
                Text(
                    text = stringResource(R.string.memory_search_hint),
                    style = JoyaTextStyles.bodyLight.copy(fontSize = 13.sp),
                    color = colors.mutedControl
                )
            }
            BasicTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                singleLine = true,
                textStyle = JoyaTextStyles.bodyLight.copy(color = colors.foreground, fontSize = 13.sp),
                cursorBrush = SolidColor(colors.accentCyan),
                modifier = Modifier.fillMaxWidth()
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Saved (${memories.size}/${MemoryStore.MAX_ENTRIES})",
                    style = JoyaTextStyles.statusLabel.copy(fontSize = 11.sp),
                    color = colors.foreground
                )
                Text(
                    text = "Last updated: $lastUpdatedLabel",
                    style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp),
                    color = colors.secondary
                )
            }
            if (memories.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.action_clear),
                    style = JoyaTextStyles.actionLink.copy(fontSize = 11.sp),
                    color = colors.accentDanger,
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { pendingClearAllConfirm = true }
                        )
                        .padding(vertical = 6.dp, horizontal = 8.dp)
                )
            }
        }

        HorizontalDivider(thickness = hairline, color = colors.divider)

        if (filteredMemories.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (memories.isEmpty()) {
                        stringResource(R.string.memory_empty)
                    } else {
                        "No memories match \"$searchQuery\"."
                    },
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
                items(filteredMemories, key = { it.id }) { entry ->
                    MemoryEntryRow(
                        entry = entry,
                        onEditClick = {
                            editingItem = entry
                            editDraft = entry.fact
                            editError = null
                        },
                        onDeleteClick = { pendingDeleteItem = entry }
                    )
                    HorizontalDivider(thickness = hairline, color = colors.divider)
                }
            }
        }
    }

    if (pendingClearAllConfirm) {
        MonochromeConfirmDialog(
            title = stringResource(R.string.memory_clear_title),
            body = stringResource(R.string.memory_clear_body, memories.size),
            confirmLabel = stringResource(R.string.action_clear),
            cancelLabel = stringResource(R.string.action_cancel),
            onConfirm = {
                memoryStore.clearAll(confirmed = true)
                pendingClearAllConfirm = false
            },
            onDismiss = { pendingClearAllConfirm = false }
        )
    }

    pendingDeleteItem?.let { target ->
        MonochromeConfirmDialog(
            title = stringResource(R.string.memory_forget_title),
            body = "\"${target.fact}\"",
            confirmLabel = stringResource(R.string.action_delete),
            cancelLabel = stringResource(R.string.action_cancel),
            onConfirm = {
                memoryStore.deleteByIdDirect(target.id)
                pendingDeleteItem = null
            },
            onDismiss = { pendingDeleteItem = null }
        )
    }

    editingItem?.let { target ->
        AlertDialog(
            onDismissRequest = { editingItem = null },
            containerColor = colors.elevated,
            titleContentColor = colors.foreground,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    text = "Edit Memory",
                    style = JoyaTextStyles.rowTitle,
                    color = colors.accentCyan
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.background)
                            .border(hairline, colors.cardBorder, RoundedCornerShape(10.dp))
                            .padding(12.dp)
                    ) {
                        BasicTextField(
                            value = editDraft,
                            onValueChange = {
                                editDraft = it
                                editError = null
                            },
                            textStyle = JoyaTextStyles.bodyLight.copy(color = colors.foreground),
                            cursorBrush = SolidColor(colors.accentCyan),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (!editError.isNullOrBlank()) {
                        Text(
                            text = editError!!,
                            style = JoyaTextStyles.bodyLight.copy(fontSize = 11.5.sp),
                            color = colors.accentDanger
                        )
                    }
                }
            },
            confirmButton = {
                Text(
                    text = stringResource(R.string.action_save),
                    style = JoyaTextStyles.actionLink,
                    color = colors.accentCyan,
                    modifier = Modifier
                        .clickable {
                            when (
                                val res = memoryStore.rememberFact(
                                    fact = editDraft,
                                    category = target.category,
                                    memoryId = target.id,
                                    source = target.normalizedSource()
                                )
                            ) {
                                is MemoryOpResult.Saved -> editingItem = null
                                is MemoryOpResult.Error -> editError = res.hint
                                else -> editingItem = null
                            }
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
                        .clickable { editingItem = null }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        )
    }
}

@Composable
private fun MemoryEntryRow(
    entry: MemoryEntry,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val formattedDate = remember(entry.updatedAt) {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(entry.updatedAt))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${entry.category.lowercase()} • ${entry.normalizedSource()}",
                    style = JoyaTextStyles.statusLabel.copy(fontSize = 10.sp),
                    color = colors.accentCyan
                )
                Text(
                    text = formattedDate,
                    style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp),
                    color = colors.secondary
                )
            }
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = entry.fact,
                style = JoyaTextStyles.bodyLight,
                color = colors.foreground
            )
        }

        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = stringResource(R.string.action_edit),
                style = JoyaTextStyles.actionLink.copy(fontSize = 10.5.sp),
                color = colors.accentCyan,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = onEditClick
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
            Text(
                text = stringResource(R.string.action_delete),
                style = JoyaTextStyles.actionLink.copy(fontSize = 10.5.sp),
                color = colors.secondary,
                modifier = Modifier
                    .semantics { contentDescription = "Forget memory: ${entry.fact.take(40)}" }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = onDeleteClick
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun MonochromeConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    cancelLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevated,
        titleContentColor = colors.foreground,
        textContentColor = colors.secondary,
        modifier = Modifier.border(hairline, colors.cardBorder, RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                text = title,
                style = JoyaTextStyles.statusLabel,
                color = colors.foreground
            )
        },
        text = {
            Text(
                text = body,
                style = JoyaTextStyles.bodyLight,
                color = colors.secondary
            )
        },
        confirmButton = {
            Text(
                text = confirmLabel,
                style = JoyaTextStyles.actionLink,
                color = colors.accentDanger,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onConfirm
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        },
        dismissButton = {
            Text(
                text = cancelLabel,
                style = JoyaTextStyles.actionLink,
                color = colors.secondary,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = onDismiss
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            )
        }
    )
}

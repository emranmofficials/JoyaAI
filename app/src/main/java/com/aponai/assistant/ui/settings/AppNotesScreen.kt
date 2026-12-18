package com.aponai.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aponai.assistant.R
import com.aponai.assistant.data.AppNoteResult
import com.aponai.assistant.data.AppNotesStore
import com.aponai.assistant.ui.theme.JoyaTextStyles
import com.aponai.assistant.ui.theme.LocalJoyaColors

/**
 * Settings sub-screen for managing Freefall-inspired per-app custom instructions.
 */
@Composable
fun AppNotesScreen(
    enabled: Boolean,
    appNotesStore: AppNotesStore,
    onToggleEnabled: () -> Unit,
    onBack: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    val notesMap by appNotesStore.notes.collectAsStateWithLifecycle()

    var appInput by remember { mutableStateOf("") }
    var noteInput by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.settings_app_notes),
                style = JoyaTextStyles.statusLabel,
                color = colors.accentCyan
            )
            Text(
                text = stringResource(R.string.action_back),
                style = JoyaTextStyles.actionLink,
                color = colors.secondary,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = onBack
                    )
                    .padding(horizontal = 8.dp, vertical = 10.dp)
            )
        }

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
                        role = Role.Switch,
                        onClick = onToggleEnabled
                    )
                    .padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Use App Notes",
                        style = JoyaTextStyles.rowTitle,
                        color = colors.foreground
                    )
                    Text(
                        text = if (enabled) {
                            "Your AI Assistant follows your saved instructions when inside matching apps"
                        } else {
                            "Paused — notes are kept but not sent"
                        },
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 11.5.sp),
                        color = colors.secondary
                    )
                }
                MonochromeSwitch(checked = enabled)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.card)
                .border(hairline, colors.cardBorder, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "ADD PER-APP NOTE",
                style = JoyaTextStyles.statusLabel.copy(fontSize = 10.5.sp),
                color = colors.accentCyan
            )
            val fieldColors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = colors.foreground,
                unfocusedTextColor = colors.foreground,
                focusedBorderColor = colors.accentCyan,
                unfocusedBorderColor = colors.divider,
                cursorColor = colors.accentCyan,
                focusedPlaceholderColor = colors.secondary,
                unfocusedPlaceholderColor = colors.secondary
            )
            OutlinedTextField(
                value = appInput,
                onValueChange = { appInput = it; feedback = null },
                placeholder = { Text("App name (e.g. YouTube, WhatsApp)") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = noteInput,
                onValueChange = { noteInput = it; feedback = null },
                placeholder = { Text("Rule (e.g. Always search in Bangla first)") },
                maxLines = 3,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            feedback?.let { msg ->
                Text(
                    text = msg,
                    style = JoyaTextStyles.bodyLight.copy(fontSize = 11.5.sp),
                    color = colors.accentCyan
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    text = stringResource(R.string.action_save),
                    style = JoyaTextStyles.actionLink,
                    color = colors.accentCyan,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.elevated)
                        .border(hairline, colors.accentCyan.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button
                        ) {
                            when (val res = appNotesStore.addNote(appInput, noteInput)) {
                                is AppNoteResult.Saved -> {
                                    appInput = ""
                                    noteInput = ""
                                    feedback = "Saved note for ${res.appName}"
                                }
                                is AppNoteResult.Error -> {
                                    feedback = res.message
                                }
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.card)
                .border(hairline, colors.cardBorder, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "SAVED APP NOTES (${notesMap.size})",
                style = JoyaTextStyles.statusLabel.copy(fontSize = 10.5.sp),
                color = colors.accentCyan
            )
            if (notesMap.isEmpty()) {
                Text(
                    text = "No per-app notes added yet. You can guide how your assistant behaves in specific apps without changing global settings.",
                    style = JoyaTextStyles.bodyLight,
                    color = colors.secondary
                )
            } else {
                notesMap.entries.forEachIndexed { idx, (appName, items) ->
                    if (idx > 0) {
                        HorizontalDivider(thickness = hairline, color = colors.divider)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = appName,
                            style = JoyaTextStyles.rowTitle,
                            color = colors.foreground
                        )
                        Text(
                            text = stringResource(R.string.action_delete),
                            style = JoyaTextStyles.actionLink,
                            color = colors.secondary,
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button
                                ) {
                                    appNotesStore.removeApp(appName)
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                    items.forEachIndexed { noteIdx, note ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "• $note",
                                style = JoyaTextStyles.bodyLight,
                                color = colors.secondary,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Text(
                                text = "×",
                                style = JoyaTextStyles.actionLink,
                                color = colors.secondary,
                                modifier = Modifier
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Button
                                    ) {
                                        appNotesStore.removeSingleNote(appName, noteIdx)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

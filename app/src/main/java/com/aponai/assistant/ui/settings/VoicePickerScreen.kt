package com.aponai.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.aponai.assistant.data.JoyaVoice
import com.aponai.assistant.live.VoicePreviewPlayer
import com.aponai.assistant.service.JoyaController
import com.aponai.assistant.ui.theme.JoyaTextStyles
import com.aponai.assistant.ui.theme.LocalJoyaColors
import kotlinx.coroutines.launch

/**
 * Monochrome picker for the 8 Gemini Live voices with live audio preview per row.
 */
@Composable
fun VoicePickerScreen(
    selectedVoice: JoyaVoice,
    apiKey: String?,
    onSelectVoice: (JoyaVoice) -> Unit,
    onBack: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hairline = with(LocalDensity.current) { 1.toDp() }
    val previewPlayer = remember { VoicePreviewPlayer(context) }
    val controller = remember { JoyaController.get(context) }

    var previewingVoice by remember { mutableStateOf<JoyaVoice?>(null) }
    var statusNote by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            previewPlayer.stop()
            controller.resumeWakeWordAfterPreview()
        }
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
                text = "voice",
                style = JoyaTextStyles.statusLabel,
                color = colors.foreground
            )
            Text(
                text = "back",
                style = JoyaTextStyles.actionLink,
                color = colors.secondary,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onBack
                    )
                    .padding(4.dp)
            )
        }

        if (statusNote != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = statusNote.orEmpty(),
                style = JoyaTextStyles.statusLabel,
                color = colors.secondary
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(JoyaVoice.entries) { voice ->
                val isSelected = voice == selectedVoice
                val isPlaying = previewingVoice == voice

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            onSelectVoice(voice)
                        }
                        .padding(vertical = 20.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isSelected) "> ${voice.displayName}" else voice.displayName,
                        style = JoyaTextStyles.rowTitle,
                        color = if (isSelected) colors.foreground else colors.secondary
                    )

                    Text(
                        text = if (isPlaying) "playing" else "play",
                        style = JoyaTextStyles.actionLink,
                        color = colors.foreground,
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                onSelectVoice(voice)
                                if (apiKey.isNullOrBlank()) {
                                    statusNote = "add api key first"
                                    return@clickable
                                }
                                statusNote = null
                                previewingVoice = voice
                                controller.pauseWakeWordForPreview()
                                scope.launch {
                                    val configuredName = controller.assistantController.uiState.value
                                        .createdProfile?.assistantName
                                    val ok = previewPlayer.preview(
                                        apiKey = apiKey,
                                        voice = voice,
                                        assistantName = configuredName
                                    )
                                    if (previewingVoice == voice) {
                                        previewingVoice = null
                                        if (!ok) statusNote = "preview failed"
                                    }
                                    controller.resumeWakeWordAfterPreview()
                                }
                            }
                            .padding(4.dp)
                    )
                }
                HorizontalDivider(thickness = hairline, color = colors.divider)
            }
        }
    }
}

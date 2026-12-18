package com.aponai.assistant.ui.settings

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.core.content.ContextCompat
import com.aponai.assistant.R
import com.aponai.assistant.audio.SpeakerEmbeddingExtractor
import com.aponai.assistant.audio.SpeakerRecognitionEngine
import com.aponai.assistant.audio.SpeakerVerificationState
import com.aponai.assistant.ui.theme.JoyaTextStyles
import com.aponai.assistant.ui.theme.LocalJoyaColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings -> Voice Recognition (Speaker Identity):
 * - Separate from Speech-to-Text
 * - Guided 3-phrase Bengali voice enrollment processed purely in RAM -> encrypted embedding only
 * - Shows status, re-enroll / delete profile with confirmation, and clear probabilistic security notice
 */
@Composable
fun VoiceRecognitionScreen(
    enabled: Boolean,
    enrolled: Boolean,
    speakerState: SpeakerVerificationState,
    speakerEngine: SpeakerRecognitionEngine,
    onToggleEnabled: () -> Unit,
    onPauseWakeForEnroll: () -> Unit,
    onResumeWakeAfterEnroll: () -> Unit,
    onProfileChanged: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }

    val phrases = SpeakerRecognitionEngine.BENGALI_ENROLLMENT_PHRASES
    val recordedSamples = remember { mutableStateListOf<ShortArray>() }
    var currentPhraseIdx by remember { mutableIntStateOf(0) }
    var enrollingStep by remember { mutableStateOf(false) }
    var recordingNow by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var confirmDeleteOpen by remember { mutableStateOf(false) }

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
                text = stringResource(R.string.settings_voice_recognition),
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
                        text = stringResource(R.string.speaker_enable_title),
                        style = JoyaTextStyles.rowTitle,
                        color = colors.foreground
                    )
                    Text(
                        text = if (enrolled) speakerState.labelBn else SpeakerVerificationState.VOICE_PROFILE_NOT_ENROLLED.labelBn,
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 11.5.sp),
                        color = colors.accentCyan
                    )
                }
                MonochromeSwitch(checked = enabled)
            }

            HorizontalDivider(thickness = hairline, color = colors.divider)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Profile Status",
                    style = JoyaTextStyles.rowTitle,
                    color = colors.foreground
                )
                Text(
                    text = if (enrolled) speakerState.label else "Not Enrolled",
                    style = JoyaTextStyles.rowValue,
                    color = if (enrolled) colors.accentEmerald else colors.secondary
                )
            }
        }

        // Enrollment section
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
                text = "OWNER VOICE ENROLLMENT",
                style = JoyaTextStyles.statusLabel.copy(fontSize = 10.5.sp),
                color = colors.accentCyan
            )
            Text(
                text = "নিচের ৩টি বাংলা বাক্য স্পষ্টভাবে বলুন—আপনার কণ্ঠস্বরের এনক্রিপ্টেড ফিচার ডিভাইসে সেভ হবে (কোনো অডিও রেকর্ডিং সেভ হবে না)।",
                style = JoyaTextStyles.bodyLight.copy(fontSize = 12.5.sp),
                color = colors.secondary
            )

            if (!enrollingStep) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.accentCyan.copy(alpha = 0.14f))
                            .border(hairline, colors.accentCyan.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) {
                                val hasMic = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (!hasMic) {
                                    statusMessage = "মাইক্রোফোন পারমিশন প্রয়োজন।"
                                } else {
                                    recordedSamples.forEach { it.fill(0) }
                                    recordedSamples.clear()
                                    currentPhraseIdx = 0
                                    statusMessage = null
                                    enrollingStep = true
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = if (enrolled) "Re-enroll Voice" else "Register Voice",
                            style = JoyaTextStyles.actionLink.copy(fontSize = 11.sp),
                            color = colors.accentCyan
                        )
                    }

                    if (enrolled) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.elevated)
                                .border(hairline, colors.cardBorder, RoundedCornerShape(10.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button
                                ) { confirmDeleteOpen = true }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "Delete Profile",
                                style = JoyaTextStyles.actionLink.copy(fontSize = 11.sp),
                                color = colors.accentDanger
                            )
                        }
                    }
                }
            } else {
                val prompt = phrases[currentPhraseIdx]
                Text(
                    text = "বাক্য ${currentPhraseIdx + 1}/${phrases.size}: \"$prompt\"",
                    style = JoyaTextStyles.rowTitle,
                    color = colors.foreground
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.accentCyan.copy(alpha = 0.16f))
                            .border(hairline, colors.accentCyan.copy(alpha = 0.50f), RoundedCornerShape(10.dp))
                            .clickable(
                                enabled = !recordingNow,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                recordingNow = true
                                statusMessage = "শুনছি... এখন বলুন।"
                                scope.launch {
                                    onPauseWakeForEnroll()
                                    val captured = withContext(Dispatchers.IO) {
                                        recordShortPhraseSamples()
                                    }
                                    onResumeWakeAfterEnroll()
                                    recordingNow = false
                                    if (captured == null) {
                                        statusMessage = "মাইক্রোফোন থেকে অডিও পাওয়া যায়নি।"
                                    } else {
                                        recordedSamples.add(captured)
                                        if (currentPhraseIdx + 1 < phrases.size) {
                                            currentPhraseIdx++
                                            statusMessage = "ধন্যবাদ! পরের বাক্যটি বলুন।"
                                        } else {
                                            val result = speakerEngine.enrollFromPhrases(recordedSamples.toList())
                                            recordedSamples.clear()
                                            enrollingStep = false
                                            statusMessage = if (result.isSuccess) {
                                                onProfileChanged()
                                                "ভয়েস প্রোফাইল সফলভাবে এনক্রিপ্টেড অবস্থায় সেভ হয়েছে।"
                                            } else {
                                                "পর্যাপ্ত স্পষ্ট ভয়েস পাওয়া যায়নি। আবার চেষ্টা করুন।"
                                            }
                                        }
                                    }
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = if (recordingNow) "Recording..." else "Tap & Speak (~2.5s)",
                            style = JoyaTextStyles.actionLink.copy(fontSize = 11.sp),
                            color = colors.accentCyan
                        )
                    }

                    Text(
                        text = stringResource(R.string.action_cancel),
                        style = JoyaTextStyles.actionLink.copy(fontSize = 11.sp),
                        color = colors.secondary,
                        modifier = Modifier
                            .clickable(enabled = !recordingNow) {
                                recordedSamples.forEach { it.fill(0) }
                                recordedSamples.clear()
                                enrollingStep = false
                                statusMessage = null
                            }
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                    )
                }
            }

            if (!statusMessage.isNullOrBlank()) {
                Text(
                    text = statusMessage!!,
                    style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp),
                    color = colors.accentCyan
                )
            }
        }

        // Security & Privacy Notice
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.elevated)
                .border(hairline, colors.cardBorder, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "SECURITY & LIMITATIONS",
                style = JoyaTextStyles.statusLabel.copy(fontSize = 10.5.sp),
                color = colors.accentCyan
            )
            Text(
                text = SpeakerRecognitionEngine.LIMITATION_NOTICE_BN,
                style = JoyaTextStyles.bodyLight,
                color = colors.foreground
            )
            Text(
                text = SpeakerRecognitionEngine.LIMITATION_NOTICE_EN,
                style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp),
                color = colors.secondary
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
    }

    if (confirmDeleteOpen) {
        AlertDialog(
            onDismissRequest = { confirmDeleteOpen = false },
            containerColor = colors.elevated,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    text = "Delete Voice Profile?",
                    style = JoyaTextStyles.statusLabel,
                    color = colors.foreground
                )
            },
            text = {
                Text(
                    text = "Remove your saved encrypted voice embedding from this device?",
                    style = JoyaTextStyles.bodyLight,
                    color = colors.secondary
                )
            },
            confirmButton = {
                Text(
                    text = stringResource(R.string.action_delete),
                    style = JoyaTextStyles.actionLink,
                    color = colors.accentDanger,
                    modifier = Modifier
                        .clickable {
                            speakerEngine.deleteVoiceProfile()
                            onProfileChanged()
                            confirmDeleteOpen = false
                            statusMessage = "ভয়েস প্রোফাইল মুছে ফেলা হয়েছে।"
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
                        .clickable { confirmDeleteOpen = false }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        )
    }
}

@SuppressLint("MissingPermission")
private fun recordShortPhraseSamples(): ShortArray? {
    val sr = SpeakerEmbeddingExtractor.SAMPLE_RATE
    val targetSamples = sr * 2 + sr / 2 // 2.5 seconds
    val minBuf = AudioRecord.getMinBufferSize(
        sr,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT
    ).coerceAtLeast(3200)

    val recorder = runCatching {
        AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            sr,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf * 2
        )
    }.getOrNull() ?: return null

    if (recorder.state != AudioRecord.STATE_INITIALIZED) {
        recorder.release()
        return null
    }

    val out = ShortArray(targetSamples)
    var collected = 0
    return try {
        recorder.startRecording()
        val chunk = ShortArray(1600)
        while (collected < targetSamples) {
            val read = recorder.read(chunk, 0, minOf(chunk.size, targetSamples - collected))
            if (read <= 0) break
            System.arraycopy(chunk, 0, out, collected, read)
            collected += read
        }
        if (collected >= sr / 2) out.copyOf(collected) else null
    } catch (_: Throwable) {
        null
    } finally {
        runCatching { recorder.stop() }
        runCatching { recorder.release() }
    }
}

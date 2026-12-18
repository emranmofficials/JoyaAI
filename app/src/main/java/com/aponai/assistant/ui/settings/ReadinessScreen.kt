package com.aponai.assistant.ui.settings

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aponai.assistant.R
import com.aponai.assistant.data.AppLogger
import com.aponai.assistant.data.DiagnosticReportFacts
import com.aponai.assistant.data.DiagnosticsReport
import com.aponai.assistant.data.JoyaSettingsState
import com.aponai.assistant.data.ReadinessSeverity
import com.aponai.assistant.service.JoyaAccessibilityService
import com.aponai.assistant.ui.theme.JoyaTextStyles
import com.aponai.assistant.ui.theme.LocalJoyaColors

/**
 * Live Readiness Checker & Sanitized Diagnostic Report exporter
 * (adapted from Freefall InputReadiness + DiagnosticReport).
 */
@Composable
fun ReadinessScreen(
    settingsState: JoyaSettingsState,
    appNotesCount: Int,
    isWakeWordRunning: () -> Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }

    var refreshNonce by remember { mutableIntStateOf(0) }
    var copiedNotice by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshNonce++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val readiness = remember(settingsState, refreshNonce) {
        val micOk = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val contactsOk = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        DiagnosticsReport.evaluateReadiness(
            hasApiKey = settingsState.hasApiKey,
            micPermissionGranted = micOk,
            contactsPermissionGranted = contactsOk,
            notificationsPermissionGranted = notifOk,
            accessibilitySettingEnabled = JoyaAccessibilityService.isEnabled(context),
            accessibilityLiveConnected = JoyaAccessibilityService.instance != null,
            screenUnderstandingEnabled = settingsState.screenUnderstandingEnabled,
            wakeWordEnabled = settingsState.wakeWordEnabled,
            wakeWordRunning = isWakeWordRunning()
        )
    }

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
                text = stringResource(R.string.settings_readiness),
                style = JoyaTextStyles.statusLabel,
                color = colors.accentCyan
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
                        .padding(horizontal = 6.dp, vertical = 8.dp)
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
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ReadinessCheckRow("Gemini API Key", readiness.hasApiKey)
            ReadinessCheckRow("Microphone", readiness.micPermissionGranted)
            ReadinessCheckRow("Wake Listener Active", readiness.wakeWordRunning, inactiveLabel = if (settingsState.wakeWordEnabled) "idle" else "off")
            ReadinessCheckRow("Accessibility Setting", readiness.accessibilitySettingEnabled)
            ReadinessCheckRow("Accessibility Live Service", readiness.accessibilityLiveConnected)
            ReadinessCheckRow("Screen Understanding", readiness.screenUnderstandingEnabled)
            ReadinessCheckRow("Contacts", readiness.contactsPermissionGranted)
            ReadinessCheckRow("Notifications", readiness.notificationsPermissionGranted)
        }

        if (readiness.problems.isNotEmpty()) {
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
                    text = "RECOMMENDED FIXES (${readiness.problems.size})",
                    style = JoyaTextStyles.statusLabel.copy(fontSize = 10.5.sp),
                    color = colors.accentCyan
                )
                readiness.problems.forEachIndexed { idx, problem ->
                    if (idx > 0) {
                        HorizontalDivider(thickness = hairline, color = colors.divider)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "[${if (problem.severity == ReadinessSeverity.REQUIRED) "REQUIRED" else "RECOMMENDED"}] ${problem.title}",
                            style = JoyaTextStyles.rowTitle.copy(fontSize = 13.5.sp),
                            color = colors.foreground
                        )
                        Text(
                            text = problem.detail,
                            style = JoyaTextStyles.bodyLight.copy(fontSize = 11.5.sp),
                            color = colors.secondary
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Accessibility",
                style = JoyaTextStyles.actionLink,
                color = colors.foreground,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.card)
                    .border(hairline, colors.cardBorder, RoundedCornerShape(12.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button
                    ) {
                        runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    }
                    .padding(vertical = 12.dp, horizontal = 12.dp)
            )
            Text(
                text = if (copiedNotice) {
                    stringResource(R.string.logs_report_copied)
                } else {
                    stringResource(R.string.logs_copy_report)
                },
                style = JoyaTextStyles.actionLink,
                color = colors.accentCyan,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.card)
                    .border(hairline, colors.accentCyan.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button
                    ) {
                        val (verName, verCode) = resolveInstalledVersionParts(context)
                        val facts = DiagnosticReportFacts(
                            appVersion = verName,
                            versionCode = verCode,
                            androidSdk = Build.VERSION.SDK_INT,
                            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                            language = settingsState.language,
                            personalityMode = settingsState.personalityMode.storageKey,
                            voiceName = settingsState.voice.apiName,
                            wakeWordEnabled = settingsState.wakeWordEnabled,
                            screenUnderstandingEnabled = settingsState.screenUnderstandingEnabled,
                            memoryEnabled = settingsState.memoryEnabled,
                            appNotesCount = appNotesCount,
                            readiness = readiness
                        )
                        val report = DiagnosticsReport.buildSanitizedDiagnosticReport(
                            facts = facts,
                            logs = AppLogger.snapshot()
                        )
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cb?.setPrimaryClip(ClipData.newPlainText("Apon AI Diagnostic Report", report))
                        copiedNotice = true
                    }
                    .padding(vertical = 12.dp, horizontal = 12.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun ReadinessCheckRow(
    title: String,
    ready: Boolean,
    inactiveLabel: String = "off"
) {
    val colors = LocalJoyaColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = JoyaTextStyles.bodyLight,
            color = colors.foreground
        )
        Text(
            text = if (ready) "ready" else inactiveLabel,
            style = JoyaTextStyles.statusLabel.copy(fontSize = 10.5.sp),
            color = if (ready) colors.accentCyan else colors.secondary
        )
    }
}

package com.joyaai.assistant.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.joyaai.assistant.R
import com.joyaai.assistant.data.JoyaSettingsState
import com.joyaai.assistant.notifications.PushDispatchOutcome
import com.joyaai.assistant.ui.theme.JoyaTextStyles
import com.joyaai.assistant.ui.theme.LocalJoyaColors

/**
 * Push & Reminder Notification control panel:
 * - OS POST_NOTIFICATIONS permission status + quick Android settings launcher
 * - Push Notifications master toggle, Background GitHub Update Alerts toggle, Sound/Vibration toggle
 * - Send Test Push trigger & Hybrid FCM readiness summary
 */
@Composable
fun NotificationSettingsScreen(
    settingsState: JoyaSettingsState,
    onTogglePushNotifications: (Boolean) -> Unit,
    onToggleUpdateAlerts: (Boolean) -> Unit,
    onToggleSound: (Boolean) -> Unit,
    onSendTestPush: () -> PushDispatchOutcome?,
    onBack: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val hairline = with(LocalDensity.current) { 1.toDp() }

    fun checkOsPermission(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    var osPermissionGranted by remember { mutableStateOf(checkOsPermission()) }
    var testFeedback by remember { mutableStateOf<Pair<Boolean, Int>?>(null) }

    val openSystemNotificationSettings = remember(context) {
        {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }.onFailure {
                val fallback = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(fallback) }
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val effective = granted || checkOsPermission()
        osPermissionGranted = effective
        if (!effective) {
            openSystemNotificationSettings()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                osPermissionGranted = checkOsPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.settings_notifications),
                style = JoyaTextStyles.statusLabel,
                color = colors.foreground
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
                .clip(RoundedCornerShape(14.dp))
                .background(colors.card)
                .border(hairline, colors.cardBorder, RoundedCornerShape(14.dp))
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        enabled = !osPermissionGranted,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button
                    ) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            openSystemNotificationSettings()
                        }
                    }
                    .padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.notif_os_permission),
                    style = JoyaTextStyles.rowTitle,
                    color = colors.foreground
                )
                Text(
                    text = if (osPermissionGranted) {
                        stringResource(R.string.update_permission_granted)
                    } else {
                        stringResource(R.string.update_permission_missing)
                    },
                    style = JoyaTextStyles.rowValue,
                    color = if (osPermissionGranted) colors.accentEmerald else colors.accentCyan
                )
            }
            HorizontalDivider(thickness = hairline, color = colors.divider)

            NotifSwitchRow(
                title = stringResource(R.string.notif_master_toggle),
                subtitle = stringResource(R.string.notif_master_sub),
                checked = settingsState.pushNotificationsEnabled,
                onCheckedChange = onTogglePushNotifications
            )
            HorizontalDivider(thickness = hairline, color = colors.divider)

            NotifSwitchRow(
                title = stringResource(R.string.notif_update_alerts_toggle),
                subtitle = stringResource(R.string.notif_update_alerts_sub),
                checked = settingsState.updateAlertsEnabled,
                onCheckedChange = onToggleUpdateAlerts
            )
            HorizontalDivider(thickness = hairline, color = colors.divider)

            NotifSwitchRow(
                title = stringResource(R.string.notif_sound_toggle),
                subtitle = stringResource(R.string.notif_sound_sub),
                checked = settingsState.notificationSoundEnabled,
                onCheckedChange = onToggleSound
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.card)
                .border(hairline, colors.cardBorder, RoundedCornerShape(14.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(R.string.notif_hybrid_title),
                style = JoyaTextStyles.rowTitle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                color = colors.accentCyan
            )
            Text(
                text = stringResource(R.string.notif_hybrid_detail),
                style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp, lineHeight = 17.sp),
                color = colors.secondary
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Brush.linearGradient(listOf(colors.accentCyan, colors.accentPurple)))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button
                ) {
                    val outcome = onSendTestPush()
                    val posted = outcome?.postedToTray ?: true
                    testFeedback = posted to if (posted) {
                        R.string.notif_test_sent_msg
                    } else {
                        R.string.notif_permission_needed_toast
                    }
                    osPermissionGranted = checkOsPermission()
                }
                .padding(horizontal = 20.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.notif_test_push_btn),
                style = JoyaTextStyles.actionLink.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                color = Color(0xFF040711)
            )
        }

        testFeedback?.let { (posted, msgRes) ->
            Text(
                text = stringResource(msgRes),
                style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp),
                color = if (posted) colors.accentEmerald else colors.accentCyan
            )
        }
    }
}

@Composable
private fun NotifSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalJoyaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Switch
            ) { onCheckedChange(!checked) }
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = JoyaTextStyles.rowTitle,
                color = colors.foreground
            )
            Text(
                text = subtitle,
                style = JoyaTextStyles.bodyLight.copy(fontSize = 11.5.sp),
                color = colors.secondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.background,
                checkedTrackColor = colors.accentCyan,
                uncheckedThumbColor = colors.secondary,
                uncheckedTrackColor = colors.divider
            )
        )
    }
}

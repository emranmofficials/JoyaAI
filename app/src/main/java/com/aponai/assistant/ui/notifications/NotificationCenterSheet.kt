package com.aponai.assistant.ui.notifications

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.aponai.assistant.R
import com.aponai.assistant.notifications.NotificationPolicy
import com.aponai.assistant.notifications.PushNotificationItem
import com.aponai.assistant.notifications.PushSource
import com.aponai.assistant.ui.theme.JoyaTextStyles
import com.aponai.assistant.ui.theme.LocalJoyaColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Glassmorphic Notification Inbox / Center overlay launched from the header Bell icon
 * or when tapping a system push notification.
 */
@Composable
fun NotificationCenterSheet(
    visible: Boolean,
    notifications: List<PushNotificationItem>,
    unreadCount: Int,
    onDismiss: () -> Unit,
    onNotificationTap: (PushNotificationItem) -> Unit,
    onDeleteNotification: (String) -> Unit,
    onMarkAllRead: () -> Unit,
    onClearAll: () -> Unit,
    onSendTestPush: () -> Unit,
    onScheduleQuickReminder: () -> Unit = {},
    onOpenNotificationSettings: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val context = LocalContext.current
    val hairline = with(LocalDensity.current) { 1.toDp() }

    fun hasPostNotificationPermission(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    var osPermissionGranted by remember { mutableStateOf(hasPostNotificationPermission()) }
    LaunchedEffect(visible) {
        if (visible) {
            osPermissionGranted = hasPostNotificationPermission()
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val effective = granted || hasPostNotificationPermission()
        osPermissionGranted = effective
        if (!effective) {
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

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(170)),
        exit = fadeOut(tween(140))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF020409).copy(alpha = 0.74f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() },
            contentAlignment = Alignment.BottomCenter
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = slideInVertically(tween(220)) { it / 2 },
                exit = slideOutVertically(tween(160)) { it / 2 }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.82f)
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(Color(0xFF061312).copy(alpha = 0.97f))
                        .border(
                            hairline,
                            colors.accentCyan.copy(alpha = 0.32f),
                            RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Header row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.notif_center_title),
                                    style = JoyaTextStyles.rowTitle.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
                                    color = colors.foreground
                                )
                                if (unreadCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(colors.accentCyan.copy(alpha = 0.20f))
                                            .border(hairline, colors.accentCyan.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "$unreadCount",
                                            style = JoyaTextStyles.bodyLight.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold),
                                            color = colors.accentCyan
                                        )
                                    }
                                }
                            }
                            Text(
                                text = stringResource(R.string.notif_center_subtitle),
                                style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp),
                                color = colors.secondary
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .border(hairline, colors.cardBorder, RoundedCornerShape(999.dp))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Button
                                    ) {
                                        onDismiss()
                                        onOpenNotificationSettings()
                                    }
                                    .padding(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.notif_settings_short),
                                    style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                                    color = colors.accentCyan
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Button,
                                        onClick = onDismiss
                                    )
                                    .padding(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.notif_close),
                                    style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp),
                                    color = colors.foreground
                                )
                            }
                        }
                    }

                    // Quick Action Strip: Permission (if needed) / Mark All Read / Clear All / Reminder / Test Push
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!osPermissionGranted) {
                            ActionChipPill(
                                label = stringResource(R.string.notif_request_permission_btn),
                                accent = colors.accentCyan,
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }
                            )
                        }
                        if (unreadCount > 0) {
                            ActionChipPill(
                                label = stringResource(R.string.notif_mark_all_read),
                                accent = colors.accentCyan,
                                onClick = onMarkAllRead
                            )
                        }
                        if (notifications.isNotEmpty()) {
                            ActionChipPill(
                                label = stringResource(R.string.notif_clear_all),
                                accent = colors.secondary,
                                onClick = onClearAll
                            )
                        }
                        ActionChipPill(
                            label = stringResource(R.string.notif_quick_reminder_btn),
                            accent = colors.accentEmerald,
                            onClick = onScheduleQuickReminder
                        )
                        ActionChipPill(
                            label = stringResource(R.string.notif_test_push_btn),
                            accent = colors.accentPurple,
                            onClick = onSendTestPush
                        )
                    }

                    if (notifications.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.notif_empty_title),
                                    style = JoyaTextStyles.rowTitle.copy(fontSize = 14.5.sp, fontWeight = FontWeight.Bold),
                                    color = colors.foreground
                                )
                                Text(
                                    text = stringResource(R.string.notif_empty_body),
                                    style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp),
                                    color = colors.secondary
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            items(notifications, key = { it.id }) { item ->
                                NotificationCardRow(
                                    item = item,
                                    onTap = { onNotificationTap(item) },
                                    onDelete = { onDeleteNotification(item.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionChipPill(
    label: String,
    accent: Color,
    onClick: () -> Unit
) {
    val hairline = with(LocalDensity.current) { 1.toDp() }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(accent.copy(alpha = 0.12f))
            .border(hairline, accent.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 11.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            style = JoyaTextStyles.bodyLight.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
            color = accent
        )
    }
}

@Composable
private fun NotificationCardRow(
    item: PushNotificationItem,
    onTap: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    val (sourceLabel, sourceAccent) = when (item.source) {
        PushSource.APP_UPDATE -> "আপডেট" to colors.accentEmerald
        PushSource.REMINDER -> "রিমাইন্ডার" to colors.accentCyan
        PushSource.TASK_ALERT -> "টাস্ক" to colors.accentPurple
        PushSource.REMOTE_FCM -> "ক্লাউড পুশ" to colors.accentCyan
        PushSource.SYSTEM -> "সিস্টেম" to colors.secondary
    }
    val timeText = remember(item.createdAtMs) {
        SimpleDateFormat("MMM d, hh:mm a", Locale.US).format(Date(item.createdAtMs))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (!item.isRead) {
                    Brush.linearGradient(
                        listOf(
                            sourceAccent.copy(alpha = 0.11f),
                            Color.White.copy(alpha = 0.045f)
                        )
                    )
                } else {
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.04f),
                            Color.White.copy(alpha = 0.025f)
                        )
                    )
                }
            )
            .border(
                hairline,
                if (!item.isRead) sourceAccent.copy(alpha = 0.35f) else colors.cardBorder,
                RoundedCornerShape(18.dp)
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onTap
            )
            .padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                if (!item.isRead) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(sourceAccent)
                    )
                }
                Text(
                    text = sourceLabel,
                    style = JoyaTextStyles.bodyLight.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    color = sourceAccent
                )
                Text(
                    text = "· $timeText",
                    style = JoyaTextStyles.bodyLight.copy(fontSize = 10.sp),
                    color = colors.secondary
                )
            }

            Text(
                text = "✕",
                style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp),
                color = colors.secondary,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = onDelete
                    )
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )
        }

        Text(
            text = item.title,
            style = JoyaTextStyles.rowTitle.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Bold),
            color = colors.foreground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = item.body,
            style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp, lineHeight = 17.sp),
            color = colors.secondary
        )

        if (item.actionRoute == NotificationPolicy.ACTION_ROUTE_UPDATE) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "অ্যাপ আপডেট পেজ খুলতে ট্যাপ করুন →",
                style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                color = colors.accentEmerald
            )
        }
    }
}

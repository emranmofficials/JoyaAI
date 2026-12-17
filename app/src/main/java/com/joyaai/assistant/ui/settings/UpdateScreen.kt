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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.joyaai.assistant.R
import com.joyaai.assistant.ui.theme.JoyaTextStyles
import com.joyaai.assistant.ui.theme.LocalJoyaColors
import com.joyaai.assistant.update.AppUpdaterPolicy
import com.joyaai.assistant.update.GitHubAppUpdater
import com.joyaai.assistant.update.UpdateCheckResult
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun formatLastUpdateCheck(timestampMs: Long, neverLabel: String): String {
    if (timestampMs <= 0L) return neverLabel
    return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(timestampMs))
}

/**
 * Monochrome In-App Update screen backed by GitHub Releases (`emranmofficials/JoyaAI`)
 * with real release checks, progress-tracked APK download, Unknown Sources permission flow,
 * and Android Package Installer launch.
 */
@Composable
fun UpdateScreen(
    installedVersion: String,
    lastCheckedMs: Long,
    onRecordCheck: (Long) -> Unit,
    onBack: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val updater = remember(context) { GitHubAppUpdater(context) }

    val neverLabel = stringResource(R.string.update_never_checked)
    val checkingLabel = stringResource(R.string.update_checking)
    val upToDateLabel = stringResource(R.string.update_up_to_date)
    val availableBadge = stringResource(R.string.update_available_badge)
    val permGrantedLabel = stringResource(R.string.update_permission_granted)
    val permMissingLabel = stringResource(R.string.update_permission_missing)

    var isChecking by remember { mutableStateOf(false) }
    var checkResult by remember { mutableStateOf<UpdateCheckResult?>(null) }
    var isDownloading by remember { mutableStateOf(false) }
    var downloadedBytes by remember { mutableLongStateOf(0L) }
    var totalBytes by remember { mutableLongStateOf(0L) }
    var downloadedApk by remember { mutableStateOf<File?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var canInstall by remember { mutableStateOf(updater.canInstallPackages()) }

    DisposableEffect(lifecycleOwner, updater) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canInstall = updater.canInstallPackages()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val statusText = when {
        isChecking -> checkingLabel
        isDownloading -> stringResource(R.string.update_downloading)
        errorMessage != null -> errorMessage!!
        else -> when (val res = checkResult) {
            null -> "GitHub Releases"
            is UpdateCheckResult.UpdateAvailable -> "$availableBadge (${res.release.tagName})"
            is UpdateCheckResult.UpToDate -> upToDateLabel
            is UpdateCheckResult.Error -> res.message
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.settings_update),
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

        Spacer(modifier = Modifier.height(20.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.card)
                .border(hairline, colors.cardBorder, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp)
        ) {
            UpdateInfoRow(
                label = stringResource(R.string.update_current_version),
                value = installedVersion
            )
            HorizontalDivider(thickness = hairline, color = colors.divider)
            UpdateInfoRow(
                label = stringResource(R.string.update_last_checked),
                value = formatLastUpdateCheck(lastCheckedMs, neverLabel)
            )
            HorizontalDivider(thickness = hairline, color = colors.divider)
            UpdateInfoRow(
                label = stringResource(R.string.update_source_label),
                value = "${AppUpdaterPolicy.GITHUB_OWNER}/${AppUpdaterPolicy.GITHUB_REPO}"
            )
            HorizontalDivider(thickness = hairline, color = colors.divider)
            UpdateInfoRow(
                label = stringResource(R.string.update_install_permission),
                value = if (canInstall) permGrantedLabel else permMissingLabel,
                valueColor = if (canInstall) colors.accentEmerald else colors.accentCyan,
                onClick = if (canInstall) null else ({ updater.openInstallPermissionSettings() })
            )
            HorizontalDivider(thickness = hairline, color = colors.divider)
            UpdateInfoRow(
                label = stringResource(R.string.update_status_label),
                value = statusText
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = stringResource(R.string.update_status_detail),
            style = JoyaTextStyles.bodyLight,
            color = colors.secondary
        )

        val available = (checkResult as? UpdateCheckResult.UpdateAvailable)?.release
        if (available != null) {
            Spacer(modifier = Modifier.height(18.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface)
                    .border(hairline, colors.foreground.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = available.title,
                        style = JoyaTextStyles.rowTitle,
                        color = colors.foreground
                    )
                    Text(
                        text = AppUpdaterPolicy.formatFileSize(available.apkSizeBytes),
                        style = JoyaTextStyles.rowValue,
                        color = colors.secondary
                    )
                }

                if (available.releaseNotes.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = available.releaseNotes.take(400),
                        style = JoyaTextStyles.bodyLight,
                        color = colors.secondary
                    )
                }

                if (isDownloading) {
                    Spacer(modifier = Modifier.height(14.dp))
                    val ratio = if (totalBytes > 0L) {
                        (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.divider)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(ratio)
                                .fillMaxHeight()
                                .background(colors.foreground)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    val pct = (ratio * 100f).toInt()
                    Text(
                        text = "$pct% (${AppUpdaterPolicy.formatFileSize(downloadedBytes)})",
                        style = JoyaTextStyles.rowValue,
                        color = colors.secondary
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                val actionLabel = when {
                    !canInstall -> permMissingLabel
                    downloadedApk != null -> stringResource(R.string.update_install_now)
                    isDownloading -> stringResource(R.string.update_downloading)
                    else -> stringResource(R.string.update_download_install)
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isDownloading) colors.divider else colors.foreground)
                        .clickable(
                            enabled = !isDownloading,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button
                        ) {
                            errorMessage = null
                            if (!canInstall) {
                                updater.openInstallPermissionSettings()
                                return@clickable
                            }
                            val readyApk = downloadedApk
                            if (readyApk != null && readyApk.exists()) {
                                updater.launchApkInstaller(readyApk)
                                    .onFailure { errorMessage = it.message ?: "Installer error" }
                            } else {
                                scope.launch {
                                    isDownloading = true
                                    downloadedBytes = 0L
                                    totalBytes = available.apkSizeBytes
                                    val result = updater.downloadApk(available) { dl, total ->
                                        downloadedBytes = dl
                                        if (total > 0L) totalBytes = total
                                    }
                                    isDownloading = false
                                    result.onSuccess { apkFile ->
                                        downloadedApk = apkFile
                                        updater.launchApkInstaller(apkFile)
                                            .onFailure { errorMessage = it.message ?: "Installer error" }
                                    }.onFailure { err ->
                                        errorMessage = err.message ?: "Download failed"
                                    }
                                }
                            }
                        }
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = actionLabel,
                        style = JoyaTextStyles.actionLink.copy(fontSize = 11.sp, letterSpacing = 1.4.sp),
                        color = colors.background
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(if (isChecking || isDownloading) colors.divider else colors.foreground)
                .clickable(
                    enabled = !isChecking && !isDownloading,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button
                ) {
                    scope.launch {
                        isChecking = true
                        errorMessage = null
                        downloadedApk = null
                        val result = updater.checkLatestRelease(installedVersion)
                        checkResult = result
                        if (result is UpdateCheckResult.Error) {
                            errorMessage = result.message
                        }
                        onRecordCheck(System.currentTimeMillis())
                        isChecking = false
                    }
                }
                .padding(horizontal = 20.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (isChecking) checkingLabel else stringResource(R.string.update_check_action),
                style = JoyaTextStyles.actionLink.copy(fontSize = 11.sp, letterSpacing = 1.6.sp),
                color = colors.background
            )
        }
    }
}

@Composable
private fun UpdateInfoRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = LocalJoyaColors.current.secondary,
    onClick: (() -> Unit)? = null
) {
    val colors = LocalJoyaColors.current
    val baseModifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 14.dp)
    val rowModifier = if (onClick != null) {
        Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(vertical = 14.dp)
    } else {
        baseModifier
    }
    Row(
        modifier = rowModifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = JoyaTextStyles.rowTitle,
            color = colors.foreground
        )
        Text(
            text = value,
            style = JoyaTextStyles.rowValue,
            color = valueColor
        )
    }
}

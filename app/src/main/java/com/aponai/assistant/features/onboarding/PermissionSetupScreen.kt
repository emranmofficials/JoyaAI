package com.aponai.assistant.features.onboarding

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aponai.assistant.R
import com.aponai.assistant.service.JoyaAccessibilityService
import com.aponai.assistant.ui.theme.AponShapeTokens
import com.aponai.assistant.ui.theme.AponSpacingTokens
import com.aponai.assistant.ui.theme.AponTypographyTokens
import com.aponai.assistant.ui.theme.LocalJoyaColors

/**
 * Dedicated, skippable Permission Setup step. Runtime permission dialogs are requested
 * only here (never duplicated by the Assistant Wizard's informational step), only after
 * the user taps Allow on that card. Denials never crash or nag; Photos/Media relies on
 * Android's system picker instead of broad storage permissions.
 */
@Composable
fun PermissionSetupScreen(
    statuses: Map<String, String>,
    onPermissionStatusChanged: (OnboardingPermissionId, PermissionStatus) -> Unit,
    onContinue: (Map<String, String>) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    topContent: (@Composable () -> Unit)? = null
) {
    val colors = LocalJoyaColors.current
    val context = LocalContext.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    val apiLevel = remember { Build.VERSION.SDK_INT }
    val lifecycleOwner = LocalLifecycleOwner.current

    var localStatuses by remember(statuses) { mutableStateOf(statuses) }
    var permissionRevision by remember { mutableIntStateOf(0) }
    var pendingPermissionId by remember { mutableStateOf<OnboardingPermissionId?>(null) }
    var pickerMessageRes by remember { mutableStateOf<Int?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permissionRevision++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun applyDecision(id: OnboardingPermissionId, status: PermissionStatus) {
        localStatuses = localStatuses + (id.key to status.key)
        onPermissionStatusChanged(id, status)
    }

    fun isSystemGranted(id: OnboardingPermissionId): Boolean = when (id) {
        OnboardingPermissionId.MICROPHONE ->
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        OnboardingPermissionId.CAMERA ->
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        OnboardingPermissionId.NOTIFICATIONS ->
            if (apiLevel >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        OnboardingPermissionId.CONTACTS ->
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        OnboardingPermissionId.PHONE ->
            ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        OnboardingPermissionId.ACCESSIBILITY -> isAccessibilityServiceEnabled(context)
        OnboardingPermissionId.PHOTOS_MEDIA -> false
    }

    val runtimePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val id = pendingPermissionId
        pendingPermissionId = null
        permissionRevision++
        if (id != null) {
            applyDecision(id, if (granted) PermissionStatus.GRANTED else PermissionStatus.DENIED)
        }
    }

    val pickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        pickerMessageRes = if (uri != null) {
            R.string.onboarding_perm_picker_result
        } else {
            R.string.onboarding_perm_picker_canceled
        }
        applyDecision(OnboardingPermissionId.PHOTOS_MEDIA, PermissionStatus.NOT_REQUIRED)
    }

    fun launchPermissionRequest(id: OnboardingPermissionId) {
        val permission = when (id) {
            OnboardingPermissionId.MICROPHONE -> Manifest.permission.RECORD_AUDIO
            OnboardingPermissionId.NOTIFICATIONS -> Manifest.permission.POST_NOTIFICATIONS
            OnboardingPermissionId.CAMERA -> Manifest.permission.CAMERA
            OnboardingPermissionId.CONTACTS -> Manifest.permission.READ_CONTACTS
            OnboardingPermissionId.PHONE -> Manifest.permission.CALL_PHONE
            else -> null
        } ?: return
        if (!PermissionRequirementMatrix.isRuntimeRequestable(id, apiLevel)) return
        pendingPermissionId = id
        runCatching { runtimePermissionLauncher.launch(permission) }
            .onFailure {
                pendingPermissionId = null
                applyDecision(id, PermissionStatus.DENIED)
            }
    }

    fun finalStatuses(): Map<String, String> {
        val resolved = buildMap {
            OnboardingPermissionId.entries.forEach { id ->
                val status = PermissionSetupPolicy.resolveCardStatus(
                    id = id,
                    storedStatus = localStatuses[id.key],
                    systemGranted = isSystemGranted(id),
                    apiLevel = apiLevel
                )
                if (status != PermissionStatus.NOT_REQUESTED) {
                    put(id.key, status.key)
                }
            }
        }
        return PermissionSetupPolicy.markUndecidedSkipped(resolved, apiLevel)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AponSpacingTokens.md, vertical = AponSpacingTokens.md),
            verticalArrangement = Arrangement.spacedBy(AponSpacingTokens.xs)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start
            ) {
                TextButton(onClick = onBack) {
                    Text(
                        text = "← ${stringResource(R.string.onboarding_back_btn)}",
                        color = colors.secondary
                    )
                }
            }
            OnboardingProgressHeader(step = OnboardingStep.PERMISSIONS)
            Spacer(modifier = Modifier.height(AponSpacingTokens.sm))
            Text(
                text = stringResource(R.string.onboarding_permission_setup_title),
                style = AponTypographyTokens.headline,
                color = colors.foreground
            )
            Text(
                text = stringResource(R.string.onboarding_permission_setup_subtitle),
                style = AponTypographyTokens.body.copy(fontSize = 13.sp),
                color = colors.secondary
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = AponSpacingTokens.md, vertical = AponSpacingTokens.sm),
            verticalArrangement = Arrangement.spacedBy(AponSpacingTokens.sm)
        ) {
            topContent?.let { content ->
                item { content() }
            }
            items(OnboardingPermissionId.entries.toList(), key = { it.key }) { id ->
                val systemGranted = isSystemGranted(id)
                val status = PermissionSetupPolicy.resolveCardStatus(
                    id = id,
                    storedStatus = localStatuses[id.key],
                    systemGranted = systemGranted,
                    apiLevel = apiLevel
                )
                PermissionCard(
                    id = id,
                    status = status,
                    accentColor = colors.accentCyan,
                    onAllow = {
                        when (id) {
                            OnboardingPermissionId.PHOTOS_MEDIA -> runCatching { pickerLauncher.launch("image/*") }
                            OnboardingPermissionId.ACCESSIBILITY -> {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                }
                            }
                            else -> launchPermissionRequest(id)
                        }
                    },
                    onNotNow = { applyDecision(id, PermissionStatus.SKIPPED) }
                )
                if (id == OnboardingPermissionId.PHOTOS_MEDIA) {
                    pickerMessageRes?.let { msgRes ->
                        Text(
                            text = stringResource(msgRes),
                            style = AponTypographyTokens.body.copy(fontSize = 12.sp),
                            color = colors.accentEmerald,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }
            }
            item {
                Text(
                    text = stringResource(R.string.onboarding_perm_footer),
                    style = AponTypographyTokens.body.copy(fontSize = 11.5.sp),
                    color = colors.secondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = AponSpacingTokens.sm)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AponSpacingTokens.md, vertical = AponSpacingTokens.md),
            verticalArrangement = Arrangement.spacedBy(AponSpacingTokens.xs)
        ) {
            Button(
                onClick = { onContinue(finalStatuses()) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = AponShapeTokens.pill,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accentEmerald,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = stringResource(R.string.onboarding_perm_continue),
                    style = AponTypographyTokens.title.copy(fontSize = 14.sp)
                )
            }
            TextButton(
                onClick = { onContinue(finalStatuses()) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.onboarding_perm_skip),
                    style = AponTypographyTokens.label,
                    color = colors.secondary
                )
            }
        }
    }
}

@Composable
private fun PermissionCard(
    id: OnboardingPermissionId,
    status: PermissionStatus,
    accentColor: Color,
    onAllow: () -> Unit,
    onNotNow: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    val isAccessibility = id == OnboardingPermissionId.ACCESSIBILITY

    val nameRes = when (id) {
        OnboardingPermissionId.MICROPHONE -> R.string.onboarding_perm_microphone_name
        OnboardingPermissionId.NOTIFICATIONS -> R.string.onboarding_perm_notifications_name
        OnboardingPermissionId.CAMERA -> R.string.onboarding_perm_camera_name
        OnboardingPermissionId.PHOTOS_MEDIA -> R.string.onboarding_perm_photos_name
        OnboardingPermissionId.CONTACTS -> R.string.onboarding_perm_contacts_name
        OnboardingPermissionId.PHONE -> R.string.onboarding_perm_phone_name
        OnboardingPermissionId.ACCESSIBILITY -> R.string.onboarding_perm_accessibility_name
    }
    val purposeRes = when (id) {
        OnboardingPermissionId.MICROPHONE -> R.string.onboarding_perm_microphone_purpose
        OnboardingPermissionId.NOTIFICATIONS -> R.string.onboarding_perm_notifications_purpose
        OnboardingPermissionId.CAMERA -> R.string.onboarding_perm_camera_purpose
        OnboardingPermissionId.PHOTOS_MEDIA -> R.string.onboarding_perm_photos_purpose
        OnboardingPermissionId.CONTACTS -> R.string.onboarding_perm_contacts_purpose
        OnboardingPermissionId.PHONE -> R.string.onboarding_perm_phone_purpose
        OnboardingPermissionId.ACCESSIBILITY -> R.string.onboarding_perm_accessibility_purpose
    }
    val featureRes = when (id) {
        OnboardingPermissionId.MICROPHONE -> R.string.onboarding_perm_microphone_feature
        OnboardingPermissionId.NOTIFICATIONS -> R.string.onboarding_perm_notifications_feature
        OnboardingPermissionId.CAMERA -> R.string.onboarding_perm_camera_feature
        OnboardingPermissionId.PHOTOS_MEDIA -> R.string.onboarding_perm_photos_feature
        OnboardingPermissionId.CONTACTS -> R.string.onboarding_perm_contacts_feature
        OnboardingPermissionId.PHONE -> R.string.onboarding_perm_phone_feature
        OnboardingPermissionId.ACCESSIBILITY -> R.string.onboarding_perm_accessibility_feature
    }
    val iconGlyph = when (id) {
        OnboardingPermissionId.MICROPHONE -> "🎙"
        OnboardingPermissionId.NOTIFICATIONS -> "🔔"
        OnboardingPermissionId.CAMERA -> "📷"
        OnboardingPermissionId.PHOTOS_MEDIA -> "🖼"
        OnboardingPermissionId.CONTACTS -> "👤"
        OnboardingPermissionId.PHONE -> "📞"
        OnboardingPermissionId.ACCESSIBILITY -> "♿"
    }
    val statusLabel = when (status) {
        PermissionStatus.GRANTED -> stringResource(R.string.onboarding_perm_granted)
        PermissionStatus.DENIED -> stringResource(R.string.onboarding_perm_denied)
        PermissionStatus.SKIPPED -> stringResource(R.string.onboarding_perm_skipped)
        PermissionStatus.NOT_REQUESTED -> stringResource(R.string.onboarding_perm_not_requested)
        PermissionStatus.AUTO_AVAILABLE -> stringResource(R.string.onboarding_perm_auto_available)
        PermissionStatus.NOT_REQUIRED -> stringResource(R.string.onboarding_perm_not_required)
    }
    val statusColor = when (status) {
        PermissionStatus.GRANTED -> colors.accentEmerald
        PermissionStatus.DENIED -> colors.accentDanger
        PermissionStatus.SKIPPED -> colors.secondary
        PermissionStatus.NOT_REQUESTED -> colors.accentGold
        PermissionStatus.AUTO_AVAILABLE -> accentColor
        PermissionStatus.NOT_REQUIRED -> accentColor
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AponShapeTokens.medium)
            .background(colors.card)
            .border(hairline, colors.cardBorder, AponShapeTokens.medium)
            .padding(AponSpacingTokens.md),
        verticalArrangement = Arrangement.spacedBy(AponSpacingTokens.xs)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AponSpacingTokens.sm)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.14f))
                    .semantics { contentDescription = "" },
                contentAlignment = Alignment.Center
            ) {
                Text(text = iconGlyph, fontSize = 19.sp)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(nameRes),
                    style = AponTypographyTokens.title.copy(fontSize = 14.5.sp),
                    color = colors.foreground
                )
                Text(
                    text = stringResource(featureRes),
                    style = AponTypographyTokens.body.copy(fontSize = 11.5.sp),
                    color = colors.secondary
                )
            }
            Box(
                modifier = Modifier
                    .clip(AponShapeTokens.pill)
                    .background(statusColor.copy(alpha = 0.14f))
                    .border(hairline, statusColor.copy(alpha = 0.4f), AponShapeTokens.pill)
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            ) {
                Text(
                    text = statusLabel,
                    style = AponTypographyTokens.label.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    color = statusColor
                )
            }
        }

        Text(
            text = stringResource(purposeRes),
            style = AponTypographyTokens.body.copy(fontSize = 12.5.sp),
            color = colors.foreground
        )

        if (status == PermissionStatus.DENIED) {
            Text(
                text = stringResource(R.string.onboarding_perm_denied_note),
                style = AponTypographyTokens.body.copy(fontSize = 11.5.sp),
                color = colors.secondary
            )
        }

        when {
            id == OnboardingPermissionId.PHOTOS_MEDIA -> {
                OutlinedButton(
                    onClick = onAllow,
                    modifier = Modifier.fillMaxWidth(),
                    shape = AponShapeTokens.pill
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_perm_choose_image),
                        color = colors.accentCyan
                    )
                }
            }
            isAccessibility && status != PermissionStatus.GRANTED -> {
                OutlinedButton(
                    onClick = onAllow,
                    modifier = Modifier.fillMaxWidth(),
                    shape = AponShapeTokens.pill
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_perm_enable_accessibility),
                        color = colors.accentCyan
                    )
                }
            }
            status == PermissionStatus.NOT_REQUESTED -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AponSpacingTokens.sm)
                ) {
                    Button(
                        onClick = onAllow,
                        modifier = Modifier.weight(1f),
                        shape = AponShapeTokens.pill,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accentCyan,
                            contentColor = Color.White
                        )
                    ) {
                        Text(stringResource(R.string.onboarding_perm_allow))
                    }
                    OutlinedButton(
                        onClick = onNotNow,
                        modifier = Modifier.weight(1f),
                        shape = AponShapeTokens.pill
                    ) {
                        Text(
                            text = stringResource(R.string.onboarding_perm_not_now),
                            color = colors.secondary
                        )
                    }
                }
            }
        }
    }
}

internal fun isAccessibilityServiceEnabled(context: Context): Boolean {
    return runCatching {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val expected = ComponentName(context, JoyaAccessibilityService::class.java)
        enabled.split(':').any { entry ->
            ComponentName.unflattenFromString(entry.trim()) == expected
        }
    }.getOrDefault(false)
}

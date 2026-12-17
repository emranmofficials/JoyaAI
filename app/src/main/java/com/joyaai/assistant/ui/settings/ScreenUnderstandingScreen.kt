package com.joyaai.assistant.ui.settings

import android.content.Intent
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.joyaai.assistant.R
import com.joyaai.assistant.service.JoyaAccessibilityService
import com.joyaai.assistant.tools.ScreenUnderstandingPolicy
import com.joyaai.assistant.ui.theme.JoyaTextStyles
import com.joyaai.assistant.ui.theme.LocalJoyaColors

/**
 * Settings sub-screen configuring user consent, privacy disclosures, and Accessibility readiness
 * for Screen Understanding.
 */
@Composable
fun ScreenUnderstandingScreen(
    enabled: Boolean,
    onToggleEnabled: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    var accessibilityOn by remember { mutableStateOf(JoyaAccessibilityService.isEnabled(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessibilityOn = JoyaAccessibilityService.isEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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
                text = stringResource(R.string.settings_screen_understanding),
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
                        text = stringResource(R.string.screen_consent_toggle),
                        style = JoyaTextStyles.rowTitle,
                        color = colors.foreground
                    )
                    Text(
                        text = if (enabled) {
                            "Authorized during active requests"
                        } else {
                            "Turned off — Joya cannot read screen contents"
                        },
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 11.5.sp),
                        color = colors.secondary
                    )
                }
                MonochromeSwitch(checked = enabled)
            }

            HorizontalDivider(thickness = hairline, color = colors.divider)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button
                    ) {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                    }
                    .padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.settings_phone_control),
                        style = JoyaTextStyles.rowTitle,
                        color = colors.foreground
                    )
                    Text(
                        text = "Required Android Accessibility access for visible UI text",
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 11.5.sp),
                        color = colors.secondary
                    )
                }
                Text(
                    text = if (accessibilityOn) "Enabled" else "Open Settings",
                    style = JoyaTextStyles.rowValue,
                    color = if (accessibilityOn) colors.accentCyan else colors.secondary
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.elevated)
                .border(hairline, colors.cardBorder, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "PRIVACY & LIMITATIONS",
                style = JoyaTextStyles.statusLabel.copy(fontSize = 10.5.sp),
                color = colors.accentCyan
            )
            Text(
                text = ScreenUnderstandingPolicy.PERMISSION_DISCLOSURE_BN,
                style = JoyaTextStyles.bodyLight,
                color = colors.foreground
            )
            Text(
                text = ScreenUnderstandingPolicy.PERMISSION_DISCLOSURE_EN,
                style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp),
                color = colors.secondary
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

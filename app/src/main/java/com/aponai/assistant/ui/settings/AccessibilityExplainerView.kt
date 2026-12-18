package com.aponai.assistant.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aponai.assistant.service.JoyaAccessibilityService
import com.aponai.assistant.ui.theme.JoyaTextStyles
import com.aponai.assistant.ui.theme.LocalJoyaColors

/**
 * Monochrome explainer for JoyaAccessibilityService including Android 13+
 * restricted-settings steps for sideloaded APKs.
 */
@Composable
fun AccessibilityExplainerView(
    onBack: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    var accessibilityOn by remember { mutableStateOf(JoyaAccessibilityService.isEnabled(context)) }
    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var contactsGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessibilityOn = JoyaAccessibilityService.isEnabled(context)
                micGranted = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                contactsGranted = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.READ_CONTACTS
                ) == PackageManager.PERMISSION_GRANTED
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
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "phone control",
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

        Spacer(modifier = Modifier.height(20.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(hairline, colors.divider, RoundedCornerShape(10.dp))
                .background(colors.surface, RoundedCornerShape(10.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PermissionStatusRow("accessibility service", if (accessibilityOn) "enabled" else "disabled")
            PermissionStatusRow("microphone audio", if (micGranted) "granted" else "not granted")
            PermissionStatusRow("contacts read", if (contactsGranted) "granted" else "not granted")
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "Apon AI needs Android Accessibility access to inspect screen labels and tap, type, or confirm sends when you ask your assistant for phone tasks. Microphone is used only for wake word and Gemini Live voice; Contacts is used only for call and WhatsApp recipient lookup.",
            style = JoyaTextStyles.bodyLight,
            color = colors.foreground
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "On Android 13 or newer for sideloaded APKs:\n1. Open App info.\n2. Tap the three dots in the top corner.\n3. Tap Allow restricted settings.\n4. Return here and open Accessibility to enable Apon AI.",
            style = JoyaTextStyles.bodyLight,
            color = colors.secondary
        )

        Spacer(modifier = Modifier.height(32.dp))
        HorizontalDivider(thickness = hairline, color = colors.divider)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                    }
                    runCatching { context.startActivity(intent) }
                }
                .padding(vertical = 22.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "app info",
                style = JoyaTextStyles.rowTitle,
                color = colors.foreground
            )
            Text(
                text = "open",
                style = JoyaTextStyles.actionLink,
                color = colors.secondary
            )
        }

        HorizontalDivider(thickness = hairline, color = colors.divider)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    }
                }
                .padding(vertical = 22.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "open accessibility",
                style = JoyaTextStyles.rowTitle,
                color = colors.foreground
            )
            Text(
                text = "open",
                style = JoyaTextStyles.actionLink,
                color = colors.secondary
            )
        }

        HorizontalDivider(thickness = hairline, color = colors.divider)
    }
}

@Composable
private fun PermissionStatusRow(label: String, status: String) {
    val colors = LocalJoyaColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = JoyaTextStyles.bodyLight,
            color = colors.secondary
        )
        Text(
            text = status,
            style = JoyaTextStyles.rowValue,
            color = if (status == "enabled" || status == "granted") colors.foreground else colors.secondary
        )
    }
}

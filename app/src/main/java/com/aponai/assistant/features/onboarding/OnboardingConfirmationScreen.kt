package com.aponai.assistant.features.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aponai.assistant.R
import com.aponai.assistant.features.assistant.AssistantProfile
import com.aponai.assistant.ui.components.AponBrandBadge
import com.aponai.assistant.ui.components.AponBrandWordmark
import com.aponai.assistant.ui.theme.AponShapeTokens
import com.aponai.assistant.ui.theme.AponSpacingTokens
import com.aponai.assistant.ui.theme.AponTypographyTokens
import com.aponai.assistant.ui.theme.LocalJoyaColors
import java.util.Locale

/**
 * Finish & Start: final onboarding summary and the single completion action.
 * Never shows the Gemini API key (not even masked).
 */
@Composable
fun OnboardingConfirmationScreen(
    profileName: String,
    assistant: AssistantProfile?,
    geminiConfigured: Boolean,
    isLocalMode: Boolean,
    permissionStatuses: Map<String, String>,
    cloudSyncPending: Boolean,
    cloudSyncError: Boolean,
    onBack: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    val isBangla = Locale.getDefault().language.equals("bn", ignoreCase = true)
    val counts = PermissionSetupPolicy.outcomeCounts(permissionStatuses)

    val assistantName = assistant?.assistantName?.takeIf { it.isNotBlank() }
    val personality = assistant?.personalities
        ?.takeIf { it.isNotEmpty() }
        ?.joinToString(" · ") { if (isBangla) it.labelBn else it.labelEn }
    val language = assistant?.languages?.spoken?.let { if (isBangla) it.labelBn else it.labelEn }
    val voice = assistant?.voice?.voiceName?.takeIf { it.isNotBlank() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AponSpacingTokens.md, vertical = AponSpacingTokens.md),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AponSpacingTokens.md)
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
            OnboardingProgressHeader(step = OnboardingStep.CONFIRMATION)

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AponSpacingTokens.xs)
            ) {
                AponBrandWordmark(logoSize = 44.dp, showTagline = true)
                AponBrandBadge(label = stringResource(R.string.onboarding_confirm_ready_badge))
                Text(
                    text = stringResource(R.string.onboarding_confirm_title),
                    style = AponTypographyTokens.headline.copy(fontSize = 24.sp),
                    color = colors.foreground,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.onboarding_confirm_subtitle),
                    style = AponTypographyTokens.body.copy(fontSize = 13.5.sp),
                    color = colors.secondary,
                    textAlign = TextAlign.Center
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AponShapeTokens.medium)
                    .background(colors.card)
                    .border(hairline, colors.cardBorder, AponShapeTokens.medium)
                    .padding(AponSpacingTokens.md),
                verticalArrangement = Arrangement.spacedBy(AponSpacingTokens.sm)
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
                            .background(colors.elevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = initialsOf(profileName),
                            style = AponTypographyTokens.title.copy(fontSize = 14.sp),
                            color = colors.accentCyan
                        )
                    }
                    SummaryRow(
                        label = stringResource(R.string.onboarding_confirm_profile_label),
                        value = profileName.ifBlank { "—" },
                        modifier = Modifier.weight(1f)
                    )
                }
                SummaryRow(
                    label = stringResource(R.string.onboarding_confirm_assistant_label),
                    value = assistantName ?: "—"
                )
                SummaryRow(
                    label = stringResource(R.string.onboarding_confirm_personality_label),
                    value = personality ?: "—"
                )
                SummaryRow(
                    label = stringResource(R.string.onboarding_confirm_language_label),
                    value = language ?: "—"
                )
                SummaryRow(
                    label = stringResource(R.string.onboarding_confirm_voice_label),
                    value = voice ?: "—"
                )
                SummaryRow(
                    label = stringResource(R.string.onboarding_confirm_gemini_label),
                    value = if (geminiConfigured) {
                        stringResource(R.string.onboarding_confirm_gemini_configured)
                    } else {
                        stringResource(R.string.onboarding_confirm_gemini_not_configured)
                    }
                )
                SummaryRow(
                    label = stringResource(R.string.onboarding_confirm_permissions_label),
                    value = stringResource(
                        R.string.onboarding_confirm_permissions_counts,
                        counts.granted,
                        counts.skipped,
                        counts.notGranted
                    )
                )
                SummaryRow(
                    label = stringResource(R.string.onboarding_confirm_mode_label),
                    value = stringResource(
                        if (isLocalMode) R.string.onboarding_confirm_mode_local
                        else R.string.onboarding_confirm_mode_cloud
                    )
                )
            }

            if (assistant == null) {
                InfoBanner(
                    text = stringResource(R.string.onboarding_confirm_missing_assistant),
                    accent = colors.accentDanger
                )
            } else if (isLocalMode) {
                InfoBanner(
                    text = stringResource(R.string.onboarding_confirm_local_note),
                    accent = colors.accentCyan
                )
            } else if (cloudSyncPending || cloudSyncError) {
                InfoBanner(
                    text = stringResource(R.string.onboarding_confirm_cloud_pending),
                    accent = colors.accentGold
                )
            }

            Spacer(modifier = Modifier.height(AponSpacingTokens.xs))
            Button(
                onClick = onConfirm,
                enabled = assistant != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = AponShapeTokens.pill,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accentEmerald,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = stringResource(R.string.onboarding_confirm_enter_btn),
                    style = AponTypographyTokens.title.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}

private fun initialsOf(name: String): String =
    name.trim()
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifEmpty { "AI" }

@Composable
private fun SummaryRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = AponTypographyTokens.label.copy(fontSize = 11.5.sp),
            color = colors.accentCyan
        )
        Text(
            text = value,
            style = AponTypographyTokens.body.copy(fontSize = 14.sp),
            color = colors.foreground
        )
    }
}

@Composable
private fun InfoBanner(text: String, accent: Color) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AponShapeTokens.medium)
            .background(accent.copy(alpha = 0.12f))
            .border(hairline, accent.copy(alpha = 0.4f), AponShapeTokens.medium)
            .padding(AponSpacingTokens.md)
    ) {
        Text(
            text = text,
            style = AponTypographyTokens.body.copy(fontSize = 12.5.sp),
            color = colors.foreground
        )
    }
}

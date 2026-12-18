package com.aponai.assistant.features.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aponai.assistant.R
import com.aponai.assistant.data.JoyaVoice
import com.aponai.assistant.features.assistant.AssistantController
import com.aponai.assistant.features.assistant.AssistantLanguage
import com.aponai.assistant.features.assistant.AssistantProfile
import com.aponai.assistant.features.assistant.AssistantWizardUiState
import com.aponai.assistant.features.assistant.OrbColorPreset
import com.aponai.assistant.features.assistant.PersonalityTrait
import com.aponai.assistant.ui.theme.AponShapeTokens
import com.aponai.assistant.ui.theme.AponSpacingTokens
import com.aponai.assistant.ui.theme.AponTypographyTokens
import com.aponai.assistant.ui.theme.LocalJoyaColors
import java.util.Locale

/**
 * Compact, single-screen assistant setup used by onboarding.
 *
 * It writes through the existing [AssistantController] / assistant repository
 * (`assistant_main.json`), so the full 11-step wizard in Main Settings keeps every
 * advanced option without a second configuration system.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickAssistantSetupScreen(
    uiState: AssistantWizardUiState,
    controller: AssistantController,
    onCreate: () -> Unit,
    onContinueExisting: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    val isBanglaUi = Locale.getDefault().language.equals("bn", ignoreCase = true)
    fun localized(en: String, bn: String): String = if (isBanglaUi) bn else en

    LaunchedEffect(Unit) {
        if (uiState.draft.assistantName.isBlank() && !uiState.assistantExists) {
            controller.updateAssistantName(DEFAULT_SUGGESTED_NAME)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        OnboardingProgressHeader(
            step = OnboardingStep.ASSISTANT,
            modifier = Modifier.padding(horizontal = AponSpacingTokens.lg, vertical = AponSpacingTokens.xs)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AponSpacingTokens.lg, vertical = AponSpacingTokens.md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = stringResource(R.string.assistant_wizard_title),
                    style = AponTypographyTokens.headline.copy(fontSize = 22.sp),
                    color = colors.foreground
                )
                Text(
                    text = stringResource(R.string.quick_assistant_subtitle),
                    style = AponTypographyTokens.body.copy(fontSize = 12.5.sp),
                    color = colors.secondary
                )
            }
            Text(
                text = stringResource(R.string.onboarding_back_btn),
                style = AponTypographyTokens.label,
                color = colors.secondary,
                modifier = Modifier
                    .clip(AponShapeTokens.pill)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onBack
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AponSpacingTokens.lg),
            verticalArrangement = Arrangement.spacedBy(AponSpacingTokens.md)
        ) {
            if (uiState.assistantExists) {
                ExistingAssistantCard(
                    name = uiState.createdProfile?.assistantName
                        ?: uiState.draft.assistantName
                        ?: stringResource(R.string.assistant_neutral_name),
                    onContinue = onContinueExisting
                )
                return@Column
            }

            SetupCard(title = stringResource(R.string.assistant_name_label)) {
                OutlinedTextField(
                    value = uiState.draft.assistantName,
                    onValueChange = controller::updateAssistantName,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.assistant_name_hint),
                            style = AponTypographyTokens.body.copy(fontSize = 12.5.sp)
                        )
                    },
                    isError = uiState.fieldErrors.containsKey("assistantName"),
                    shape = AponShapeTokens.medium,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = colors.card,
                        unfocusedContainerColor = colors.card,
                        focusedTextColor = colors.foreground,
                        unfocusedTextColor = colors.foreground,
                        cursorColor = colors.accentEmerald,
                        focusedIndicatorColor = colors.accentEmerald,
                        unfocusedIndicatorColor = colors.divider
                    )
                )
                Text(
                    text = stringResource(R.string.assistant_suggested_names_label),
                    style = AponTypographyTokens.label,
                    color = colors.secondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SUGGESTED_NAMES.forEach { name ->
                        QuickChip(
                            text = name,
                            selected = uiState.draft.assistantName.trim() == name,
                            onClick = { controller.updateAssistantName(name) }
                        )
                    }
                }
            }

            SetupCard(
                title = stringResource(R.string.assistant_personality_label),
                hint = stringResource(R.string.assistant_personality_hint)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PersonalityTrait.entries.filter { it != PersonalityTrait.CUSTOM }.forEach { trait ->
                        val selected = trait in uiState.draft.personalities
                        QuickChip(
                            text = if (isBanglaUi) trait.labelBn else trait.labelEn,
                            selected = selected,
                            multiSelect = true,
                            onClick = {
                                // Never leave the list empty (the stored schema requires 1..5).
                                if (!(selected && uiState.draft.personalities.size <= 1)) {
                                    controller.togglePersonalityTrait(trait)
                                }
                            }
                        )
                    }
                }
            }

            SetupCard(
                title = stringResource(R.string.assistant_language_label),
                hint = stringResource(R.string.quick_assistant_language_hint)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        AssistantLanguage.BENGALI,
                        AssistantLanguage.ENGLISH,
                        AssistantLanguage.HINDI,
                        AssistantLanguage.AUTO
                    ).forEach { language ->
                        QuickChip(
                            text = if (isBanglaUi) language.labelBn else language.labelEn,
                            selected = uiState.draft.languages.spoken == language,
                            onClick = {
                                controller.selectSpokenLanguage(language)
                                controller.selectTextLanguage(language)
                                controller.selectVoiceLanguage(language)
                            }
                        )
                    }
                }
            }

            SetupCard(
                title = stringResource(R.string.assistant_voice_label),
                hint = stringResource(R.string.quick_assistant_voice_hint)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    JoyaVoice.entries.forEach { voice ->
                        QuickChip(
                            text = voice.apiName,
                            selected = uiState.draft.voice.voiceName == voice.apiName,
                            onClick = { controller.selectVoice(voice) }
                        )
                    }
                }
            }

            SetupCard(title = stringResource(R.string.assistant_avatar_label)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        AssistantProfile.AVATAR_ORB_DEFAULT to localized("Orb", "অর্ব"),
                        AssistantProfile.AVATAR_BRAND_LOGO to "Apon AI",
                        AssistantProfile.AVATAR_FIBONACCI to localized("Fibonacci Orb", "ফিবোনাচ্চি অর্ব")
                    ).forEach { (avatarId, label) ->
                        QuickChip(
                            text = label,
                            selected = uiState.draft.avatarId == avatarId,
                            onClick = { controller.selectAvatar(avatarId) }
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.quick_assistant_orb_color_label),
                    style = AponTypographyTokens.label,
                    color = colors.secondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OrbColorPreset.entries.forEach { preset ->
                        QuickChip(
                            text = if (isBanglaUi) preset.labelBn else preset.labelEn,
                            selected = uiState.draft.appearance.orbColorPreset == preset,
                            onClick = { controller.selectOrbColorPreset(preset) }
                        )
                    }
                }
            }

            if (uiState.isBannerError && uiState.bannerMessageEn != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AponShapeTokens.medium)
                        .background(colors.accentDanger.copy(alpha = 0.12f))
                        .border(hairline, colors.accentDanger.copy(alpha = 0.4f), AponShapeTokens.medium)
                        .padding(AponSpacingTokens.md)
                ) {
                    Text(
                        text = if (isBanglaUi) uiState.bannerMessageBn ?: uiState.bannerMessageEn
                        else uiState.bannerMessageEn,
                        style = AponTypographyTokens.body.copy(fontSize = 12.5.sp),
                        color = colors.foreground
                    )
                }
            }

            Spacer(modifier = Modifier.height(AponSpacingTokens.sm))
        }

        if (!uiState.assistantExists) {
            Button(
                onClick = onCreate,
                enabled = !uiState.isSaving,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AponSpacingTokens.lg, vertical = AponSpacingTokens.md)
                    .height(52.dp),
                shape = AponShapeTokens.pill,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accentEmerald,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = if (uiState.isSaving) stringResource(R.string.onboarding_saving)
                    else stringResource(R.string.quick_assistant_create_btn),
                    style = AponTypographyTokens.title.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                )
            }
        }
    }
}

@Composable
private fun ExistingAssistantCard(name: String, onContinue: () -> Unit) {
    val colors = LocalJoyaColors.current
    SetupCard(title = stringResource(R.string.quick_assistant_existing_title)) {
        Text(
            text = name,
            style = AponTypographyTokens.title,
            color = colors.foreground
        )
        Text(
            text = stringResource(R.string.quick_assistant_existing_body),
            style = AponTypographyTokens.body.copy(fontSize = 12.5.sp),
            color = colors.secondary
        )
        Button(
            onClick = onContinue,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = AponShapeTokens.pill,
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.accentEmerald,
                contentColor = Color.White
            )
        ) {
            Text(stringResource(R.string.onboarding_continue_btn))
        }
    }
}

@Composable
private fun SetupCard(
    title: String,
    hint: String? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AponShapeTokens.large)
            .background(colors.card)
            .border(hairline, colors.cardBorder, AponShapeTokens.large)
            .padding(AponSpacingTokens.md),
        verticalArrangement = Arrangement.spacedBy(AponSpacingTokens.sm)
    ) {
        Text(
            text = title,
            style = AponTypographyTokens.title.copy(fontSize = 14.sp),
            color = colors.foreground
        )
        if (hint != null) {
            Text(
                text = hint,
                style = AponTypographyTokens.body.copy(fontSize = 12.sp),
                color = colors.secondary
            )
        }
        content()
    }
}

@Composable
private fun QuickChip(
    text: String,
    selected: Boolean,
    multiSelect: Boolean = false,
    onClick: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    Box(
        modifier = Modifier
            .clip(AponShapeTokens.pill)
            .background(
                if (selected) colors.accentEmerald.copy(alpha = if (colors.isDark) 0.24f else 0.16f)
                else colors.pillFill
            )
            .border(
                width = if (selected) 1.4.dp else hairline,
                color = if (selected) colors.accentEmerald else colors.pillBorder,
                shape = AponShapeTokens.pill
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = if (multiSelect) Role.Checkbox else Role.RadioButton,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Text(
            text = text,
            style = AponTypographyTokens.body.copy(
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = if (selected) colors.foreground else colors.secondary
        )
    }
}

private const val DEFAULT_SUGGESTED_NAME = "Aria"
private val SUGGESTED_NAMES = listOf("Maya", "Arian", "Aria")

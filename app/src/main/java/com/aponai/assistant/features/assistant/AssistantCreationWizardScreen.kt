package com.aponai.assistant.features.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aponai.assistant.R
import com.aponai.assistant.data.JoyaVoice
import com.aponai.assistant.live.VoicePreviewPlayer
import com.aponai.assistant.ui.components.AponLoadingState
import com.aponai.assistant.ui.orb.JoyaOrb
import com.aponai.assistant.ui.orb.OrbState
import com.aponai.assistant.ui.orb.OrbStyle
import com.aponai.assistant.ui.theme.AponShapeTokens
import com.aponai.assistant.ui.theme.AponSpacingTokens
import com.aponai.assistant.ui.theme.AponThemeMode
import com.aponai.assistant.ui.theme.AponTypographyTokens
import com.aponai.assistant.ui.theme.AppThemeStyle
import com.aponai.assistant.ui.theme.LocalJoyaColors
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Premium multi-step Personal AI Assistant Creation Wizard (Phase 6).
 * Apon AI is the platform; everything configured here belongs to the user's
 * own assistant identity, kept separate from the human user profile.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AssistantCreationWizardScreen(
    uiState: AssistantWizardUiState,
    controller: AssistantController,
    onBack: () -> Unit,
    onStartConversation: () -> Unit = {},
    onWizardFinished: (() -> Unit)? = null,
    apiKeyProvider: () -> String? = { null },
    onOpenMemorySettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    val context = LocalContext.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    val isBanglaUi = Locale.getDefault().language.equals("bn", ignoreCase = true)
    val draft = uiState.draft
    val step = uiState.step

    val previewPlayer = remember(context) { VoicePreviewPlayer(context) }
    val previewScope = rememberCoroutineScope()
    var previewingVoice by remember { mutableStateOf<JoyaVoice?>(null) }
    var previewNote by remember { mutableStateOf<String?>(null) }
    var showCreateConfirmDialog by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose { previewPlayer.stop() }
    }

    fun localized(en: String, bn: String): String = if (isBanglaUi) bn else en

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AponSpacingTokens.md, vertical = AponSpacingTokens.md),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AponSpacingTokens.md)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.assistant_wizard_title),
                        style = AponTypographyTokens.headline,
                        color = colors.foreground
                    )
                    Text(
                        text = stringResource(
                            when (step) {
                                AssistantWizardStep.WELCOME -> R.string.assistant_step_welcome
                                AssistantWizardStep.NAME -> R.string.assistant_step_name
                                AssistantWizardStep.PRESENTATION -> R.string.assistant_step_presentation
                                AssistantWizardStep.PERSONALITY -> R.string.assistant_step_personality
                                AssistantWizardStep.BEHAVIOR -> R.string.assistant_step_behavior
                                AssistantWizardStep.LANGUAGE -> R.string.assistant_step_language
                                AssistantWizardStep.VOICE -> R.string.assistant_step_voice
                                AssistantWizardStep.MEMORY -> R.string.assistant_step_memory
                                AssistantWizardStep.PERMISSIONS -> R.string.assistant_step_permissions
                                AssistantWizardStep.REVIEW -> R.string.assistant_step_review
                                AssistantWizardStep.MEET -> R.string.assistant_step_meet
                            }
                        ),
                        style = AponTypographyTokens.body.copy(fontSize = 12.5.sp),
                        color = colors.secondary
                    )
                }
                OutlinedButton(
                    onClick = onBack,
                    shape = AponShapeTokens.pill
                ) {
                    Text(stringResource(R.string.action_back), color = colors.secondary)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LinearProgressIndicator(
                    progress = { (step.index + 1) / (AssistantWizardStep.entries.size).toFloat() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(AponShapeTokens.pill),
                    color = colors.accentEmerald,
                    trackColor = colors.pillFill
                )
                Text(
                    text = stringResource(
                        R.string.assistant_step_progress,
                        step.index + 1,
                        AssistantWizardStep.entries.size
                    ),
                    style = AponTypographyTokens.body.copy(fontSize = 11.5.sp),
                    color = colors.secondary
                )
            }

            if (uiState.isLoading) {
                AponLoadingState(message = stringResource(R.string.profile_loading))
                return@Column
            }

            val bannerText = if (isBanglaUi) uiState.bannerMessageBn else uiState.bannerMessageEn
            if (!bannerText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AponShapeTokens.medium)
                        .background(
                            if (uiState.isBannerError) colors.accentDanger.copy(alpha = 0.12f)
                            else colors.accentEmerald.copy(alpha = 0.14f)
                        )
                        .border(
                            hairline,
                            if (uiState.isBannerError) colors.accentDanger.copy(alpha = 0.45f)
                            else colors.accentEmerald.copy(alpha = 0.4f),
                            AponShapeTokens.medium
                        )
                        .padding(AponSpacingTokens.md)
                ) {
                    Text(
                        text = bannerText,
                        style = AponTypographyTokens.body.copy(fontSize = 12.5.sp),
                        color = colors.foreground
                    )
                }
            }

            if (!uiState.cloudPersistenceAvailable && step != AssistantWizardStep.MEET) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AponShapeTokens.medium)
                        .background(colors.accentGold.copy(alpha = if (colors.isDark) 0.12f else 0.14f))
                        .border(hairline, colors.accentGold.copy(alpha = 0.45f), AponShapeTokens.medium)
                        .padding(AponSpacingTokens.md)
                ) {
                    Text(
                        text = stringResource(R.string.assistant_local_only_note),
                        style = AponTypographyTokens.body.copy(fontSize = 12.5.sp),
                        color = colors.foreground
                    )
                }
            }

            when (step) {
                AssistantWizardStep.WELCOME -> {
                    WizardCard {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            AssistantPreviewOrb(draft)
                        }
                        Text(
                            text = stringResource(R.string.assistant_welcome_title),
                            style = AponTypographyTokens.headline.copy(fontSize = 20.sp),
                            color = colors.foreground
                        )
                        Text(
                            text = stringResource(R.string.assistant_welcome_body),
                            style = AponTypographyTokens.body.copy(fontSize = 13.sp),
                            color = colors.secondary
                        )
                        if (uiState.hasSavedDraft) {
                            Text(
                                text = localized(
                                    "Your previous draft was restored, so you can continue where you left off.",
                                    "আপনার আগের ড্রাফট ফিরিয়ে আনা হয়েছে, তাই যেখান থেকে থেমেছিলেন সেখান থেকে চালিয়ে যেতে পারেন।"
                                ),
                                style = AponTypographyTokens.body.copy(fontSize = 12.sp),
                                color = colors.accentGold
                            )
                        }
                        if (draft.assistantName.isNotBlank()) {
                            Text(
                                text = "${stringResource(R.string.assistant_identity_preview_label)}: ${draft.assistantName}",
                                style = AponTypographyTokens.title.copy(fontSize = 14.sp),
                                color = colors.accentCyan
                            )
                        }
                    }
                }

                AssistantWizardStep.NAME -> {
                    WizardCard {
                        WizardField(
                            value = draft.assistantName,
                            onChange = controller::updateAssistantName,
                            label = stringResource(R.string.assistant_name_label),
                            placeholder = stringResource(R.string.assistant_name_hint),
                            errorText = uiState.fieldErrors[AssistantProfileValidator.FIELD_NAME]
                                ?.let { mapAssistantError(it, isBanglaUi) }
                        )
                        WizardField(
                            value = draft.assistantNameBn.orEmpty(),
                            onChange = controller::updateAssistantNameBn,
                            label = stringResource(R.string.assistant_name_bn_label),
                            errorText = uiState.fieldErrors[AssistantProfileValidator.FIELD_NAME_BN]
                                ?.let { mapAssistantError(it, isBanglaUi) }
                        )
                        Text(
                            text = stringResource(R.string.assistant_suggested_names_label),
                            style = AponTypographyTokens.title.copy(fontSize = 13.sp),
                            color = colors.foreground
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("Maya", "Arian", "Aria").forEach { suggestion ->
                                WizardChip(
                                    text = suggestion,
                                    selected = draft.assistantName.equals(suggestion, ignoreCase = true),
                                    onClick = { controller.updateAssistantName(suggestion) }
                                )
                            }
                        }
                        WizardField(
                            value = draft.introduction.orEmpty(),
                            onChange = controller::updateIntroduction,
                            label = stringResource(R.string.assistant_intro_label),
                            placeholder = stringResource(R.string.assistant_intro_hint),
                            errorText = uiState.fieldErrors[AssistantProfileValidator.FIELD_INTRODUCTION]
                                ?.let { mapAssistantError(it, isBanglaUi) },
                            singleLine = false
                        )
                        WizardField(
                            value = draft.greetingMessage.orEmpty(),
                            onChange = controller::updateGreetingMessage,
                            label = stringResource(R.string.assistant_greeting_label),
                            placeholder = stringResource(R.string.assistant_greeting_hint),
                            errorText = uiState.fieldErrors[AssistantProfileValidator.FIELD_GREETING]
                                ?.let { mapAssistantError(it, isBanglaUi) },
                            singleLine = false
                        )
                    }
                }

                AssistantWizardStep.PRESENTATION -> {
                    WizardCard {
                        Text(
                            text = stringResource(R.string.assistant_presentation_label),
                            style = AponTypographyTokens.title.copy(fontSize = 13.5.sp),
                            color = colors.foreground
                        )
                        SingleChoiceChips(
                            options = AssistantPresentation.entries,
                            selected = draft.presentation,
                            label = { localized(it.labelEn, it.labelBn) },
                            onSelect = controller::selectPresentation
                        )
                        Text(
                            text = stringResource(R.string.assistant_avatar_label),
                            style = AponTypographyTokens.title.copy(fontSize = 13.5.sp),
                            color = colors.foreground
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                AssistantProfile.AVATAR_ORB_DEFAULT to localized("Orb", "অর্ব"),
                                AssistantProfile.AVATAR_BRAND_LOGO to "Apon AI",
                                AssistantProfile.AVATAR_FIBONACCI to localized("Fibonacci Orb", "ফিবোনাচ্চি অর্ব")
                            ).forEach { (avatarId, label) ->
                                WizardChip(
                                    text = label,
                                    selected = draft.avatarId == avatarId,
                                    onClick = { controller.selectAvatar(avatarId) }
                                )
                            }
                        }
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            AssistantPreviewOrb(draft)
                        }
                        Text(
                            text = stringResource(R.string.assistant_orb_style_label),
                            style = AponTypographyTokens.title.copy(fontSize = 13.5.sp),
                            color = colors.foreground
                        )
                        SingleChoiceChips(
                            options = OrbStyle.entries,
                            selected = OrbStyle.fromStorage(draft.appearance.orbStyleKey),
                            label = { localized(it.displayNameEn, it.displayNameBn) },
                            onSelect = controller::selectOrbStyle
                        )
                        Text(
                            text = stringResource(R.string.assistant_theme_style_label),
                            style = AponTypographyTokens.title.copy(fontSize = 13.5.sp),
                            color = colors.foreground
                        )
                        SingleChoiceChips(
                            options = AppThemeStyle.entries,
                            selected = AppThemeStyle.fromStorage(draft.appearance.themeStyleKey),
                            label = { it.displayName },
                            onSelect = controller::selectThemeStyle
                        )
                        Text(
                            text = stringResource(R.string.assistant_theme_mode_label),
                            style = AponTypographyTokens.title.copy(fontSize = 13.5.sp),
                            color = colors.foreground
                        )
                        SingleChoiceChips(
                            options = AponThemeMode.entries,
                            selected = draft.appearance.themeMode,
                            label = { localized(it.labelEn, it.labelEn) },
                            onSelect = controller::selectThemeMode
                        )
                        Text(
                            text = localized("Orb Color Preset", "অর্ব রঙের প্রিসেট"),
                            style = AponTypographyTokens.title.copy(fontSize = 13.5.sp),
                            color = colors.foreground
                        )
                        SingleChoiceChips(
                            options = OrbColorPreset.entries,
                            selected = draft.appearance.orbColorPreset,
                            label = { localized(it.labelEn, it.labelBn) },
                            onSelect = controller::selectOrbColorPreset
                        )
                        Text(
                            text = localized("Animation Style", "অ্যানিমেশনের ধরন"),
                            style = AponTypographyTokens.title.copy(fontSize = 13.5.sp),
                            color = colors.foreground
                        )
                        SingleChoiceChips(
                            options = AssistantAnimationStyle.entries,
                            selected = draft.appearance.animationStyle,
                            label = { localized(it.labelEn, it.labelBn) },
                            onSelect = controller::selectAnimationStyle
                        )
                    }
                }

                AssistantWizardStep.PERSONALITY -> {
                    WizardCard {
                        Text(
                            text = stringResource(R.string.assistant_personality_label),
                            style = AponTypographyTokens.title.copy(fontSize = 13.5.sp),
                            color = colors.foreground
                        )
                        Text(
                            text = stringResource(R.string.assistant_personality_hint),
                            style = AponTypographyTokens.body.copy(fontSize = 12.sp),
                            color = colors.secondary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PersonalityTrait.entries.forEach { trait ->
                                WizardChip(
                                    text = localized(trait.labelEn, trait.labelBn),
                                    selected = trait in draft.personalities,
                                    multiSelect = true,
                                    onClick = { controller.togglePersonalityTrait(trait) }
                                )
                            }
                        }
                        uiState.fieldErrors[AssistantProfileValidator.FIELD_TRAITS]?.let { code ->
                            Text(
                                text = mapAssistantError(code, isBanglaUi),
                                style = AponTypographyTokens.body.copy(fontSize = 12.sp),
                                color = colors.accentDanger
                            )
                        }
                        WizardField(
                            value = draft.customPersonality.orEmpty(),
                            onChange = controller::updateCustomPersonality,
                            label = stringResource(R.string.assistant_custom_personality_label),
                            placeholder = stringResource(R.string.assistant_custom_personality_hint),
                            errorText = uiState.fieldErrors[AssistantProfileValidator.FIELD_CUSTOM_PERSONALITY]
                                ?.let { mapAssistantError(it, isBanglaUi) },
                            singleLine = false
                        )
                    }
                }

                AssistantWizardStep.BEHAVIOR -> {
                    WizardCard {
                        Text(
                            text = stringResource(R.string.assistant_behavior_label),
                            style = AponTypographyTokens.title.copy(fontSize = 13.5.sp),
                            color = colors.foreground
                        )
                        BehaviorChipGroup(
                            title = localized("Formality", "আনুষ্ঠানিকতা"),
                            options = AssistantFormality.entries,
                            selected = draft.behavior.formality,
                            label = { localized(it.labelEn, it.labelBn) },
                            onSelect = controller::selectFormality
                        )
                        BehaviorChipGroup(
                            title = localized("Response Length", "উত্তরের দৈর্ঘ্য"),
                            options = AssistantResponseLength.entries,
                            selected = draft.behavior.responseLength,
                            label = { localized(it.labelEn, it.labelBn) },
                            onSelect = controller::selectResponseLength
                        )
                        BehaviorChipGroup(
                            title = localized("Tone", "স্বর"),
                            options = AssistantToneStyle.entries,
                            selected = draft.behavior.toneStyle,
                            label = { localized(it.labelEn, it.labelBn) },
                            onSelect = controller::selectToneStyle
                        )
                        BehaviorChipGroup(
                            title = localized("Emotional Expression", "আবেগের প্রকাশ"),
                            options = AssistantEmotionalExpression.entries,
                            selected = draft.behavior.emotionalExpression,
                            label = { localized(it.labelEn, it.labelBn) },
                            onSelect = controller::selectEmotionalExpression
                        )
                        BehaviorChipGroup(
                            title = localized("Humor Level", "রসিকতার মাত্রা"),
                            options = AssistantHumorLevel.entries,
                            selected = draft.behavior.humorLevel,
                            label = { localized(it.labelEn, it.labelBn) },
                            onSelect = controller::selectHumorLevel
                        )
                        BehaviorChipGroup(
                            title = localized("Conversation Initiative", "কথা শুরু করার প্রবণতা"),
                            options = AssistantInitiative.entries,
                            selected = draft.behavior.initiative,
                            label = { localized(it.labelEn, it.labelBn) },
                            onSelect = controller::selectInitiative
                        )
                        WizardSwitchRow(
                            title = stringResource(R.string.assistant_may_initiate_label),
                            checked = draft.behavior.mayInitiateOnOpen,
                            onCheckedChange = controller::setMayInitiateOnOpen
                        )
                        WizardField(
                            value = draft.behavior.preferredUserAddressName.orEmpty(),
                            onChange = controller::updatePreferredUserAddressName,
                            label = stringResource(R.string.assistant_address_name_label),
                            placeholder = stringResource(R.string.assistant_address_name_hint),
                            errorText = uiState.fieldErrors[AssistantProfileValidator.FIELD_ADDRESS_NAME]
                                ?.let { mapAssistantError(it, isBanglaUi) }
                        )
                        WizardField(
                            value = draft.behavior.boundaries.orEmpty(),
                            onChange = controller::updateBoundaries,
                            label = stringResource(R.string.assistant_boundaries_label),
                            placeholder = stringResource(R.string.assistant_boundaries_hint),
                            errorText = uiState.fieldErrors[AssistantProfileValidator.FIELD_BOUNDARIES]
                                ?.let { mapAssistantError(it, isBanglaUi) },
                            singleLine = false
                        )
                    }
                }

                AssistantWizardStep.LANGUAGE -> {
                    WizardCard {
                        Text(
                            text = stringResource(R.string.assistant_language_label),
                            style = AponTypographyTokens.title.copy(fontSize = 13.5.sp),
                            color = colors.foreground
                        )
                        Text(
                            text = stringResource(R.string.assistant_language_hint),
                            style = AponTypographyTokens.body.copy(fontSize = 12.sp),
                            color = colors.secondary
                        )
                        BehaviorChipGroup(
                            title = stringResource(R.string.assistant_spoken_label),
                            options = AssistantLanguage.entries.filter { it != AssistantLanguage.NONE },
                            selected = draft.languages.spoken,
                            label = { localized(it.labelEn, it.labelBn) },
                            onSelect = controller::selectSpokenLanguage
                        )
                        BehaviorChipGroup(
                            title = stringResource(R.string.assistant_text_label),
                            options = AssistantLanguage.entries.filter { it != AssistantLanguage.NONE },
                            selected = draft.languages.text,
                            label = { localized(it.labelEn, it.labelBn) },
                            onSelect = controller::selectTextLanguage
                        )
                        BehaviorChipGroup(
                            title = stringResource(R.string.assistant_voice_lang_label),
                            options = AssistantLanguage.entries.filter { it != AssistantLanguage.NONE },
                            selected = draft.languages.voice,
                            label = { localized(it.labelEn, it.labelBn) },
                            onSelect = controller::selectVoiceLanguage
                        )
                    }
                }

                AssistantWizardStep.VOICE -> {
                    WizardCard {
                        Text(
                            text = stringResource(R.string.assistant_voice_label),
                            style = AponTypographyTokens.title.copy(fontSize = 13.5.sp),
                            color = colors.foreground
                        )
                        Text(
                            text = stringResource(R.string.assistant_voice_hint_no_speed_pitch),
                            style = AponTypographyTokens.body.copy(fontSize = 12.sp),
                            color = colors.secondary
                        )
                        AssistantProfileValidator.supportedVoices().forEach { voice ->
                            val selected = draft.voice.voiceName.equals(voice.apiName, ignoreCase = true)
                            val presentationLabel = if (voice.isFemale) {
                                localized("Feminine presentation", "মেয়েলি উপস্থাপনা")
                            } else {
                                localized("Masculine presentation", "ছেলেলি উপস্থাপনা")
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(AponShapeTokens.medium)
                                    .background(
                                        if (selected) colors.accentEmerald.copy(alpha = if (colors.isDark) 0.2f else 0.14f)
                                        else colors.pillFill
                                    )
                                    .border(
                                        width = if (selected) 1.4.dp else hairline,
                                        color = if (selected) colors.accentEmerald else colors.pillBorder,
                                        shape = AponShapeTokens.medium
                                    )
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.RadioButton
                                    ) { controller.selectVoice(voice) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = voice.apiName,
                                        style = AponTypographyTokens.title.copy(fontSize = 13.5.sp),
                                        color = colors.foreground
                                    )
                                    Text(
                                        text = presentationLabel,
                                        style = AponTypographyTokens.body.copy(fontSize = 11.5.sp),
                                        color = colors.secondary
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        val apiKey = apiKeyProvider()
                                        if (apiKey.isNullOrBlank()) {
                                            previewNote = localized(
                                                "Add your Gemini API key in Settings to preview voices.",
                                                "কণ্ঠ প্রিভিউ করতে Settings-এ আপনার Gemini API key দিন।"
                                            )
                                        } else if (previewingVoice == voice) {
                                            previewPlayer.stop()
                                            previewingVoice = null
                                        } else {
                                            previewingVoice = voice
                                            previewNote = null
                                            previewScope.launch {
                                                val ok = previewPlayer.preview(
                                                    apiKey = apiKey,
                                                    voice = voice,
                                                    assistantName = draft.assistantName
                                                )
                                                if (previewingVoice == voice) {
                                                    previewingVoice = null
                                                    if (!ok) {
                                                        previewNote = localized(
                                                            "Voice preview failed. Check your connection and API key.",
                                                            "কণ্ঠ প্রিভিউ ব্যর্থ হয়েছে। সংযোগ ও API key যাচাই করুন।"
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                ) {
                                    Text(
                                        text = if (previewingVoice == voice) "■" else stringResource(R.string.assistant_preview_btn),
                                        color = colors.accentCyan,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                        previewNote?.let { note ->
                            Text(
                                text = note,
                                style = AponTypographyTokens.body.copy(fontSize = 12.sp),
                                color = colors.accentGold
                            )
                        }
                        uiState.fieldErrors[AssistantProfileValidator.FIELD_VOICE]?.let { code ->
                            Text(
                                text = mapAssistantError(code, isBanglaUi),
                                style = AponTypographyTokens.body.copy(fontSize = 12.sp),
                                color = colors.accentDanger
                            )
                        }
                        BehaviorChipGroup(
                            title = stringResource(R.string.assistant_expressive_label),
                            options = AssistantExpressiveStyle.entries,
                            selected = draft.voice.expressiveStyle,
                            label = { localized(it.labelEn, it.labelBn) },
                            onSelect = controller::selectExpressiveStyle
                        )
                        Text(
                            text = stringResource(R.string.assistant_accent_label),
                            style = AponTypographyTokens.title.copy(fontSize = 13.sp),
                            color = colors.foreground
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val accentOptions = listOf(
                                null to localized("None", "কোনোটিই নয়"),
                                "bangladeshi_bengali" to localized("Bangladeshi Bengali", "বাংলাদেশি বাংলা"),
                                "indian_bengali" to localized("Indian Bengali", "ভারতীয় বাংলা"),
                                "neutral_english" to localized("Neutral English", "নিরপেক্ষ English")
                            )
                            accentOptions.forEach { (key, label) ->
                                WizardChip(
                                    text = label,
                                    selected = draft.voice.accentKey == key,
                                    onClick = { controller.selectAccentKey(key) }
                                )
                            }
                        }
                    }
                }

                AssistantWizardStep.MEMORY -> {
                    WizardCard {
                        Text(
                            text = stringResource(R.string.assistant_memory_label),
                            style = AponTypographyTokens.title.copy(fontSize = 13.5.sp),
                            color = colors.foreground
                        )
                        Text(
                            text = stringResource(R.string.assistant_memory_hint_local_cloud),
                            style = AponTypographyTokens.body.copy(fontSize = 12.sp),
                            color = colors.secondary
                        )
                        WizardSwitchRow(
                            title = stringResource(R.string.assistant_memory_master_label),
                            checked = draft.memory.enabled,
                            onCheckedChange = controller::setMemoryEnabled
                        )
                        WizardSwitchRow(
                            title = stringResource(R.string.assistant_memory_ask_label),
                            checked = draft.memory.askBeforeSavingImportant,
                            enabled = draft.memory.enabled,
                            onCheckedChange = controller::setAskBeforeSavingImportant
                        )
                        WizardSwitchRow(
                            title = stringResource(R.string.assistant_memory_personal_label),
                            checked = draft.memory.personalEnabled,
                            enabled = draft.memory.enabled,
                            onCheckedChange = controller::setPersonalMemoryEnabled
                        )
                        WizardSwitchRow(
                            title = stringResource(R.string.assistant_memory_conversation_label),
                            checked = draft.memory.conversationEnabled,
                            enabled = draft.memory.enabled,
                            onCheckedChange = controller::setConversationMemoryEnabled
                        )
                        WizardSwitchRow(
                            title = stringResource(R.string.assistant_memory_preference_label),
                            checked = draft.memory.preferenceEnabled,
                            enabled = draft.memory.enabled,
                            onCheckedChange = controller::setPreferenceMemoryEnabled
                        )
                        WizardSwitchRow(
                            title = stringResource(R.string.assistant_memory_longterm_label),
                            checked = draft.memory.longTermEnabled,
                            enabled = draft.memory.enabled,
                            onCheckedChange = controller::setLongTermMemoryEnabled
                        )
                        WizardSwitchRow(
                            title = stringResource(R.string.assistant_memory_adaptive_label),
                            checked = draft.memory.adaptiveLearningEnabled,
                            enabled = draft.memory.enabled,
                            onCheckedChange = controller::setAdaptiveLearningEnabled
                        )
                        if (onOpenMemorySettings != null) {
                            OutlinedButton(
                                onClick = {
                                    controller.saveDraft()
                                    onOpenMemorySettings()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = AponShapeTokens.pill
                            ) {
                                Text(
                                    text = stringResource(R.string.assistant_review_memories_btn),
                                    color = colors.accentEmerald
                                )
                            }
                        }
                    }
                }

                AssistantWizardStep.PERMISSIONS -> {
                    WizardCard {
                        Text(
                            text = stringResource(R.string.assistant_permissions_label),
                            style = AponTypographyTokens.title.copy(fontSize = 13.5.sp),
                            color = colors.foreground
                        )
                        Text(
                            text = stringResource(R.string.assistant_permissions_body),
                            style = AponTypographyTokens.body.copy(fontSize = 12.5.sp),
                            color = colors.secondary
                        )
                    }
                }

                AssistantWizardStep.REVIEW -> {
                    WizardCard {
                        Text(
                            text = stringResource(R.string.assistant_review_label),
                            style = AponTypographyTokens.headline.copy(fontSize = 17.sp),
                            color = colors.foreground
                        )
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            AssistantPreviewOrb(draft)
                        }
                        ReviewRow(
                            label = stringResource(R.string.assistant_name_label),
                            value = listOfNotNull(
                                draft.assistantName.ifBlank { "—" },
                                draft.assistantNameBn
                            ).joinToString(" · "),
                            onEdit = { controller.goToStep(AssistantWizardStep.NAME) }
                        )
                        ReviewRow(
                            label = stringResource(R.string.assistant_presentation_label),
                            value = localized(draft.presentation.labelEn, draft.presentation.labelBn),
                            onEdit = { controller.goToStep(AssistantWizardStep.PRESENTATION) }
                        )
                        ReviewRow(
                            label = stringResource(R.string.assistant_personality_label),
                            value = draft.personalities.joinToString(", ") {
                                localized(it.labelEn, it.labelBn)
                            }.ifBlank { "—" },
                            onEdit = { controller.goToStep(AssistantWizardStep.PERSONALITY) }
                        )
                        ReviewRow(
                            label = stringResource(R.string.assistant_behavior_label),
                            value = listOf(
                                localized(draft.behavior.formality.labelEn, draft.behavior.formality.labelBn),
                                localized(draft.behavior.responseLength.labelEn, draft.behavior.responseLength.labelBn),
                                localized(draft.behavior.initiative.labelEn, draft.behavior.initiative.labelBn)
                            ).joinToString(" · "),
                            onEdit = { controller.goToStep(AssistantWizardStep.BEHAVIOR) }
                        )
                        ReviewRow(
                            label = stringResource(R.string.assistant_language_label),
                            value = listOf(
                                "${localized("Spoken", "বলা")}: ${localized(draft.languages.spoken.labelEn, draft.languages.spoken.labelBn)}",
                                "${localized("Text", "লেখা")}: ${localized(draft.languages.text.labelEn, draft.languages.text.labelBn)}",
                                "${localized("Voice", "কণ্ঠ")}: ${localized(draft.languages.voice.labelEn, draft.languages.voice.labelBn)}"
                            ).joinToString(" · "),
                            onEdit = { controller.goToStep(AssistantWizardStep.LANGUAGE) }
                        )
                        ReviewRow(
                            label = stringResource(R.string.assistant_voice_label),
                            value = "${draft.voice.voiceName} · ${localized(draft.voice.expressiveStyle.labelEn, draft.voice.expressiveStyle.labelBn)}",
                            onEdit = { controller.goToStep(AssistantWizardStep.VOICE) }
                        )
                        ReviewRow(
                            label = stringResource(R.string.assistant_avatar_label),
                            value = listOf(
                                OrbStyle.fromStorage(draft.appearance.orbStyleKey)
                                    .let { localized(it.displayNameEn, it.displayNameBn) },
                                draft.appearance.themeStyleKey,
                                draft.appearance.themeMode.storageKey
                            ).joinToString(" · "),
                            onEdit = { controller.goToStep(AssistantWizardStep.PRESENTATION) }
                        )
                        ReviewRow(
                            label = stringResource(R.string.assistant_memory_label),
                            value = if (draft.memory.enabled) {
                                localized("On", "চালু")
                            } else {
                                localized("Off", "বন্ধ")
                            },
                            onEdit = { controller.goToStep(AssistantWizardStep.MEMORY) }
                        )
                        if (!draft.introduction.isNullOrBlank()) {
                            ReviewRow(
                                label = stringResource(R.string.assistant_intro_label),
                                value = draft.introduction.orEmpty(),
                                onEdit = { controller.goToStep(AssistantWizardStep.NAME) }
                            )
                        }
                        if (!draft.greetingMessage.isNullOrBlank()) {
                            ReviewRow(
                                label = stringResource(R.string.assistant_greeting_label),
                                value = draft.greetingMessage.orEmpty(),
                                onEdit = { controller.goToStep(AssistantWizardStep.NAME) }
                            )
                        }
                    }
                }

                AssistantWizardStep.MEET -> {
                    val created = uiState.createdProfile ?: draft
                    WizardCard {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            AssistantPreviewOrb(created)
                        }
                        Text(
                            text = created.assistantName.ifBlank { stringResource(R.string.assistant_step_meet) },
                            style = AponTypographyTokens.headline.copy(fontSize = 22.sp),
                            color = colors.foreground
                        )
                        val meetText = created.introduction?.takeIf { it.isNotBlank() }
                            ?: created.greetingMessage?.takeIf { it.isNotBlank() }
                        if (meetText != null) {
                            Text(
                                text = meetText,
                                style = AponTypographyTokens.body.copy(fontSize = 13.5.sp),
                                color = colors.secondary
                            )
                        }
                        Text(
                            text = if (uiState.cloudPersistenceAvailable) {
                                localized(
                                    "Saved to cloud and this device.",
                                    "ক্লাউড ও এই ডিভাইসে সংরক্ষিত হয়েছে।"
                                )
                            } else {
                                stringResource(R.string.assistant_local_only_note)
                            },
                            style = AponTypographyTokens.body.copy(fontSize = 12.sp),
                            color = colors.accentGold
                        )
                    }
                }
            }

            // Bottom navigation row
            if (step == AssistantWizardStep.MEET) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onStartConversation()
                            if (onWizardFinished != null) onWizardFinished() else onBack()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = AponShapeTokens.pill,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accentEmerald,
                            contentColor = colors.foreground
                        )
                    ) {
                        Text(stringResource(R.string.assistant_start_conversation_btn))
                    }
                    OutlinedButton(
                        onClick = { if (onWizardFinished != null) onWizardFinished() else onBack() },
                        modifier = Modifier.fillMaxWidth(),
                        shape = AponShapeTokens.pill
                    ) {
                        Text(stringResource(R.string.assistant_done_btn), color = colors.secondary)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (step != AssistantWizardStep.WELCOME) {
                        OutlinedButton(
                            onClick = { controller.backStep() },
                            shape = AponShapeTokens.pill
                        ) {
                            Text(stringResource(R.string.assistant_back_btn), color = colors.secondary)
                        }
                    } else {
                        Spacer(modifier = Modifier.size(1.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (step.isOptional && step != AssistantWizardStep.REVIEW) {
                            TextButton(onClick = { controller.skipStep() }) {
                                Text(stringResource(R.string.assistant_skip_btn), color = colors.secondary)
                            }
                        }
                        Button(
                            onClick = {
                                if (step == AssistantWizardStep.REVIEW) {
                                    showCreateConfirmDialog = true
                                } else {
                                    controller.nextStep()
                                }
                            },
                            enabled = !uiState.isSaving,
                            shape = AponShapeTokens.pill,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accentEmerald,
                                contentColor = colors.foreground
                            )
                        ) {
                            Text(
                                if (step == AssistantWizardStep.REVIEW) {
                                    stringResource(R.string.assistant_create_btn)
                                } else {
                                    stringResource(R.string.assistant_next_btn)
                                }
                            )
                        }
                    }
                }
            }

            if (showCreateConfirmDialog) {
                val displayName = draft.assistantName.trim().ifBlank { "—" }
                val langSummary = localized(draft.languages.spoken.labelEn, draft.languages.spoken.labelBn)
                AlertDialog(
                    onDismissRequest = { showCreateConfirmDialog = false },
                    title = {
                        Text(
                            text = stringResource(R.string.assistant_confirm_create_title),
                            color = colors.foreground
                        )
                    },
                    text = {
                        Text(
                            text = "${stringResource(R.string.assistant_confirm_create_body)}\n\n" +
                                "• $displayName · ${localized(draft.presentation.labelEn, draft.presentation.labelBn)}\n" +
                                "• $langSummary · ${draft.voice.voiceName}",
                            color = colors.secondary
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                showCreateConfirmDialog = false
                                controller.createAssistant()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accentEmerald,
                                contentColor = colors.foreground
                            )
                        ) {
                            Text(stringResource(R.string.assistant_create_btn))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showCreateConfirmDialog = false }) {
                            Text(stringResource(R.string.assistant_back_btn), color = colors.secondary)
                        }
                    }
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun AssistantPreviewOrb(draft: AssistantProfile) {
    val previewCd = stringResource(R.string.assistant_identity_preview_label)
    Box(
        modifier = Modifier
            .size(170.dp)
            .semantics { contentDescription = previewCd },
        contentAlignment = Alignment.Center
    ) {
        JoyaOrb(
            state = OrbState.STANDBY,
            audioLevel = 0f,
            pulseEnabled = true,
            onClick = {},
            orbSize = 150.dp,
            orbStyle = OrbStyle.fromStorage(draft.appearance.orbStyleKey),
            interactive = false
        )
    }
}

@Composable
private fun WizardCard(content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AponShapeTokens.medium)
            .background(colors.card)
            .border(hairline, colors.cardBorder, AponShapeTokens.medium)
            .padding(AponSpacingTokens.md),
        verticalArrangement = Arrangement.spacedBy(AponSpacingTokens.sm)
    ) {
        content()
    }
}

@Composable
private fun WizardField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    placeholder: String? = null,
    errorText: String? = null,
    singleLine: Boolean = true,
    imeAction: ImeAction = ImeAction.Next
) {
    val colors = LocalJoyaColors.current
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.accentCyan,
        unfocusedBorderColor = colors.pillBorder,
        errorBorderColor = colors.accentDanger,
        focusedTextColor = colors.foreground,
        unfocusedTextColor = colors.foreground,
        focusedLabelColor = colors.accentCyan,
        unfocusedLabelColor = colors.secondary
    )
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        isError = errorText != null,
        supportingText = errorText?.let { err ->
            { Text(err, color = colors.accentDanger) }
        },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 2,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Words,
            keyboardType = KeyboardType.Text,
            imeAction = imeAction
        ),
        colors = fieldColors,
        shape = AponShapeTokens.small,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun WizardChip(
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
                role = if (multiSelect) Role.Checkbox else Role.RadioButton
            ) { onClick() }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> SingleChoiceChips(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            WizardChip(
                text = label(option),
                selected = option == selected,
                onClick = { onSelect(option) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> BehaviorChipGroup(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    val colors = LocalJoyaColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = AponTypographyTokens.title.copy(fontSize = 13.sp),
            color = colors.foreground
        )
        SingleChoiceChips(options = options, selected = selected, label = label, onSelect = onSelect)
    }
}

@Composable
private fun WizardSwitchRow(
    title: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalJoyaColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = AponTypographyTokens.body.copy(fontSize = 13.sp),
            color = if (enabled) colors.foreground else colors.secondary,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled
        )
    }
}

@Composable
private fun ReviewRow(
    label: String,
    value: String,
    onEdit: () -> Unit
) {
    val colors = LocalJoyaColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = AponTypographyTokens.body.copy(fontSize = 11.5.sp),
                color = colors.secondary
            )
            Text(
                text = value,
                style = AponTypographyTokens.body.copy(fontSize = 13.sp),
                color = colors.foreground
            )
        }
        TextButton(onClick = onEdit) {
            Text(stringResource(R.string.assistant_edit_btn), color = colors.accentCyan, fontSize = 12.sp)
        }
    }
}

@Composable
private fun mapAssistantError(code: String, isBanglaUi: Boolean): String = when (code) {
    "assistant_name_required" -> stringResource(R.string.assistant_error_name_required)
    "personality_required" -> stringResource(R.string.assistant_error_personality_required)
    "custom_personality_required" -> stringResource(R.string.assistant_error_custom_required)
    "supported_voice_required", "unsupported_accent_preference" ->
        stringResource(R.string.assistant_error_voice_required)
    "too_many_personality_traits" -> stringResource(R.string.assistant_error_too_many_traits)
    else ->
        if (isBanglaUi) "দয়া করে এই ঘরটি ঠিক করুন।" else "Please fix this field."
}

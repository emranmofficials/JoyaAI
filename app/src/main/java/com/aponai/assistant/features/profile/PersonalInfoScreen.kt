package com.aponai.assistant.features.profile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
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
import com.aponai.assistant.ui.components.AponErrorState
import com.aponai.assistant.ui.components.AponLoadingState
import com.aponai.assistant.ui.theme.AponShapeTokens
import com.aponai.assistant.ui.theme.AponSpacingTokens
import com.aponai.assistant.ui.theme.AponTypographyTokens
import com.aponai.assistant.ui.theme.LocalJoyaColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.TimeZone

/**
 * Responsive Material 3 Personal Information Screen for the authenticated Apon AI user.
 * Keeps User Profile completely separate from AI Assistant identity & settings.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PersonalInfoScreen(
    uiState: UserProfileUiState,
    onFullNameChange: (String) -> Unit,
    onSelectGender: (GenderIdentity) -> Unit,
    onSkipGender: () -> Unit,
    onCustomGenderChange: (String) -> Unit,
    onDateOfBirthChange: (String) -> Unit,
    onLanguageChange: (String) -> Unit,
    onCountryChange: (String) -> Unit,
    onTimezoneChange: (String) -> Unit,
    onBioChange: (String) -> Unit,
    onPhotoSelected: (uriString: String, mimeType: String?, sizeBytes: Long) -> Unit,
    onClearPhoto: () -> Unit,
    onSaveClick: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    headerContent: (@Composable () -> Unit)? = null
) {
    val colors = LocalJoyaColors.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    val draft = uiState.draft

    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(draft.localPhotoUri) {
        val uriText = draft.localPhotoUri
        previewBitmap = if (uriText.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) { decodeLocalThumbnail(context, uriText) }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val (mime, size) = inspectPickedImage(context, uri)
            onPhotoSelected(uri.toString(), mime, size)
        }
    }

    val isBanglaUi = Locale.getDefault().language.equals("bn", ignoreCase = true)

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
            headerContent?.invoke()
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.profile_screen_title),
                        style = AponTypographyTokens.headline,
                        color = colors.foreground
                    )
                    Text(
                        text = stringResource(R.string.profile_screen_subtitle),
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

            if (uiState.isLoading) {
                AponLoadingState(message = stringResource(R.string.profile_loading))
                return@Column
            }

            if (!uiState.cloudPersistenceAvailable) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AponShapeTokens.medium)
                        .background(colors.accentGold.copy(alpha = if (colors.isDark) 0.12f else 0.14f))
                        .border(hairline, colors.accentGold.copy(alpha = 0.45f), AponShapeTokens.medium)
                        .padding(AponSpacingTokens.md)
                ) {
                    Text(
                        text = stringResource(R.string.profile_cloud_unavailable_notice),
                        style = AponTypographyTokens.body.copy(fontSize = 12.5.sp),
                        color = colors.foreground
                    )
                }
            }

            // Photo Card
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AponSpacingTokens.md)
                ) {
                    val avatarCd = stringResource(R.string.profile_photo_cd)
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(colors.pillFill)
                            .border(1.5.dp, colors.accentEmerald.copy(alpha = 0.55f), CircleShape)
                            .semantics { contentDescription = avatarCd },
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = previewBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = avatarCd,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            val initials = draft.fullName.trim().take(2).uppercase()
                                .ifEmpty { "AP" }
                            Text(
                                text = initials,
                                style = AponTypographyTokens.title.copy(fontSize = 20.sp),
                                color = colors.accentCyan
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.profile_photo_label),
                            style = AponTypographyTokens.title.copy(fontSize = 14.5.sp),
                            color = colors.foreground
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { photoPickerLauncher.launch("image/*") },
                                shape = AponShapeTokens.pill
                            ) {
                                Text(
                                    text = stringResource(R.string.profile_photo_choose),
                                    color = colors.accentCyan,
                                    fontSize = 12.sp
                                )
                            }
                            if (!draft.localPhotoUri.isNullOrBlank() || !draft.photoUrl.isNullOrBlank()) {
                                OutlinedButton(
                                    onClick = onClearPhoto,
                                    shape = AponShapeTokens.pill
                                ) {
                                    Text(
                                        text = stringResource(R.string.profile_photo_remove),
                                        color = colors.secondary,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }

                when (uiState.photoUploadStatus) {
                    StorageUploadStatus.LOCAL_PREVIEW_ONLY_STORAGE_BLOCKED -> {
                        Text(
                            text = stringResource(R.string.profile_photo_storage_blocked),
                            style = AponTypographyTokens.body.copy(fontSize = 12.sp),
                            color = colors.accentGold
                        )
                    }
                    StorageUploadStatus.GOOGLE_PHOTO_LINKED -> {
                        Text(
                            text = stringResource(R.string.profile_photo_google_prefilled),
                            style = AponTypographyTokens.body.copy(fontSize = 12.sp),
                            color = colors.secondary
                        )
                    }
                    StorageUploadStatus.VALIDATION_FAILED -> {
                        Text(
                            text = mapProfileError(uiState.photoErrorCode ?: "unsupported_image_type", isBanglaUi),
                            style = AponTypographyTokens.body.copy(fontSize = 12.sp),
                            color = colors.accentDanger
                        )
                    }
                    StorageUploadStatus.NONE -> Unit
                }
            }

            // Required Section: Name & Explicit Gender Selection
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AponShapeTokens.medium)
                    .background(colors.card)
                    .border(hairline, colors.cardBorder, AponShapeTokens.medium)
                    .padding(AponSpacingTokens.md),
                verticalArrangement = Arrangement.spacedBy(AponSpacingTokens.md)
            ) {
                Text(
                    text = stringResource(R.string.profile_required_section),
                    style = AponTypographyTokens.label,
                    color = colors.accentEmerald
                )

                val fieldColors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accentCyan,
                    unfocusedBorderColor = colors.pillBorder,
                    errorBorderColor = colors.accentDanger,
                    focusedTextColor = colors.foreground,
                    unfocusedTextColor = colors.foreground,
                    focusedLabelColor = colors.accentCyan,
                    unfocusedLabelColor = colors.secondary
                )

                val nameError = uiState.fieldErrors[UserProfileValidator.FIELD_FULL_NAME]
                OutlinedTextField(
                    value = draft.fullName,
                    onValueChange = onFullNameChange,
                    label = { Text(stringResource(R.string.profile_full_name_label)) },
                    placeholder = { Text(stringResource(R.string.profile_full_name_hint)) },
                    isError = nameError != null,
                    supportingText = nameError?.let { code ->
                        { Text(mapProfileError(code, isBanglaUi), color = colors.accentDanger) }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Next
                    ),
                    colors = fieldColors,
                    shape = AponShapeTokens.small,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.profile_gender_label),
                        style = AponTypographyTokens.title.copy(fontSize = 14.sp),
                        color = colors.foreground
                    )
                    Text(
                        text = stringResource(R.string.profile_gender_skip),
                        style = AponTypographyTokens.label.copy(fontSize = 11.5.sp),
                        color = colors.accentGold,
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = onSkipGender
                            )
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GenderIdentity.entries.forEach { option ->
                        val selected = draft.genderIdentity == option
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
                                    role = Role.RadioButton
                                ) {
                                    onSelectGender(option)
                                }
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = stringResource(option.labelRes),
                                style = AponTypographyTokens.body.copy(
                                    fontSize = 12.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (selected) colors.foreground else colors.secondary
                            )
                        }
                    }
                }

                uiState.fieldErrors[UserProfileValidator.FIELD_GENDER]?.let { code ->
                    Text(
                        text = mapProfileError(code, isBanglaUi),
                        style = AponTypographyTokens.body.copy(fontSize = 12.sp),
                        color = colors.accentDanger
                    )
                }

                if (draft.genderIdentity == GenderIdentity.CUSTOM) {
                    val customErr = uiState.fieldErrors[UserProfileValidator.FIELD_CUSTOM_GENDER]
                    OutlinedTextField(
                        value = draft.customGenderLabel.orEmpty(),
                        onValueChange = onCustomGenderChange,
                        label = { Text(stringResource(R.string.profile_custom_gender_label)) },
                        isError = customErr != null,
                        supportingText = customErr?.let { code ->
                            { Text(mapProfileError(code, isBanglaUi), color = colors.accentDanger) }
                        },
                        singleLine = true,
                        colors = fieldColors,
                        shape = AponShapeTokens.small,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Optional Personal Fields
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AponShapeTokens.medium)
                    .background(colors.card)
                    .border(hairline, colors.cardBorder, AponShapeTokens.medium)
                    .padding(AponSpacingTokens.md),
                verticalArrangement = Arrangement.spacedBy(AponSpacingTokens.md)
            ) {
                Text(
                    text = stringResource(R.string.profile_optional_section),
                    style = AponTypographyTokens.label,
                    color = colors.accentGold
                )

                val fieldColors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accentCyan,
                    unfocusedBorderColor = colors.pillBorder,
                    errorBorderColor = colors.accentDanger,
                    focusedTextColor = colors.foreground,
                    unfocusedTextColor = colors.foreground,
                    focusedLabelColor = colors.accentCyan,
                    unfocusedLabelColor = colors.secondary
                )

                val dobErr = uiState.fieldErrors[UserProfileValidator.FIELD_DOB]
                OutlinedTextField(
                    value = draft.dateOfBirth.orEmpty(),
                    onValueChange = onDateOfBirthChange,
                    label = { Text(stringResource(R.string.profile_dob_label)) },
                    placeholder = { Text("YYYY-MM-DD (e.g. 1998-05-14)") },
                    isError = dobErr != null,
                    supportingText = dobErr?.let { code ->
                        { Text(mapProfileError(code, isBanglaUi), color = colors.accentDanger) }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Next
                    ),
                    colors = fieldColors,
                    shape = AponShapeTokens.small,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = stringResource(R.string.profile_language_label),
                    style = AponTypographyTokens.title.copy(fontSize = 13.5.sp),
                    color = colors.foreground
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("bn" to "বাংলা", "en" to "English", "hi" to "हिन्दी").forEach { (code, title) ->
                        val selected = draft.preferredLanguage == code
                        Box(
                            modifier = Modifier
                                .clip(AponShapeTokens.pill)
                                .background(
                                    if (selected) colors.accentCyan.copy(alpha = if (colors.isDark) 0.22f else 0.14f)
                                    else colors.pillFill
                                )
                                .border(
                                    width = if (selected) 1.3.dp else hairline,
                                    color = if (selected) colors.accentCyan else colors.pillBorder,
                                    shape = AponShapeTokens.pill
                                )
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.RadioButton
                                ) { onLanguageChange(code) }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = title,
                                style = AponTypographyTokens.body.copy(fontSize = 12.5.sp),
                                color = if (selected) colors.foreground else colors.secondary
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = draft.country.orEmpty(),
                    onValueChange = onCountryChange,
                    label = { Text(stringResource(R.string.profile_country_label)) },
                    placeholder = { Text("Bangladesh") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next
                    ),
                    colors = fieldColors,
                    shape = AponShapeTokens.small,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = draft.timezone.orEmpty(),
                    onValueChange = onTimezoneChange,
                    label = { Text(stringResource(R.string.profile_timezone_label)) },
                    placeholder = { Text(TimeZone.getDefault().id) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Next
                    ),
                    colors = fieldColors,
                    shape = AponShapeTokens.small,
                    modifier = Modifier.fillMaxWidth()
                )

                val bioErr = uiState.fieldErrors[UserProfileValidator.FIELD_BIO]
                OutlinedTextField(
                    value = draft.bioNote.orEmpty(),
                    onValueChange = { if (it.length <= UserProfileValidator.MAX_BIO) onBioChange(it) },
                    label = { Text(stringResource(R.string.profile_bio_label)) },
                    placeholder = { Text(stringResource(R.string.profile_bio_hint)) },
                    isError = bioErr != null,
                    supportingText = {
                        val msg = bioErr?.let { mapProfileError(it, isBanglaUi) }
                            ?: "${draft.bioNote?.length ?: 0}/${UserProfileValidator.MAX_BIO}"
                        Text(msg, color = if (bioErr != null) colors.accentDanger else colors.secondary)
                    },
                    minLines = 2,
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    colors = fieldColors,
                    shape = AponShapeTokens.small,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (uiState.isBannerError && uiState.bannerMessageEn != null) {
                AponErrorState(
                    title = stringResource(R.string.profile_error_title),
                    message = if (isBanglaUi) uiState.bannerMessageBn ?: uiState.bannerMessageEn else uiState.bannerMessageEn
                )
            } else if (!uiState.isBannerError && uiState.bannerMessageEn != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AponShapeTokens.medium)
                        .background(colors.accentEmerald.copy(alpha = if (colors.isDark) 0.14f else 0.12f))
                        .border(hairline, colors.accentEmerald.copy(alpha = 0.45f), AponShapeTokens.medium)
                        .padding(AponSpacingTokens.md)
                ) {
                    Text(
                        text = if (isBanglaUi) uiState.bannerMessageBn ?: uiState.bannerMessageEn else uiState.bannerMessageEn,
                        style = AponTypographyTokens.body.copy(fontSize = 13.sp),
                        color = colors.foreground
                    )
                }
            }

            Button(
                onClick = {
                    focusManager.clearFocus()
                    onSaveClick()
                },
                enabled = !uiState.isSaving,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = AponShapeTokens.pill,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accentEmerald,
                    contentColor = Color.White
                )
            ) {
                if (uiState.isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        text = stringResource(R.string.profile_save_continue_btn),
                        style = AponTypographyTokens.title.copy(fontSize = 14.sp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(AponSpacingTokens.md))
        }
    }
}

private fun inspectPickedImage(context: Context, uri: Uri): Pair<String?, Long> {
    val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
    var size = 0L
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0) size = cursor.getLong(idx)
            }
        }
    }
    if (size <= 0L) {
        size = runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
        }.getOrDefault(0L)
    }
    return mime to size
}

private fun decodeLocalThumbnail(context: Context, uriString: String): Bitmap? {
    return runCatching {
        val uri = Uri.parse(uriString)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        val sampleSize = generateSequence(1) { it * 2 }.first { (maxDim / it) <= 512 }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        }
    }.getOrNull()
}

private fun mapProfileError(code: String, isBangla: Boolean): String {
    return when (code) {
        "full_name_required" -> if (isBangla) "আপনার নাম বা ডিসপ্লে নাম লিখুন।" else "Full name is required."
        "full_name_too_long" -> if (isBangla) "নাম সর্বোচ্চ ৮০ অক্ষরের মধ্যে হতে হবে।" else "Full name must be at most 80 characters."
        "gender_selection_required" -> if (isBangla) "যেকোনো একটি বিকল্প বেছে নিন বা 'Skip' চাপুন।" else "Please select an option or tap Skip."
        "custom_gender_required" -> if (isBangla) "অনুগ্রহ করে আপনার পরিচয় লিখুন।" else "Please enter your custom label."
        "custom_gender_too_long" -> if (isBangla) "সর্বোচ্চ ৪০ অক্ষরের মধ্যে লিখুন।" else "Maximum 40 characters."
        "invalid_date_of_birth" -> if (isBangla) "সঠিক জন্মতারিখ লিখুন (YYYY-MM-DD)।" else "Enter a valid past date in YYYY-MM-DD format."
        "bio_too_long" -> if (isBangla) "পরিচিতি সর্বোচ্চ ২০০ অক্ষরের মধ্যে রাখুন।" else "Introduction must be 200 characters or less."
        "sensitive_text_not_allowed" -> if (isBangla) "প্রোফাইলে পাসওয়ার্ড, OTP বা API কী লেখা যাবে না।" else "Passwords, OTPs, or API keys are not allowed in profile."
        "unsupported_image_type" -> if (isBangla) "শুধুমাত্র JPG, PNG বা WEBP ছবি নির্বাচন করুন।" else "Please select a JPG, PNG, or WEBP image."
        "image_too_large_max_2mb" -> if (isBangla) "ছবির সাইজ ২ MB-এর কম হতে হবে।" else "Image size must be 2 MB or smaller."
        "empty_image_file" -> if (isBangla) "ছবিটি পড়া যায়নি।" else "Could not read selected image."
        else -> if (isBangla) "তথ্য যাচাইয়ে সমস্যা হয়েছে।" else "Validation failed ($code)."
    }
}

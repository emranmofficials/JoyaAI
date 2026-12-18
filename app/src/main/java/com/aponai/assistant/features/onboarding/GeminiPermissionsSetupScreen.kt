package com.aponai.assistant.features.onboarding

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aponai.assistant.R
import com.aponai.assistant.live.GeminiLiveClient
import com.aponai.assistant.ui.theme.AponShapeTokens
import com.aponai.assistant.ui.theme.AponSpacingTokens
import com.aponai.assistant.ui.theme.AponTypographyTokens
import com.aponai.assistant.ui.theme.LocalJoyaColors

const val GEMINI_AI_STUDIO_URL = "https://aistudio.google.com/app/apikey"

/**
 * Combined Phase D onboarding step: Gemini configuration on top of the existing
 * device-permission setup. Both sections are optional and skippable.
 */
@Composable
fun GeminiPermissionsSetupScreen(
    statuses: Map<String, String>,
    onPermissionStatusChanged: (OnboardingPermissionId, PermissionStatus) -> Unit,
    onContinue: (Map<String, String>) -> Unit,
    onBack: () -> Unit,
    apiKeyProvider: () -> String?,
    apiKeySaver: (String) -> Unit,
    voiceName: String,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val controller = remember {
        GeminiSetupController(
            savedKeyProvider = apiKeyProvider,
            saveKey = apiKeySaver,
            testConnection = { key -> GeminiLiveClient.testConnection(key, voiceName) },
            scope = scope
        )
    }
    val geminiState by controller.state.collectAsState()
    val colors = LocalJoyaColors.current

    PermissionSetupScreen(
        statuses = statuses,
        onPermissionStatusChanged = onPermissionStatusChanged,
        onContinue = onContinue,
        onBack = onBack,
        modifier = modifier,
        topContent = {
            GeminiSetupSection(
                state = geminiState,
                onKeyChange = controller::updateKeyInput,
                onToggleVisibility = controller::toggleVisibility,
                onTest = controller::testAndSave
            )
            Spacer(modifier = Modifier.height(AponSpacingTokens.xs))
            Text(
                text = stringResource(R.string.onboarding_permissions_section_title),
                style = AponTypographyTokens.title.copy(fontSize = 15.sp),
                color = colors.foreground,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )
        }
    )
}

@Composable
private fun GeminiSetupSection(
    state: GeminiSetupUiState,
    onKeyChange: (String) -> Unit,
    onToggleVisibility: () -> Unit,
    onTest: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val context = LocalContext.current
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
            text = stringResource(R.string.gemini_section_title),
            style = AponTypographyTokens.title.copy(fontSize = 15.sp),
            color = colors.foreground
        )
        Text(
            text = stringResource(R.string.gemini_section_subtitle),
            style = AponTypographyTokens.body.copy(fontSize = 12.5.sp),
            color = colors.secondary
        )

        OutlinedTextField(
            value = state.keyInput,
            onValueChange = onKeyChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = {
                Text(
                    text = stringResource(R.string.gemini_api_key_label),
                    style = AponTypographyTokens.body.copy(fontSize = 12.5.sp)
                )
            },
            visualTransformation = if (state.keyVisible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                TextButton(onClick = onToggleVisibility) {
                    Text(
                        text = if (state.keyVisible) stringResource(R.string.gemini_hide)
                        else stringResource(R.string.gemini_show),
                        style = AponTypographyTokens.label,
                        color = colors.secondary
                    )
                }
            },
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

        if (state.savedKeyConfigured) {
            Text(
                text = stringResource(R.string.gemini_saved_key, state.maskedSavedKey),
                style = AponTypographyTokens.body.copy(fontSize = 11.5.sp),
                color = colors.accentEmerald
            )
        }

        TextButton(
            onClick = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GEMINI_AI_STUDIO_URL)))
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.gemini_get_key),
                style = AponTypographyTokens.label,
                color = colors.accentCyan
            )
        }
        Text(
            text = GEMINI_AI_STUDIO_URL,
            style = AponTypographyTokens.body.copy(fontSize = 11.sp),
            color = colors.secondary
        )

        OutlinedButton(
            onClick = onTest,
            enabled = !state.testing,
            modifier = Modifier.fillMaxWidth(),
            shape = AponShapeTokens.pill
        ) {
            Text(
                text = if (state.testing) stringResource(R.string.gemini_testing)
                else stringResource(R.string.gemini_test_btn),
                style = AponTypographyTokens.label,
                color = colors.foreground
            )
        }

        val statusText: String? = when {
            state.testing -> stringResource(R.string.gemini_testing)
            state.testPassed == true -> stringResource(R.string.gemini_test_success)
            state.testPassed == false || state.errorCode == GeminiSetupPolicy.ERROR_TEST_FAILED ->
                stringResource(R.string.gemini_test_failed)
            state.errorCode == GeminiSetupPolicy.ERROR_EMPTY_KEY ->
                stringResource(R.string.gemini_error_empty)
            else -> null
        }
        if (statusText != null) {
            Text(
                text = statusText,
                style = AponTypographyTokens.body.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                color = when {
                    state.testPassed == true -> colors.accentEmerald
                    state.testing -> colors.secondary
                    else -> colors.accentDanger
                }
            )
        }

        Text(
            text = stringResource(R.string.gemini_optional_note),
            style = AponTypographyTokens.body.copy(fontSize = 11.5.sp),
            color = colors.secondary
        )
    }
}

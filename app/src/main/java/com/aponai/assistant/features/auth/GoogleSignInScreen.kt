package com.aponai.assistant.features.auth

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aponai.assistant.R
import com.aponai.assistant.core.firebase.AuthState
import com.aponai.assistant.ui.components.AponBrandWordmark
import com.aponai.assistant.ui.components.AponErrorState
import com.aponai.assistant.ui.components.AponLoadingState
import com.aponai.assistant.ui.theme.AponShapeTokens
import com.aponai.assistant.ui.theme.AponSpacingTokens
import com.aponai.assistant.ui.theme.AponTypographyTokens
import com.aponai.assistant.ui.theme.LocalJoyaColors

/**
 * Google Sign-In Only & Firebase Foundation Entry / Account Panel.
 * Never fabricates credentials or offers unsupported auth methods.
 */
@Composable
fun GoogleSignInScreen(
    authState: AuthState,
    onContinueWithGoogle: (Activity) -> Unit,
    onRetryRefresh: () -> Unit,
    onContinueLocalMode: () -> Unit,
    onSignOut: () -> Unit,
    onProceedToMainApp: () -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    val context = LocalContext.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    val activity = context as? Activity

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AponSpacingTokens.lg, vertical = AponSpacingTokens.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .clip(AponShapeTokens.large)
                .background(colors.card)
                .border(hairline, colors.cardBorder, AponShapeTokens.large)
                .padding(AponSpacingTokens.lg),
            verticalArrangement = Arrangement.spacedBy(AponSpacingTokens.md)
        ) {
            AponBrandWordmark(logoSize = 52.dp, showTagline = true)

            if (onBack != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    OutlinedButton(
                        onClick = onBack,
                        shape = AponShapeTokens.pill
                    ) {
                        Text(stringResource(R.string.action_back), color = colors.secondary)
                    }
                }
            }

            when (authState) {
                is AuthState.Checking -> {
                    AponLoadingState(message = stringResource(R.string.auth_checking_session))
                }
                is AuthState.SigningIn -> {
                    AponLoadingState(message = stringResource(R.string.auth_signing_in))
                }
                is AuthState.UnconfiguredLocalMode -> {
                    Text(
                        text = stringResource(R.string.auth_setup_required_title),
                        style = AponTypographyTokens.title,
                        color = colors.accentGold
                    )
                    Text(
                        text = stringResource(R.string.auth_setup_required_body),
                        style = AponTypographyTokens.body.copy(fontSize = 13.sp),
                        color = colors.secondary
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AponShapeTokens.medium)
                            .background(colors.pillFill)
                            .border(hairline, colors.pillBorder, AponShapeTokens.medium)
                            .padding(AponSpacingTokens.md),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.auth_checklist_heading),
                            style = AponTypographyTokens.label,
                            color = colors.accentCyan
                        )
                        authState.missingChecklist.forEach { item ->
                            Text(
                                text = "• $item",
                                style = AponTypographyTokens.body.copy(fontSize = 12.5.sp),
                                color = colors.foreground
                            )
                        }
                    }
                    Button(
                        onClick = onContinueLocalMode,
                        modifier = Modifier.fillMaxWidth(),
                        shape = AponShapeTokens.pill,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accentEmerald,
                            contentColor = Color.White
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.auth_continue_local_btn),
                            style = AponTypographyTokens.label.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
                is AuthState.SignedOut -> {
                    Text(
                        text = stringResource(R.string.auth_welcome_headline),
                        style = AponTypographyTokens.headline,
                        color = colors.foreground
                    )
                    Text(
                        text = stringResource(R.string.auth_google_only_note),
                        style = AponTypographyTokens.body,
                        color = colors.secondary
                    )
                    Spacer(modifier = Modifier.height(AponSpacingTokens.xs))
                    Button(
                        onClick = { if (activity != null) onContinueWithGoogle(activity) },
                        enabled = activity != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = AponShapeTokens.pill,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accentCyan,
                            contentColor = Color.White
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.auth_continue_google_btn),
                            style = AponTypographyTokens.title.copy(fontSize = 14.sp)
                        )
                    }
                }
                is AuthState.Error -> {
                    AponErrorState(
                        title = stringResource(R.string.auth_error_title),
                        message = authState.error.messageBn,
                        retryLabel = stringResource(R.string.auth_retry_btn),
                        onRetry = onRetryRefresh
                    )
                    if (activity != null) {
                        Button(
                            onClick = { onContinueWithGoogle(activity) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = AponShapeTokens.pill,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accentEmerald,
                                contentColor = Color.White
                            )
                        ) {
                            Text(stringResource(R.string.auth_continue_google_btn))
                        }
                    }
                    if (authState.hasRecoverableLocalMode) {
                        OutlinedButton(
                            onClick = onContinueLocalMode,
                            modifier = Modifier.fillMaxWidth(),
                            shape = AponShapeTokens.pill
                        ) {
                            Text(
                                text = stringResource(R.string.auth_continue_local_btn),
                                color = colors.foreground
                            )
                        }
                    }
                }
                is AuthState.AuthenticatedNeedsOnboarding -> {
                    AuthenticatedAccountSummary(
                        email = authState.user.email ?: "Signed in with Google",
                        statusLabel = stringResource(R.string.auth_status_onboarding_pending),
                        accent = colors.accentGold
                    )
                    Text(
                        text = stringResource(R.string.auth_onboarding_phase_note),
                        style = AponTypographyTokens.body.copy(fontSize = 13.sp),
                        color = colors.secondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AponSpacingTokens.sm)
                    ) {
                        OutlinedButton(
                            onClick = onSignOut,
                            modifier = Modifier.weight(1f),
                            shape = AponShapeTokens.pill
                        ) {
                            Text(stringResource(R.string.auth_sign_out_btn), color = colors.foreground)
                        }
                        Button(
                            onClick = onProceedToMainApp,
                            modifier = Modifier.weight(1.4f),
                            shape = AponShapeTokens.pill,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accentEmerald,
                                contentColor = Color.White
                            )
                        ) {
                            Text(stringResource(R.string.auth_enter_app_btn))
                        }
                    }
                }
                is AuthState.AuthenticatedReady -> {
                    AuthenticatedAccountSummary(
                        email = authState.user.email ?: "Signed in with Google",
                        statusLabel = stringResource(R.string.auth_status_verified),
                        accent = colors.accentEmerald
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AponSpacingTokens.sm)
                    ) {
                        OutlinedButton(
                            onClick = onSignOut,
                            modifier = Modifier.weight(1f),
                            shape = AponShapeTokens.pill
                        ) {
                            Text(stringResource(R.string.auth_sign_out_btn), color = colors.foreground)
                        }
                        Button(
                            onClick = onProceedToMainApp,
                            modifier = Modifier.weight(1.4f),
                            shape = AponShapeTokens.pill,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accentEmerald,
                                contentColor = Color.White
                            )
                        ) {
                            Text(stringResource(R.string.auth_enter_app_btn))
                        }
                    }
                }
            }

            Text(
                text = stringResource(R.string.auth_uid_isolation_footer),
                style = AponTypographyTokens.body.copy(fontSize = 11.5.sp),
                color = colors.secondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun AuthenticatedAccountSummary(
    email: String,
    statusLabel: String,
    accent: Color
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AponShapeTokens.medium)
            .background(colors.pillFill)
            .border(hairline, colors.pillBorder, AponShapeTokens.medium)
            .padding(AponSpacingTokens.md),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = statusLabel,
            style = AponTypographyTokens.label,
            color = accent
        )
        Text(
            text = email,
            style = AponTypographyTokens.title.copy(fontSize = 15.sp),
            color = colors.foreground
        )
    }
}

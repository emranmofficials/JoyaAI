package com.aponai.assistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aponai.assistant.ui.theme.AponShapeTokens
import com.aponai.assistant.ui.theme.AponSpacingTokens
import com.aponai.assistant.ui.theme.AponTypographyTokens
import com.aponai.assistant.ui.theme.LocalJoyaColors

@Composable
fun AponLoadingState(
    message: String,
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(AponSpacingTokens.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(34.dp),
            color = colors.accentCyan,
            trackColor = colors.pillFill,
            strokeWidth = 3.dp
        )
        Spacer(modifier = Modifier.height(AponSpacingTokens.md))
        Text(
            text = message,
            style = AponTypographyTokens.body,
            color = colors.secondary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun AponErrorState(
    title: String,
    message: String,
    retryLabel: String? = null,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(AponShapeTokens.medium)
            .background(colors.accentDanger.copy(alpha = if (colors.isDark) 0.12f else 0.08f))
            .border(hairline, colors.accentDanger.copy(alpha = 0.40f), AponShapeTokens.medium)
            .padding(AponSpacingTokens.md),
        verticalArrangement = Arrangement.spacedBy(AponSpacingTokens.sm)
    ) {
        Text(
            text = title,
            style = AponTypographyTokens.title.copy(fontSize = 15.sp),
            color = colors.accentDanger
        )
        Text(
            text = message,
            style = AponTypographyTokens.body.copy(fontSize = 13.sp),
            color = colors.foreground
        )
        if (!retryLabel.isNullOrBlank() && onRetry != null) {
            Button(
                onClick = onRetry,
                shape = AponShapeTokens.pill,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accentDanger,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = retryLabel,
                    style = AponTypographyTokens.label.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}

@Composable
fun AponEmptyState(
    title: String,
    description: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(AponSpacingTokens.lg),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(AponShapeTokens.large)
                .background(colors.card)
                .border(hairline, colors.cardBorder, AponShapeTokens.large)
                .padding(AponSpacingTokens.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AponSpacingTokens.sm)
        ) {
            Text(
                text = title,
                style = AponTypographyTokens.title,
                color = colors.foreground,
                textAlign = TextAlign.Center
            )
            Text(
                text = description,
                style = AponTypographyTokens.body.copy(fontSize = 13.sp),
                color = colors.secondary,
                textAlign = TextAlign.Center
            )
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                Spacer(modifier = Modifier.height(AponSpacingTokens.xs))
                Button(
                    onClick = onAction,
                    shape = AponShapeTokens.pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accentEmerald,
                        contentColor = Color.White
                    )
                ) {
                    Text(
                        text = actionLabel,
                        style = AponTypographyTokens.label.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }
        }
    }
}

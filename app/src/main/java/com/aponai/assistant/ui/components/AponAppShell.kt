package com.aponai.assistant.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aponai.assistant.R
import com.aponai.assistant.ui.theme.AponShapeTokens
import com.aponai.assistant.ui.theme.AponSpacingTokens
import com.aponai.assistant.ui.theme.AponTheme
import com.aponai.assistant.ui.theme.AponThemeMode
import com.aponai.assistant.ui.theme.AponTypographyTokens
import com.aponai.assistant.ui.theme.AppThemeStyle
import com.aponai.assistant.ui.theme.LocalJoyaColors

/**
 * Reusable theme wrapper exposing Apon AI's Material 3 Light/Dark design tokens.
 */
@Composable
fun AponThemeProvider(
    themeMode: AponThemeMode = AponThemeMode.DEFAULT,
    isDark: Boolean = true,
    themeStyle: AppThemeStyle = AppThemeStyle.DEFAULT,
    content: @Composable () -> Unit
) {
    AponTheme(
        themeMode = themeMode,
        isDark = isDark,
        themeStyle = themeStyle,
        content = content
    )
}

/**
 * Shared application shell ensuring uniform Material 3 surfaces, insets,
 * topbar/bottombar slots, and snackbar host positioning across screens.
 */
@Composable
fun AponAppShell(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit
) {
    val colors = LocalJoyaColors.current
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        contentColor = colors.foreground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = topBar,
        bottomBar = bottomBar,
        snackbarHost = snackbarHost,
        content = content
    )
}

/**
 * Consistent Apon AI identity lockup (logo tile + app title + localized badge + tagline).
 */
@Composable
fun AponBrandWordmark(
    modifier: Modifier = Modifier,
    logoSize: Dp = 42.dp,
    showTagline: Boolean = true
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AponSpacingTokens.sm + 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(logoSize)
                .clip(AponShapeTokens.small)
                .background(colors.elevated)
                .border(hairline, colors.accentGold.copy(alpha = 0.45f), AponShapeTokens.small),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.apon_brand_logo),
                contentDescription = stringResource(R.string.header_logo_cd),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AponSpacingTokens.sm)
            ) {
                Text(
                    text = stringResource(R.string.header_app_name),
                    style = AponTypographyTokens.title.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = colors.foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                AponBrandBadge(label = stringResource(R.string.header_badge))
            }
            if (showTagline) {
                Text(
                    text = stringResource(R.string.header_subtitle),
                    style = AponTypographyTokens.body.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = colors.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun AponBrandBadge(
    label: String,
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    Box(
        modifier = modifier
            .clip(AponShapeTokens.pill)
            .background(colors.accentGold.copy(alpha = if (colors.isDark) 0.14f else 0.18f))
            .border(hairline, colors.accentGold.copy(alpha = 0.45f), AponShapeTokens.pill)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = AponTypographyTokens.label.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            color = colors.accentGold
        )
    }
}

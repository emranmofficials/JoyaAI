package com.aponai.assistant.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

val PureBlack = Color(0xFF000000)
val PureWhite = Color(0xFFFFFFFF)
val MidGray = Color(0xFF9CA3AF)
val HairlineDark = Color(0x14FFFFFF)
val HairlineLight = Color(0xFFD9D9D9)
val SurfaceDark = AponColorTokens.DarkSurface
val SurfaceLight = AponColorTokens.LightSurface
val MutedControlDark = AponColorTokens.DarkMutedControl
val MutedControlLight = AponColorTokens.LightMutedControl

val AccentCyan = AponColorTokens.DeepEmeraldBright
val AccentTeal = AponColorTokens.IslamicGreen
val AccentSky = AponColorTokens.DeepEmerald
val AccentPurple = AponColorTokens.IslamicGreenBright
val AccentViolet = AponColorTokens.SoftGoldBright
val AccentIndigo = AponColorTokens.DeepEmerald
val AccentEmerald = AponColorTokens.DeepEmeraldBright
val AccentGold = AponColorTokens.SoftGold
val AccentDanger = AponColorTokens.DangerDark

enum class AppThemeStyle(
    val storageKey: String,
    val displayName: String,
    val swatchColor: Color
) {
    MIDNIGHT_BLACK("midnight", "Deep Emerald", Color(0xFF065F46)),
    PURE_OLED("oled", "Pure OLED", Color(0xFF000000)),
    DEEP_NEBULA("nebula", "Islamic Green & Gold", Color(0xFF007A3D));

    fun next(): AppThemeStyle {
        val list = entries
        return list[(ordinal + 1) % list.size]
    }

    companion object {
        val DEFAULT = MIDNIGHT_BLACK

        fun fromStorage(raw: String?): AppThemeStyle {
            if (raw.isNullOrBlank()) return DEFAULT
            return entries.firstOrNull { it.storageKey.equals(raw.trim(), ignoreCase = true) }
                ?: DEFAULT
        }
    }
}

@Immutable
data class JoyaColors(
    val background: Color,
    val foreground: Color,
    val secondary: Color,
    val divider: Color,
    val surface: Color,
    val mutedControl: Color,
    val isDark: Boolean,
    val elevated: Color = AponColorTokens.DarkElevated,
    val card: Color = Color(0xCC0E1714),
    val cardBorder: Color = Color(0x2810B981),
    val accentCyan: Color = AponColorTokens.DeepEmeraldBright,
    val accentPurple: Color = AponColorTokens.IslamicGreenBright,
    val accentIndigo: Color = AponColorTokens.DeepEmerald,
    val accentEmerald: Color = AponColorTokens.DeepEmeraldBright,
    val accentGold: Color = AponColorTokens.SoftGoldBright,
    val accentDanger: Color = AponColorTokens.DangerDark,
    val borderHighlight: Color = Color(0x52D4AF37),
    val navBackground: Color = Color(0xF5070D0B),
    val userBubbleTop: Color = Color(0xFF0D2D23),
    val userBubbleBottom: Color = Color(0xFF082018),
    val aiBubble: Color = Color(0xFF0D1714),
    val pillFill: Color = Color(0x0DFFFFFF),
    val pillBorder: Color = Color(0x24FFFFFF),
    val themeStyle: AppThemeStyle = AppThemeStyle.MIDNIGHT_BLACK
)

val LocalJoyaColors = staticCompositionLocalOf {
    colorsForTheme(AppThemeStyle.MIDNIGHT_BLACK, isDark = true)
}

fun colorsForTheme(
    style: AppThemeStyle,
    isDark: Boolean = true
): JoyaColors {
    if (!isDark) {
        // Clean Neutral Light Theme with Deep Emerald Primary, Islamic Green Secondary & Soft Gold Accent
        return when (style) {
            AppThemeStyle.DEEP_NEBULA -> JoyaColors(
                background = Color(0xFFF5F8F6),
                foreground = AponColorTokens.LightTextPrimary,
                secondary = AponColorTokens.LightTextSecondary,
                divider = Color(0x24007A3D),
                surface = AponColorTokens.LightSurface,
                mutedControl = AponColorTokens.LightMutedControl,
                isDark = false,
                elevated = Color(0xFFFFFFFF),
                card = Color(0xFFFFFFFF),
                cardBorder = Color(0x2E007A3D),
                accentCyan = AponColorTokens.IslamicGreen,
                accentPurple = AponColorTokens.DeepEmerald,
                accentIndigo = AponColorTokens.DeepEmerald,
                accentEmerald = AponColorTokens.IslamicGreen,
                accentGold = AponColorTokens.SoftGoldLightInk,
                accentDanger = AponColorTokens.DangerLight,
                borderHighlight = Color(0x66D4AF37),
                navBackground = Color(0xF7FFFFFF),
                userBubbleTop = Color(0xFFE1F5EA),
                userBubbleBottom = Color(0xFFD2EFE0),
                aiBubble = Color(0xFFFFFFFF),
                pillFill = Color(0x12007A3D),
                pillBorder = Color(0x29007A3D),
                themeStyle = style
            )
            else -> JoyaColors(
                background = AponColorTokens.LightBackground,
                foreground = AponColorTokens.LightTextPrimary,
                secondary = AponColorTokens.LightTextSecondary,
                divider = AponColorTokens.LightDivider,
                surface = AponColorTokens.LightSurface,
                mutedControl = AponColorTokens.LightMutedControl,
                isDark = false,
                elevated = AponColorTokens.LightElevated,
                card = Color(0xFFFFFFFF),
                cardBorder = Color(0x26065F46),
                accentCyan = AponColorTokens.DeepEmerald,
                accentPurple = AponColorTokens.IslamicGreen,
                accentIndigo = AponColorTokens.DeepEmerald,
                accentEmerald = AponColorTokens.IslamicGreen,
                accentGold = AponColorTokens.SoftGoldLightInk,
                accentDanger = AponColorTokens.DangerLight,
                borderHighlight = Color(0x66D4AF37),
                navBackground = Color(0xF7FFFFFF),
                userBubbleTop = Color(0xFFE0F4EC),
                userBubbleBottom = Color(0xFFCFEEDF),
                aiBubble = Color(0xFFFFFFFF),
                pillFill = Color(0x10065F46),
                pillBorder = Color(0x26065F46),
                themeStyle = style
            )
        }
    }

    // High-contrast Dark Theme (Deep Emerald, Islamic Green, Soft Gold accents on clean dark neutral)
    return when (style) {
        AppThemeStyle.MIDNIGHT_BLACK -> JoyaColors(
            background = AponColorTokens.DarkBackground,
            foreground = AponColorTokens.DarkTextPrimary,
            secondary = AponColorTokens.DarkTextSecondary,
            divider = AponColorTokens.DarkDivider,
            surface = AponColorTokens.DarkSurface,
            mutedControl = AponColorTokens.DarkMutedControl,
            isDark = true,
            elevated = AponColorTokens.DarkElevated,
            card = Color(0xCC0E1714),
            cardBorder = Color(0x2B10B981),
            accentCyan = AponColorTokens.DeepEmeraldBright,
            accentPurple = AponColorTokens.IslamicGreenBright,
            accentIndigo = AponColorTokens.DeepEmerald,
            accentEmerald = AponColorTokens.IslamicGreenBright,
            accentGold = AponColorTokens.SoftGoldBright,
            accentDanger = AponColorTokens.DangerDark,
            borderHighlight = Color(0x52D4AF37),
            navBackground = Color(0xF5070D0B),
            userBubbleTop = Color(0xFF0E2F24),
            userBubbleBottom = Color(0xFF092119),
            aiBubble = Color(0xFF0C1512),
            pillFill = Color(0x0DFFFFFF),
            pillBorder = Color(0x22FFFFFF),
            themeStyle = style
        )
        AppThemeStyle.PURE_OLED -> JoyaColors(
            background = PureBlack,
            foreground = AponColorTokens.DarkTextPrimary,
            secondary = AponColorTokens.DarkTextSecondary,
            divider = Color(0x2110B981),
            surface = Color(0xFF080D0B),
            mutedControl = AponColorTokens.DarkMutedControl,
            isDark = true,
            elevated = Color(0xFF050807),
            card = Color(0xE60A110E),
            cardBorder = Color(0x2610B981),
            accentCyan = AponColorTokens.DeepEmeraldBright,
            accentPurple = AponColorTokens.IslamicGreenBright,
            accentIndigo = AponColorTokens.DeepEmerald,
            accentEmerald = AponColorTokens.IslamicGreenBright,
            accentGold = AponColorTokens.SoftGoldBright,
            accentDanger = AponColorTokens.DangerDark,
            borderHighlight = Color(0x52D4AF37),
            navBackground = Color(0xFA030605),
            userBubbleTop = Color(0xFF0C2A20),
            userBubbleBottom = Color(0xFF071C15),
            aiBubble = Color(0xFF080E0C),
            pillFill = Color(0x0DFFFFFF),
            pillBorder = Color(0x22FFFFFF),
            themeStyle = style
        )
        AppThemeStyle.DEEP_NEBULA -> JoyaColors(
            background = Color(0xFF06100C),
            foreground = AponColorTokens.DarkTextPrimary,
            secondary = AponColorTokens.DarkTextSecondary,
            divider = Color(0x2422C55E),
            surface = Color(0xFF0C1E16),
            mutedControl = AponColorTokens.DarkMutedControl,
            isDark = true,
            elevated = Color(0xFF091610),
            card = Color(0xCC0D2118),
            cardBorder = Color(0x33D4AF37),
            accentCyan = AponColorTokens.IslamicGreenBright,
            accentPurple = AponColorTokens.SoftGoldBright,
            accentIndigo = AponColorTokens.IslamicGreen,
            accentEmerald = AponColorTokens.DeepEmeraldBright,
            accentGold = AponColorTokens.SoftGoldBright,
            accentDanger = AponColorTokens.DangerDark,
            borderHighlight = Color(0x66D4AF37),
            navBackground = Color(0xF507120D),
            userBubbleTop = Color(0xFF10311F),
            userBubbleBottom = Color(0xFF0A2114),
            aiBubble = Color(0xFF0B1913),
            pillFill = Color(0x10FFFFFF),
            pillBorder = Color(0x26D4AF37),
            themeStyle = style
        )
    }
}

object JoyaTextStyles {
    val statusLabel = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        letterSpacing = 1.6.sp
    )

    val actionLink = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = 1.4.sp
    )

    val rowTitle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp
    )

    val rowValue = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        letterSpacing = 0.6.sp
    )

    val bodyLight = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp
    )
}

@Composable
fun AponTheme(
    themeMode: AponThemeMode = AponThemeMode.DEFAULT,
    isDark: Boolean? = null,
    themeStyle: AppThemeStyle = AppThemeStyle.DEFAULT,
    content: @Composable () -> Unit
) {
    val effectiveDark = when {
        themeMode == AponThemeMode.SYSTEM -> isSystemInDarkTheme()
        themeMode == AponThemeMode.LIGHT -> false
        isDark != null -> isDark
        else -> true
    }

    val resolvedColors = colorsForTheme(themeStyle, isDark = effectiveDark)
    val baseScheme = if (effectiveDark) {
        AponColorTokens.DarkMaterialScheme
    } else {
        AponColorTokens.LightMaterialScheme
    }
    val materialScheme = baseScheme.copy(
        background = resolvedColors.background,
        surface = resolvedColors.surface,
        onBackground = resolvedColors.foreground,
        onSurface = resolvedColors.foreground,
        primary = resolvedColors.accentCyan,
        secondary = resolvedColors.accentEmerald,
        tertiary = resolvedColors.accentGold,
        outline = resolvedColors.divider
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val bgArgb = resolvedColors.background.toArgb()
            val navArgb = resolvedColors.navBackground.toArgb()
            @Suppress("DEPRECATION")
            window.statusBarColor = bgArgb
            @Suppress("DEPRECATION")
            window.navigationBarColor = navArgb
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !effectiveDark
            controller.isAppearanceLightNavigationBars = !effectiveDark
        }
    }

    CompositionLocalProvider(LocalJoyaColors provides resolvedColors) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = AponTypographyTokens.MaterialTypography,
            shapes = AponShapeTokens.MaterialShapes,
            content = content
        )
    }
}

@Composable
fun JoyaTheme(
    isDark: Boolean = true,
    themeStyle: AppThemeStyle = AppThemeStyle.MIDNIGHT_BLACK,
    themeMode: AponThemeMode = if (isDark) AponThemeMode.DARK else AponThemeMode.LIGHT,
    content: @Composable () -> Unit
) {
    AponTheme(
        themeMode = themeMode,
        isDark = isDark,
        themeStyle = themeStyle,
        content = content
    )
}

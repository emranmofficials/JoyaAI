package com.joyaai.assistant.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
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
val SurfaceDark = Color(0xFF141926)
val SurfaceLight = Color(0xFFF4F4F4)
val MutedControlDark = Color(0xFF6B7280)
val MutedControlLight = Color(0xFFA3A3A3)

val AccentCyan = Color(0xFF7DD3FC)
val AccentTeal = Color(0xFF38BDF8)
val AccentSky = Color(0xFF0EA5E9)
val AccentPurple = Color(0xFFA78BFA)
val AccentViolet = Color(0xFFC084FC)
val AccentIndigo = Color(0xFF6366F1)
val AccentEmerald = Color(0xFF34D399)
val AccentDanger = Color(0xFFF87171)

enum class AppThemeStyle(
    val storageKey: String,
    val displayName: String,
    val swatchColor: Color
) {
    MIDNIGHT_BLACK("midnight", "Obsidian Aurora", Color(0xFF04060B)),
    PURE_OLED("oled", "Pure OLED", Color(0xFF000000)),
    DEEP_NEBULA("nebula", "Velvet Indigo", Color(0xFF090717));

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
    val elevated: Color = Color(0xFF0F131D),
    val card: Color = Color(0xB8141926),
    val cardBorder: Color = Color(0x14FFFFFF),
    val accentCyan: Color = AccentCyan,
    val accentPurple: Color = AccentPurple,
    val accentIndigo: Color = AccentIndigo,
    val accentEmerald: Color = AccentEmerald,
    val accentDanger: Color = AccentDanger,
    val borderHighlight: Color = Color(0x405CE1E6),
    val navBackground: Color = Color(0xF50A0C12),
    val userBubbleTop: Color = Color(0xFF1F233B),
    val userBubbleBottom: Color = Color(0xFF181B2E),
    val aiBubble: Color = Color(0xFF121722),
    val themeStyle: AppThemeStyle = AppThemeStyle.MIDNIGHT_BLACK
)

val LocalJoyaColors = staticCompositionLocalOf {
    colorsForTheme(AppThemeStyle.MIDNIGHT_BLACK)
}

fun colorsForTheme(style: AppThemeStyle): JoyaColors {
    return when (style) {
        AppThemeStyle.MIDNIGHT_BLACK -> JoyaColors(
            background = Color(0xFF04060B),
            foreground = Color(0xFFF4F6FB),
            secondary = Color(0xFF94A3B8),
            divider = Color(0x14FFFFFF),
            surface = Color(0xFF0F1523),
            mutedControl = Color(0xFF64748B),
            isDark = true,
            elevated = Color(0xFF0A0E17),
            card = Color(0xB80F1523),
            cardBorder = Color(0x14FFFFFF),
            accentCyan = AccentCyan,
            accentPurple = AccentPurple,
            accentIndigo = AccentIndigo,
            accentEmerald = AccentEmerald,
            accentDanger = AccentDanger,
            borderHighlight = Color(0x4D7DD3FC),
            navBackground = Color(0xF5070A12),
            userBubbleTop = Color(0xFF202546),
            userBubbleBottom = Color(0xFF171B36),
            aiBubble = Color(0xFF0F1421),
            themeStyle = style
        )
        AppThemeStyle.PURE_OLED -> JoyaColors(
            background = Color(0xFF000000),
            foreground = Color(0xFFF4F6FB),
            secondary = Color(0xFF94A3B8),
            divider = Color(0x17FFFFFF),
            surface = Color(0xFF0C0E14),
            mutedControl = Color(0xFF64748B),
            isDark = true,
            elevated = Color(0xFF06070B),
            card = Color(0xD90C0E14),
            cardBorder = Color(0x17FFFFFF),
            accentCyan = AccentCyan,
            accentPurple = AccentPurple,
            accentIndigo = AccentIndigo,
            accentEmerald = AccentEmerald,
            accentDanger = AccentDanger,
            borderHighlight = Color(0x4D7DD3FC),
            navBackground = Color(0xF7040508),
            userBubbleTop = Color(0xFF1B1F38),
            userBubbleBottom = Color(0xFF121526),
            aiBubble = Color(0xFF0A0D15),
            themeStyle = style
        )
        AppThemeStyle.DEEP_NEBULA -> JoyaColors(
            background = Color(0xFF090717),
            foreground = Color(0xFFF4F6FB),
            secondary = Color(0xFFA5A9C4),
            divider = Color(0x1AFFFFFF),
            surface = Color(0xFF16112E),
            mutedControl = Color(0xFF7B7F9E),
            isDark = true,
            elevated = Color(0xFF100C24),
            card = Color(0xBF16112E),
            cardBorder = Color(0x21A78BFA),
            accentCyan = AccentCyan,
            accentPurple = AccentPurple,
            accentIndigo = AccentIndigo,
            accentEmerald = AccentEmerald,
            accentDanger = AccentDanger,
            borderHighlight = Color(0x4DA78BFA),
            navBackground = Color(0xF50E0B1E),
            userBubbleTop = Color(0xFF28214A),
            userBubbleBottom = Color(0xFF1D1838),
            aiBubble = Color(0xFF130F28),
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

private val JoyaTypography = Typography(
    bodyLarge = JoyaTextStyles.rowTitle,
    bodyMedium = JoyaTextStyles.bodyLight,
    labelMedium = JoyaTextStyles.statusLabel
)

@Composable
fun JoyaTheme(
    isDark: Boolean = true,
    themeStyle: AppThemeStyle = AppThemeStyle.MIDNIGHT_BLACK,
    content: @Composable () -> Unit
) {
    @Suppress("UNUSED_VARIABLE")
    val unusedDarkFlag = isDark
    val joyaColors = colorsForTheme(themeStyle)

    val materialScheme = darkColorScheme(
        background = joyaColors.background,
        surface = joyaColors.surface,
        onBackground = joyaColors.foreground,
        onSurface = joyaColors.foreground,
        primary = joyaColors.accentCyan,
        onPrimary = PureBlack,
        secondary = joyaColors.accentPurple,
        outline = joyaColors.divider
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val bgArgb = joyaColors.background.toArgb()
            val navArgb = joyaColors.navBackground.toArgb()
            @Suppress("DEPRECATION")
            window.statusBarColor = bgArgb
            @Suppress("DEPRECATION")
            window.navigationBarColor = navArgb
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }
    }

    CompositionLocalProvider(LocalJoyaColors provides joyaColors) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = JoyaTypography,
            content = content
        )
    }
}

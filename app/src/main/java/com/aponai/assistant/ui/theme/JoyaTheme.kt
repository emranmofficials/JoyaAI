package com.aponai.assistant.ui.theme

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

val AccentCyan = Color(0xFF22D3EE)
val AccentTeal = Color(0xFF14B8A6)
val AccentSky = Color(0xFF06B6D4)
val AccentPurple = Color(0xFF10B981)
val AccentViolet = Color(0xFF34D399)
val AccentIndigo = Color(0xFF0D9488)
val AccentEmerald = Color(0xFF10B981)
val AccentDanger = Color(0xFFF87171)

enum class AppThemeStyle(
    val storageKey: String,
    val displayName: String,
    val swatchColor: Color
) {
    MIDNIGHT_BLACK("midnight", "Emerald & Cyan Glass", Color(0xFF041411)),
    PURE_OLED("oled", "Pure OLED Glass", Color(0xFF000000)),
    DEEP_NEBULA("nebula", "Deep Lagoon Cyber", Color(0xFF040D14));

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
            background = Color(0xFF030A09),
            foreground = Color(0xFFF2FBF9),
            secondary = Color(0xFF8AA8A4),
            divider = Color(0x1A34D399),
            surface = Color(0xFF0A1918),
            mutedControl = Color(0xFF5A7773),
            isDark = true,
            elevated = Color(0xFF071312),
            card = Color(0xBF0B1E1C),
            cardBorder = Color(0x2834D399),
            accentCyan = AccentCyan,
            accentPurple = AccentPurple,
            accentIndigo = AccentIndigo,
            accentEmerald = AccentEmerald,
            accentDanger = AccentDanger,
            borderHighlight = Color(0x5422D3EE),
            navBackground = Color(0xF505100F),
            userBubbleTop = Color(0xFF0F2D28),
            userBubbleBottom = Color(0xFF091F1C),
            aiBubble = Color(0xFF081414),
            themeStyle = style
        )
        AppThemeStyle.PURE_OLED -> JoyaColors(
            background = Color(0xFF000000),
            foreground = Color(0xFFF2FBF9),
            secondary = Color(0xFF8EA8A4),
            divider = Color(0x1A22D3EE),
            surface = Color(0xFF071110),
            mutedControl = Color(0xFF5D7673),
            isDark = true,
            elevated = Color(0xFF040A09),
            card = Color(0xDB081413),
            cardBorder = Color(0x2222D3EE),
            accentCyan = AccentCyan,
            accentPurple = AccentPurple,
            accentIndigo = AccentIndigo,
            accentEmerald = AccentEmerald,
            accentDanger = AccentDanger,
            borderHighlight = Color(0x4D34D399),
            navBackground = Color(0xF7030807),
            userBubbleTop = Color(0xFF0D2824),
            userBubbleBottom = Color(0xFF081A18),
            aiBubble = Color(0xFF07100F),
            themeStyle = style
        )
        AppThemeStyle.DEEP_NEBULA -> JoyaColors(
            background = Color(0xFF040D14),
            foreground = Color(0xFFF1FAFC),
            secondary = Color(0xFF8DA6B8),
            divider = Color(0x1C22D3EE),
            surface = Color(0xFF0A1D29),
            mutedControl = Color(0xFF5E7A8C),
            isDark = true,
            elevated = Color(0xFF07151F),
            card = Color(0xBF0B202D),
            cardBorder = Color(0x2922D3EE),
            accentCyan = AccentCyan,
            accentPurple = AccentPurple,
            accentIndigo = AccentIndigo,
            accentEmerald = AccentEmerald,
            accentDanger = AccentDanger,
            borderHighlight = Color(0x5222D3EE),
            navBackground = Color(0xF5051119),
            userBubbleTop = Color(0xFF0E2C3B),
            userBubbleBottom = Color(0xFF091E2A),
            aiBubble = Color(0xFF081620),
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

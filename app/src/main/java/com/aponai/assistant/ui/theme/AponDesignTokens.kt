package com.aponai.assistant.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * User-selectable Material 3 theme mode supporting system following as well as manual override.
 */
enum class AponThemeMode(
    val storageKey: String,
    val labelEn: String
) {
    SYSTEM("system", "System Default"),
    LIGHT("light", "Light Mode"),
    DARK("dark", "Dark Mode");

    fun next(): AponThemeMode {
        val list = entries
        return list[(ordinal + 1) % list.size]
    }

    companion object {
        val DEFAULT = DARK

        fun fromStorage(raw: String?, fallbackDark: Boolean = true): AponThemeMode {
            val clean = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.storageKey == clean }
                ?: if (fallbackDark) DARK else LIGHT
        }
    }
}

/**
 * Centralized Apon AI color design tokens:
 * Primary: Deep Emerald | Secondary: Islamic Green | Accent: Soft Gold
 * Surface: Clean Neutral | Text: High Contrast
 */
object AponColorTokens {
    // Brand Core Tokens
    val DeepEmerald = Color(0xFF065F46)
    val DeepEmeraldBright = Color(0xFF10B981)
    val DeepEmeraldContainerDark = Color(0xFF064E3B)
    val DeepEmeraldContainerLight = Color(0xFFD1FAE5)

    val IslamicGreen = Color(0xFF007A3D)
    val IslamicGreenBright = Color(0xFF22C55E)
    val IslamicGreenContainerDark = Color(0xFF053B20)
    val IslamicGreenContainerLight = Color(0xFFDCFCE7)

    val SoftGold = Color(0xFFD4AF37)
    val SoftGoldLightInk = Color(0xFF9A6F0C)
    val SoftGoldBright = Color(0xFFE9C46A)
    val SoftGoldContainerDark = Color(0xFF2A220B)
    val SoftGoldContainerLight = Color(0xFFFEF3C7)

    // Clean Neutral Surfaces & High-Contrast Ink (Dark)
    val DarkBackground = Color(0xFF070C0A)
    val DarkElevated = Color(0xFF0B1411)
    val DarkSurface = Color(0xFF101C18)
    val DarkSurfaceVariant = Color(0xFF162721)
    val DarkTextPrimary = Color(0xFFF3F8F6)
    val DarkTextSecondary = Color(0xFF9DB5AC)
    val DarkMutedControl = Color(0xFF647D74)
    val DarkDivider = Color(0x1E10B981)

    // Clean Neutral Surfaces & High-Contrast Ink (Light)
    val LightBackground = Color(0xFFF6F9F8)
    val LightElevated = Color(0xFFFFFFFF)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceVariant = Color(0xFFE9F0ED)
    val LightTextPrimary = Color(0xFF0A1913)
    val LightTextSecondary = Color(0xFF425C52)
    val LightMutedControl = Color(0xFF7B9188)
    val LightDivider = Color(0x24065F46)

    // Semantic Status
    val DangerDark = Color(0xFFF87171)
    val DangerLight = Color(0xFFDC2626)

    val DarkMaterialScheme: ColorScheme = darkColorScheme(
        primary = DeepEmeraldBright,
        onPrimary = Color(0xFF022C22),
        primaryContainer = DeepEmeraldContainerDark,
        onPrimaryContainer = Color(0xFFA7F3D0),
        secondary = IslamicGreenBright,
        onSecondary = Color(0xFF032312),
        secondaryContainer = IslamicGreenContainerDark,
        onSecondaryContainer = Color(0xFFBBF7D0),
        tertiary = SoftGoldBright,
        onTertiary = Color(0xFF241A02),
        tertiaryContainer = SoftGoldContainerDark,
        onTertiaryContainer = Color(0xFFFDE68A),
        background = DarkBackground,
        onBackground = DarkTextPrimary,
        surface = DarkSurface,
        onSurface = DarkTextPrimary,
        surfaceVariant = DarkSurfaceVariant,
        onSurfaceVariant = DarkTextSecondary,
        outline = Color(0x3810B981),
        error = DangerDark,
        onError = Color(0xFF450A0A)
    )

    val LightMaterialScheme: ColorScheme = lightColorScheme(
        primary = DeepEmerald,
        onPrimary = Color.White,
        primaryContainer = DeepEmeraldContainerLight,
        onPrimaryContainer = Color(0xFF022C22),
        secondary = IslamicGreen,
        onSecondary = Color.White,
        secondaryContainer = IslamicGreenContainerLight,
        onSecondaryContainer = Color(0xFF052E16),
        tertiary = SoftGoldLightInk,
        onTertiary = Color.White,
        tertiaryContainer = SoftGoldContainerLight,
        onTertiaryContainer = Color(0xFF3F2B00),
        background = LightBackground,
        onBackground = LightTextPrimary,
        surface = LightSurface,
        onSurface = LightTextPrimary,
        surfaceVariant = LightSurfaceVariant,
        onSurfaceVariant = LightTextSecondary,
        outline = Color(0x33065F46),
        error = DangerLight,
        onError = Color.White
    )
}

object AponSpacingTokens {
    val xs = 4.dp
    val sm = 8.dp
    val md = 16.dp
    val lg = 24.dp
    val xl = 32.dp
    val screenHorizontal = 16.dp
}

object AponShapeTokens {
    val small = RoundedCornerShape(10.dp)
    val medium = RoundedCornerShape(16.dp)
    val large = RoundedCornerShape(22.dp)
    val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val pill = RoundedCornerShape(999.dp)

    val MaterialShapes = Shapes(
        small = small,
        medium = medium,
        large = large,
        extraLarge = RoundedCornerShape(28.dp)
    )
}

object AponElevationTokens {
    val flat = 0.dp
    val subtle = 2.dp
    val card = 4.dp
    val floating = 8.dp
}

object AponTypographyTokens {
    val headline = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    )
    val title = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    )
    val body = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp
    )
    val label = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = 1.1.sp
    )

    val MaterialTypography = Typography(
        headlineSmall = headline,
        titleMedium = title,
        bodyLarge = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Medium,
            fontSize = 15.sp,
            lineHeight = 21.sp
        ),
        bodyMedium = body,
        labelMedium = label
    )
}

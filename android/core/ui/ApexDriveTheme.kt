package com.apexdrive.core.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.apexdrive.core.steering.ThemeMode

data class ApexColorPalette(
    val isDark: Boolean,
    val bgGraphite: Color,
    val bgPanel: Color,
    val surfaceCard: Color,
    val surfaceElevated: Color,
    val borderHairline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val amberGlow: Color,
    val cyanAccent: Color,
    val emeraldActive: Color,
    val criticalRed: Color
)

val DarkApexColors = ApexColorPalette(
    isDark = true,
    bgGraphite = Color(0xFF17181B),
    bgPanel = Color(0xFF111318),
    surfaceCard = Color(0xFF1A1E26),
    surfaceElevated = Color(0xFF222833),
    borderHairline = Color(0xFF2C3444),
    textPrimary = Color(0xFFF1F5F9),
    textSecondary = Color(0xFF9AA7B8),
    textMuted = Color(0xFF6B778A),
    amberGlow = Color(0xFFFF9E2C),
    cyanAccent = Color(0xFF00E5FF),
    emeraldActive = Color(0xFF00E676),
    criticalRed = Color(0xFFFF3B30)
)

val LightApexColors = ApexColorPalette(
    isDark = false,
    bgGraphite = Color(0xFFF3F5F8),
    bgPanel = Color(0xFFE8ECF2),
    surfaceCard = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFF0F4FA),
    borderHairline = Color(0xFFCBD5E1),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    textMuted = Color(0xFF64748B),
    amberGlow = Color(0xFFD97706),
    cyanAccent = Color(0xFF0284C7),
    emeraldActive = Color(0xFF059669),
    criticalRed = Color(0xFFDC2626)
)

val LocalApexColors = compositionLocalOf { DarkApexColors }

object ApexPalette {
    internal var activeColors by mutableStateOf(DarkApexColors)

    val isDark: Boolean get() = activeColors.isDark
    val BgGraphite: Color get() = activeColors.bgGraphite
    val BgPanel: Color get() = activeColors.bgPanel
    val SurfaceCard: Color get() = activeColors.surfaceCard
    val SurfaceElevated: Color get() = activeColors.surfaceElevated
    val BorderHairline: Color get() = activeColors.borderHairline
    val TextPrimary: Color get() = activeColors.textPrimary
    val TextSecondary: Color get() = activeColors.textSecondary
    val TextMuted: Color get() = activeColors.textMuted

    val AmberGlow: Color get() = activeColors.amberGlow
    val CyanAccent: Color get() = activeColors.cyanAccent
    val EmeraldActive: Color get() = activeColors.emeraldActive
    val CriticalRed: Color get() = activeColors.criticalRed

    // Semantic aliases used across upgraded cockpit & ETS2 screens
    val MatteGridBg: Color get() = activeColors.bgGraphite
    val DeepCharcoal: Color get() = activeColors.bgPanel
    val SlateSurface: Color get() = activeColors.surfaceCard
    val BrushedBezel: Color get() = activeColors.borderHairline
    val CyanTelemetry: Color get() = activeColors.cyanAccent
    val GreenOk: Color get() = activeColors.emeraldActive
    val RedAlert: Color get() = activeColors.criticalRed
}

private val ApexTypography = Typography(
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 15.sp
    )
)

@Composable
fun ApexDriveTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }
    val palette = if (useDark) DarkApexColors else LightApexColors
    SideEffect {
        ApexPalette.activeColors = palette
    }
    val colorScheme = if (useDark) {
        darkColorScheme(
            primary = palette.amberGlow,
            onPrimary = Color(0xFF0C0E12),
            secondary = palette.cyanAccent,
            onSecondary = Color(0xFF091017),
            background = palette.bgGraphite,
            onBackground = palette.textPrimary,
            surface = palette.surfaceCard,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.borderHairline,
            error = palette.criticalRed,
            onError = Color.White
        )
    } else {
        lightColorScheme(
            primary = palette.amberGlow,
            onPrimary = Color.White,
            secondary = palette.cyanAccent,
            onSecondary = Color.White,
            background = palette.bgGraphite,
            onBackground = palette.textPrimary,
            surface = palette.surfaceCard,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.borderHairline,
            error = palette.criticalRed,
            onError = Color.White
        )
    }

    CompositionLocalProvider(LocalApexColors provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ApexTypography,
            content = content
        )
    }
}

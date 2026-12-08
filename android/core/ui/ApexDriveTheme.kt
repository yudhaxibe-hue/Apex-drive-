package com.apexdrive.core.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object ApexPalette {
    val BgGraphite = Color(0xFF17181B)
    val BgPanel = Color(0xFF111318)
    val SurfaceCard = Color(0xFF1A1E26)
    val SurfaceElevated = Color(0xFF222833)
    val BorderHairline = Color(0xFF2C3444)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF9AA7B8)
    val TextMuted = Color(0xFF6B778A)

    val AmberGlow = Color(0xFFFF9E2C)      // Authentic European truck gauge backlight
    val CyanAccent = Color(0xFF00E5FF)     // Precision digital telemetry accent
    val EmeraldActive = Color(0xFF00E676)  // Connected / Signal / Cruise active
    val CriticalRed = Color(0xFFFF3B30)    // Brake / Air alert / Emergency

    // Semantic aliases used across upgraded cockpit & ETS2 screens
    val MatteGridBg = BgGraphite
    val DeepCharcoal = BgPanel
    val SlateSurface = SurfaceCard
    val BrushedBezel = BorderHairline
    val CyanTelemetry = CyanAccent
    val GreenOk = EmeraldActive
    val RedAlert = CriticalRed
}

private val ApexDarkColorScheme = darkColorScheme(
    primary = ApexPalette.AmberGlow,
    onPrimary = Color(0xFF0C0E12),
    secondary = ApexPalette.CyanAccent,
    onSecondary = Color(0xFF091017),
    background = ApexPalette.BgGraphite,
    onBackground = ApexPalette.TextPrimary,
    surface = ApexPalette.SurfaceCard,
    onSurface = ApexPalette.TextPrimary,
    surfaceVariant = ApexPalette.SurfaceElevated,
    onSurfaceVariant = ApexPalette.TextSecondary,
    outline = ApexPalette.BorderHairline,
    error = ApexPalette.CriticalRed,
    onError = Color.White
)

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
fun ApexDriveTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ApexDarkColorScheme,
        typography = ApexTypography,
        content = content
    )
}

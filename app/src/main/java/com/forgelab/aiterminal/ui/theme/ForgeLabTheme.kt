package com.forgelab.aiterminal.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object ForgeLabColors {
    val ObsidianBlack = Color(0xFF03050B)
    val MidnightBlue = Color(0xFF070B19)
    val SurfaceNavy = Color(0xFF0D1528)
    val ElevatedNavy = Color(0xFF13203B)
    val HairlineBorder = Color(0xFF1F3154)
    val NeonCyan = Color(0xFF00E5FF)
    val ForgePurple = Color(0xFF9D4EDD)
    val TextPrimary = Color(0xFFE6EDF7)
    val TextSecondary = Color(0xFF94A3B8)
    val EmeraldOk = Color(0xFF22C55E)
    val AmberWarn = Color(0xFFF59E0B)
    val CrimsonErr = Color(0xFFEF4444)
}

private val ForgeLabDarkColorScheme = darkColorScheme(
    primary = ForgeLabColors.NeonCyan,
    onPrimary = ForgeLabColors.ObsidianBlack,
    secondary = ForgeLabColors.ForgePurple,
    onSecondary = Color.White,
    background = ForgeLabColors.MidnightBlue,
    onBackground = ForgeLabColors.TextPrimary,
    surface = ForgeLabColors.SurfaceNavy,
    onSurface = ForgeLabColors.TextPrimary,
    surfaceVariant = ForgeLabColors.ElevatedNavy,
    onSurfaceVariant = ForgeLabColors.TextSecondary,
    outline = ForgeLabColors.HairlineBorder,
    error = ForgeLabColors.CrimsonErr
)

private val ForgeLabTypography = Typography(
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 20.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp)
)

@Composable
fun ForgeLabTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ForgeLabDarkColorScheme,
        typography = ForgeLabTypography,
        content = content
    )
}

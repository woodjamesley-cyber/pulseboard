package com.pulseboard.analytics.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class PulseColors(
    val positive: Color,
    val negative: Color,
    val card: Color,
    val cardElevated: Color,
    val border: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val grid: Color,
    val accent: Color,
    val accentSecondary: Color,
    val isDark: Boolean,
)

private val DarkPulse = PulseColors(
    positive = Mint,
    negative = Coral,
    card = InkElevated,
    cardElevated = InkSoft,
    border = Stroke,
    textSecondary = TextSecondary,
    textTertiary = TextTertiary,
    grid = Color(0xFF1B2129),
    accent = Violet,
    accentSecondary = Mint,
    isDark = true,
)

private val LightPulse = PulseColors(
    positive = Color(0xFF059669),
    negative = Color(0xFFDC2645),
    card = PaperElevated,
    cardElevated = PaperSoft,
    border = PaperStroke,
    textSecondary = InkOnPaperSecondary,
    textTertiary = Color(0xFF7C8698),
    grid = Color(0xFFE7EAF2),
    accent = VioletDeep,
    accentSecondary = Color(0xFF0E9F76),
    isDark = false,
)

val LocalPulseColors = staticCompositionLocalOf { DarkPulse }

@Composable
fun pulseColors(): PulseColors = LocalPulseColors.current

private val DarkScheme = darkColorScheme(
    primary = Violet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF241C4D),
    onPrimaryContainer = VioletSoft,
    secondary = Mint,
    onSecondary = Color(0xFF04231A),
    tertiary = Sky,
    onTertiary = Color(0xFF03202A),
    background = Ink,
    onBackground = TextPrimary,
    surface = InkElevated,
    onSurface = TextPrimary,
    surfaceVariant = InkSoft,
    onSurfaceVariant = TextSecondary,
    outline = Stroke,
    outlineVariant = StrokeSoft,
    error = Coral,
    onError = Color.White,
)

private val LightScheme = lightColorScheme(
    primary = VioletDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE8FF),
    onPrimaryContainer = Color(0xFF2A1B6B),
    secondary = Color(0xFF0E9F76),
    onSecondary = Color.White,
    tertiary = Color(0xFF0077A8),
    background = Paper,
    onBackground = InkOnPaper,
    surface = PaperElevated,
    onSurface = InkOnPaper,
    surfaceVariant = PaperSoft,
    onSurfaceVariant = InkOnPaperSecondary,
    outline = PaperStroke,
    outlineVariant = Color(0xFFEDEFF5),
    error = Color(0xFFDC2645),
    onError = Color.White,
)

private val PulseShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun PulseboardTheme(
    themeMode: String = "dark",
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode.lowercase()) {
        "light" -> false
        "system" -> systemDark
        else -> true
    }
    val pulse = if (dark) DarkPulse else LightPulse
    CompositionLocalProvider(LocalPulseColors provides pulse) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = PulseTypography,
            shapes = PulseShapes,
            content = content,
        )
    }
}

package com.antigravity.launcher.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp

object CosmicColors {
    val Background = Color(0xFF0B0F1A)
    val Surface = Color(0xFF121829)
    val SurfaceVariant = Color(0xFF1A233A)
    val SurfaceElevated = Color(0xFF212D4A)
    val Border = Color(0xFF2B3A5E)
    val Primary = Color(0xFF6366F1)
    val PrimaryLight = Color(0xFF818CF8)
    val Secondary = Color(0xFF38BDF8)
    val Tertiary = Color(0xFFA78BFA)
    val Success = Color(0xFF34D399)
    val Warning = Color(0xFFFBBF24)
    val Danger = Color(0xFFF87171)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)

    val TagPalette = listOf(
        Color(0xFF6366F1), // Indigo
        Color(0xFF38BDF8), // Sky
        Color(0xFFA78BFA), // Violet
        Color(0xFF34D399), // Emerald
        Color(0xFFF59E0B), // Amber
        Color(0xFFF472B6)  // Pink
    )
}

private val DarkColorScheme = darkColorScheme(
    primary = CosmicColors.Primary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF262966),
    onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = CosmicColors.Secondary,
    onSecondary = Color(0xFF042030),
    secondaryContainer = Color(0xFF0F2D46),
    onSecondaryContainer = Color(0xFFBAE6FD),
    tertiary = CosmicColors.Tertiary,
    onTertiary = Color(0xFF1F113B),
    background = CosmicColors.Background,
    onBackground = CosmicColors.TextPrimary,
    surface = CosmicColors.Surface,
    onSurface = CosmicColors.TextPrimary,
    surfaceVariant = CosmicColors.SurfaceVariant,
    onSurfaceVariant = CosmicColors.TextSecondary,
    outline = CosmicColors.Border,
    error = CosmicColors.Danger,
    onError = Color(0xFF2C0909)
)

private val AppTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 32.sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 22.sp
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    )
)

@Composable
fun AntigravityTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = DarkColorScheme,
            typography = AppTypography,
            content = content
        )
    }
}

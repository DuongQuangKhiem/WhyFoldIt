package com.whyfoldit.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val CyberBlack = Color(0xFF09090F)
val CyberSurface = Color(0xFF13131F)
val CyberCard = Color(0xFF1B1B2B)
val NeonViolet = Color(0xFF8B5CF6)
val NeonCyan = Color(0xFF06B6D4)
val NeonPink = Color(0xFFF43F5E)
val NeonEmerald = Color(0xFF10B981)
val NeonAmber = Color(0xFFF59E0B)
val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFF94A3B8)

private val DarkColors = darkColorScheme(
    primary = NeonViolet,
    secondary = NeonCyan,
    tertiary = NeonPink,
    background = CyberBlack,
    surface = CyberSurface,
    surfaceVariant = CyberCard,
    onPrimary = Color.White,
    onSecondary = Color.Black,
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    onSurfaceVariant = TextSecondary
)

@Composable
fun WhyFoldItTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        content = content
    )
}

package com.blkwp.lockdown.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object LockdownColors {
    val Background = Color(0xFF0B0F14)
    val Surface = Color(0xFF121821)
    val SurfaceElevated = Color(0xFF1A222E)
    val Border = Color(0xFF263242)

    val Crimson = Color(0xFFF43F5E)
    val CrimsonContainer = Color(0xFF2B1219)
    val Emerald = Color(0xFF10B981)
    val EmeraldContainer = Color(0xFF0E2920)
    val Amber = Color(0xFFF59E0B)
    val AmberContainer = Color(0xFF2C200D)

    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
}

private val DarkColors = darkColorScheme(
    primary = LockdownColors.Crimson,
    onPrimary = Color.White,
    primaryContainer = LockdownColors.CrimsonContainer,
    onPrimaryContainer = LockdownColors.TextPrimary,
    secondary = LockdownColors.Emerald,
    onSecondary = Color(0xFF042117),
    background = LockdownColors.Background,
    onBackground = LockdownColors.TextPrimary,
    surface = LockdownColors.Surface,
    onSurface = LockdownColors.TextPrimary,
    surfaceVariant = LockdownColors.SurfaceElevated,
    onSurfaceVariant = LockdownColors.TextSecondary,
    outline = LockdownColors.Border
)

private val LockdownTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.4.sp
    )
)

@Composable
fun BlkWpTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        typography = LockdownTypography,
        content = content
    )
}

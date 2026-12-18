package com.autoytradio.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object CockpitColors {
    val Canvas = Color(0xFF090C12)
    val Surface = Color(0xFF111622)
    val SurfaceElevated = Color(0xFF182032)
    val Border = Color(0xFF253047)
    val BorderSubtle = Color(0xFF1C2538)
    val Amber = Color(0xFFF59E0B)
    val AmberGlow = Color(0x2EF59E0B)
    val AmberDark = Color(0xFF2E1E06)
    val Emerald = Color(0xFF10B981)
    val EmeraldSoft = Color(0x2210B981)
    val EmeraldDark = Color(0xFF07291E)
    val Rose = Color(0xFFF43F5E)
    val RoseSoft = Color(0x26F43F5E)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
}

private val CockpitColorScheme = darkColorScheme(
    primary = CockpitColors.Amber,
    onPrimary = CockpitColors.Canvas,
    secondary = CockpitColors.Emerald,
    onSecondary = CockpitColors.Canvas,
    background = CockpitColors.Canvas,
    onBackground = CockpitColors.TextPrimary,
    surface = CockpitColors.Surface,
    onSurface = CockpitColors.TextPrimary,
    surfaceVariant = CockpitColors.SurfaceElevated,
    onSurfaceVariant = CockpitColors.TextSecondary,
    error = CockpitColors.Rose,
    onError = Color.White,
    outline = CockpitColors.Border
)

private val CockpitTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
        color = CockpitColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
        color = CockpitColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = CockpitColors.TextSecondary
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp,
        color = CockpitColors.TextSecondary
    )
)

@Composable
fun AutoYtRadioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CockpitColorScheme,
        typography = CockpitTypography,
        content = content
    )
}

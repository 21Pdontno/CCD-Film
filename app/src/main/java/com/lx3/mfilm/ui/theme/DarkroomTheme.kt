package com.lx3.mfilm.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object DarkroomColors {
    val BgGround = Color(0xFF0B0B0A)
    val BgSurface = Color(0xFF141413)
    val BgRaised = Color(0xFF1C1B19)
    val BgCard = Color(0xFF171614)
    val BorderHairline = Color(0xFF2B2A27)
    val BorderSubtle = Color(0xFF22211E)
    val TextPrimary = Color(0xFFECE8E1)
    val TextSecondary = Color(0xFF9B958C)
    val TextMuted = Color(0xFF6B665E)
    val AmberAccent = Color(0xFFECA834)
    val AmberDim = Color(0xFF3A2C14)
    val RedDot = Color(0xFFE0442F)
    val GreenOk = Color(0xFF4CAF78)
}

private val DarkroomColorScheme = darkColorScheme(
    primary = DarkroomColors.AmberAccent,
    onPrimary = Color(0xFF14110B),
    secondary = DarkroomColors.TextPrimary,
    onSecondary = DarkroomColors.BgGround,
    background = DarkroomColors.BgGround,
    onBackground = DarkroomColors.TextPrimary,
    surface = DarkroomColors.BgSurface,
    onSurface = DarkroomColors.TextPrimary,
    surfaceVariant = DarkroomColors.BgRaised,
    onSurfaceVariant = DarkroomColors.TextSecondary,
    outline = DarkroomColors.BorderHairline,
    error = DarkroomColors.RedDot,
    onError = Color.White
)

@Composable
fun DarkroomTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkroomColorScheme,
        content = content
    )
}

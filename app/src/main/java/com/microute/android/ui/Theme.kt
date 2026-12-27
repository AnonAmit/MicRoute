package com.microute.android.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object MicRoutePalette {
    val Background = Color(0xFF0B0B0D)
    val Surface = Color(0xFF141418)
    val SurfaceElevated = Color(0xFF1D1D23)
    val Outline = Color(0xFF2B2B34)
    val TextPrimary = Color(0xFFF4F4F6)
    val TextSecondary = Color(0xFF9E9EAA)
    val AccentRed = Color(0xFFE53935)
    val AccentRedDim = Color(0xFF3A1515)
    val VerifiedBorder = Color(0xFF2E6F40)
    val VerifiedBg = Color(0xFF112417)
    val VerifiedText = Color(0xFF7BE093)
    val WarnBorder = Color(0xFF7C5D18)
    val WarnBg = Color(0xFF241C0C)
    val WarnText = Color(0xFFF5C96B)
}

private val MicRouteDarkColors = darkColorScheme(
    primary = MicRoutePalette.AccentRed,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = MicRoutePalette.AccentRedDim,
    onPrimaryContainer = Color(0xFFFFDAD6),
    secondary = Color(0xFFC4C4CC),
    onSecondary = Color(0xFF141418),
    background = MicRoutePalette.Background,
    onBackground = MicRoutePalette.TextPrimary,
    surface = MicRoutePalette.Surface,
    onSurface = MicRoutePalette.TextPrimary,
    surfaceVariant = MicRoutePalette.SurfaceElevated,
    onSurfaceVariant = MicRoutePalette.TextSecondary,
    outline = MicRoutePalette.Outline,
    error = Color(0xFFF97066),
    onError = Color(0xFF1A0605),
)

@Composable
fun MicRouteTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MicRouteDarkColors,
        content = content,
    )
}

package com.microute.android.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val MicRouteDarkColors = darkColorScheme(
    primary = Color(0xFFD92D20),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF3A1210),
    onPrimaryContainer = Color(0xFFFFDAD6),
    secondary = Color(0xFFC4C4CC),
    onSecondary = Color(0xFF141418),
    background = Color(0xFF0E0E10),
    onBackground = Color(0xFFF3F3F5),
    surface = Color(0xFF17171B),
    onSurface = Color(0xFFF3F3F5),
    surfaceVariant = Color(0xFF232329),
    onSurfaceVariant = Color(0xFFA9A9B3),
    outline = Color(0xFF34343D),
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

package com.binbox.tv.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Scheme = darkColorScheme(
    primary = Color(0xFFE8E8E8),
    onPrimary = Color(0xFF0A0A0A),
    secondary = Color(0xFF9A9A9A),
    background = Color(0xFF060607),
    surface = Color(0xFF0B0B0D),
    onSurface = Color(0xFFEDEDED),
    surfaceVariant = Color(0xFF18181B),
    onSurfaceVariant = Color(0xFFA8A8AC),
)

@Composable
fun BinboxTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}

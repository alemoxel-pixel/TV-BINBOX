package com.binbox.tv.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Pure greyscale, no tint: Mike wants black-and-white backgrounds. */
private val Scheme = darkColorScheme(
    primary = Color(0xFFE8E8E8),
    onPrimary = Color(0xFF0A0A0A),
    secondary = Color(0xFF9A9A9A),
    background = Color(0xFF030304),
    surface = Color(0xFF080809),
    onSurface = Color(0xFFEDEDED),
    surfaceVariant = Color(0xFF101012),
    onSurfaceVariant = Color(0xFF9A9A9E),
)

@Composable
fun BinboxTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}

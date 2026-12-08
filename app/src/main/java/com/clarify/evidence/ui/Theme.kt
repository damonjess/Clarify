package com.clarify.evidence.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val ClarifyColors = darkColorScheme(
    primary = Color(0xFF6FD3C7),
    onPrimary = Color(0xFF06201D),
    secondary = Color(0xFF9AA7B2),
    background = Color(0xFF101113),
    onBackground = Color(0xFFE8EAEC),
    surface = Color(0xFF16191C),
    onSurface = Color(0xFFE8EAEC),
    surfaceVariant = Color(0xFF1E2327),
    onSurfaceVariant = Color(0xFFB9C2C9),
    error = Color(0xFFE57373)
)

/**
 * A dark theme on purpose: a neutral, low-glare background is the right surround when you are
 * judging brightness and contrast in an image.
 */
@Composable
fun ClarifyTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ClarifyColors, content = content)
}

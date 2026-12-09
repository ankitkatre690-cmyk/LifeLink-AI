package com.resq.sos.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val ResqColors = darkColorScheme(
    primary = Color(0xFFFF4D4F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF3A1418),
    onPrimaryContainer = Color(0xFFFFD0D2),
    secondary = Color(0xFF93C5FD),
    onSecondary = Color(0xFF0B1A2A),
    background = Color(0xFF0B0F14),
    onBackground = Color(0xFFE8EEF7),
    surface = Color(0xFF141C28),
    onSurface = Color(0xFFE8EEF7),
    surfaceVariant = Color(0xFF1A2433),
    onSurfaceVariant = Color(0xFF8B9BB0),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF3A0A0B),
    outline = Color(0xFF24303F),
)

object ResqPalette {
    val green = Color(0xFF22C55E)
    val amber = Color(0xFFFFB020)
    val blue = Color(0xFF3B82F6)
    val purple = Color(0xFFA855F7)
    val red = Color(0xFFFF4D4F)
    val muted = Color(0xFF8B9BB0)
}

@Composable
fun ResqTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ResqColors, content = content)
}

package com.vistara.iptv.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Brand palette (mirrors res/values/colors.xml).
private val Navy = Color(0xFF0A0F2D)
private val Purple = Color(0xFF6A00FF)
private val Pink = Color(0xFFFF2D7A)
private val Cyan = Color(0xFF00D4FF)

private val AppColors = darkColorScheme(
    primary = Cyan,
    onPrimary = Navy,
    primaryContainer = Color(0xFF3A1A8C),
    onPrimaryContainer = Color(0xFFE6DDFF),
    secondary = Pink,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF3A1A8C),
    onSecondaryContainer = Color(0xFFE6DDFF),
    tertiary = Purple,
    background = Navy,
    onBackground = Color(0xFFE8EAF6),
    surface = Color(0xFF141A3D),
    onSurface = Color(0xFFE8EAF6),
    surfaceVariant = Color(0xFF1E2552),
    onSurfaceVariant = Color(0xFFA9B1D6),
    outline = Color(0xFF3A4278),
    error = Color(0xFFFF8A80),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AppColors, content = content)
}

package com.sawtai.agent.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.isSystemInDarkTheme

private val Emerald = Color(0xFF10B981)
private val TealAccent = Color(0xFF14B8A6)
private val DarkBg = Color(0xFF0B1220)
private val DarkSurface = Color(0xFF131C2E)
private val DarkSurfaceVariant = Color(0xFF1E293B)
private val AmberWarn = Color(0xFFF59E0B)
private val CoralDanger = Color(0xFFEF4444)

private val DarkColors = darkColorScheme(
    primary = Emerald,
    onPrimary = Color(0xFF042F2E),
    secondary = TealAccent,
    onSecondary = Color(0xFF042F2E),
    background = DarkBg,
    onBackground = Color(0xFFF1F5F9),
    surface = DarkSurface,
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = Color(0xFFCBD5E1),
    tertiary = AmberWarn,
    error = CoralDanger
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF059669),
    onPrimary = Color.White,
    secondary = Color(0xFF0D9488),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF334155),
    tertiary = AmberWarn,
    error = CoralDanger
)

@Composable
fun SawtTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}

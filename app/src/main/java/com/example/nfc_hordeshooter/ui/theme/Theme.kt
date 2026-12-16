package com.example.nfc_hordeshooter.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF4DD0E1),
    onPrimary = Color(0xFF00363D),
    primaryContainer = Color(0xFF004F58),
    onPrimaryContainer = Color(0xFFB2EBF2),
    secondary = Color(0xFFFFB74D),
    onSecondary = Color(0xFF462A00),
    background = Color(0xFF101418),
    onBackground = Color(0xFFE1E6EB),
    surface = Color(0xFF181E24),
    onSurface = Color(0xFFE1E6EB),
    surfaceVariant = Color(0xFF242D36),
    onSurfaceVariant = Color(0xFFB0BEC5),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF490008)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF006874),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF97F0FF),
    onPrimaryContainer = Color(0xFF001F24),
    secondary = Color(0xFF8C5000),
    onSecondary = Color.White,
    background = Color(0xFFF5F8FA),
    onBackground = Color(0xFF161C21),
    surface = Color.White,
    onSurface = Color(0xFF161C21),
    surfaceVariant = Color(0xFFE6EDF2),
    onSurfaceVariant = Color(0xFF435059),
    error = Color(0xFFBA1A1A),
    onError = Color.White
)

/**
 * Zentrales Material-3-Theme für das NFC-Hordeshooter-Demo-Spiel.
 */
@Composable
fun NfcHordeshooterTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}

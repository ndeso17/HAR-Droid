package com.example.hartest

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Indigo = Color(0xFF3F4BC1)
private val IndigoDark = Color(0xFF9FA8FF)
private val Teal = Color(0xFF00696E)
private val TealDark = Color(0xFF4CD9E0)

private val LightColors = lightColorScheme(
    primary = Indigo,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E2FF),
    onPrimaryContainer = Color(0xFF0C1675),
    secondary = Teal,
    secondaryContainer = Color(0xFFB6ECF0),
    onSecondaryContainer = Color(0xFF002022),
    background = Color(0xFFFBFAFF),
    surface = Color(0xFFFBFAFF),
)

private val DarkColors = darkColorScheme(
    primary = IndigoDark,
    onPrimary = Color(0xFF1A237E),
    primaryContainer = Color(0xFF2A338C),
    onPrimaryContainer = Color(0xFFE0E2FF),
    secondary = TealDark,
    secondaryContainer = Color(0xFF004F53),
    onSecondaryContainer = Color(0xFFB6ECF0),
)

@Composable
fun HarTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}

package com.autochef.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Warm kitchen palette: tomato red primary, basil-olive secondary, cream surfaces.
private val LightColors = lightColorScheme(
    primary = Color(0xFFD64541),
    onPrimary = Color.White,
    secondary = Color(0xFF5B7553),
    onSecondary = Color.White,
    tertiary = Color(0xFFE8A13D),
    background = Color(0xFFFFF8F0),
    surface = Color(0xFFFFFDF9),
    onSurface = Color(0xFF2B2118),
    surfaceVariant = Color(0xFFF3E7D8)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFF8A80),
    onPrimary = Color(0xFF5D1210),
    secondary = Color(0xFFA8C3A0),
    onSecondary = Color(0xFF1E3319),
    tertiary = Color(0xFFFFC46B),
    background = Color(0xFF1A120B),
    surface = Color(0xFF241A12),
    onSurface = Color(0xFFF3E7D8),
    surfaceVariant = Color(0xFF332619)
)

@Composable
fun AutoChefTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}

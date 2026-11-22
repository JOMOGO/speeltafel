package app.speeltafel.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF1F5F4A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCDE9DD),
    onPrimaryContainer = Color(0xFF0B2A20),
    secondaryContainer = Color(0xFFDDE8E2),
    onSecondaryContainer = Color(0xFF16261F),
    background = Color(0xFFF6F4EF),
    onBackground = Color(0xFF1B1D1C),
    surface = Color(0xFFFBFAF6),
    onSurface = Color(0xFF1B1D1C),
    surfaceContainer = Color(0xFFF0EEE8),
    outlineVariant = Color(0xFFCFCBC0),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8FD3B8),
    onPrimary = Color(0xFF07382A),
    primaryContainer = Color(0xFF1F5F4A),
    onPrimaryContainer = Color(0xFFCDE9DD),
    secondaryContainer = Color(0xFF2A3A33),
    onSecondaryContainer = Color(0xFFD6E5DD),
    background = Color(0xFF14181A),
    onBackground = Color(0xFFE3E5E2),
    surface = Color(0xFF1A1F21),
    onSurface = Color(0xFFE3E5E2),
    surfaceContainer = Color(0xFF20262A),
    outlineVariant = Color(0xFF3C4447),
)

@Composable
fun SpeeltafelTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}

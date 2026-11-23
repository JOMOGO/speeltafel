package app.speeltafel.ui

import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.drawable.ColorDrawable
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView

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

/**
 * The app's own screens in light or [dark] colours, whatever Android is set to.
 *
 * The theme is applied in Compose and on the window, never to the activity's resources: the
 * WebView is created with the activity, and since Android 13 it tells the site light or dark
 * from that context's theme. Leaving the resources to follow Android keeps the site's pages as
 * the site shows them. Inside the app's screens Android's night mode is reported as [dark], so
 * Material's own sheets and dialogs (which ask isSystemInDarkTheme for their system bars) follow
 * the choice too.
 */
@Composable
fun SpeeltafelTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val view = LocalView.current
    LaunchedEffect(dark) {
        (view.context as? ComponentActivity)?.let { applyWindowTheme(it, dark) }
    }
    val configuration = LocalConfiguration.current
    val themed = remember(configuration, dark) {
        Configuration(configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                (if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
        }
    }
    CompositionLocalProvider(LocalConfiguration provides themed) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
    }
}

/** Whether Android itself is in dark mode, by [resources] that follow the device. */
fun systemDark(resources: Resources): Boolean =
    (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

/**
 * Draws the app edge to edge, with the window behind the screens in the theme's background (it
 * shows while a screen is being built) and the system bars' icons dark on light and light on
 * dark. Called on start and again whenever the theme changes.
 */
fun applyWindowTheme(activity: ComponentActivity, dark: Boolean) {
    activity.window.setBackgroundDrawable(ColorDrawable((if (dark) Dark else Light).background.toArgb()))
    activity.enableEdgeToEdge(
        statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark },
        // The same scrims enableEdgeToEdge uses by default, for the navigation bar on Android 9 and older.
        navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark },
    )
}

private val LIGHT_SCRIM = android.graphics.Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val DARK_SCRIM = android.graphics.Color.argb(0x80, 0x1b, 0x1b, 0x1b)

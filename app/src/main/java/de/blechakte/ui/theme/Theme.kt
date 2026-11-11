package de.blechakte.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Amber = Color(0xFFFFB300)
private val Slate = Color(0xFF37474F)

private val LightColors = lightColorScheme(
    primary = Slate,
    onPrimary = Color.White,
    secondary = Color(0xFF8D6E00),
    secondaryContainer = Color(0xFFFFE082),
    tertiary = Amber,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFB0BEC5),
    onPrimary = Color(0xFF1C313A),
    secondary = Amber,
    tertiary = Color(0xFFFFE082),
)

/** Material 3 mit dynamischen Farben (Android 12+), sonst Schiefergrau/Bernstein wie das App-Icon. */
@Composable
fun BlechakteTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        dark -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colors, content = content)
}

/** Farben der Kostengruppen in Diagrammen, gleich in hellem und dunklem Design gut unterscheidbar. */
object ChartColors {
    val fuel = Color(0xFF1E88E5)
    val maintenance = Color(0xFFF4511E)
    val fixed = Color(0xFF00897B)
    val accident = Color(0xFFFFB300)
    val other = Color(0xFF8E24AA)
}

package app.gedachtgemacht.riegel.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

// gedacht.gemacht. Farben
val Bg = Color(0xFF0D0D10)
val Surface1 = Color(0xFF15151B)
val Surface2 = Color(0xFF1C1C24)
val Line = Color(0xFF2A2A34)
val Accent = Color(0xFF9B8AFB)
val TextMain = Color(0xFFECEBF3)
val TextDim = Color(0xFF8B8A99)
val Danger = Color(0xFFF07C82)
val Good = Color(0xFF86D9A0)

// Markenschriften: JetBrains Mono und DM Sans als TTF nach res/font legen
// und hier per FontFamily(Font(R.font.…)) eintragen. Bis dahin Systemschriften.
val Mono: FontFamily = FontFamily.Monospace
val Sans: FontFamily = FontFamily.SansSerif

private val Scheme = darkColorScheme(
    primary = Accent,
    onPrimary = Bg,
    secondary = Accent,
    onSecondary = Bg,
    background = Bg,
    onBackground = TextMain,
    surface = Surface1,
    onSurface = TextMain,
    surfaceVariant = Surface2,
    onSurfaceVariant = TextDim,
    surfaceContainerLowest = Bg,
    surfaceContainerLow = Surface1,
    surfaceContainer = Surface1,
    surfaceContainerHigh = Surface2,
    surfaceContainerHighest = Surface2,
    outline = Line,
    outlineVariant = Line,
    error = Danger,
    onError = Bg,
)

@Composable
fun RiegelTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}

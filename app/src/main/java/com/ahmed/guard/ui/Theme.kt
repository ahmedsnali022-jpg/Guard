package com.ahmed.guard.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

val Bg = Color(0xFF050506)
val Surface1 = Color(0xFF0A0A0C)
val Surface2 = Color(0xFF141418)
val Line = Color(0xFF1E1E24)
val Accent = Color(0xFF7FB2FF)
val Bar = Color(0xFFA8D8F0)
val BarText = Color(0xFF0B1620)
val TextMain = Color(0xFFECEBF3)
val TextDim = Color(0xFF8B8A99)
val Danger = Color(0xFFF07C82)
val Good = Color(0xFF86D9A0)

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

private val Shapes = androidx.compose.material3.Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
)

@Composable
fun GuardTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, shapes = Shapes, content = content)
}

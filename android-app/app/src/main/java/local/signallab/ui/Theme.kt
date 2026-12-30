package local.signallab.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Background = Color(0xFF0E1114)
val Panel = Color(0xFF171C21)
val PanelHigh = Color(0xFF222930)
val Teal = Color(0xFF2DD4BF)
val Amber = Color(0xFFFFB020)
val Danger = Color(0xFFFF5D5D)
val TextPrimary = Color(0xFFE8EEF2)
val TextDim = Color(0xFF8B98A5)
val GridLine = Color(0xFF2A323B)

private val Scheme = darkColorScheme(
    primary = Teal,
    onPrimary = Color(0xFF00211D),
    primaryContainer = Color(0xFF0F4A43),
    onPrimaryContainer = Color(0xFFB8FFF3),
    secondary = Amber,
    onSecondary = Color(0xFF2B1B00),
    secondaryContainer = Color(0xFF0F4A43),
    onSecondaryContainer = Color(0xFFB8FFF3),
    error = Danger,
    background = Background,
    onBackground = TextPrimary,
    surface = Background,
    onSurface = TextPrimary,
    surfaceVariant = PanelHigh,
    onSurfaceVariant = TextDim,
    surfaceContainer = Panel,
    surfaceContainerHighest = PanelHigh,
    outline = GridLine,
)

@Composable
fun SignalLabTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}

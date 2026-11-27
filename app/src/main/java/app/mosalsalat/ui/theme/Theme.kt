package app.mosalsalat.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Gold = Color(0xFFE2A63B)
val Teal = Color(0xFF3BB3A9)
private val Background = Color(0xFF0D0E12)
private val Surface = Color(0xFF16181E)
private val SurfaceHigh = Color(0xFF20232B)

private val Colors = darkColorScheme(
    primary = Gold,
    onPrimary = Color(0xFF1E1300),
    primaryContainer = Color(0xFF4A3510),
    onPrimaryContainer = Color(0xFFFFDDA6),
    secondary = Teal,
    onSecondary = Color(0xFF00201D),
    secondaryContainer = Color(0xFF12413D),
    onSecondaryContainer = Color(0xFFB4F1E9),
    background = Background,
    onBackground = Color(0xFFE8E6E3),
    surface = Background,
    onSurface = Color(0xFFE8E6E3),
    surfaceVariant = SurfaceHigh,
    onSurfaceVariant = Color(0xFFB9B5AE),
    surfaceContainer = Surface,
    surfaceContainerLow = Surface,
    surfaceContainerHigh = SurfaceHigh,
    surfaceContainerHighest = Color(0xFF2A2D36),
    outline = Color(0xFF4A4D57),
    outlineVariant = Color(0xFF30333C),
)

@Composable
fun MosalsalatTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, content = content)
}

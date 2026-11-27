package app.mosalsalat.ui.theme

import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import app.mosalsalat.R
import app.mosalsalat.data.Settings

val Gold = Color(0xFFE2A63B)
val Teal = Color(0xFF3BB3A9)
val NewBadge = Color(0xFFE5484D)

/** IBM Plex Sans Arabic: clean modern Arabic with matching Latin. */
val PlexArabic = FontFamily(
    Font(R.font.ibm_plex_arabic_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_arabic_medium, FontWeight.Medium),
    Font(R.font.ibm_plex_arabic_semibold, FontWeight.SemiBold),
    Font(R.font.ibm_plex_arabic_bold, FontWeight.Bold),
)

private fun TextStyle.plex() = copy(fontFamily = PlexArabic)

private val AppTypography = Typography().let { t ->
    Typography(
        displayLarge = t.displayLarge.plex(),
        displayMedium = t.displayMedium.plex(),
        displaySmall = t.displaySmall.plex(),
        headlineLarge = t.headlineLarge.plex().copy(fontWeight = FontWeight.Bold),
        headlineMedium = t.headlineMedium.plex().copy(fontWeight = FontWeight.Bold),
        headlineSmall = t.headlineSmall.plex().copy(fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.plex().copy(fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.plex().copy(fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.plex().copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = t.bodyLarge.plex(),
        bodyMedium = t.bodyMedium.plex(),
        bodySmall = t.bodySmall.plex(),
        labelLarge = t.labelLarge.plex().copy(fontWeight = FontWeight.Medium),
        labelMedium = t.labelMedium.plex().copy(fontWeight = FontWeight.Medium),
        labelSmall = t.labelSmall.plex().copy(fontWeight = FontWeight.Medium),
    )
}

private val GoldScheme = darkColorScheme(
    primary = Gold,
    onPrimary = Color(0xFF1E1300),
    primaryContainer = Color(0xFF4A3510),
    onPrimaryContainer = Color(0xFFFFDDA6),
    secondary = Teal,
    onSecondary = Color(0xFF00201D),
    secondaryContainer = Color(0xFF12413D),
    onSecondaryContainer = Color(0xFFB4F1E9),
    background = Color(0xFF0D0E12),
    onBackground = Color(0xFFE8E6E3),
    surface = Color(0xFF0D0E12),
    onSurface = Color(0xFFE8E6E3),
    surfaceVariant = Color(0xFF20232B),
    onSurfaceVariant = Color(0xFFB9B5AE),
    surfaceContainer = Color(0xFF16181E),
    surfaceContainerLow = Color(0xFF16181E),
    surfaceContainerHigh = Color(0xFF20232B),
    surfaceContainerHighest = Color(0xFF2A2D36),
    outline = Color(0xFF4A4D57),
    outlineVariant = Color(0xFF30333C),
)

/** True black for OLED screens like the Galaxy S10+. */
private val BlackScheme = GoldScheme.copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceVariant = Color(0xFF16171B),
    surfaceContainer = Color(0xFF0B0B0D),
    surfaceContainerLow = Color(0xFF0B0B0D),
    surfaceContainerHigh = Color(0xFF16171B),
    surfaceContainerHighest = Color(0xFF1E1F24),
)

@Composable
fun colorSchemeFor(theme: String): ColorScheme = when {
    theme == Settings.THEME_BLACK -> BlackScheme
    theme == Settings.THEME_DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
        dynamicDarkColorScheme(LocalContext.current)
    else -> GoldScheme
}

@Composable
fun MosalsalatTheme(theme: String = Settings.THEME_GOLD, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colorSchemeFor(theme), typography = AppTypography, content = content)
}

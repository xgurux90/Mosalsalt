package app.mosalsalat.ui.theme

import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import app.mosalsalat.R
import app.mosalsalat.data.Settings

/** IBM Plex Sans Arabic: clean modern Arabic with matching Latin. */
val PlexArabic = FontFamily(
    Font(R.font.ibm_plex_arabic_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_arabic_medium, FontWeight.Medium),
    Font(R.font.ibm_plex_arabic_semibold, FontWeight.SemiBold),
    Font(R.font.ibm_plex_arabic_bold, FontWeight.Bold),
)

private fun TextStyle.plex() = copy(fontFamily = PlexArabic)

/** Aref Ruqaa: calligraphic Arabic for big series titles (banners, posters, series page). */
val TitleFont = FontFamily(Font(R.font.aref_ruqaa_bold, FontWeight.Bold))

/** Big title lettering at [size] sp, with room for the calligraphy's tall letters. */
fun titleLettering(size: Float, shadow: Boolean = true): TextStyle = TextStyle(
    fontFamily = TitleFont,
    fontWeight = FontWeight.Bold,
    fontSize = size.sp,
    lineHeight = (size * 1.35f).sp,
    shadow = if (shadow) Shadow(Color(0xCC000000), Offset(0f, 2f), 12f) else null,
)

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

/** Velvet (the default): deep wine with a rose-gold accent and crimson for what's new. */
internal val VelvetScheme = darkColorScheme(
    primary = Color(0xFFECB59E),
    onPrimary = Color(0xFF2A0F0D),
    primaryContainer = Color(0xFF5A2A2A),
    onPrimaryContainer = Color(0xFFFFDCCF),
    secondary = Color(0xFFC22A43),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF4A1220),
    onSecondaryContainer = Color(0xFFFFD9DE),
    tertiary = Color(0xFFE8C27A),
    onTertiary = Color(0xFF2A1A00),
    background = Color(0xFF16070C),
    onBackground = Color(0xFFF7E9E3),
    surface = Color(0xFF16070C),
    onSurface = Color(0xFFF7E9E3),
    surfaceVariant = Color(0xFF431E29),
    onSurfaceVariant = Color(0xFFC7A7A3),
    surfaceContainerLowest = Color(0xFF0F0407),
    surfaceContainerLow = Color(0xFF24101A),
    surfaceContainer = Color(0xFF32161F),
    surfaceContainerHigh = Color(0xFF431E29),
    surfaceContainerHighest = Color(0xFF52293A),
    surfaceBright = Color(0xFF52293A),
    surfaceDim = Color(0xFF16070C),
    outline = Color(0xFF7A565B),
    outlineVariant = Color(0xFF6B3F4A),
    // Messages at the bottom of the screen.
    inverseSurface = Color(0xFFF7E9E3),
    inverseOnSurface = Color(0xFF2A0F0D),
    inversePrimary = Color(0xFF9C2036),
)

/** Majlis: warm brown with saffron and turquoise (the old gold look, warmer). */
internal val MajlisScheme = darkColorScheme(
    primary = Color(0xFFE8A12F),
    onPrimary = Color(0xFF241400),
    primaryContainer = Color(0xFF4F3510),
    onPrimaryContainer = Color(0xFFFFDDA6),
    secondary = Color(0xFF2EA59B),
    onSecondary = Color(0xFF00201D),
    secondaryContainer = Color(0xFF0F3F3A),
    onSecondaryContainer = Color(0xFFB4F1E9),
    tertiary = Color(0xFF2EA59B),
    onTertiary = Color(0xFF00201D),
    background = Color(0xFF120E0A),
    onBackground = Color(0xFFF4E8D4),
    surface = Color(0xFF120E0A),
    onSurface = Color(0xFFF4E8D4),
    surfaceVariant = Color(0xFF3A2D1F),
    onSurfaceVariant = Color(0xFFB6A58A),
    surfaceContainerLowest = Color(0xFF0B0806),
    surfaceContainerLow = Color(0xFF1F1811),
    surfaceContainer = Color(0xFF2C2217),
    surfaceContainerHigh = Color(0xFF3A2D1F),
    surfaceContainerHighest = Color(0xFF493A29),
    surfaceBright = Color(0xFF493A29),
    surfaceDim = Color(0xFF120E0A),
    outline = Color(0xFF6A5A45),
    outlineVariant = Color(0xFF5E4C36),
    // Messages at the bottom of the screen.
    inverseSurface = Color(0xFFF4E8D4),
    inverseOnSurface = Color(0xFF241400),
    inversePrimary = Color(0xFF0F655D),
)

/** True black for OLED screens like the Galaxy S10+ (Velvet's colours on black). */
internal val BlackScheme = VelvetScheme.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceVariant = Color(0xFF2B171E),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF12090C),
    surfaceContainer = Color(0xFF1C0F13),
    surfaceContainerHigh = Color(0xFF2B171E),
    surfaceContainerHighest = Color(0xFF3A212A),
    surfaceBright = Color(0xFF3A212A),
    surfaceDim = Color(0xFF000000),
    outlineVariant = Color(0xFF57363F),
)

/** Paper: the light daytime theme, ink on warm paper with a vermilion accent. */
internal val PaperScheme = lightColorScheme(
    primary = Color(0xFFB5301A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDAD3),
    onPrimaryContainer = Color(0xFF3E0600),
    secondary = Color(0xFF151311),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8E2D9),
    onSecondaryContainer = Color(0xFF151311),
    tertiary = Color(0xFFB5301A),
    onTertiary = Color.White,
    background = Color(0xFFF2EDE4),
    onBackground = Color(0xFF151311),
    surface = Color(0xFFF2EDE4),
    onSurface = Color(0xFF151311),
    surfaceVariant = Color(0xFFE9E2D4),
    onSurfaceVariant = Color(0xFF5F5A53),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAF7F1),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFE9E2D4),
    surfaceContainerHighest = Color(0xFFDFD6C6),
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFDFD6C6),
    outline = Color(0xFF8F887E),
    outlineVariant = Color(0xFFBDB19C),
    // Messages at the bottom of the screen.
    inverseSurface = Color(0xFF2A2623),
    inverseOnSurface = Color(0xFFF7F4EF),
    inversePrimary = Color(0xFFFF9C88),
)

/** The light theme(s): system bars get dark icons. */
fun isLightTheme(theme: String) = theme == Settings.THEME_PAPER

@Composable
fun colorSchemeFor(theme: String): ColorScheme = when {
    theme == Settings.THEME_BLACK -> BlackScheme
    theme == Settings.THEME_PAPER -> PaperScheme
    theme == Settings.THEME_MAJLIS -> MajlisScheme
    theme == Settings.THEME_DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
        dynamicDarkColorScheme(LocalContext.current)
    else -> VelvetScheme
}

@Composable
fun MosalsalatTheme(theme: String = Settings.THEME_VELVET, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colorSchemeFor(theme), typography = AppTypography, shapes = AppShapes, content = content)
}

/** A small round sample of a theme for the theme choice: its page colour with its accent. */
@Composable
fun ThemeSwatch(theme: String) {
    val (page, accent) = when (theme) {
        Settings.THEME_MAJLIS -> MajlisScheme.background to MajlisScheme.primary
        Settings.THEME_PAPER -> PaperScheme.background to PaperScheme.primary
        Settings.THEME_BLACK -> BlackScheme.background to BlackScheme.primary
        else -> VelvetScheme.background to VelvetScheme.primary
    }
    androidx.compose.foundation.Canvas(androidx.compose.ui.Modifier.size(18.dp)) {
        val r = size.minDimension / 2
        drawCircle(page, r)
        drawCircle(accent, r * 0.45f, center.copy(x = center.x + r * 0.3f, y = center.y + r * 0.3f))
        drawCircle(Color(0x66808080), r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
    }
}

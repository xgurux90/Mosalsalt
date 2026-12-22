package app.mosalsalat.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mosalsalat.core.Series
import app.mosalsalat.ui.theme.PlexArabic
import app.mosalsalat.ui.theme.titleLettering
import app.mosalsalat.util.YouTubeLinks
import coil3.compose.AsyncImage

/**
 * Fills the space like [ContentScale.Crop], without the black bars of YouTube's 4:3 stills:
 * those are a wide (16:9) picture with a bar of an eighth of the height above and below it.
 */
object CropBars : ContentScale {
    override fun computeScaleFactor(srcSize: Size, dstSize: Size): ScaleFactor {
        val picture = if (srcSize.width / srcSize.height in 1.30f..1.36f) srcSize.width * 9f / 16f else srcSize.height
        val scale = maxOf(dstSize.width / srcSize.width, dstSize.height / picture)
        return ScaleFactor(scale, scale)
    }
}

/** How a drawn poster looks: by what kind of title it is. */
internal enum class PosterDesign(
    /** How far down the picture reaches. */
    val picture: Float,
) { DRAMA(0.72f), COMEDY(0.62f), SHOW(0.62f), CARTOON(0.62f) }

internal fun posterDesign(series: Series): PosterDesign = when {
    series.kind == Series.KIND_CARTOON -> PosterDesign.CARTOON
    series.kind == Series.KIND_SHOW -> PosterDesign.SHOW
    "comedy" in series.genres -> PosterDesign.COMEDY
    else -> PosterDesign.DRAMA
}

private val comedyGrounds = listOf(Color(0xFFF2B53A), Color(0xFFEE9A4D), Color(0xFFF0CB62), Color(0xFFE9A08A))
private val cartoonGrounds = listOf(Color(0xFF1F7F86), Color(0xFF3A62B0), Color(0xFFB9503A), Color(0xFF7049A6), Color(0xFF2F7D48))
private val showGrounds = listOf(Color(0xFF17424C), Color(0xFF4A1E3A), Color(0xFF1F3560), Color(0xFF5A2320), Color(0xFF24462F))
private val INK = Color(0xFF26120A)

/** The colour under the title: the picture's own colour made dark, or a cheerful one for comedies and cartoons. */
internal fun posterGround(series: Series, design: PosterDesign): Color {
    fun <T> pick(list: List<T>) = list[Math.floorMod(series.id.hashCode(), list.size)]
    return when (design) {
        PosterDesign.COMEDY -> pick(comedyGrounds)
        PosterDesign.CARTOON -> pick(cartoonGrounds)
        else -> {
            val show = design == PosterDesign.SHOW
            val hsv = FloatArray(3)
            android.graphics.Color.colorToHSV(series.color ?: 0x4A2028, hsv)
            // A greyish picture would give a programme a dull grey half: one of the fixed colours instead.
            if (show && hsv[1] < 0.35f) return pick(showGrounds)
            hsv[1] = if (show) hsv[1].coerceIn(0.5f, 0.68f) else hsv[1].coerceAtMost(0.62f)
            hsv[2] = if (show) 0.34f else 0.19f
            Color(android.graphics.Color.HSVToColor(hsv))
        }
    }
}

/**
 * A designed poster for titles without an official one: a frame of the first episode on top and
 * the title on a plain ground under it, so no text of the video shows through behind the title.
 * Dramas fade into a dark ground with a faint Arabic pattern; comedies, programmes and cartoons
 * each have their own shape and colours. The channel's logo is small, in the top corner.
 */
@Composable
internal fun GeneratedPoster(series: Series) {
    val design = posterDesign(series)
    val accent = kindAccent(series.kind)
    val ground = remember(series.id, series.color, design) { posterGround(series, design) }
    val urls = remember(series.id) {
        // The catalog's pick of the clearest frame first, then the episode's thumbnail.
        listOfNotNull(series.art, series.firstVideoId?.let { YouTubeLinks.thumbnail(it, "hqdefault") }, series.thumb).distinct()
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        FallbackImage(urls, Modifier.fillMaxWidth().fillMaxHeight(design.picture), CropBars)
        Box(Modifier.fillMaxSize().posterGround(design, ground, accent))
        if (design == PosterDesign.DRAMA) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(0.36f).align(Alignment.BottomCenter).arabesque(accent, 0.12f, 30.dp))
        }
        // The title is part of the picture: sized to the poster, not to the system's text size
        // (cards have the title under the poster as well, which does grow).
        val size = when {
            series.title.length <= 9 -> 24f
            series.title.length <= 16 -> 19f
            else -> 15f
        } * (maxWidth.value / 116f).coerceIn(0.5f, 1.8f) / LocalDensity.current.fontScale
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(if (design == PosterDesign.DRAMA) 0.36f else 0.33f)
                .padding(start = 6.dp, end = 6.dp, bottom = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                series.title,
                style = when (design) {
                    // Programmes: plain, bold lettering, like a channel's own titles.
                    PosterDesign.SHOW -> TextStyle(fontFamily = PlexArabic, fontWeight = FontWeight.Bold,
                        fontSize = (size * 0.82f).sp, lineHeight = (size * 1.12f).sp)
                    PosterDesign.DRAMA -> titleLettering(size)
                    else -> titleLettering(size, shadow = false)
                },
                color = if (design == PosterDesign.COMEDY) INK else Color.White,
                maxLines = if (series.title.length <= 9) 2 else 3,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        series.logo?.let { logo ->
            // Programmes: the channel that makes it.
            AsyncImage(
                logo, null, contentScale = ContentScale.Crop,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size((maxWidth * 0.2f).coerceIn(12.dp, 40.dp))
                    .clip(CircleShape).background(Color(0x55000000)),
            )
        }
    }
}

/** The ground under the title, with the edge that belongs to the design. */
private fun Modifier.posterGround(design: PosterDesign, ground: Color, accent: Color): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    when (design) {
        PosterDesign.DRAMA -> {
            val fade = Brush.verticalGradient(
                0f to Color(0x22000000), 0.34f to Color.Transparent, 0.52f to ground.copy(alpha = 0.55f), 0.66f to ground, 1f to ground,
            )
            onDrawBehind { drawRect(fade) }
        }
        PosterDesign.COMEDY -> {
            // A round hill.
            val hill = Path().apply {
                addOval(Rect(center = Offset(w / 2, h * 0.57f + w * 1.25f), radius = w * 1.25f))
            }
            val line = Stroke(w * 0.022f)
            onDrawBehind {
                drawPath(hill, ground)
                drawRect(ground, Offset(0f, h * 0.8f), Size(w, h * 0.2f))
                drawPath(hill, INK.copy(alpha = 0.85f), style = line)
            }
        }
        PosterDesign.SHOW -> {
            // A slanted edge with a stripe in the programmes' colour.
            fun slant(from: Float, to: Float, bottom: Boolean) = Path().apply {
                moveTo(0f, h * from)
                lineTo(w, h * (from - 0.07f))
                if (bottom) { lineTo(w, h); lineTo(0f, h) } else { lineTo(w, h * (to - 0.07f)); lineTo(0f, h * to) }
                close()
            }
            val base = slant(0.645f, 1f, bottom = true)
            val stripe = slant(0.62f, 0.65f, bottom = false)
            onDrawBehind {
                drawPath(base, ground)
                drawPath(stripe, accent)
            }
        }
        PosterDesign.CARTOON -> {
            // A row of clouds.
            val r = w / 7f
            onDrawBehind {
                drawRect(ground, Offset(0f, h * 0.62f), Size(w, h * 0.38f))
                for (i in 0..4) drawCircle(ground, r * if (i % 2 == 0) 1.05f else 0.8f, Offset(w * i / 4f, h * 0.63f))
            }
        }
    }
}

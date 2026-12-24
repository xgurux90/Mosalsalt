package app.mosalsalat.ui.home

import androidx.compose.material3.Icon
import androidx.compose.material3.FilledIconButton
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mosalsalat.R
import app.mosalsalat.core.Series
import app.mosalsalat.ui.components.CropBars
import app.mosalsalat.ui.components.PressIndication
import app.mosalsalat.ui.components.SectionHeader
import app.mosalsalat.ui.components.SeriesRow
import app.mosalsalat.ui.components.TextTabs
import app.mosalsalat.ui.components.rememberGround
import app.mosalsalat.ui.components.sharedPoster
import app.mosalsalat.ui.seriesMeta
import app.mosalsalat.ui.theme.Corners
import app.mosalsalat.ui.theme.titleLettering
import coil3.compose.AsyncImage

/** A wide block between Home's rows of posters: one series, large. */
internal class Block(val key: String, val kicker: String, val series: Series)

/** After this many rows of posters in a row comes a block that looks different. */
internal const val ROWS_BETWEEN_BLOCKS = 3

/** Large single recommendations of the day, from [best] (those with a wide picture), never the same as the banner. */
internal fun spotlights(best: List<Series>, featured: List<Series>, started: Set<String>, day: Long, count: Int = 3): List<Series> {
    val shown = featured.map { it.id }.toSet()
    val fit = best.filter { it.backdrop != null && it.id !in shown && it.id !in started }
    if (fit.size <= count) return fit
    val from = Math.floorMod(day * count, fit.size.toLong()).toInt()
    return List(count) { fit[(from + it) % fit.size] }
}

/** The best known of [airing] whose next episode comes within half a day, with its time. */
internal fun tonightsPick(airing: List<Series>, now: Long): Pair<Series, Long>? =
    airing.filter { it.backdrop != null }
        .mapNotNull { s -> s.airs?.nextAfter(now)?.takeIf { it - now < 12 * 3_600 }?.let { s to it } }
        .maxByOrNull { it.first.views }

/** One series across the page: its picture, why it is here, and its title in lettering. */
@Composable
internal fun WideCard(block: Block, onOpen: (Series, String) -> Unit) =
    WideCard(block.series, block.kicker, "block-${block.key}/${block.series.id}", Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp), onOpen = onOpen)

/** The same card anywhere: with [onPlay], a play button at its end. */
@Composable
internal fun WideCard(
    s: Series,
    kicker: String,
    key: String,
    modifier: Modifier = Modifier,
    onOpen: (Series, String) -> Unit,
    onPlay: (() -> Unit)? = null,
) {
    val ground = rememberGround(s)
    Box(
        modifier
            .widthIn(max = 720.dp).fillMaxWidth()
            .sharedPoster(key)
            .aspectRatio(16f / 9.5f)
            .clip(Corners.sheet)
            .then(if (ground == null) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh) else Modifier)
            .clickable(interactionSource = null, indication = PressIndication) { onOpen(s, key) },
    ) {
        AsyncImage(s.backdrop, null, placeholder = ground, error = ground, contentScale = CropBars, modifier = Modifier.fillMaxSize())
        // Always dark at the foot, in every theme: the words are light on it.
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.65f).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000)))))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = if (onPlay != null) 84.dp else 16.dp, top = 16.dp, bottom = 16.dp)) {
            Text(kicker, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color(0xFFF3C9A8),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(s.title, style = titleLettering(30f, shadow = false), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(seriesMeta(s), style = MaterialTheme.typography.bodySmall, color = Color(0xD9FFFFFF),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onPlay != null) {
            FilledIconButton(onClick = onPlay, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).size(52.dp)) {
                Icon(Icons.Filled.PlayArrow, stringResource(R.string.tv_play), Modifier.size(28.dp))
            }
        }
    }
}

/** The moods as one panel: choose one, and its row shows. */
@Composable
internal fun MoodPanel(moods: List<Pair<String, List<Series>>>, onOpen: (Series, String) -> Unit) {
    var chosen by rememberSaveable { mutableIntStateOf(0) }
    val (mood, list) = moods[chosen.coerceIn(moods.indices)]
    Column(
        Modifier.padding(top = 24.dp).fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer).padding(bottom = 18.dp),
    ) {
        SectionHeader(stringResource(R.string.section_moods))
        TextTabs(moods.map { stringResource(moodTitle(it.first)) }, chosen, Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp)) { chosen = it }
        SeriesRow(null, list, "mood-$mood", onOpen)
    }
}

@file:OptIn(ExperimentalMaterial3Api::class)

package app.mosalsalat.ui.stats

import androidx.compose.material.icons.filled.AutoAwesome
import app.mosalsalat.ui.localNumber
import app.mosalsalat.ui.localDecimal
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.CatalogIndex
import app.mosalsalat.data.UserData
import app.mosalsalat.ui.Nav
import app.mosalsalat.ui.components.EmptyArt
import app.mosalsalat.ui.components.EmptyState
import app.mosalsalat.ui.countryLabel
import app.mosalsalat.ui.genreLabel
import java.util.Calendar

private data class Stats(
    val hours: Double,
    val episodes: Int,
    val finishedSeries: Int,
    val inProgress: Int,
    val thisMonthEpisodes: Int,
    val genres: List<Pair<String, Int>>,
    val countries: List<Pair<String, Int>>,
    val people: List<Pair<String, Int>>,
)

private fun compute(index: CatalogIndex, user: UserData): Stats {
    val episodeOwner = HashMap<String, Pair<String, Int>>()   // videoId -> (seriesId, duration)
    index.catalog.series.forEach { s -> s.allEpisodes.forEach { episodeOwner[it.episode.v] = s.id to it.episode.d } }
    var seconds = 0L
    val perSeries = HashMap<String, Int>()
    user.watched.forEach { v ->
        val (sid, d) = episodeOwner[v] ?: return@forEach
        seconds += if (d > 0) d else (user.progress[v]?.dur ?: 0)
        perSeries[sid] = (perSeries[sid] ?: 0) + 1
    }
    user.progress.forEach { (v, p) -> if (v !in user.watched) seconds += p.pos }
    val monthStart = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
    }.timeInMillis
    val thisMonth = user.progress.count { (v, p) -> p.at >= monthStart && v in user.watched }
    val finished = perSeries.count { (sid, n) -> index.byId[sid]?.let { n >= it.episodeCount } == true }
    val inProgress = user.lastWatched.keys.count { sid -> index.byId[sid]?.let { (perSeries[sid] ?: 0) < it.episodeCount } == true }

    fun <T> top(f: (app.mosalsalat.core.Series) -> List<T>): List<Pair<T, Int>> {
        val m = HashMap<T, Int>()
        perSeries.forEach { (sid, n) -> index.byId[sid]?.let { s -> f(s).forEach { m[it] = (m[it] ?: 0) + n } } }
        return m.entries.sortedByDescending { it.value }.take(5).map { it.key to it.value }
    }
    return Stats(
        hours = seconds / 3600.0,
        episodes = user.watched.size,
        finishedSeries = finished,
        inProgress = inProgress,
        thisMonthEpisodes = thisMonth,
        genres = top { s -> s.genres.filter { it != "drama" } },
        countries = top { it.countries },
        people = top { it.cast.take(5) },
    )
}

/** How much and what you watch. */
@Composable
fun StatsScreen(nav: Nav) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val index = state.index
    app.mosalsalat.ui.components.LoadEpisodes(user.lastWatched.keys)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.stats_title)) },
                navigationIcon = {
                    IconButton(onClick = nav::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        if (index == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        val stats = remember(index, user) { compute(index, user) }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (stats.episodes == 0 && stats.hours < 0.1) {
                EmptyState(stringResource(R.string.stats_empty), art = EmptyArt.STATS)
            } else {
            // The card of the year, to look at and share.
            Card(
                onClick = nav::year,
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Filled.AutoAwesome, null)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.year_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        val year = remember { app.mosalsalat.data.YearReview.yearFor(System.currentTimeMillis()) }
                        Text(stringResource(R.string.year_open, localNumber(year)), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigNumber(localDecimal(stats.hours), stringResource(R.string.stats_hours), Modifier.weight(1f))
                BigNumber(localNumber(stats.episodes), stringResource(R.string.stats_episodes), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigNumber(localNumber(stats.finishedSeries), stringResource(R.string.stats_finished), Modifier.weight(1f))
                BigNumber(localNumber(stats.inProgress), stringResource(R.string.stats_in_progress), Modifier.weight(1f))
                BigNumber(localNumber(stats.thisMonthEpisodes), stringResource(R.string.stats_this_month), Modifier.weight(1f))
            }
            Bars(stringResource(R.string.stats_top_genres), stats.genres.map { genreLabel(it.first) to it.second })
            Bars(stringResource(R.string.stats_top_countries), stats.countries.map { countryLabel(it.first) to it.second })
            Bars(stringResource(R.string.stats_top_people), stats.people)
            }
        }
    }
}

@Composable
private fun BigNumber(value: String, label: String, modifier: Modifier = Modifier) {
    Card(
        modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Bars(title: String, rows: List<Pair<String, Int>>) {
    if (rows.isEmpty()) return
    val max = rows.maxOf { it.second }.coerceAtLeast(1)
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            rows.forEach { (label, n) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(120.dp), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    LinearProgressIndicator(
                        progress = { n.toFloat() / max },
                        modifier = Modifier.weight(1f).height(8.dp),
                        strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                    )
                    Text(" " + localNumber(n), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

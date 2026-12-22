@file:OptIn(ExperimentalMaterial3Api::class)

package app.mosalsalat.ui.person

import app.mosalsalat.core.Discover

import app.mosalsalat.ui.plural
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import app.mosalsalat.ui.components.personFacts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.Filter
import app.mosalsalat.core.SortOrder
import app.mosalsalat.ui.Nav
import app.mosalsalat.ui.components.PersonAvatar
import app.mosalsalat.ui.components.PosterCard
import app.mosalsalat.ui.countryLabel
import app.mosalsalat.ui.genreLabel

/** Everything an actor or director appears in. */
@Composable
fun PersonScreen(nav: Nav, name: String) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val index = state.index

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(name) },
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
        val works = remember(index, name) {
            index.browse(Filter(person = name, sort = SortOrder.NEWEST_YEAR))
        }
        val topGenres = remember(works) {
            works.flatMap { it.genres }.filter { it != "drama" }.groupingBy { it }.eachCount()
                .entries.sortedByDescending { it.value }.take(3).map { it.key }
        }
        val countries = remember(works) { works.flatMap { it.countries }.distinct().take(3) }
        val years = remember(works) { works.mapNotNull { it.year } }
        val oftenWith = remember(works) { Discover.oftenWith(name, works) }
        val info = app.mosalsalat.ui.components.rememberPersonInfo(name)
        val mostWatchedBadge = stringResource(R.string.most_watched_badge)
        val mostWatched = remember(works) { works.takeIf { it.size >= 3 }?.filter { it.views > 0 }?.maxByOrNull { it.views } }
        val timeline: List<Pair<Int?, List<app.mosalsalat.core.Series>>> = remember(works) {
            val groups = works.groupBy { s -> s.year?.let { it / 10 * 10 } }
            if (works.size < 6 || groups.size < 2) listOf(null to works)
            else groups.entries.sortedByDescending { it.key ?: Int.MIN_VALUE }.map { it.key to it.value }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(108.dp),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = padding.calculateTopPadding(), bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    PersonAvatar(name, index.catalog.people[name], 120.dp)
                    Text(name, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 10.dp).semantics { heading() })
                    info?.nick?.let {
                        Text("«$it»", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center)
                    }
                    info?.let { personFacts(it) }?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 4.dp))
                    }
                    Text(
                        listOfNotNull(
                            plural(R.plurals.series_count, works.size, works.size),
                            if (years.isNotEmpty()) "${years.min()} – ${years.max()}" else null,
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val tags = countries.map { countryLabel(it) } + topGenres.map { genreLabel(it) }
                    if (tags.isNotEmpty()) {
                        Text(tags.joinToString(" • "), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
                    }
                    info?.bio?.let { bio ->
                        var expanded by rememberSaveable(name) { mutableStateOf(false) }
                        Column(
                            Modifier.fillMaxWidth().padding(top = 14.dp)
                                .animateContentSize()
                                .clickable { expanded = !expanded },
                        ) {
                            Text(
                                bio,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = if (expanded) Int.MAX_VALUE else 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(if (expanded) R.string.person_less else R.string.person_more),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                                Spacer(Modifier.weight(1f))
                                Text(stringResource(R.string.person_source), style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            if (oftenWith.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Text(stringResource(R.string.often_with), style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(bottom = 8.dp))
                    app.mosalsalat.ui.components.PeopleRow(oftenWith, index.catalog.people) { nav.openPerson(it) }
                }
            }
            // Career timeline: by decade, newest first (when there are enough works to group);
            // their most-watched series is marked.
            timeline.forEach { (decade, list) ->
                if (timeline.size > 1) item(key = "decade-$decade", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                    Text(
                        if (decade == null) stringResource(R.string.unknown_year)
                        else stringResource(R.string.person_lifespan, app.mosalsalat.ui.localNumber(decade), app.mosalsalat.ui.localNumber(decade + 9)),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 6.dp).semantics { heading() },
                    )
                }
                items(list, key = { it.id }, contentType = { "card" }) { s ->
                    val key = "person/${s.id}"
                    PosterCard(s, onClick = { nav.openSeries(s.id, key) }, width = null, sharedKey = key,
                        badge = if (s.id == mostWatched?.id) mostWatchedBadge else null)
                }
            }
        }
    }
}

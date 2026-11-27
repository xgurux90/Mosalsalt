@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.mosalsalat.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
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
import app.mosalsalat.core.Filter
import app.mosalsalat.core.Series
import app.mosalsalat.core.SortOrder
import app.mosalsalat.data.continueWatching
import app.mosalsalat.data.newEpisodes
import app.mosalsalat.ui.Labels
import app.mosalsalat.ui.Nav
import app.mosalsalat.ui.components.ContinueCard
import app.mosalsalat.ui.components.EmptyState
import app.mosalsalat.ui.components.SectionHeader
import app.mosalsalat.ui.components.SeriesRow
import app.mosalsalat.ui.genreLabel

private const val ROW_SIZE = 20

@Composable
fun HomeScreen(nav: Nav) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val index = state.index

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) },
                actions = {
                    IconButton(onClick = { container.catalog.refreshAsync() }, enabled = !state.refreshing) {
                        Icon(Icons.Filled.Refresh, stringResource(R.string.refresh))
                    }
                    IconButton(onClick = nav::settings) { Icon(Icons.Filled.Settings, stringResource(R.string.settings)) }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (index == null || index.catalog.series.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (state.refreshing) {
                        CircularProgressIndicator()
                    } else {
                        EmptyState(
                            title = stringResource(R.string.catalog_empty_title),
                            body = state.error?.let { stringResource(R.string.catalog_error, it) }
                                ?: stringResource(R.string.catalog_empty_body),
                        ) {
                            Button(onClick = { container.catalog.refreshAsync() }) { Text(stringResource(R.string.retry)) }
                        }
                    }
                }
            } else {

            val now = remember(index) { System.currentTimeMillis() / 1000 }
            val continueItems = remember(index, user.lastWatched, user.watched) { user.continueWatching(index) }
            val myListNew = remember(index, user.myList, user.seenCounts) {
                user.myList.keys.mapNotNull { index.byId[it] }.filter { user.newEpisodes(it) > 0 }
            }
            val newThisWeek = remember(index) { index.newSince(now, 7).take(ROW_SIZE) }
            val latestRamadan = index.ramadanSeasons.firstOrNull()?.value
            val ramadan = remember(index, latestRamadan) {
                latestRamadan?.let { y -> index.browse(Filter(ramadan = y)).take(ROW_SIZE) }.orEmpty()
            }
            val byCountry = remember(index) {
                Labels.favouriteCountries.associateWith { c -> index.browse(Filter(countries = setOf(c))).take(ROW_SIZE) }
            }
            val ongoing = remember(index) { index.browse(Filter(status = Series.STATUS_ONGOING)).take(ROW_SIZE) }
            val comedy = remember(index) { index.browse(Filter(genres = setOf("comedy"))).take(ROW_SIZE) }
            val classics = remember(index) {
                index.catalog.series.filter { (it.year ?: 9999) < 2005 }
                    .sortedByDescending { it.updatedAt }.take(ROW_SIZE)
            }

            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                if (state.refreshing) {
                    item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                }
                if (continueItems.isNotEmpty()) {
                    item(key = "continue") {
                        SectionHeader(stringResource(R.string.row_continue))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(continueItems, key = { it.series.id }) { item ->
                                ContinueCard(item) { nav.play(item.series.id, item.ref.episode.v) }
                            }
                        }
                    }
                }
                item(key = "mylist-new") {
                    SeriesRow(stringResource(R.string.row_mylist_new), myListNew, { nav.openSeries(it.id) },
                        badge = { stringResource(R.string.new_episodes_badge, user.newEpisodes(it)) })
                }
                item(key = "new-week") {
                    SeriesRow(stringResource(R.string.row_new_week), newThisWeek, { nav.openSeries(it.id) },
                        onSeeAll = { nav.browse(Filter(sort = SortOrder.RECENT)) })
                }
                if (latestRamadan != null) {
                    item(key = "ramadan") {
                        SeriesRow(stringResource(R.string.row_ramadan, latestRamadan), ramadan, { nav.openSeries(it.id) },
                            onSeeAll = { nav.browse(Filter(ramadan = latestRamadan)) })
                    }
                }
                Labels.favouriteCountries.forEach { code ->
                    item(key = "country-$code") {
                        val title = when (code) {
                            "SY" -> stringResource(R.string.row_country_SY)
                            "EG" -> stringResource(R.string.row_country_EG)
                            else -> stringResource(R.string.row_country_JO)
                        }
                        SeriesRow(title, byCountry[code].orEmpty(), { nav.openSeries(it.id) },
                            onSeeAll = { nav.browse(Filter(countries = setOf(code))) })
                    }
                }
                item(key = "ongoing") {
                    SeriesRow(stringResource(R.string.row_ongoing), ongoing, { nav.openSeries(it.id) },
                        onSeeAll = { nav.browse(Filter(status = Series.STATUS_ONGOING)) })
                }
                item(key = "genres") {
                    SectionHeader(stringResource(R.string.row_genres))
                    FlowRow(
                        Modifier.padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        index.genres.forEach { g ->
                            SuggestionChip(
                                onClick = { nav.browse(Filter(genres = setOf(g.value))) },
                                label = { Text(genreLabel(g.value)) },
                            )
                        }
                    }
                }
                item(key = "comedy") {
                    SeriesRow(stringResource(R.string.row_comedy), comedy, { nav.openSeries(it.id) },
                        onSeeAll = { nav.browse(Filter(genres = setOf("comedy"))) })
                }
                item(key = "classics") {
                    SeriesRow(stringResource(R.string.row_classics), classics, { nav.openSeries(it.id) },
                        onSeeAll = { nav.browse(Filter(sort = SortOrder.OLDEST_YEAR)) })
                    Spacer(Modifier.height(8.dp))
                }
            }
            }
        }
    }
}

@file:OptIn(ExperimentalMaterial3Api::class)

package app.mosalsalat.ui.browse

import app.mosalsalat.core.SortOrder
import androidx.compose.foundation.lazy.grid.GridItemSpan
import app.mosalsalat.ui.components.TextTabs
import app.mosalsalat.ui.components.FiltersButton
import app.mosalsalat.ui.components.FilterSheet
import app.mosalsalat.ui.plural
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import app.mosalsalat.ui.components.AssistChip
import androidx.compose.material3.Icon
import app.mosalsalat.ui.Labels
import app.mosalsalat.ui.LocalBarSpace
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.Filter
import app.mosalsalat.ui.Nav
import app.mosalsalat.ui.components.PosterCard

@Composable
fun BrowseScreen(nav: Nav, initial: Filter) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    var filter by remember(initial) { mutableStateOf(initial) }
    val gridState = rememberLazyGridState()
    app.mosalsalat.ui.ScrollToTopOnReselect(app.mosalsalat.ui.Routes.BROWSE) { gridState.animateScrollToItem(0) }
    LaunchedEffect(filter) { gridState.scrollToItem(0) }

    Scaffold(
        topBar = {
            TopAppBar(title = {
                Column {
                    Text(stringResource(R.string.nav_browse))
                    state.index?.let { idx ->
                        val count = app.mosalsalat.ui.components.rememberCached("b.count", idx, filter) { idx.browse(filter).size }
                        Text(
                            plural(R.plurals.series_count, count, count),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            })
        },
    ) { padding ->
        val index = state.index
        if (index == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            val results = app.mosalsalat.ui.components.rememberCached("b.results", index, filter) { index.browse(filter) }
            var sheet by remember { mutableStateOf(false) }
            Column(Modifier.fillMaxSize().padding(padding)) {
                // One short line: the filters button (with how many are on), the sections, Clear.
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FiltersButton(filter, onClick = { sheet = true })
                    val kinds = listOf<String?>(null) + Labels.kinds
                    TextTabs(
                        kinds.map { k -> stringResource(if (k == null) R.string.filter_any else Labels.kindRes(k)) },
                        kinds.indexOf(filter.kind).coerceAtLeast(0),
                    ) { i -> if (kinds[i] != filter.kind) filter = filter.copy(kind = kinds[i], genres = emptySet()) }
                    if (filter.activeCount > 0) {
                        AssistChip(
                            onClick = { filter = Filter(sort = filter.sort, kind = filter.kind) },
                            label = { Text(stringResource(R.string.filter_clear)) },
                            leadingIcon = { Icon(Icons.Filled.Close, null, Modifier.size(18.dp)) },
                        )
                    }
                }
                if (sheet) FilterSheet(index, filter, results.size, { filter = it }, onDismiss = { sheet = false })
                // Three posters across on a phone (more on wider screens).
                LazyVerticalGrid(
                    state = gridState,
                    columns = app.mosalsalat.ui.components.posterColumns(results.size),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp + LocalBarSpace.current),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Sorted by newest or best: the first one is worth more than a poster.
                    val top = results.firstOrNull()?.takeIf { it.backdrop != null && results.size > 6 && filter.sort in TOP_SHOWN }
                    if (top != null) item(key = "top", span = { GridItemSpan(maxLineSpan) }, contentType = "top") {
                        app.mosalsalat.ui.home.WideCard(top, stringResource(Labels.sortRes(filter.sort)), "browse-${top.id}",
                            onOpen = { s, k -> nav.openSeries(s.id, k) })
                    }
                    items(if (top != null) results.drop(1) else results, key = { it.id }, contentType = { "card" }) { s ->
                        val key = "browse-${s.id}"
                        PosterCard(s, onClick = { nav.openSeries(s.id, key) }, width = null, modifier = Modifier.animateItem(), sharedKey = key)
                    }
                }
            }
        }
    }
}

private val TOP_SHOWN = setOf(SortOrder.NEWEST_YEAR, SortOrder.RATING)

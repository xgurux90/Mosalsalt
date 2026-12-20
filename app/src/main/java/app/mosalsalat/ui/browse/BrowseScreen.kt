@file:OptIn(ExperimentalMaterial3Api::class)

package app.mosalsalat.ui.browse

import app.mosalsalat.ui.plural
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import app.mosalsalat.ui.components.FilterBar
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
                // One short line: the filters button (with how many are on), the three sections, Clear.
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val active = filter.activeCount
                    FilterChip(
                        selected = active > 0,
                        onClick = { sheet = true },
                        label = { Text(if (active > 0) "${stringResource(R.string.filters)} ($active)" else stringResource(R.string.filters)) },
                        leadingIcon = { Icon(Icons.Filled.Tune, null, Modifier.size(18.dp)) },
                    )
                    Labels.kinds.forEach { k ->
                        FilterChip(
                            selected = filter.kind == k,
                            onClick = { filter = filter.copy(kind = if (filter.kind == k) null else k, genres = emptySet()) },
                            label = { Text(stringResource(Labels.kindRes(k))) },
                        )
                    }
                    if (!filter.isEmpty) {
                        AssistChip(
                            onClick = { filter = Filter(sort = filter.sort, kind = filter.kind) },
                            label = { Text(stringResource(R.string.filter_clear)) },
                            leadingIcon = { Icon(Icons.Filled.Close, null, Modifier.size(18.dp)) },
                        )
                    }
                }
                if (sheet) {
                    // Every filter, wrapped onto lines; the grid behind updates as they change.
                    ModalBottomSheet(
                        onDismissRequest = { sheet = false },
                        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    ) {
                        Text(
                            stringResource(R.string.filters),
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() },
                        )
                        Text(
                            plural(R.plurals.series_count, results.size, results.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                        )
                        FilterBar(index, filter, { filter = it }, wrap = true)
                        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                            Spacer(Modifier.weight(1f))
                            Button(onClick = { sheet = false }) { Text(stringResource(R.string.done)) }
                        }
                    }
                }
                // Three posters across on a phone (more on wider screens).
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 100.dp),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp + LocalBarSpace.current),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(results, key = { it.id }, contentType = { "card" }) { s ->
                        PosterCard(s, onClick = { nav.openSeries(s.id) }, width = null)
                    }
                }
            }
        }
    }
}

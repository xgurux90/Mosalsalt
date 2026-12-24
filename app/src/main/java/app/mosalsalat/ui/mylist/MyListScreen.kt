@file:OptIn(ExperimentalMaterial3Api::class)

package app.mosalsalat.ui.mylist

import androidx.compose.material.icons.filled.CalendarMonth
import app.mosalsalat.ui.components.SwipeAction
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import app.mosalsalat.ui.plural
import app.mosalsalat.ui.components.LoadEpisodes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import app.mosalsalat.ui.components.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import app.mosalsalat.ui.components.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.data.newEpisodes
import app.mosalsalat.ui.Nav
import app.mosalsalat.ui.components.EmptyArt
import app.mosalsalat.ui.components.EmptyState
import app.mosalsalat.ui.components.PosterCard
import app.mosalsalat.ui.components.SeriesListItem
import app.mosalsalat.ui.components.episodeLabel
import app.mosalsalat.ui.relativeTime

/** Set before opening My List to start on the History tab. */
object MyListStart {
    @Volatile var history = false
}

@Composable
fun MyListScreen(nav: Nav) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    // (history, the list and saved scenes need their episodes)
    LoadEpisodes(user.lastWatched.keys + user.myList.keys + user.savedMoments.map { it.seriesId })
    // Opened from "See all" on Continue watching: the History tab.
    var tab by rememberSaveable { mutableIntStateOf(if (MyListStart.history) 1 else 0) }
    LaunchedEffect(Unit) { MyListStart.history = false }
    val index = state.index

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val undoText = stringResource(R.string.undo)
    val removedText = stringResource(R.string.history_removed)
    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.nav_mylist), Modifier.semantics { heading() }) },
            actions = {
                IconButton(onClick = nav::schedule) { Icon(Icons.Filled.CalendarMonth, stringResource(R.string.schedule_title)) }
            },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.nav_mylist)) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.history)) })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text(stringResource(R.string.lists_title)) })
                Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text(stringResource(R.string.moments_title)) })
            }
            if (index != null && tab == 2) {
                LoadEpisodes(remember(user.lists) { user.activeLists.flatMap { it.second.items.keys } })
                ListsTab(nav, index, user)
            } else if (index != null && tab == 3) {
                val momentRemoved = stringResource(R.string.moment_removed)
                MomentsTab(index, user, onPlay = { nav.play(it.seriesId, it.videoId, it.second) }, onRemove = { m ->
                    container.userData.removeMoment(m)
                    scope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        val r = snackbar.showSnackbar(momentRemoved, undoText, duration = SnackbarDuration.Short)
                        if (r == SnackbarResult.ActionPerformed) container.userData.restoreMoment(m)
                    }
                })
            } else if (index != null && tab == 0) {
                var sort by remember {
                    mutableStateOf(MyListSort.entries.find { it.name == container.settings.myListSort } ?: MyListSort.ADDED)
                }
                var show by rememberSaveable { mutableStateOf(MyListShow.ALL) }
                val total = remember(index, user.myList) { user.myList.keys.count { it in index.byId } }
                val list = remember(index, user, sort, show) { myListOf(index.byId, user, sort, show) }
                if (total == 0) {
                    EmptyState(stringResource(R.string.mylist_empty), art = EmptyArt.LIST)
                } else {
                    // Today's new episodes from My List, one after another (across series).
                    val today = remember(index, user.myList, user.watched) { app.mosalsalat.data.PlayQueue.todayCount(index, user) }
                    if (today > 0) {
                        androidx.compose.material3.FilledTonalButton(
                            onClick = { app.mosalsalat.data.PlayQueue.today(index, user)?.let { (sid, vid) -> nav.play(sid, vid) } },
                            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp),
                        ) {
                            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.PlaylistPlay, null)
                            androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.today_episodes, today))
                        }
                    }
                    if (total > 1) {
                        OrderBar(sort, show, onSort = { sort = it; container.settings.myListSort = it.name }, onShow = { show = it })
                    }
                    if (list.isEmpty()) {
                        Text(
                            stringResource(R.string.mylist_none_shown),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
                    app.mosalsalat.ui.ScrollToTopOnReselect(app.mosalsalat.ui.Routes.MY_LIST) { gridState.animateScrollToItem(0) }
                    LazyVerticalGrid(
                        state = gridState,
                        columns = app.mosalsalat.ui.components.posterColumns(list.size),
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(list, key = { it.id }, contentType = { "card" }) { s ->
                            val n = user.newEpisodes(s)
                            val key = "mylist-${s.id}"
                            PosterCard(
                                s,
                                onClick = { nav.openSeries(s.id, key) },
                                width = null,
                                sharedKey = key,
                                modifier = Modifier.animateItem(),
                                badge = if (n > 0) plural(R.plurals.new_episodes_badge, n, n) else null,
                            )
                        }
                    }
                }
            } else if (index != null) {
                val history = remember(index, user.lastWatched) {
                    user.lastWatched.entries.sortedByDescending { it.value.at }
                        .mapNotNull { e -> index.byId[e.key]?.let { s -> Triple(s, s.find(e.value.videoId), e.value.at) } }
                }
                if (history.isEmpty()) {
                    EmptyState(stringResource(R.string.history_empty), art = EmptyArt.HISTORY)
                } else {
                    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                        items(history, key = { it.first.id }) { (s, ref, at) ->
                            // Swiped away (or the button): "Undo" for a few seconds.
                            fun remove() {
                                val was = user.lastWatched[s.id] ?: return
                                container.userData.removeFromHistory(s.id)
                                scope.launch {
                                    snackbar.currentSnackbarData?.dismiss()
                                    val r = snackbar.showSnackbar(removedText.format(s.title), undoText, duration = SnackbarDuration.Short)
                                    if (r == SnackbarResult.ActionPerformed) container.userData.restoreHistory(s.id, was)
                                }
                            }
                            SwipeAction(Icons.Filled.Close, onSwiped = { remove() }, modifier = Modifier.animateItem(), leaves = true) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    SeriesListItem(
                                        s,
                                        onClick = {
                                            if (ref != null) nav.play(s.id, ref.episode.v) else nav.openSeries(s.id)
                                        },
                                        subtitle = (ref?.let { episodeLabel(s, it.season.n, it.episode.n) + " • " } ?: "") +
                                            relativeTime(at),
                                    )
                                }
                                IconButton(onClick = { remove() }) {
                                    Icon(Icons.Filled.Close, stringResource(R.string.remove))
                                }
                            }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** How My List is sorted, and buttons to show only part of it. */
@Composable
private fun OrderBar(sort: MyListSort, show: MyListShow, onSort: (MyListSort) -> Unit, onShow: (MyListShow) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box {
            AssistChip(
                onClick = { open = true },
                label = { Text(stringResource(sort.label)) },
                leadingIcon = { Icon(Icons.Filled.SwapVert, stringResource(R.string.filter_sort)) },
            )
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                MyListSort.entries.forEach {
                    DropdownMenuItem(text = { Text(stringResource(it.label)) }, onClick = { open = false; onSort(it) })
                }
            }
        }
        for ((what, label) in listOf(
            MyListShow.NEW_EPISODES to R.string.mylist_only_new,
            MyListShow.NOT_STARTED to R.string.mylist_only_unstarted,
        )) {
            FilterChip(
                selected = show == what,
                onClick = { onShow(if (show == what) MyListShow.ALL else what) },
                label = { Text(stringResource(label)) },
            )
        }
    }
}

private val MyListSort.label: Int
    get() = when (this) {
        MyListSort.ADDED -> R.string.mylist_sort_added
        MyListSort.UPDATED -> R.string.mylist_sort_updated
        MyListSort.TITLE -> R.string.sort_title
        MyListSort.NEARLY_DONE -> R.string.mylist_sort_nearly
    }

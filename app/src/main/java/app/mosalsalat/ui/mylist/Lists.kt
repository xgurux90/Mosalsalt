@file:OptIn(ExperimentalMaterial3Api::class)

package app.mosalsalat.ui.mylist

import app.mosalsalat.ui.theme.Corners
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.CatalogIndex
import app.mosalsalat.core.Series
import app.mosalsalat.data.UserData
import app.mosalsalat.ui.Nav
import app.mosalsalat.ui.components.EmptyArt
import app.mosalsalat.ui.components.EmptyState
import app.mosalsalat.ui.components.PosterCard
import app.mosalsalat.ui.components.PosterImage
import app.mosalsalat.ui.plural

/** The series "Add to a list" is open for (set from a long-press menu or a series page). */
object AddToList {
    var series by mutableStateOf<Series?>(null)
}

/** Shows the "Add to a list" dialog when a series is set (placed once, in the app's root). */
@Composable
fun AddToListHost() {
    AddToList.series?.let { AddToListDialog(it, onDismiss = { AddToList.series = null }) }
}

/** A name for a new list or a list being renamed. */
@Composable
fun ListNameDialog(title: String, initial: String = "", confirm: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(name, { name = it.take(40) }, singleLine = true, label = { Text(stringResource(R.string.list_name)) })
        },
        confirmButton = {
            TextButton(onClick = { onDone(name.trim()) }, enabled = name.isNotBlank()) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Tick the lists [series] belongs in; or make a new one with it. */
@Composable
fun AddToListDialog(series: Series, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val user by container.userData.data.collectAsStateWithLifecycle()
    var naming by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_to_list)) },
        text = {
            Column {
                Text(series.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(4.dp))
                user.activeLists.forEach { (id, list) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { container.userData.toggleInList(id, series.id) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = series.id in list.items, onCheckedChange = { container.userData.toggleInList(id, series.id) })
                        Text(list.name, modifier = Modifier.weight(1f))
                    }
                }
                TextButton(onClick = { naming = true }) {
                    Icon(Icons.Filled.Add, null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.list_new))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) } },
    )
    if (naming) {
        ListNameDialog(
            title = stringResource(R.string.list_new), confirm = stringResource(R.string.list_create),
            onDone = { container.userData.createList(it, series); naming = false },
            onDismiss = { naming = false },
        )
    }
}

/** The first posters of a list, held like a hand of cards: the newest in front. */
@Composable
private fun PosterFan(shown: List<Series>) {
    if (shown.isEmpty()) return
    val out = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    Box(Modifier.size(width = 128.dp, height = 104.dp), contentAlignment = Alignment.Center) {
        for (i in shown.indices.reversed()) {
            // 0 in front and upright when alone; the others lean out to each side.
            val lean = if (shown.size == 1) 0f else (i - (shown.size - 1) / 2f) * out
            PosterImage(shown[i], Modifier.width(62.dp).graphicsLayer {
                rotationZ = lean * 9f
                translationX = lean * 28.dp.toPx()
                translationY = kotlin.math.abs(lean) * 4.dp.toPx()
            }, showBadges = false)
        }
    }
}

/** My List > Lists tab: the user's own lists. */
@Composable
fun ListsTab(nav: Nav, index: CatalogIndex, user: UserData) {
    val container = LocalContainer.current
    var naming by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            FilledTonalButton(onClick = { naming = true }, modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.list_new))
            }
        }
        if (user.activeLists.isEmpty()) {
            item { EmptyState(stringResource(R.string.lists_none), art = EmptyArt.LIST) }
        }
        items(user.activeLists, key = { it.first }) { (id, list) ->
            val shown = list.items.entries.sortedByDescending { it.value }.mapNotNull { index.byId[it.key] }
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 5.dp).fillMaxWidth().clip(Corners.sheet)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .clickable { nav.openList(id) }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(list.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(plural(R.plurals.series_count, shown.size, shown.size), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                PosterFan(shown.take(3))
            }
        }
    }
    if (naming) {
        ListNameDialog(
            title = stringResource(R.string.list_new), confirm = stringResource(R.string.list_create),
            onDone = { container.userData.createList(it); naming = false },
            onDismiss = { naming = false },
        )
    }
}

/** One of the user's lists. */
@Composable
fun ListScreen(nav: Nav, id: String) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val list = user.lists[id]?.takeIf { !it.deleted }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(list?.name.orEmpty()) },
                navigationIcon = {
                    IconButton(onClick = nav::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
                actions = {
                    if (list != null) {
                        IconButton(onClick = { renaming = true }) { Icon(Icons.Filled.Edit, stringResource(R.string.list_rename)) }
                        IconButton(onClick = { deleting = true }) { Icon(Icons.Filled.Delete, stringResource(R.string.list_delete)) }
                    }
                },
            )
        },
    ) { padding ->
        val index = state.index
        when {
            index == null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            list == null -> Box(Modifier.fillMaxSize().padding(padding)) { EmptyState(stringResource(R.string.lists_none), art = EmptyArt.LIST) }
            else -> {
                val shown = remember(index, list) { list.items.entries.sortedByDescending { it.value }.mapNotNull { index.byId[it.key] } }
                if (shown.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(padding)) { EmptyState(stringResource(R.string.list_empty), art = EmptyArt.LIST) }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(108.dp),
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize().padding(padding),
                    ) {
                        items(shown, key = { it.id }, contentType = { "card" }) { s ->
                            val key = "list-${s.id}"
                            PosterCard(s, onClick = { nav.openSeries(s.id, key) }, width = null, sharedKey = key)
                        }
                    }
                }
            }
        }
    }
    if (renaming && list != null) {
        ListNameDialog(
            title = stringResource(R.string.list_rename), initial = list.name, confirm = stringResource(R.string.save),
            onDone = { container.userData.renameList(id, it); renaming = false },
            onDismiss = { renaming = false },
        )
    }
    if (deleting && list != null) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            text = { Text(stringResource(R.string.list_delete_confirm, list.name)) },
            confirmButton = {
                TextButton(onClick = { container.userData.deleteList(id); deleting = false; nav.back() }) {
                    Text(stringResource(R.string.list_delete))
                }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

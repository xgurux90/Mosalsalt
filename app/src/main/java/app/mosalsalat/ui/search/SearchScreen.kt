@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.mosalsalat.ui.search

import app.mosalsalat.data.resumePoint
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import app.mosalsalat.ui.theme.Corners
import coil3.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import app.mosalsalat.ui.plural
import app.mosalsalat.ui.currentLocale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.filled.Mic
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.speech.RecognizerIntent
import android.content.Intent
import app.mosalsalat.core.SearchResult
import app.mosalsalat.core.Discover
import app.mosalsalat.ui.LocalBarSpace
import app.mosalsalat.ui.components.PosterCard
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import app.mosalsalat.ui.components.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import app.mosalsalat.ui.components.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.ArabicText
import app.mosalsalat.core.Filter
import app.mosalsalat.core.Series
import androidx.compose.ui.platform.LocalConfiguration
import app.mosalsalat.ui.Nav
import app.mosalsalat.ui.components.EmptyArt
import app.mosalsalat.ui.components.EmptyState
import app.mosalsalat.ui.components.FilterSheet
import app.mosalsalat.ui.components.FiltersButton
import app.mosalsalat.ui.components.SectionHeader
import app.mosalsalat.ui.components.SeriesListItem
import app.mosalsalat.ui.genreLabel
import kotlinx.coroutines.delay

@Composable
fun SearchScreen(nav: Nav) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var debounced by remember { mutableStateOf(query) }
    var filter by remember { mutableStateOf(Filter()) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(query) {
        delay(200)
        debounced = query
    }
    LaunchedEffect(Unit) { if (query.isEmpty()) runCatching { focus.requestFocus() } }

    // Voice search: the phone's own speech recognition, in the app's language.
    val context = LocalContext.current
    val canSpeak = remember {
        context.packageManager.queryIntentActivities(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH), 0).isNotEmpty()
    }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { query = it }
    }
    val speakPrompt = stringResource(R.string.voice_search)
    val lang = currentLocale().language
    val wide = LocalConfiguration.current.screenWidthDp >= app.mosalsalat.ui.SIDE_MENU_FROM_DP

    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .focusRequester(focus),
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, stringResource(R.string.filter_clear)) }
                    } else if (canSpeak) {
                        IconButton(onClick = {
                            runCatching {
                                speech.launch(
                                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (lang == "en") "en" else "ar")
                                        .putExtra(RecognizerIntent.EXTRA_PROMPT, speakPrompt),
                                )
                            }
                        }) { Icon(Icons.Filled.Mic, speakPrompt) }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    container.userData.addRecentSearch(query)
                    keyboard?.hide()
                }),
            )
            val index = state.index
            if (index != null) {
            // Search off the main thread (keeps typing smooth on slower devices); the previous
            // results stay on screen until the new ones are ready.
            val key = debounced to filter
            var found by remember(index.listKey) { mutableStateOf(Found(null, SearchResult(emptyList(), emptyList()), null, emptyList())) }
            LaunchedEffect(index, key) {
                found = withContext(Dispatchers.Default) {
                    val r = index.search.search(debounced, filter)
                    val empty = r.isEmpty
                    Found(
                        key, r,
                        if (empty && debounced.isNotBlank()) index.search.didYouMean(debounced) else null,
                        if (debounced.isBlank()) emptyList()
                        else index.search.suggest(debounced).filter { ArabicText.normalize(it) != ArabicText.normalize(debounced) },
                    )
                }
            }
            val result = found.result
            // One line above the results: the filters, then other words to try.
            var sheet by remember { mutableStateOf(false) }
            if (debounced.isNotBlank()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 4.dp),
                ) {
                    item(key = "filters") { FiltersButton(filter, onClick = { sheet = true }) }
                    items(found.suggestions) { sug ->
                        SuggestionChip(onClick = { query = sug }, label = { Text(sug) },
                            icon = { Icon(Icons.Filled.Search, null, Modifier.size(16.dp)) })
                    }
                }
            }
            if (sheet) FilterSheet(index, filter, result.series.size, { filter = it }, showSort = false, onDismiss = { sheet = false })
            if (debounced.isBlank()) {
                // Before typing: what you looked for lately, what everyone watches, and the categories.
                val trending = app.mosalsalat.ui.components.rememberCached("s.trending", index) {
                    Discover.topThisWeek(index.catalog.series.filter { !it.isFragment })
                }
                val across = if (wide) 4 else 2
                // A scene of a well-known title for each category.
                val pictures by app.mosalsalat.ui.components.rememberCachedAsync(emptyMap<String, String>(), "s.genrepics", index) {
                    genrePictures(index.genres.take(12).map { it.value }, index.catalog.series)
                }
                val genreRows = remember(index, across) { index.genres.take(12).chunked(across) }
                LazyColumn(contentPadding = PaddingValues(bottom = 24.dp + LocalBarSpace.current)) {
                    if (user.recentSearches.isNotEmpty()) {
                        item(key = "recent") {
                            SectionHeader(stringResource(R.string.search_recent))
                            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                user.recentSearches.forEach { q ->
                                    SuggestionChip(onClick = { query = q }, label = { Text(q, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        icon = { Icon(Icons.Filled.History, null, Modifier.size(16.dp)) })
                                }
                            }
                        }
                    }
                    if (trending.isNotEmpty()) {
                        item(key = "trending") {
                            SectionHeader(stringResource(R.string.search_trending))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(trending, key = { it.id }, contentType = { "card" }) { s ->
                                    val shared = "trending-${s.id}"
                                    PosterCard(s, onClick = { nav.openSeries(s.id, shared) }, width = 104.dp, sharedKey = shared)
                                }
                            }
                        }
                    }
                    item(key = "genres-title") { SectionHeader(stringResource(R.string.search_browse_genres)) }
                    items(genreRows.size, key = { "genres-$it" }) { r ->
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            genreRows[r].forEachIndexed { i, g ->
                                GenreTile(genreLabel(g.value), r * across + i, pictures[g.value], Modifier.weight(1f)) {
                                    nav.browse(Filter(genres = setOf(g.value)))
                                }
                            }
                            repeat(across - genreRows[r].size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    item(key = "tip") {
                        Text(
                            stringResource(R.string.search_tip),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
            } else if (result.isEmpty && found.key == key) {
                val guess = found.guess
                EmptyState(stringResource(R.string.search_no_results), stringResource(R.string.search_tip), art = EmptyArt.SEARCH) {
                    guess?.let { g ->
                        TextButton(onClick = { query = g }) { Text(stringResource(R.string.did_you_mean, g)) }
                    }
                }
            } else {
                fun openHit(s: Series) {
                    container.userData.addRecentSearch(query)
                    nav.openSeries(s.id, "hit-${s.id}")
                }
                // The one that was meant, as a large card with Play: only when its name matches well.
                val best = result.series.firstOrNull()?.takeIf { it.matchedPerson == null && it.score >= CLEAR_MATCH && it.series.backdrop != null }?.series
                val others = if (best != null) result.series.drop(1) else result.series
                val playScope = rememberCoroutineScope()
                LazyColumn(contentPadding = PaddingValues(bottom = 24.dp + LocalBarSpace.current)) {
                    if (best != null) item(key = "best") {
                        app.mosalsalat.ui.home.WideCard(
                            best, stringResource(R.string.search_best), "hit-${best.id}",
                            Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                            onOpen = { s, _ -> openHit(s) },
                            onPlay = {
                                container.userData.addRecentSearch(query)
                                playScope.launch {
                                    container.catalog.withEpisodes(best.id)?.let { full ->
                                        user.resumePoint(full)?.let { nav.play(best.id, it.ref.episode.v) }
                                    } ?: openHit(best)
                                }
                            },
                        )
                    }
                    if (result.people.isNotEmpty()) {
                        item {
                            SectionHeader(stringResource(R.string.search_people))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(result.people) { p ->
                                    AssistChip(
                                        onClick = {
                                            container.userData.addRecentSearch(query)
                                            nav.openPerson(p.name)
                                        },
                                        label = { Text("${p.name} (${app.mosalsalat.ui.localNumber(p.seriesCount)})") },
                                        leadingIcon = { Icon(Icons.Filled.Person, null, Modifier.size(18.dp)) },
                                    )
                                }
                            }
                        }
                    }
                    val across = if (wide) 2 else 1
                    if (others.isNotEmpty()) {
                        item {
                            SectionHeader(plural(R.plurals.series_count, result.series.size, result.series.size))
                        }
                        items(others.chunked(across), key = { it.first().series.id }, contentType = { "hit" }) { row ->
                            ListRow(row, across) { hit ->
                                SeriesListItem(
                                    hit.series,
                                    onClick = { openHit(hit.series) },
                                    subtitle = hit.matchedPerson?.let { stringResource(R.string.search_matched_person, it) },
                                    sharedKey = "hit-${hit.series.id}",
                                )
                            }
                        }
                    }
                    // A description ("طبيب في دمشق القديمة"): series whose story has those words.
                    if (result.story.isNotEmpty()) {
                        item { SectionHeader(stringResource(R.string.search_by_story)) }
                        items(result.story.chunked(across), key = { "story-" + it.first().id }, contentType = { "hit" }) { row ->
                            ListRow(row, across) { s -> SeriesListItem(s, onClick = { openHit(s) }, sharedKey = "hit-${s.id}") }
                        }
                    }
                }
            }
            }
        }
    }
}

/** From this score what was typed is a name, or the start of one. */
private const val CLEAR_MATCH = 110

/** One row of results: one across on phones, two on wide screens. */
@Composable
private fun <T> ListRow(row: List<T>, across: Int, content: @Composable (T) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        row.forEach { Box(Modifier.weight(1f)) { content(it) } }
        repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** Results of one search, computed in the background. */
private data class Found(
    val key: Pair<String, Filter>?,
    val result: SearchResult,
    val guess: String?,
    val suggestions: List<String>,
)

/** A different, much watched title's scene for each of [genres] (the ones that have one). */
internal fun genrePictures(genres: List<String>, all: List<Series>): Map<String, String> {
    // Real artwork before video stills, which often have the episode's number written on them.
    val known = all.filter { it.backdrop != null }
        .sortedWith(compareByDescending<Series> { "tmdb.org" in it.backdrop!! }.thenByDescending { it.views })
    val used = HashSet<String>()
    return buildMap {
        genres.forEach { g ->
            // Where it is the main genre first: a comedy with a crime in it doesn't stand for crime.
            val s = known.firstOrNull { it.genres.firstOrNull() == g && it.id !in used }
                ?: known.firstOrNull { g in it.genres && it.id !in used } ?: return@forEach
            used += s.id
            put(g, s.backdrop!!)
        }
    }
}

/** A category as a tile: a scene of a well-known title, or a colour taken in turn from the theme. */
@Composable
private fun GenreTile(label: String, n: Int, picture: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val (bg, fg) = when (n % 4) {
        0 -> c.primaryContainer to c.onPrimaryContainer
        1 -> c.secondaryContainer to c.onSecondaryContainer
        2 -> c.surfaceContainerHighest to c.onSurface
        else -> c.tertiary.copy(alpha = 0.35f) to c.onSurface
    }
    Box(
        modifier
            .heightIn(min = 88.dp)
            .clip(Corners.panel)
            .background(Brush.linearGradient(listOf(bg, bg.copy(alpha = 0.55f))))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.BottomStart,
    ) {
        if (picture != null) {
            AsyncImage(picture, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color(0x33000000), 1f to Color(0xD9000000))))
        }
        Text(label, color = if (picture != null) Color.White else fg, style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
    }
}

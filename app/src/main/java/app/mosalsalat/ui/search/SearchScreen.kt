@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.mosalsalat.ui.search

import app.mosalsalat.ui.plural
import app.mosalsalat.ui.currentLocale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.filled.Mic
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.speech.RecognizerIntent
import android.content.Intent
import app.mosalsalat.core.SearchResult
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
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
import app.mosalsalat.ui.Nav
import app.mosalsalat.ui.components.EmptyArt
import app.mosalsalat.ui.components.EmptyState
import app.mosalsalat.ui.components.FilterBar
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
            FilterBar(index, filter, { filter = it }, showSort = false, modifier = Modifier.padding(bottom = 4.dp))

            // Search off the main thread (keeps typing smooth on slower devices); the previous
            // results stay on screen until the new ones are ready.
            val key = debounced to filter
            var found by remember(index.listKey) { mutableStateOf(Found(null, SearchResult(emptyList(), emptyList()), null, emptyList())) }
            LaunchedEffect(index, key) {
                found = withContext(Dispatchers.Default) {
                    val r = index.search.search(debounced, filter)
                    val empty = r.series.isEmpty() && r.people.isEmpty()
                    Found(
                        key, r,
                        if (empty && debounced.isNotBlank()) index.search.didYouMean(debounced) else null,
                        if (debounced.isBlank()) emptyList()
                        else index.search.suggest(debounced).filter { ArabicText.normalize(it) != ArabicText.normalize(debounced) },
                    )
                }
            }
            val result = found.result
            if (debounced.isBlank()) {
                LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                    item {
                        Text(
                            stringResource(R.string.search_tip),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                    if (user.recentSearches.isNotEmpty()) {
                        item {
                            SectionHeader(stringResource(R.string.search_recent))
                        }
                        items(user.recentSearches) { q ->
                            TextButton(onClick = { query = q }, modifier = Modifier.padding(horizontal = 8.dp)) {
                                Icon(Icons.Filled.History, null, Modifier.size(18.dp))
                                Text("  $q")
                            }
                        }
                    }
                    item {
                        SectionHeader(stringResource(R.string.row_genres))
                        FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            index.genres.forEach { g ->
                                SuggestionChip(onClick = { nav.browse(Filter(genres = setOf(g.value))) },
                                    label = { Text(genreLabel(g.value)) })
                            }
                        }
                    }
                }
            } else if (result.series.isEmpty() && result.people.isEmpty() && found.key == key) {
                val guess = found.guess
                EmptyState(stringResource(R.string.search_no_results), stringResource(R.string.search_tip), art = EmptyArt.SEARCH) {
                    guess?.let { g ->
                        TextButton(onClick = { query = g }) { Text(stringResource(R.string.did_you_mean, g)) }
                    }
                }
            } else {
                val suggestions = found.suggestions
                LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                    if (suggestions.isNotEmpty()) {
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(suggestions) { sug ->
                                    SuggestionChip(onClick = { query = sug }, label = { Text(sug) },
                                        icon = { Icon(Icons.Filled.Search, null, Modifier.size(16.dp)) })
                                }
                            }
                        }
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
                                        label = { Text("${p.name} (${p.seriesCount})") },
                                        leadingIcon = { Icon(Icons.Filled.Person, null, Modifier.size(18.dp)) },
                                    )
                                }
                            }
                        }
                    }
                    item {
                        SectionHeader(plural(R.plurals.series_count, result.series.size, result.series.size))
                    }
                    items(result.series, key = { it.series.id }, contentType = { "hit" }) { hit ->
                        SeriesListItem(
                            hit.series,
                            onClick = {
                                container.userData.addRecentSearch(query)
                                nav.openSeries(hit.series.id)
                            },
                            subtitle = hit.matchedPerson?.let { stringResource(R.string.search_matched_person, it) },
                        )
                    }
                }
            }
            }
        }
    }
}

/** Results of one search, computed in the background. */
private data class Found(
    val key: Pair<String, Filter>?,
    val result: SearchResult,
    val guess: String?,
    val suggestions: List<String>,
)

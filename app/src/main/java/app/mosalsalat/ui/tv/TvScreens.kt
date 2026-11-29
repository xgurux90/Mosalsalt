package app.mosalsalat.ui.tv

import android.text.format.DateUtils
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.BuildConfig
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.data.PairingServer
import app.mosalsalat.data.continueWatching
import app.mosalsalat.ui.currentLocale
import app.mosalsalat.util.YouTubeLinks
import app.mosalsalat.util.qrCode
import kotlinx.coroutines.delay

@Composable
private fun ScreenTitle(text: String) {
    Text(text, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 56.dp, top = 40.dp, bottom = 8.dp))
}

@Composable
fun TvSearchScreen(nav: TvNav) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val index = state.index
    var query by rememberSaveable { mutableStateOf("") }
    var debounced by remember { mutableStateOf(query) }
    LaunchedEffect(query) { delay(300); debounced = query }
    val fieldFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fieldFocus.requestFocus() } }
    val result = remember(index, debounced) {
        if (index == null || debounced.isBlank()) null else index.search.search(debounced)
    }
    val suggestion = remember(index, debounced, result) {
        if (index != null && result != null && result.series.isEmpty()) index.search.didYouMean(debounced) else null
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle(stringResource(R.string.nav_search))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            placeholder = { Text(stringResource(R.string.search_hint)) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { container.userData.addRecentSearch(query) }),
            modifier = Modifier.padding(horizontal = 56.dp).widthIn(max = 720.dp).fillMaxWidth().focusRequester(fieldFocus),
        )
        when {
            result == null -> {
                if (user.recentSearches.isNotEmpty()) {
                    Text(stringResource(R.string.search_recent), style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 56.dp, top = 24.dp))
                    ChipRow(user.recentSearches) { query = it; debounced = it }
                } else {
                    Text(stringResource(R.string.search_tip), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 56.dp, top = 24.dp))
                }
            }
            result.series.isEmpty() && result.people.isEmpty() -> {
                Text(stringResource(R.string.search_no_results), style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 56.dp, top = 24.dp))
                suggestion?.let { s -> ChipRow(listOf(s)) { query = it; debounced = it } }
            }
            else -> {
                if (result.people.isNotEmpty()) {
                    ChipRow(result.people.take(12).map { it.name }) {
                        container.userData.addRecentSearch(query)
                        nav.go(TvDest.Person(it))
                    }
                }
                TvGrid(result.series.map { it.series }, nav, null, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ChipRow(items: List<String>, onClick: (String) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 56.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items, key = { it }) { text -> TvButton(text, null, onClick = { onClick(text) }) }
    }
}

@Composable
fun TvMyListScreen(nav: TvNav) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val index = state.index ?: return
    val mine = remember(index, user.myList) {
        user.myList.entries.sortedByDescending { it.value }.mapNotNull { index.byId[it.key] }
    }
    val history = remember(index, user.lastWatched, user.watched) { user.continueWatching(index) }
    val first = remember { FocusRequester() }
    LaunchedEffect(mine.isNotEmpty() || history.isNotEmpty()) { runCatching { first.requestFocus() } }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle(stringResource(R.string.nav_mylist))
        if (mine.isEmpty() && history.isEmpty()) {
            Text(stringResource(R.string.mylist_empty), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(56.dp).tvFocusTrap())
        }
        if (history.isNotEmpty()) {
            Text(stringResource(R.string.row_continue), style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 56.dp, top = 12.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 56.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                items(history, key = { it.series.id }) { item ->
                    TvWideCard(
                        image = YouTubeLinks.thumbnail(item.ref.episode.v, "hqdefault"),
                        title = item.series.title,
                        subtitle = stringResource(R.string.episode_n, item.ref.episode.n),
                        progress = item.fraction,
                        onClick = { nav.go(TvDest.Play(item.series.id, item.ref.episode.v)) },
                        width = 240.dp,
                        focusModifier = if (item == history.first()) Modifier.focusRequester(first) else Modifier,
                    )
                }
            }
        }
        if (mine.isNotEmpty()) TvGrid(mine, nav, if (history.isEmpty()) first else null, Modifier.weight(1f))
    }
}

@Composable
fun TvSettingsScreen() {
    val container = LocalContainer.current
    val settings = container.settings
    val state by container.catalog.state.collectAsStateWithLifecycle()
    var autoplay by remember { mutableStateOf(settings.autoplayNext) }
    val lang = currentLocale().language
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }

    // Phone linking page, served while this screen is open.
    val scope = rememberCoroutineScope()
    val server = remember { PairingServer(container, scope) }
    var link by remember { mutableStateOf<String?>(null) }
    DisposableEffect(server) {
        link = server.start()
        onDispose { server.stop() }
    }
    val qr = remember(link) { link?.let { qrCode(it, 400) } }

    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ScreenTitle(stringResource(R.string.settings))
            Section(stringResource(R.string.settings_language))
            Row(Modifier.padding(horizontal = 56.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                TvButton(stringResource(R.string.lang_ar), if (lang == "ar") Icons.Filled.Check else null, primary = lang == "ar",
                    onClick = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ar")) },
                    modifier = Modifier.focusRequester(first))
                TvButton(stringResource(R.string.lang_en), if (lang == "en") Icons.Filled.Check else null, primary = lang == "en",
                    onClick = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en")) })
            }
            Section(stringResource(R.string.settings_playback))
            Row(Modifier.padding(horizontal = 56.dp)) {
                TvButton(stringResource(R.string.settings_autoplay), if (autoplay) Icons.Filled.Check else Icons.Filled.Close,
                    primary = autoplay, onClick = { autoplay = !autoplay; settings.autoplayNext = autoplay })
            }
            Section(stringResource(R.string.settings_catalog))
            val count = state.index?.catalog?.series?.size ?: 0
            val updated = if (state.lastUpdated > 0) DateUtils.getRelativeTimeSpanString(state.lastUpdated).toString()
            else stringResource(R.string.catalog_never)
            Text(stringResource(R.string.catalog_info, count, updated), modifier = Modifier.padding(horizontal = 56.dp))
            state.error?.let {
                Text(stringResource(R.string.catalog_error, it), color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 56.dp))
            }
            Row(Modifier.padding(horizontal = 56.dp)) {
                TvButton(stringResource(if (state.refreshing) R.string.refreshing else R.string.refresh), Icons.Filled.Refresh,
                    onClick = { container.catalog.refreshAsync() })
            }
            Text(
                stringResource(if (settings.githubToken.isBlank()) R.string.tv_token_missing else R.string.tv_token_set),
                color = if (settings.githubToken.isBlank()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(horizontal = 56.dp),
            )
            Section(stringResource(R.string.settings_about))
            Text(stringResource(R.string.version, BuildConfig.VERSION_NAME), modifier = Modifier.padding(horizontal = 56.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // Link with phone.
        Column(
            Modifier
                .width(460.dp)
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(stringResource(R.string.tv_link_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.tv_link_body), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
            if (qr != null && link != null) {
                Box(Modifier.background(Color.White, RoundedCornerShape(12.dp)).padding(10.dp)) {
                    Image(qr, null, filterQuality = FilterQuality.None, modifier = Modifier.size(240.dp))
                }
                Text(link!!, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
            } else {
                Text(stringResource(R.string.tv_link_no_network), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun Section(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 56.dp, top = 18.dp))
}

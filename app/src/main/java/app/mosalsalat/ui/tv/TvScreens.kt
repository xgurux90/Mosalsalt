package app.mosalsalat.ui.tv

import app.mosalsalat.ui.theme.Corners
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.ui.semantics.heading

import androidx.compose.ui.semantics.semantics

import androidx.compose.material.icons.filled.Visibility

import app.mosalsalat.ui.plural
import app.mosalsalat.ui.components.LoadEpisodes
import androidx.compose.material.icons.filled.SystemUpdate
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.Mic
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.speech.RecognizerIntent
import android.content.Intent
import app.mosalsalat.ui.settings.AUTHOR
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.mutableIntStateOf
import app.mosalsalat.data.Settings
import app.mosalsalat.ui.player.WebViewInfo
import androidx.compose.material.icons.filled.Favorite
import app.mosalsalat.ui.components.EmptyIllustration
import app.mosalsalat.ui.components.EmptyArt
import android.text.format.DateUtils
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.BuildConfig
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.data.continueWatching
import app.mosalsalat.ui.currentLocale
import app.mosalsalat.util.YouTubeLinks
import kotlinx.coroutines.delay

@Composable
internal fun ScreenTitle(text: String) {
    Text(text, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = TvPadH, top = TvPadV + 8.dp, bottom = 8.dp).semantics { heading() })
}

private val ARABIC_KEYS = listOf("ا ب ت ث ج ح خ", "د ذ ر ز س ش ص", "ض ط ظ ع غ ف ق", "ك ل م ن ه و ي", "ء ة ى أ إ آ ئ")
private val LATIN_KEYS = listOf("a b c d e f g", "h i j k l m n", "o p q r s t u", "v w x y z 0 1", "2 3 4 5 6 7 8", "9")

/** Search with an on-screen Arabic / English keyboard and live results. */
@Composable
fun TvSearchScreen(nav: TvNav) {
    val container = LocalContainer.current
    val kids = LocalKids.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val index = state.index
    val memory = nav.memoryFor(TvDest.Search)
    val query = memory.text
    var latin by remember { mutableStateOf(memory.latin) }
    var debounced by remember { mutableStateOf(query) }
    LaunchedEffect(query) { delay(250); debounced = query }
    LaunchedEffect(latin) { memory.latin = latin }
    val firstKey = remember { FocusRequester() }
    LaunchedEffect(Unit) { memory.restoreFocus(firstKey) }

    // Search off the main thread: typing on the remote keyboard stays smooth.
    var found by remember(index, kids) { mutableStateOf(TvFound(null, null, emptyList(), emptyList(), emptyList(), null)) }
    LaunchedEffect(index, debounced, kids) {
        val idx = index ?: return@LaunchedEffect
        val q = debounced
        found = withContext(Dispatchers.Default) {
            if (q.isBlank()) return@withContext TvFound(q, null, emptyList(), emptyList(), emptyList(), null)
            val r = idx.search.search(q)
            // (Then series whose story fits, for a description like "a doctor in old Damascus".)
            val list = (r.series.map { it.series } + r.story).filter { !kids || app.mosalsalat.data.CurrentProfile.sees(it) }
            TvFound(
                q, r, list,
                if (kids) emptyList() else r.people.take(10).map { it.name },
                if (q.length < 2) emptyList() else idx.search.suggest(q, 6).filter { it != q },
                if (list.isEmpty()) idx.search.didYouMean(q) else null,
            )
        }
    }
    val result = found.result.takeIf { debounced.isNotBlank() }
    val series = found.series
    val people = found.people
    val suggestions = found.suggestions
    val didYouMean = found.didYouMean
    fun type(text: String) { memory.text = text }
    fun open() { if (query.isNotBlank()) container.userData.addRecentSearch(query) }

    // Voice search with the remote's microphone (the TV's own speech recognition).
    val context = LocalContext.current
    val canSpeak = remember {
        context.packageManager.queryIntentActivities(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH), 0).isNotEmpty()
    }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { type(it) }
    }
    val speakPrompt = stringResource(R.string.voice_search)
    fun listen() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (latin) "en" else "ar")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, speakPrompt)
        runCatching { speech.launch(intent) }
    }

    Row(Modifier.fillMaxSize()) {
        // Keyboard.
        Column(Modifier.width(400.dp).fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(top = TvPadV)) {
            Row(
                Modifier.padding(horizontal = 24.dp).fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, Corners.panel)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    query.ifEmpty { stringResource(R.string.search_hint) } + if (query.isNotEmpty()) "▏" else "",
                    style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (query.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 10.dp),
                )
            }
            val rows = if (latin) LATIN_KEYS else ARABIC_KEYS
            CompositionLocalProvider(LocalLayoutDirection provides if (latin) LayoutDirection.Ltr else LayoutDirection.Rtl) {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEachIndexed { r, line ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            line.split(" ").forEachIndexed { c, k ->
                                Key(k, null, 42.dp, onClick = { type(query + k) },
                                    modifier = if (r == 0 && c == 0) Modifier.focusRequester(firstKey) else Modifier)
                            }
                        }
                    }
                }
            }
            Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Key(null, Icons.Filled.SpaceBar, 92.dp, onClick = { if (query.isNotEmpty() && !query.endsWith(" ")) type("$query ") },
                    description = stringResource(R.string.key_space))
                Key(null, Icons.AutoMirrored.Filled.Backspace, 66.dp, onClick = { type(query.dropLast(1)) },
                    description = stringResource(R.string.key_delete))
                Key(stringResource(R.string.filter_clear), null, 76.dp, onClick = { type("") })
                Key(if (latin) "أبج" else "ABC", null, 66.dp, onClick = { latin = !latin })
            }
            if (canSpeak) {
                Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                    Key(speakPrompt, Icons.Filled.Mic, 352.dp, onClick = { listen() })
                }
            }
        }
        // Results.
        Column(Modifier.weight(1f).fillMaxSize()) {
            ScreenTitle(stringResource(R.string.nav_search))
            when {
                result == null -> {
                    if (user.recentSearches.isNotEmpty()) {
                        SubTitle(stringResource(R.string.search_recent))
                        ChipRow(user.recentSearches) { type(it) }
                    } else {
                        Text(stringResource(R.string.search_tip), color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = TvPadH, vertical = 12.dp))
                    }
                    // What everyone watches, until something is typed.
                    val trending = index?.let { idx ->
                        app.mosalsalat.ui.components.rememberCached("tv.search.trending", idx, kids, app.mosalsalat.data.CurrentProfile.value) {
                            app.mosalsalat.core.Discover.topThisWeek(
                                idx.catalog.series.filter { !it.isFragment && (!kids || app.mosalsalat.data.CurrentProfile.sees(it)) }, limit = 20,
                            )
                        }
                    }.orEmpty()
                    if (trending.isNotEmpty()) {
                        SubTitle(stringResource(R.string.search_trending))
                        TvGrid(trending, nav, memory, "trending", null, Modifier.weight(1f))
                    }
                }
                series.isEmpty() && people.isEmpty() -> {
                    EmptyIllustration(EmptyArt.SEARCH, Modifier.padding(start = TvPadH, top = 8.dp), size = 140.dp)
                    SubTitle(stringResource(R.string.search_no_results))
                    didYouMean?.let { s -> ChipRow(listOf(stringResource(R.string.did_you_mean, s))) { type(s) } }
                }
                else -> {
                    if (suggestions.isNotEmpty()) ChipRow(suggestions) { type(it) }
                    if (people.isNotEmpty()) ChipRow(people) { open(); nav.go(TvDest.Person(it)) }
                    TvGrid(series, nav, memory, "search", null, Modifier.weight(1f), onOpen = { open() })
                }
            }
        }
    }
}

@Composable
private fun Key(
    label: String?, icon: ImageVector?, width: Dp, onClick: () -> Unit, modifier: Modifier = Modifier,
    description: String? = null,
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier.width(width).height(42.dp)
            .tvFocus(Corners.card, scale = 1.15f, onFocus = { focused = it }, onClick = onClick)
            .background(
                if (focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                Corners.card,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val fg = if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon != null) Icon(icon, if (label == null) description else null, tint = fg)
            if (label != null) Text(label, color = fg, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SubTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = TvPadH, top = 12.dp))
}

@Composable
private fun ChipRow(items: List<String>, onClick: (String) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = TvPadH, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(items, key = { _, it -> it }) { _, text -> TvButton(text, null, onClick = { onClick(text) }) }
    }
}

@Composable
fun TvMyListScreen(nav: TvNav) {
    val container = LocalContainer.current
    val chrome = LocalTvChrome.current
    val kids = LocalKids.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val index = state.index ?: return
    val memory = nav.memoryFor(TvDest.MyList)
    LoadEpisodes(user.lastWatched.keys + user.myList.keys)   // history and list need their episodes
    val mine = remember(index, user.myList, kids) {
        user.myList.entries.sortedByDescending { it.value }.mapNotNull { index.byId[it.key] }.filter { !kids || app.mosalsalat.data.CurrentProfile.sees(it) }
    }
    val history = remember(index, user.lastWatched, user.watched, kids) {
        user.continueWatching(index).filter { !kids || app.mosalsalat.data.CurrentProfile.sees(it.series) }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(mine.isNotEmpty() || history.isNotEmpty()) { memory.restoreFocus(first) }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle(stringResource(R.string.nav_mylist))
        // Today's new episodes from My List, one after another (across series).
        val today = remember(index, user.myList, user.watched) { app.mosalsalat.data.PlayQueue.todayCount(index, user) }
        val moments = user.savedMoments.isNotEmpty()
        Row(Modifier.padding(start = TvPadH, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (today > 0) {
                TvButton(stringResource(R.string.today_episodes, today), Icons.AutoMirrored.Filled.PlaylistPlay, primary = true,
                    onClick = { app.mosalsalat.data.PlayQueue.today(index, user)?.let { (sid, vid) -> nav.playInSeries(index.byId[sid], sid, vid) } })
            }
            TvButton(stringResource(R.string.schedule_title), Icons.Filled.CalendarMonth, onClick = { nav.go(TvDest.Schedule) })
            if (moments) TvButton(stringResource(R.string.moments_title), Icons.Filled.Bookmark, onClick = { nav.go(TvDest.Moments) })
        }
        if (mine.isEmpty() && history.isEmpty() && user.activeLists.none { it.second.items.isNotEmpty() }) {
            Column(Modifier.fillMaxWidth().padding(TvPadH), horizontalAlignment = Alignment.CenterHorizontally) {
                EmptyIllustration(EmptyArt.LIST, size = 170.dp)
                Text(stringResource(R.string.mylist_empty), style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 12.dp).tvFocusTrap())
            }
        }
        if (history.isNotEmpty()) {
            TvRowFrame(stringResource(R.string.row_continue)) {
                LazyRow(
                    state = memory.row("continue"),
                    contentPadding = PaddingValues(horizontal = TvPadH, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    itemsIndexed(history, key = { _, it -> it.series.id }) { i, item ->
                        TvWideCard(
                            image = YouTubeLinks.thumbnail(item.ref.episode.v, "hqdefault"),
                            title = item.series.title,
                            subtitle = stringResource(R.string.episode_n, item.ref.episode.n),
                            progress = item.fraction,
                            onClick = { nav.playInSeries(item.series, item.series.id, item.ref.episode.v) },
                            onFocus = { if (it) memory.onFocused("continue", item.series.id, i) },
                            onLongClick = { chrome.quickMenu = item.series },
                            width = 240.dp,
                            modifier = memory.modifierFor("continue", item.series.id, i)
                                .then(if (i == 0) Modifier.focusRequester(first) else Modifier),
                        )
                    }
                }
            }
        }
        // The user's own lists (made on the phone or here), one row each.
        val lists = remember(index, user.lists, kids) {
            user.activeLists.map { (id, l) ->
                Triple(id, l.name, l.items.entries.sortedByDescending { it.value }.mapNotNull { index.byId[it.key] }
                    .filter { !kids || app.mosalsalat.data.CurrentProfile.sees(it) })
            }.filter { it.third.isNotEmpty() }
        }
        lists.forEach { (id, name, items) ->
            TvSeriesRow(name, "list-$id", items, memory, onFocus = {}, onOpen = { nav.go(TvDest.Detail(it.id)) },
                firstFocus = if (history.isEmpty() && mine.isEmpty() && id == lists.first().first) first else null)
        }
        if (mine.isNotEmpty()) TvGrid(mine, nav, memory, "mylist", if (history.isEmpty()) first else null, Modifier.weight(1f))
    }
}

@Composable
fun TvSettingsScreen(nav: TvNav) {
    val container = LocalContainer.current
    val settings = container.settings
    val kids = LocalKids.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    var autoplay by remember { mutableStateOf(settings.autoplayNext) }
    var youtubeApp by remember { mutableStateOf(settings.tvUseYouTubeApp) }
    var quality by remember { mutableIntStateOf(settings.tvMaxHeight) }
    var subtitles by remember { mutableStateOf(settings.subtitles) }
    val lang = currentLocale().language
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current


    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ScreenTitle(stringResource(R.string.settings))
            Section(stringResource(R.string.tv_profiles))
            Row(Modifier.padding(horizontal = TvPadH)) {
                TvButton(stringResource(R.string.tv_switch_profile), null, onClick = { nav.go(TvDest.Profiles) },
                    modifier = Modifier.focusRequester(first))
            }
            if (!kids) TvProfilesSettings()
            Section(stringResource(R.string.settings_language))
            Row(Modifier.padding(horizontal = TvPadH), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                TvButton(stringResource(R.string.lang_ar), if (lang == "ar") Icons.Filled.Check else null, primary = lang == "ar",
                    onClick = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ar")) })
                TvButton(stringResource(R.string.lang_en), if (lang == "en") Icons.Filled.Check else null, primary = lang == "en",
                    onClick = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en")) })
            }
            if (!kids) {
                Section(stringResource(R.string.settings_home_countries))
                var homeCountries by remember { mutableStateOf(settings.homeCountries) }
                androidx.compose.foundation.lazy.LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = TvPadH, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(app.mosalsalat.ui.Labels.allCountries.size) { i ->
                        val code = app.mosalsalat.ui.Labels.allCountries[i]
                        TvButton("${app.mosalsalat.ui.components.flagOf(code)} ${app.mosalsalat.ui.countryLabel(code)}",
                            if (code in homeCountries) Icons.Filled.Check else null, primary = code in homeCountries,
                            onClick = {
                                homeCountries = if (code in homeCountries) homeCountries - code
                                else app.mosalsalat.ui.Labels.allCountries.filter { it in homeCountries || it == code }
                                settings.homeCountries = homeCountries
                            })
                    }
                }
            }
            Section(stringResource(R.string.settings_text_size))
            val textScale by settings.textScale.collectAsStateWithLifecycle()
            Row(Modifier.padding(horizontal = TvPadH), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Settings.TEXT_SCALES.forEachIndexed { i, sc ->
                    TvButton(stringResource(app.mosalsalat.ui.settings.TEXT_SIZE_LABELS[i]),
                        if (textScale == sc) Icons.Filled.Check else null, primary = textScale == sc,
                        onClick = { settings.setTextScale(sc) })
                }
            }
            // Colours: the dark themes (Paper, the light one, is for phones).
            val theme by settings.theme.collectAsStateWithLifecycle()
            Section(stringResource(R.string.settings_theme))
            Row(Modifier.padding(horizontal = TvPadH), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                for ((value, label) in listOf(
                    Settings.THEME_VELVET to R.string.theme_velvet,
                    Settings.THEME_MAJLIS to R.string.theme_majlis,
                    Settings.THEME_BLACK to R.string.theme_black,
                )) {
                    val chosen = theme == value || (value == Settings.THEME_VELVET && (theme == Settings.THEME_PAPER || theme == Settings.THEME_AUTO))
                    TvButton(stringResource(label), if (chosen) Icons.Filled.Check else null, primary = chosen,
                        onClick = { settings.setTheme(value) })
                }
            }
            // Arrange Home: Select shows / hides a part; the button under it moves it up (earlier on Home).
            run {
                val S = app.mosalsalat.ui.home.HomeSections
                val order = S.order.filter { it in S.TV }
                Section(stringResource(R.string.arrange_home))
                androidx.compose.foundation.lazy.LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = TvPadH, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(order.size, key = { order[it] }) { i ->
                        val key = order[i]
                        val shown = key !in S.hidden
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            TvButton(stringResource(S.title(key)), if (shown) Icons.Filled.Check else Icons.Filled.Close,
                                primary = shown,
                                onClick = { settings.homeHidden = if (shown) S.hidden + key else S.hidden - key })
                            if (i > 0) {
                                TvButton(stringResource(R.string.move_up), Icons.Filled.KeyboardArrowUp, onClick = {
                                    val all = S.order.toMutableList()
                                    val a = all.indexOf(key); val b = all.indexOf(order[i - 1])
                                    all[a] = order[i - 1]; all[b] = key
                                    settings.homeOrder = all
                                })
                            }
                        }
                    }
                    if (S.order != S.DEFAULT || S.hidden.isNotEmpty()) item(key = "reset") {
                        TvButton(stringResource(R.string.reset_order), Icons.Filled.Refresh,
                            onClick = { settings.homeOrder = emptyList(); settings.homeHidden = emptySet() })
                    }
                }
            }
            // "Not interested" series, each with a way back.
            val user by container.userData.data.collectAsStateWithLifecycle()
            val hidden = user.disliked.mapNotNull { state.index?.byId?.get(it) }.sortedBy { it.title }
            if (hidden.isNotEmpty()) {
                Section(stringResource(R.string.hidden_series))
                androidx.compose.foundation.lazy.LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = TvPadH, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(hidden.size, key = { hidden[it].id }) { i ->
                        TvButton(hidden[i].title + " · " + stringResource(R.string.show_again), Icons.Filled.Visibility,
                            onClick = { container.userData.rate(hidden[i].id, -1) })
                    }
                }
            }
            Section(stringResource(R.string.settings_playback))
            Row(Modifier.padding(horizontal = TvPadH), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                TvButton(stringResource(R.string.settings_autoplay), if (autoplay) Icons.Filled.Check else Icons.Filled.Close,
                    primary = autoplay, onClick = { autoplay = !autoplay; settings.autoplayNext = autoplay })
                var curtain by remember { mutableStateOf(settings.curtain) }
                TvButton(stringResource(R.string.settings_curtain), if (curtain) Icons.Filled.Check else Icons.Filled.Close,
                    primary = curtain, onClick = { curtain = !curtain; settings.curtain = curtain })
            }
            Row(Modifier.padding(horizontal = TvPadH)) {
                TvButton(stringResource(R.string.tv_use_youtube_app), if (youtubeApp) Icons.Filled.Check else Icons.Filled.Close,
                    primary = youtubeApp, onClick = { youtubeApp = !youtubeApp; settings.tvUseYouTubeApp = youtubeApp })
            }
            Text(stringResource(R.string.tv_use_youtube_app_help), color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = TvPadH))
            // Screensaver weather: Off, then each capital in turn.
            var weatherCity by remember { mutableStateOf(settings.weatherCity) }
            Row(Modifier.padding(horizontal = TvPadH)) {
                val cities = listOf("off") + app.mosalsalat.data.Settings.WEATHER_CITIES.keys
                TvButton(
                    stringResource(R.string.tv_screensaver_weather) + ": " +
                        (if (weatherCity == "off") stringResource(R.string.data_saver_off) else app.mosalsalat.ui.countryLabel(weatherCity)),
                    Icons.Filled.WbSunny,
                    primary = weatherCity != "off",
                    onClick = {
                        weatherCity = cities[(cities.indexOf(weatherCity) + 1).mod(cities.size)]
                        settings.weatherCity = weatherCity
                    },
                )
            }
            var light by remember { mutableStateOf(settings.tvLight) }
            var previews by remember { mutableStateOf(settings.tvPreviews) }
            Row(Modifier.padding(horizontal = TvPadH)) {
                TvButton(stringResource(R.string.tv_light), if (light) Icons.Filled.Check else Icons.Filled.Close,
                    primary = light, onClick = {
                        light = !light
                        settings.tvLight = light
                        previews = !light
                        settings.tvPreviews = previews
                    })
            }
            Text(stringResource(R.string.tv_light_help), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = TvPadH))
            Row(Modifier.padding(horizontal = TvPadH)) {
                TvButton(stringResource(R.string.tv_previews), if (previews) Icons.Filled.Check else Icons.Filled.Close,
                    primary = previews, onClick = { previews = !previews; settings.tvPreviews = previews })
            }
            val webView = remember { WebViewInfo.current(context) }
            val oldWebView = webView == null || webView.second in 1 until WebViewInfo.MIN_MAJOR
            Text(
                if (webView == null) stringResource(R.string.tv_webview_missing)
                else stringResource(R.string.tv_webview_info, webView.first, webView.second) +
                    if (oldWebView) "\n" + stringResource(R.string.tv_webview_old) else "",
                color = if (oldWebView) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = TvPadH),
            )
            Text(stringResource(R.string.settings_quality), style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = TvPadH, vertical = 4.dp))
            Row(Modifier.padding(horizontal = TvPadH), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                for (h in listOf(480, 720, 1080)) {
                    TvButton("${h}p", if (quality == h) Icons.Filled.Check else null, primary = quality == h,
                        onClick = { quality = h; settings.tvMaxHeight = h })
                }
            }
            Text(stringResource(R.string.settings_quality_help), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = TvPadH))
            Text(stringResource(R.string.settings_subtitles), style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = TvPadH, vertical = 4.dp))
            Row(Modifier.padding(horizontal = TvPadH), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                for ((value, label) in listOf(Settings.SUBS_OFF to R.string.subs_off, "ar" to R.string.lang_ar, "en" to R.string.lang_en)) {
                    TvButton(stringResource(label), if (subtitles == value) Icons.Filled.Check else null, primary = subtitles == value,
                        onClick = { subtitles = value; settings.subtitles = value })
                }
            }
            Text(stringResource(R.string.settings_subtitles_help), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = TvPadH))
            if (!kids) {
                Section(stringResource(R.string.settings_catalog))
                val count = state.index?.catalog?.series?.size ?: 0
                val updated = if (state.lastUpdated > 0) DateUtils.getRelativeTimeSpanString(state.lastUpdated).toString()
                else stringResource(R.string.catalog_never)
                Text(plural(R.plurals.catalog_info, count, count, updated), modifier = Modifier.padding(horizontal = TvPadH))
                state.error?.let {
                    Text(stringResource(R.string.catalog_error, it), color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = TvPadH))
                }
                Row(Modifier.padding(horizontal = TvPadH)) {
                    TvButton(stringResource(if (state.refreshing) R.string.refreshing else R.string.refresh), Icons.Filled.Refresh,
                        onClick = { container.catalog.refreshAsync() })
                }
            }
            if (!kids) {
                Section(stringResource(R.string.sync_title))
                val syncLast by container.syncServer.lastSync.collectAsStateWithLifecycle()
                Text(stringResource(R.string.sync_tv_code, container.syncServer.code),
                    style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = TvPadH))
                Text(
                    stringResource(R.string.sync_tv_help) + if (syncLast > 0)
                        "\n" + stringResource(R.string.sync_tv_last, DateUtils.getRelativeTimeSpanString(syncLast).toString()) else "",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = TvPadH),
                )
            }
            Section(stringResource(R.string.tv_screensaver))
            Text(stringResource(R.string.tv_screensaver_help), color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = TvPadH))
            Row(Modifier.padding(horizontal = TvPadH, vertical = 8.dp)) {
                TvButton(stringResource(R.string.dedication_entry), Icons.Filled.Favorite, onClick = { nav.go(TvDest.Dedication) })
            }
            Section(stringResource(R.string.settings_about))
            Text(stringResource(R.string.made_by, AUTHOR), modifier = Modifier.padding(horizontal = TvPadH),
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.version, BuildConfig.VERSION_NAME), modifier = Modifier.padding(horizontal = TvPadH),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            var updateStatus by remember { mutableStateOf<String?>(null) }
            val upToDate = stringResource(R.string.update_none)
            if (app.mosalsalat.data.Updater.enabled) Row(Modifier.padding(horizontal = TvPadH), horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                TvButton(stringResource(R.string.update_check), Icons.Filled.SystemUpdate, onClick = {
                    scope.launch { updateStatus = if (container.updater.check(force = true) == null) upToDate else null }
                })
                updateStatus?.let { Text(it, color = MaterialTheme.colorScheme.secondary) }
            }
            app.mosalsalat.ui.about.TmdbAttribution(Modifier.padding(horizontal = TvPadH).width(640.dp))
            Row(Modifier.padding(horizontal = TvPadH)) {
                TvButton(stringResource(R.string.licenses_title), null, onClick = { nav.go(TvDest.Licenses) })
            }
        }
    }
}

@Composable
private fun Section(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = TvPadH, top = 18.dp).semantics { heading() })
}

/** Results of one TV search, computed in the background. */
private data class TvFound(
    val query: String?,
    val result: app.mosalsalat.core.SearchResult?,
    val series: List<app.mosalsalat.core.Series>,
    val people: List<String>,
    val suggestions: List<String>,
    val didYouMean: String?,
)

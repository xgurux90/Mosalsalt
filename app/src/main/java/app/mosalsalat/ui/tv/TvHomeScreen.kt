package app.mosalsalat.ui.tv

import app.mosalsalat.ui.components.WrittenTitle
import app.mosalsalat.ui.theme.Motion
import app.mosalsalat.data.followed
import app.mosalsalat.data.almostDone

import coil3.imageLoader

import app.mosalsalat.ui.components.LoadEpisodes
import app.mosalsalat.ui.components.FirstLoad
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.MutableState
import app.mosalsalat.ui.theme.titleLettering
import app.mosalsalat.ui.components.rememberImageColor
import app.mosalsalat.ui.components.EmptyIllustration
import app.mosalsalat.ui.components.EmptyArt
import app.mosalsalat.ui.components.FallbackImage
import androidx.compose.runtime.CompositionLocalProvider
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhoneAndroid
import app.mosalsalat.data.Handoff
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.CatalogIndex
import app.mosalsalat.core.Discover
import app.mosalsalat.core.Filter
import app.mosalsalat.core.Series
import app.mosalsalat.core.SortOrder
import app.mosalsalat.data.UserData
import app.mosalsalat.data.continueWatching
import app.mosalsalat.data.newEpisodes
import app.mosalsalat.ui.Labels
import app.mosalsalat.ui.components.flagOf
import app.mosalsalat.ui.countryLabel
import app.mosalsalat.ui.genreLabel
import app.mosalsalat.ui.seriesMeta
import app.mosalsalat.util.YouTubeLinks
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private const val ROW = 24
private const val SLIDE_MS = 8000L

/** The muted preview, in its own scope: only it follows focus moves. */
@Composable
private fun FocusedPreview(focus: HomeFocus) {
    TvPreview(if (focus.bannerFocused) null else focus.card)
}

private data class TvRow(val key: String, val title: String, val items: List<Series>, val ranked: Boolean = false)

/**
 * Big artwork for a series, best first: TMDB backdrop, then YouTube frames of the
 * first episode from sharpest to the one that always exists.
 */
fun backdropsOf(s: Series): List<String> {
    val v = s.firstVideoId
    val frames = if (v == null) emptyList() else listOf("maxresdefault", "sddefault", "hqdefault").map { YouTubeLinks.thumbnail(v, it) }
    // TMDB backdrops come as 780 px wide; full-screen on a TV the 1280 px size looks sharper.
    val tmdb = listOfNotNull(s.backdrop?.replace("/w780/", "/w1280/"), s.backdrop).distinct()
    return (tmdb + frames + listOfNotNull(s.art, s.poster ?: s.thumb)).distinct()
}

/** Shows the first image of [urls] that loads (see [FallbackImage]). */
@Composable
fun TvArt(urls: List<String>, modifier: Modifier, contentScale: ContentScale = ContentScale.Crop) =
    FallbackImage(urls, modifier, contentScale)

/** Full-screen artwork that follows the focused title, slowly zooming. */
@Composable
fun TvBackdrop(series: Series?, strong: Boolean, previewing: Boolean = false) {
    // Light mode (small TVs): still artwork, no redraw every frame.
    val light = LocalContainer.current.settings.tvLight
    val zoom = rememberInfiniteTransition(label = "kenburns")
    // Read only inside graphicsLayer: the zoom redraws on the GPU without recomposing.
    val scale = if (light) remember { mutableFloatStateOf(1f) } else zoom.animateFloat(
        1f, 1.08f, infiniteRepeatable(tween(30_000, easing = LinearEasing), RepeatMode.Reverse), label = "zoom",
    )
    val dim = animateFloatAsState(if (strong) 1f else 0.45f, Motion.lights(light), label = "dim")
    val bg = MaterialTheme.colorScheme.background
    val tint = rememberImageColor(series?.let { it.poster ?: it.thumb }, bg, known = series?.color)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // While a muted preview plays (underneath), only the shading is drawn over it.
    Box(Modifier.fillMaxSize().then(if (previewing) Modifier else Modifier.background(bg))) {
        if (!previewing) Crossfade(series, animationSpec = Motion.lights(light), label = "backdrop") { s ->
            if (s != null) {
                if (s.backdrop != null) {
                    TvArt(
                        remember(s.id) { backdropsOf(s) },
                        Modifier.fillMaxSize().graphicsLayer {
                            scaleX = scale.value
                            scaleY = scale.value
                            alpha = dim.value
                        },
                    )
                } else {
                    // Only a YouTube frame: soften it so the low resolution doesn't show
                    // (no slow zoom here, so the blur is drawn once, not every frame).
                    TvArt(
                        remember(s.id) { backdropsOf(s) },
                        Modifier.fillMaxSize().graphicsLayer { alpha = dim.value * 0.85f }.blur(14.dp),
                    )
                }
            }
        }
        // Readability and a wash of the series' colour, drawn in one pass.
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val down = Brush.verticalGradient(
                    0f to bg.copy(alpha = 0.15f), 0.45f to bg.copy(alpha = 0.55f), 0.75f to bg.copy(alpha = 0.92f), 1f to bg,
                )
                val wash = Brush.radialGradient(listOf(tint.copy(alpha = 0.35f), Color.Transparent))
                val sideColors = listOf(bg.copy(alpha = 0.9f), Color.Transparent)
                val side = Brush.horizontalGradient(if (rtl) sideColors.reversed() else sideColors)
                onDrawBehind {
                    drawRect(down)
                    drawRect(wash)
                    drawRect(side)
                }
            },
        )
    }
}

/** What Home is showing: the banner slide, whether the banner has focus, and the focused card. */
private class HomeFocus {
    var slide by mutableIntStateOf(0)
    var bannerFocused by mutableStateOf(false)
    var card by mutableStateOf<Series?>(null)
}

/**
 * The background follows focus only once it rests (~⅓ s), so holding the remote
 * doesn't load and fade a full-screen image for every card passed.
 */
@Composable
private fun HomeBackdrop(focus: HomeFocus, featured: List<Series>, accent: MutableState<Color>) {
    val current = featured.getOrNull(focus.slide.mod(featured.size.coerceAtLeast(1)))
    val target = if (focus.bannerFocused || focus.card == null) current else focus.card
    var shown by remember { mutableStateOf(target) }
    LaunchedEffect(target) {
        if (target != shown) {
            delay(350)
            shown = target
        }
    }
    val color = rememberImageColor(shown?.let { it.poster ?: it.thumb }, MaterialTheme.colorScheme.primary, vivid = true)
    SideEffect { accent.value = color }
    TvBackdrop(shown, strong = focus.bannerFocused || focus.card == null, previewing = LocalTvChrome.current.preview != null)
}

/** Home (kind = null) or one section. */
@Composable
fun TvHomeScreen(nav: TvNav, kind: String?) {
    val container = LocalContainer.current
    val chrome = LocalTvChrome.current
    val kids = LocalKids.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val index = state.index
    androidx.activity.compose.ReportDrawnWhen { !index?.catalog?.series.isNullOrEmpty() }
    if (index == null || index.catalog.series.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (state.refreshing) FirstLoad(state.progress)
            else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                EmptyIllustration(if (state.error != null) EmptyArt.OFFLINE else EmptyArt.SPARKLE, size = 180.dp)
                Text(state.error?.let { stringResource(R.string.catalog_error, it) } ?: stringResource(R.string.tv_link_hint),
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(32.dp).tvFocusTrap())
            }
        }
        return
    }
    val memory = nav.memoryFor(TvDest.Section(kind))
    val scope = rememberCoroutineScope()
    val featured = app.mosalsalat.ui.components.rememberCached("tv.featured", index, kind, kids, app.mosalsalat.data.CurrentProfile.value) {
        val pool = (if (kind == null) index.catalog.series else index.ofKind(kind)).filter { !kids || app.mosalsalat.data.CurrentProfile.sees(it) }
        Discover.featured(pool.filter { it.backdrop != null }.ifEmpty { pool }, System.currentTimeMillis() / 1000, 7)
    }
    val rows = tvRows(index, user, kind, kids)
    // The coming / current Ramadan has its own page (today's episodes, announced series).
    val ramadanPage = !kids && index.catalog.ramadan?.let {
        it.phase(app.mosalsalat.ui.ramadan.localToday()) != app.mosalsalat.core.RamadanSeason.Phase.AFTER
    } == true
    // Continue watching needs those series' episodes (the series list has none).
    LoadEpisodes(user.lastWatched.entries.sortedByDescending { it.value.at }.take(30).map { it.key })
    val continueItems = remember(index, user.lastWatched, user.watched, kind, kids) {
        user.continueWatching(index, app.mosalsalat.data.CONTINUE_DAYS).filter { (kind == null || it.series.kind == kind) && (!kids || app.mosalsalat.data.CurrentProfile.sees(it.series)) }
    }
    // Focus state lives in a holder that only the backdrop and banner read, so moving
    // between cards doesn't recompose the whole screen.
    val focus = remember(kind) { HomeFocus() }
    val handoff by Handoff.offer.collectAsStateWithLifecycle()
    val primary = MaterialTheme.colorScheme.primary
    val accent = remember { mutableStateOf(primary) }
    val bannerFocus = remember { FocusRequester() }

    LaunchedEffect(kind) { memory.restoreFocus(bannerFocus) }
    // Moving down the page: the next two rows' posters are fetched now (to the disk cache), so
    // they are there when the rows scroll in instead of loading one by one.
    val context = androidx.compose.ui.platform.LocalContext.current
    // (Focus is followed here with snapshotFlow: reading it in the page itself would redraw the
    // whole page at every move.)
    LaunchedEffect(rows) {
        androidx.compose.runtime.snapshotFlow { focus.card }.collectLatest {
            val at = rows.indexOfFirst { it.key == memory.focusedRow }.takeIf { it >= 0 } ?: -1
            delay(300)   // only once focus settles
            for (row in rows.drop(at + 1).take(2)) {
                for (s in row.items.take(8)) {
                    val url = s.poster ?: continue
                    context.imageLoader.enqueue(
                        coil3.request.ImageRequest.Builder(context).data(url)
                            .memoryCachePolicy(coil3.request.CachePolicy.DISABLED).build(),
                    )
                }
            }
        }
    }
    // A card that keeps focus for 2 s: its first episode plays muted behind the page.
    FocusedPreview(focus)
    // Back: start of row → top of page → side menu.
    BackHandler(enabled = !chrome.railHasFocus) {
        val row = memory.focusedRow
        when {
            !focus.bannerFocused && row != null && memory.focusedIndex > 0 -> scope.launch {
                memory.row(row).scrollToItem(0)
                delay(30)
                runCatching { memory.rowStart(row).requestFocus() }
            }
            !focus.bannerFocused -> scope.launch {
                memory.column.scrollToItem(0)
                delay(30)
                runCatching { bannerFocus.requestFocus() }
            }
            else -> runCatching { chrome.railFocus.requestFocus() }
        }
    }

    androidx.compose.runtime.DisposableEffect(accent) {
        chrome.light = accent
        onDispose { chrome.light = null }
    }
    CompositionLocalProvider(LocalTvAccent provides accent) {
        Box(Modifier.fillMaxSize()) {
            HomeBackdrop(focus, featured, accent)
            // Browsing the rows: the focused title's name and story at the top (over its artwork),
            // the focused row lower down, and the rows above it fade away. Light mode keeps the plain list.
            val light = container.settings.tvLight
            val browsing by remember(focus) { derivedStateOf { !focus.bannerFocused && focus.card != null } }
            val fade = animateFloatAsState(if (browsing && !light) 1f else 0f, tween(350), label = "rows-fade")
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val bannerHeight = maxHeight * 0.62f
                TvPivot(fraction = if (browsing && !light) 0.40f else 0.12f) {
                    LazyColumn(
                        state = memory.column,
                        contentPadding = PaddingValues(bottom = 60.dp),
                        modifier = Modifier
                            // The extra layer is only needed while the rows above fade out.
                            .graphicsLayer {
                                compositingStrategy = if (fade.value > 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                            }
                            .drawWithContent {
                                drawContent()
                                val f = fade.value
                                if (f > 0f) {
                                    val hidden = Color.Black.copy(alpha = 1f - f)
                                    drawRect(
                                        Brush.verticalGradient(0f to hidden, 0.30f to hidden, 0.38f to Color.Black),
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                            },
                    ) {
                        item(key = "banner") {
                            FeaturedBanner(
                                items = featured,
                                focus = focus,
                                onOpen = { nav.go(TvDest.Detail(it.id)) },
                                modifier = Modifier.fillMaxWidth().height(bannerHeight).focusRequester(bannerFocus),
                            )
                        }
                        // "Take it with you": the episode just stopped part-way on the phone.
                        handoff?.let { o ->
                            val s = index.byId[o.seriesId]
                            val ref = s?.find(o.videoId)
                            if (s != null && ref != null && (!kids || app.mosalsalat.data.CurrentProfile.sees(s))) item(key = "handoff") {
                                TvRowFrame(stringResource(R.string.handoff_from_phone)) {
                                    Row(
                                        Modifier.padding(horizontal = TvPadH, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        TvWideCard(
                                            image = YouTubeLinks.thumbnail(o.videoId, "hqdefault"),
                                            title = s.title,
                                            subtitle = stringResource(R.string.episode_n, ref.episode.n) + " · " +
                                                app.mosalsalat.ui.components.clock(o.seconds),
                                            progress = if (ref.episode.d > 0) o.seconds.toFloat() / ref.episode.d else 0f,
                                            onClick = { Handoff.dismiss(); nav.playInSeries(s, s.id, o.videoId) },
                                            badge = Icons.Filled.PhoneAndroid,
                                        )
                                        TvButton(stringResource(R.string.close), Icons.Filled.Close, onClick = { Handoff.dismiss() })
                                    }
                                }
                            }
                        }
                        if (continueItems.isNotEmpty() && app.mosalsalat.ui.home.HomeSections.CONTINUE !in app.mosalsalat.ui.home.HomeSections.hidden) {
                            item(key = "continue") {
                                TvRowFrame(stringResource(R.string.row_continue)) {
                                    LazyRow(
                                        state = memory.row("continue"),
                                        contentPadding = PaddingValues(horizontal = TvPadH, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                                    ) {
                                        itemsIndexed(continueItems, key = { _, it -> it.series.id }, contentType = { _, _ -> "continue" }) { i, item ->
                                            TvWideCard(
                                                image = YouTubeLinks.thumbnail(item.ref.episode.v, "hqdefault"),
                                                title = item.series.title,
                                                subtitle = stringResource(R.string.episode_n, item.ref.episode.n),
                                                progress = item.fraction,
                                                onClick = { nav.playInSeries(item.series, item.series.id, item.ref.episode.v) },
                                                onFocus = {
                                                    if (it) {
                                                        focus.card = item.series
                                                        memory.onFocused("continue", item.series.id, i)
                                                    }
                                                },
                                                onLongClick = { chrome.quickMenu = item.series },
                                                modifier = memory.modifierFor("continue", item.series.id, i),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        rows.forEach { row ->
                            // Above the Ramadan row, or above the first row while the season has no series yet.
                            if (ramadanPage && (row.key == "ramadan" || (rows.none { it.key == "ramadan" } && row === rows.first()))) {
                                item(key = "ramadan-page", contentType = "button") {
                                    Row(Modifier.padding(start = TvPadH, top = 8.dp)) {
                                        TvButton("☾  " + stringResource(R.string.ramadan_open), null,
                                            onClick = { nav.go(TvDest.Ramadan) })
                                    }
                                }
                            }
                            item(key = row.key, contentType = "row") {
                                TvSeriesRow(
                                    row.title, row.key, row.items, memory,
                                    onFocus = { focus.card = it },
                                    onOpen = { nav.go(TvDest.Detail(it.id)) },
                                    newEpisodes = { user.newEpisodes(it) },
                                    ranked = row.ranked,
                                )
                            }
                        }
                    }
                }
            }
            if (!light) FocusedTitle(focus, Modifier.align(Alignment.TopStart))
        }
    }
}

/** The focused card's title, details and story, once focus rests on it. */
@Composable
private fun FocusedTitle(focus: HomeFocus, modifier: Modifier) {
    val target = if (focus.bannerFocused) null else focus.card
    var shown by remember { mutableStateOf<Series?>(null) }
    LaunchedEffect(target) {
        if (target == null) shown = null
        else {
            delay(250)
            shown = target
        }
    }
    AnimatedContent(
        targetState = shown,
        transitionSpec = { fadeIn(Motion.lights(light = true)) togetherWith fadeOut(Motion.lights(light = true)) },
        label = "focused-title",
        modifier = modifier,
    ) { s ->
        if (s == null) Box(Modifier)
        else Column(Modifier.padding(start = TvPadH, end = TvPadH, top = 36.dp).widthIn(max = 640.dp)) {
            Text(s.title, style = titleLettering(if (s.title.length > 18) 34f else 44f), maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            Text(seriesMeta(s), style = MaterialTheme.typography.titleMedium.copy(shadow = TextOnArt),
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            s.story?.let {
                Text(it, style = MaterialTheme.typography.bodyLarge.copy(shadow = TextOnArt), maxLines = 2,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

/** Rotating featured titles. ◀ ▶ change the slide, OK opens it, hold OK for the quick menu. */
@Composable
private fun FeaturedBanner(
    items: List<Series>,
    focus: HomeFocus,
    onOpen: (Series) -> Unit,
    modifier: Modifier,
) {
    val chrome = LocalTvChrome.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var held by remember { mutableStateOf(false) }
    if (items.isEmpty()) return
    val focused = focus.bannerFocused
    // Rotate slides; slower while the banner has focus.
    LaunchedEffect(items, focused, focus.slide) {
        if (items.size > 1) {
            delay(if (focused) SLIDE_MS * 2 else SLIDE_MS)
            focus.slide = (focus.slide + 1) % items.size
        }
    }
    val i = focus.slide.mod(items.size)
    val s = items[i]
    Box(
        modifier
            .onFocusChanged {
                focus.bannerFocused = it.isFocused
                if (it.isFocused) focus.card = null
            }
            .onKeyEvent { e ->
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (ok && e.type == KeyEventType.KeyUp) {
                    if (held) held = false else onOpen(s)
                    return@onKeyEvent true
                }
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                val forward = if (rtl) Key.DirectionLeft else Key.DirectionRight
                val backward = if (rtl) Key.DirectionRight else Key.DirectionLeft
                when (e.key) {
                    forward -> if (i < items.size - 1) { focus.slide = i + 1; true } else false
                    backward -> if (i > 0) { focus.slide = i - 1; true } else false
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (!held && e.nativeKeyEvent.repeatCount >= 1) { held = true; chrome.quickMenu = s }
                        true
                    }
                    else -> false
                }
            }
            .focusable(),
    ) {
        AnimatedContent(
            targetState = s,
            transitionSpec = { fadeIn(Motion.lights()) togetherWith fadeOut(Motion.lights()) },
            label = "slide",
            modifier = Modifier.align(Alignment.BottomStart),
        ) { item ->
            Column(Modifier.padding(start = TvPadH, end = TvPadH, bottom = 22.dp).widthIn(max = 640.dp)) {
                Text(stringResource(R.string.tv_featured), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                WrittenTitle(item.title, titleLettering(if (item.title.length > 18) 40f else 52f))
                Text(seriesMeta(item), style = MaterialTheme.typography.titleMedium.copy(shadow = TextOnArt),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                item.overview?.let {
                    Text(it, style = MaterialTheme.typography.bodyLarge.copy(shadow = TextOnArt), maxLines = 3,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                }
            }
        }
        // (At the top: beside the dots it ran over a long description.)
        if (focused) {
            Text(stringResource(R.string.tv_featured_hint), style = MaterialTheme.typography.labelLarge.copy(shadow = TextOnArt),
                color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.align(Alignment.TopEnd).padding(end = TvPadH, top = 28.dp))
        }
        Row(
            Modifier.align(Alignment.BottomEnd).padding(end = TvPadH, bottom = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.indices.forEach { d ->
                Box(
                    Modifier
                        .size(width = if (d == i) 22.dp else 8.dp, height = 8.dp)
                        .background(
                            if (d == i) MaterialTheme.colorScheme.primary else Color(0x88FFFFFF),
                            CircleShape,
                        ),
                )
            }
        }
        if (focused) {
            Box(
                Modifier.align(Alignment.BottomStart).padding(start = TvPadH - 12.dp, bottom = 8.dp)
                    .width(4.dp).height(120.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)),
            )
        }
    }
}

@Composable
private fun tvRows(index: CatalogIndex, user: UserData, kind: String?, kids: Boolean): List<TvRow> {
    val titleMyList = stringResource(R.string.nav_mylist)
    val titleNew = stringResource(R.string.row_new_week)
    val titleTop = stringResource(R.string.row_top_rated)
    val titleTop10 = stringResource(R.string.row_top10)
    val lovedSeed = user.loved.firstNotNullOfOrNull { id -> index.byId[id]?.takeIf { kind == null || it.kind == kind } }
    val titleLoved = lovedSeed?.let { stringResource(R.string.row_loved, it.title) }
    val titleClassics = stringResource(R.string.row_cartoon_classics)
    val titleEnglish = stringResource(R.string.row_english_cartoons)
    val sectionTitles = Labels.kinds.associateWith { stringResource(Labels.kindRes(it)) }
    val countryTitles = Labels.favouriteCountries.associateWith { "${flagOf(it)}  ${countryLabel(it)}" }
    val worldTitles = (if (kids) emptyList() else index.foreignCountries(Series.KIND_SERIES).take(4))
        .associateWith { "${flagOf(it)}  ${countryLabel(it)}" }
    val genreKeys = when {
        kids -> listOf("kidsshow", "action", "comedy", "fantasy", "family")
        kind == Series.KIND_SHOW -> listOf("talk", "religious", "fawazir", "cooking", "competition", "theatre", "music", "kidsshow", "sports", "documentary")
        kind == Series.KIND_CARTOON -> listOf("action", "comedy", "fantasy", "kids", "family")
        kind == Series.KIND_SERIES -> listOf("bedouin", "shami", "comedy", "history", "romance", "crime", "family", "saidi", "social")
        else -> emptyList()
    }
        .let { keys -> if (kids) keys else (Labels.favouriteGenres + keys).distinct() }   // favourites first
    val genreTitles = genreKeys.associateWith { genreLabel(it) }
    val ramadanTitle = stringResource(R.string.ramadan_badge, 0).substringBefore("0").trim()
    // The coming / current Ramadan: a row headed by the countdown or the day of Ramadan.
    val season = index.catalog.ramadan
    val today = app.mosalsalat.ui.ramadan.localToday()
    val seasonTitle = season?.takeIf { it.phase(today) != app.mosalsalat.core.RamadanSeason.Phase.AFTER }?.let {
        "☾  " + app.mosalsalat.ui.ramadan.ramadanHeadline(it, today) +
            if (it.phase(today) == app.mosalsalat.core.RamadanSeason.Phase.DURING) " • " + stringResource(R.string.ramadan_tonight) else ""
    }
    val homeCountries = Labels.favouriteCountries
    val moodTitles = listOf(Discover.MOOD_SHORT_COMEDY, Discover.MOOD_FAMILY, Discover.MOOD_RAMADAN_CLASSICS)
        .associateWith { stringResource(app.mosalsalat.ui.home.moodTitle(it)) }
    val titleAlmost = stringResource(R.string.row_almost_done)
    val order = app.mosalsalat.ui.home.HomeSections.order
    val hidden = app.mosalsalat.ui.home.HomeSections.hidden
    // Kept when Home is left (a series opened) and shown again: Back is instant.
    return app.mosalsalat.ui.components.rememberCached("tv.rows", index, kind, kids, app.mosalsalat.data.CurrentProfile.value,
        user.myList, user.ratings, user.watched, homeCountries, genreKeys, order, hidden, seasonTitle, titleLoved) {
        val disliked = user.disliked
        val now = System.currentTimeMillis() / 1000
        val ok: (Series) -> Boolean = { (kind == null || it.kind == kind) && (!kids || app.mosalsalat.data.CurrentProfile.sees(it)) && it.id !in disliked }
        val pool = (if (kind == null) index.catalog.series else index.ofKind(kind)).filter { ok(it) && !it.isFragment }
        fun poster(list: List<Series>) = list.filter { ok(it) && !it.isFragment }.sortedByDescending { it.poster != null }.take(ROW)
        buildList {
            val mine = user.myList.keys.mapNotNull { index.byId[it] }.filter(ok)
            if (mine.isNotEmpty()) add(TvRow("mylist", titleMyList, mine.take(ROW)))
            // Started series 70%+ of the way through.
            add(TvRow("almost", titleAlmost, user.almostDone(index).map { it.first }.filter(ok)))
            Discover.topThisWeek(pool).takeIf { it.isNotEmpty() }?.let { add(TvRow("top10", titleTop10, it, ranked = true)) }
            if (lovedSeed != null && titleLoved != null) {
                add(TvRow("loved", titleLoved,
                    Discover.similarTo(lovedSeed, pool, ROW).filter { it.id !in user.ratings && it.id !in user.lastWatched }))
            }
            add(TvRow("new", titleNew, index.newSince(now, 7).filter(ok).take(ROW)))
            if (kind == null && !kids) {
                Labels.kinds.forEach { k -> add(TvRow("kind-$k", sectionTitles.getValue(k), Discover.featured(index.ofKind(k).filter { !it.isFragment }, now, ROW))) }
            }
            if (kind == Series.KIND_CARTOON || kids) {
                add(TvRow("classics", titleClassics, pool.filter { it.kind == Series.KIND_CARTOON && !it.isEnglish }
                    .sortedWith(compareByDescending<Series> { it.poster != null }.thenByDescending { it.episodeCount }).take(ROW)))
                add(TvRow("english", titleEnglish, pool.filter { it.kind == Series.KIND_CARTOON && it.isEnglish }
                    .sortedWith(compareByDescending<Series> { it.views }.thenByDescending { it.episodeCount }).take(ROW)))
            }
            if (!kids && season != null && seasonTitle != null) {
                val list = app.mosalsalat.core.RamadanGuide.seasonSeries(index, season).filter(ok)
                val shown = if (season.phase(today) == app.mosalsalat.core.RamadanSeason.Phase.DURING)
                    app.mosalsalat.core.RamadanGuide.tonight(list, now, user.followed()).map { it.first }.ifEmpty { list } else list
                add(TvRow("ramadan", seasonTitle, shown.take(ROW)))
            } else if (!kids) {
                pool.mapNotNull { it.ramadan }.maxOrNull()?.let { y ->
                    add(TvRow("ramadan", "$ramadanTitle $y", poster(index.browse(Filter(ramadan = y, kind = kind)))))
                }
            }
            if (kind != Series.KIND_CARTOON && !kids) {
                homeCountries.forEach { c ->
                    add(TvRow("country-$c", countryTitles.getValue(c),
                        poster(index.sort(index.browse(Filter(countries = setOf(c), kind = kind)), SortOrder.RECENT))))
                }
            }
            if (!kids && (kind == null || kind == Series.KIND_SERIES)) {
                Discover.worldRows(index, Series.KIND_SERIES, ROW, disliked).forEach { (c, list) ->
                    worldTitles[c]?.let { add(TvRow("world-$c", it, list)) }
                }
            }
            add(TvRow("top", titleTop, Discover.topRated(pool, ROW)))
            genreKeys.forEach { g ->
                add(TvRow("genre-$g", genreTitles.getValue(g), poster(index.browse(Filter(genres = setOf(g), kind = kind)))))
            }
            if (!kids && (kind == null || kind == Series.KIND_SERIES)) {
                Discover.moods(pool.filter { it.kind == Series.KIND_SERIES }, ROW).forEach { (m, list) ->
                    add(TvRow("mood-$m", moodTitles.getValue(m), list))
                }
            }
        }.filter { it.items.size >= 3 || (it.key == "almost" && it.items.size >= 2) }
            // Settings > Arrange Home: hidden parts out, the rest in the chosen order (rows of a part keep theirs).
            .filter { app.mosalsalat.ui.home.HomeSections.ofTvRow(it.key) !in hidden }
            .sortedBy { order.indexOf(app.mosalsalat.ui.home.HomeSections.ofTvRow(it.key)).let { i -> if (i < 0) Int.MAX_VALUE else i } }
    }
}

/**
 * Muted preview: when [series] stays focused for 2 seconds, the shared TV player plays its
 * first episode (from a minute in, past the opening titles) without sound behind Home.
 * Off when the TV uses the YouTube app, or in Settings.
 */
@Composable
private fun TvPreview(series: Series?) {
    val container = LocalContainer.current
    val chrome = LocalTvChrome.current
    val host = LocalTvPlayerHost.current
    LaunchedEffect(series?.id) {
        val player = host?.player
        if (chrome.preview != null) {
            chrome.preview = null
            player?.pause()
        }
        if (series == null || player == null || !container.settings.tvPreviews || container.settings.tvUseYouTubeApp) return@LaunchedEffect
        delay(2_000)
        val ep = series.allEpisodes.firstOrNull()?.episode ?: return@LaunchedEffect
        if (!ep.embeddable) return@LaunchedEffect
        player.mute()
        player.loadVideo(ep.v, if (ep.d > 180) 60f else 0f)
        chrome.preview = ep.v
    }
    DisposableEffect(Unit) {
        onDispose {
            if (chrome.preview != null) {
                chrome.preview = null
                host?.player?.pause()
            }
        }
    }
}

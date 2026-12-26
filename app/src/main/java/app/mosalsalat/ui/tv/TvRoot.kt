package app.mosalsalat.ui.tv

import app.mosalsalat.ui.components.CurtainHost
import app.mosalsalat.ui.components.Curtain
import androidx.compose.ui.draw.drawBehind
import app.mosalsalat.ui.theme.Corners
import androidx.compose.material.icons.filled.Favorite
import app.mosalsalat.ui.player.WebViewInfo
import app.mosalsalat.util.YouTubeLinks
import app.mosalsalat.ui.dedication.DedicationContent
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.DisposableEffect
import app.mosalsalat.ui.theme.titleLettering
import app.mosalsalat.ui.components.arabesque
import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.Series
import app.mosalsalat.data.Profile
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow

/** True on Android TV / Google TV devices. */
fun isTelevision(context: Context): Boolean {
    val ui = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    return ui?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}

/** A plain name for freeze reports (class names are shortened in release builds). */
private fun TvDest.label(): String = when (this) {
    is TvDest.Section -> "home" + (kind?.let { " ($it)" } ?: "")
    TvDest.Search -> "search"
    TvDest.MyList -> "my list"
    TvDest.Settings -> "settings"
    TvDest.Profiles -> "profiles"
    TvDest.Dedication -> "dedication"
    TvDest.Licenses -> "licences"
    TvDest.Ramadan -> "ramadan"
    TvDest.Schedule -> "schedule"
    TvDest.Moments -> "moments"
    is TvDest.Detail -> "series $id"
    is TvDest.Person -> "person"
    is TvDest.Play -> "player $videoId"
}

/** Screens of the TV interface. */
sealed interface TvDest {
    data class Section(val kind: String?) : TvDest
    data object Search : TvDest
    data object MyList : TvDest
    data object Settings : TvDest
    data object Profiles : TvDest
    data object Dedication : TvDest
    data object Licenses : TvDest
    data object Ramadan : TvDest
    data object Schedule : TvDest
    data object Moments : TvDest
    data class Detail(val id: String) : TvDest
    data class Person(val name: String) : TvDest
    /** [at]: the second to start at (a saved scene), else where the viewer left off. */
    data class Play(val seriesId: String, val videoId: String, val at: Int? = null) : TvDest
}

/**
 * Simple back stack for the TV screens, plus what each screen remembers. The stack is
 * kept when Android rebuilds the screen (e.g. after changing the language in Settings),
 * so the viewer stays where they were instead of starting again on Home.
 */
class TvNav(start: List<TvDest>) {
    constructor(start: TvDest) : this(listOf(start))
    val stack = mutableStateListOf<TvDest>().apply { addAll(start.ifEmpty { listOf(TvDest.Section(null)) }) }
    val current: TvDest get() = stack.last()
    private val memories = mutableMapOf<TvDest, TvScreenMemory>()
    fun memoryFor(dest: TvDest): TvScreenMemory = memories.getOrPut(dest) { TvScreenMemory() }
    fun forgetAll() = memories.clear()
    fun go(dest: TvDest) {
        stack.add(dest)
        if (dest is TvDest.Play) Curtain.raise(dest.seriesId, dest.videoId)
        log("go")
    }
    fun top(dest: TvDest) { stack.clear(); stack.add(dest); log("top") }
    /**
     * Plays an episode with its series page underneath, so Back from the player lands on
     * the series, on that episode (from "Continue watching", the phone, the TV home row).
     */
    fun playInSeries(series: Series?, seriesId: String, videoId: String) {
        val detail = TvDest.Detail(seriesId)
        series?.find(videoId)?.let { ref ->
            val seasonIdx = series.seasons.indexOf(ref.season).coerceAtLeast(0)
            memoryFor(detail).apply {
                season = seasonIdx
                onFocused("episodes-$seasonIdx", videoId, ref.indexInSeason)
            }
        }
        go(detail)
        go(TvDest.Play(seriesId, videoId))
    }

    /** The player moves on to another series (a play queue): replaces the player screen. */
    fun replaceTop(dest: TvDest) {
        if (stack.isNotEmpty()) stack[stack.lastIndex] = dest else stack.add(dest)
        log("replace")
    }

    fun back(): Boolean = (if (stack.size > 1) { stack.removeAt(stack.lastIndex); true } else false).also { log("back") }
    private fun log(what: String) = android.util.Log.i("TvFocus", "nav $what: ${stack.joinToString(" > ")}")

    companion object {
        private fun encode(d: TvDest): String = when (d) {
            is TvDest.Section -> "section:" + (d.kind ?: "")
            TvDest.Search -> "search"
            TvDest.MyList -> "mylist"
            TvDest.Settings -> "settings"
            TvDest.Profiles -> "profiles"
            TvDest.Dedication -> "dedication"
            TvDest.Licenses -> "licenses"
            TvDest.Ramadan -> "ramadan"
            TvDest.Schedule -> "schedule"
            TvDest.Moments -> "moments"
            is TvDest.Detail -> "detail:" + d.id
            is TvDest.Person -> "person:" + d.name
            is TvDest.Play -> "play:" + d.seriesId + ":" + d.videoId + (d.at?.let { ":$it" } ?: "")
        }

        private fun decode(s: String): TvDest? {
            val rest = s.substringAfter(':', "")
            return when (s.substringBefore(':')) {
                "section" -> TvDest.Section(rest.ifEmpty { null })
                "search" -> TvDest.Search
                "mylist" -> TvDest.MyList
                "settings" -> TvDest.Settings
                "profiles" -> TvDest.Profiles
                "dedication" -> TvDest.Dedication
                "licenses" -> TvDest.Licenses
                "ramadan" -> TvDest.Ramadan
                "schedule" -> TvDest.Schedule
                "moments" -> TvDest.Moments
                "detail" -> TvDest.Detail(rest)
                "person" -> TvDest.Person(rest)
                "play" -> rest.split(':').takeIf { it.size >= 2 }?.let { TvDest.Play(it[0], it[1], it.getOrNull(2)?.toIntOrNull()) }
                else -> null
            }
        }

        val Saver = listSaver<TvNav, String>(
            save = { nav -> nav.stack.map(::encode) },
            restore = { saved ->
                android.util.Log.i("TvFocus", "nav restored: ${saved.joinToString(" > ")}")
                TvNav(saved.mapNotNull(::decode))
            },
        )
    }
}

private data class RailItem(val dest: TvDest, val label: Int, val icon: ImageVector, val forKids: Boolean)

private val railItems = listOf(
    RailItem(TvDest.Search, R.string.nav_search, Icons.Filled.Search, true),
    RailItem(TvDest.Section(null), R.string.nav_home, Icons.Filled.Home, true),
    RailItem(TvDest.Section(Series.KIND_SERIES), R.string.tab_series, Icons.Filled.Movie, false),
    RailItem(TvDest.Section(Series.KIND_SHOW), R.string.tab_shows, Icons.Filled.LiveTv, false),
    RailItem(TvDest.Section(Series.KIND_CARTOON), R.string.tab_cartoons, Icons.Filled.ChildCare, true),
    RailItem(TvDest.MyList, R.string.nav_mylist, Icons.Filled.Bookmarks, true),
    RailItem(TvDest.Settings, R.string.settings, Icons.Filled.Settings, true),
)

/** Larger type for viewing from the sofa. */
@Composable
private fun tvTypography(base: Typography): Typography {
    fun TextStyle.up(f: Float) = copy(
        fontSize = if (fontSize.isSpecified) fontSize * f else fontSize,
        lineHeight = if (lineHeight.isSpecified) lineHeight * f else lineHeight,
    )
    return base.copy(
        titleLarge = base.titleLarge.up(1.12f),
        titleMedium = base.titleMedium.up(1.15f),
        titleSmall = base.titleSmall.up(1.15f),
        bodyLarge = base.bodyLarge.up(1.15f),
        bodyMedium = base.bodyMedium.up(1.15f),
        bodySmall = base.bodySmall.up(1.15f),
        labelLarge = base.labelLarge.up(1.15f),
        labelMedium = base.labelMedium.up(1.15f),
    )
}

/** The whole TV app: a side menu (top-level screens) and full-screen detail / player. */
@Composable
fun TvRoot(
    openPlay: Pair<String, String>? = null,
    openSeries: String? = null,
    openSearch: String? = null,
    openPerson: String? = null,
    openMyList: Boolean = false,
    onDeepLinkHandled: () -> Unit = {},
) {
    val container = LocalContainer.current
    val profiles by container.profiles.profiles.collectAsStateWithLifecycle()
    val profile by container.profiles.current.collectAsStateWithLifecycle()
    val nav = rememberSaveable(saver = TvNav.Saver) {
        TvNav(if (container.profiles.profiles.value.size > 1) TvDest.Profiles else TvDest.Section(null))
    }
    val chrome = remember { TvChrome() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    // One player for the whole app, warmed up now so episodes start quickly.
    // Old TVs: if the WebView is too old for YouTube's player, use the YouTube app (once, by default).
    remember {
        val s = container.settings
        if (!s.webViewChecked) {
            s.webViewChecked = true
            if (WebViewInfo.isOld(context) && YouTubeLinks.hasApp(context)) s.tvUseYouTubeApp = true
        }
        true
    }
    // Made again when quality or subtitles change in Settings (they are fixed when the player starts).
    val playerConfig by container.settings.playerConfig.collectAsStateWithLifecycle()
    var splash by rememberSaveable { mutableStateOf(true) }
    val current = nav.current
    // The player is a whole web browser (100+ MB on some TVs). When Android runs short of
    // memory and no episode is playing, it is let go, and made again when one is opened or
    // the app comes back to the front.
    var playerDropped by remember { mutableStateOf(false) }
    val inPlayer by rememberUpdatedState(current is TvDest.Play)
    DisposableEffect(context) {
        val callbacks = object : android.content.ComponentCallbacks2 {
            @Suppress("DEPRECATION")   // RUNNING_CRITICAL still arrives before Android 14
            override fun onTrimMemory(level: Int) {
                val background = level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
                val critical = level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
                if ((background || critical) && !inPlayer) {
                    chrome.preview = null
                    playerDropped = true
                }
            }
            override fun onConfigurationChanged(newConfig: Configuration) {}
            @Deprecated("Deprecated in Java") override fun onLowMemory() {
                if (!inPlayer) { chrome.preview = null; playerDropped = true }
            }
        }
        context.applicationContext.registerComponentCallbacks(callbacks)
        onDispose { context.applicationContext.unregisterComponentCallbacks(callbacks) }
    }
    LaunchedEffect(current) { if (current is TvDest.Play) playerDropped = false }
    DisposableEffect(lifecycleOwner) {
        val o = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_START) playerDropped = false
        }
        lifecycleOwner.lifecycle.addObserver(o)
        onDispose { lifecycleOwner.lifecycle.removeObserver(o) }
    }
    // The web engine it runs in is loaded in the background first (reading it from storage froze
    // slow TVs at start), and the player is made at a quiet moment.
    var madeHost by remember { mutableStateOf<TvPlayerHost?>(null) }
    LaunchedEffect(playerConfig, playerDropped) {
        madeHost = null
        if (playerDropped) return@LaunchedEffect
        // Light mode (slow TVs) has no previews on Home, so nothing needs the player there: it is
        // made when a series or episode opens, and Home starts without it.
        if (container.settings.tvLight) snapshotFlow { nav.current }.first { it is TvDest.Detail || it is TvDest.Play }
        app.mosalsalat.ui.player.WebEngine.shared.load()
        withTimeoutOrNull(3_000) { app.mosalsalat.ui.player.awaitMainThreadIdle() }
        // (Said outright: a web view may only be made on the main thread.)
        withContext(Dispatchers.Main.immediate) { madeHost = TvPlayerHost(context, container.settings) }
    }
    val host = madeHost
    DisposableEffect(lifecycleOwner, host) {
        if (host == null) return@DisposableEffect onDispose {}
        lifecycleOwner.lifecycle.addObserver(host.view)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(host.view)
            host.view.release()
        }
    }

    // "Play on TV" from the phone: open the episode it asked for.
    LaunchedEffect(Unit) {
        app.mosalsalat.data.TvRemote.play.collect { req ->
            app.mosalsalat.data.TvRemote.playHandled()
            val series = container.catalog.state.value.index?.byId?.get(req.series)
            if (series != null && !container.profiles.current.value.sees(series)) return@collect
            nav.top(TvDest.Section(null))
            nav.playInSeries(series, req.series, req.video)
        }
    }

    // A search typed on the phone's remote.
    LaunchedEffect(Unit) {
        app.mosalsalat.data.TvRemote.searches.collect { text ->
            app.mosalsalat.data.TvRemote.searchHandled()
            nav.memoryFor(TvDest.Search).text = text
            if (nav.current != TvDest.Search) nav.top(TvDest.Search)
        }
    }

    // Opened from the home screen's "Continue watching" row: go straight to the episode.
    LaunchedEffect(openPlay) {
        val (sid, vid) = openPlay ?: return@LaunchedEffect
        onDeepLinkHandled()
        val series = container.catalog.state.value.index?.byId?.get(sid)
        if (series != null && !container.profiles.current.value.sees(series)) return@LaunchedEffect
        nav.top(TvDest.Section(null))
        nav.playInSeries(series, sid, vid)
    }

    // From the Google TV home row or the TV's own search: open that series (or Search).
    LaunchedEffect(openSeries, openSearch, openPerson, openMyList) {
        if (openSeries == null && openSearch == null && openPerson == null && !openMyList) return@LaunchedEffect
        onDeepLinkHandled()
        if (openMyList) {
            nav.top(TvDest.MyList)
            return@LaunchedEffect
        }
        if (openPerson != null) {
            nav.top(TvDest.Section(null))
            nav.go(TvDest.Person(openPerson))
            return@LaunchedEffect
        }
        if (openSearch != null) {
            if (openSearch.isNotBlank()) nav.memoryFor(TvDest.Search).text = openSearch
            nav.top(TvDest.Search)
            return@LaunchedEffect
        }
        val sid = openSeries ?: return@LaunchedEffect
        val series = container.catalog.state.value.index?.byId?.get(sid)
        if (series != null && !container.profiles.current.value.sees(series)) return@LaunchedEffect
        nav.top(TvDest.Section(null))
        nav.go(TvDest.Detail(sid))
    }

    // The Mosalsalat row on the Google TV home screen (new episodes from My List, Top 10).
    LaunchedEffect(Unit) {
        container.catalog.state.map { it.index }.filterNotNull().distinctUntilChanged().collect { idx ->
            withContext(Dispatchers.IO) {
                app.mosalsalat.data.HomeChannel.update(
                    context.applicationContext, idx, container.userData.data.value, container.profiles.current.value.kids,
                )
            }
        }
    }

    // After a crash: offer the report as a QR code for the phone.
    TvCrashReportDialog()
    TvUpdateDialog()

    // The dedication opens by itself the first time.
    LaunchedEffect(Unit) {
        if (!container.settings.dedicationShown) {
            container.settings.dedicationShown = true
            nav.go(TvDest.Dedication)
        }
    }
        // Switching profile starts fresh on Home.
    LaunchedEffect(profile.id) { nav.forgetAll() }

    MaterialTheme(colorScheme = MaterialTheme.colorScheme, typography = tvTypography(MaterialTheme.typography), shapes = MaterialTheme.shapes) {
        CompositionLocalProvider(
            LocalTvChrome provides chrome,
            LocalKids provides profile.kids,
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
            LocalTvPlayerHost provides host,
        ) {
            val topLevel = current is TvDest.Section || current is TvDest.Search || current is TvDest.MyList || current is TvDest.Settings
            // Back on the menu: go Home (from Home, Back leaves the app).
            BackHandler(enabled = nav.stack.size == 1 && topLevel && chrome.railHasFocus && current != TvDest.Section(null)) {
                nav.top(TvDest.Section(null))
            }
            // Back inside a top-level screen (Home handles its own): go to the menu.
            BackHandler(enabled = nav.stack.size == 1 && topLevel && !chrome.railHasFocus && current !is TvDest.Section) {
                runCatching { chrome.railFocus.requestFocus() }
            }
            BackHandler(enabled = nav.stack.size > 1) { nav.back() }
            // Back on the menu of Home leaves the app, but only when pressed twice, so a
            // press too many while going back through the rows doesn't close it.
            var backAt by remember { mutableLongStateOf(0L) }
            BackHandler(enabled = nav.stack.size == 1 && current == TvDest.Section(null) && chrome.railHasFocus) {
                val now = System.currentTimeMillis()
                if (now - backAt < 2_500) {
                    (context as? android.app.Activity)?.finish()
                } else {
                    backAt = now
                    android.widget.Toast.makeText(context, R.string.back_again_to_leave, android.widget.Toast.LENGTH_SHORT).show()
                }
            }

            // Holding Back, from any screen: straight to Home (letting go then does nothing more).
            var backHeld by remember { mutableStateOf(false) }
            // (Android 14+ also reports letting go as a Back of its own.)
            if (backHeld) BackHandler { backHeld = false }
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).onPreviewKeyEvent { e ->
                    if (e.key != Key.Back) return@onPreviewKeyEvent false
                    when {
                        e.type == KeyEventType.KeyDown && (e.nativeKeyEvent.isLongPress || e.nativeKeyEvent.repeatCount >= 1) -> {
                            if (!backHeld) {
                                backHeld = true
                                if (!(nav.stack.size == 1 && current == TvDest.Section(null))) nav.top(TvDest.Section(null))
                            }
                            true
                        }
                        e.type == KeyEventType.KeyUp && backHeld -> { backHeld = false; true }
                        else -> false
                    }
                },
            ) {
                // The video sits underneath everything; it only takes the screen while playing.
                val playing = current is TvDest.Play
                LaunchedEffect(playing) { if (!playing) host?.player?.pause() }
                SideEffect {
                    app.mosalsalat.util.CrashLog.screen = "TV " + current.label()
                    app.mosalsalat.util.CrashLog.video = when {
                        playing -> "playing"
                        chrome.preview != null -> "muted preview"
                        else -> "none"
                    }
                }
                if (host != null) key(host) {
                    AndroidView(
                        factory = {
                            (host.view.parent as? android.view.ViewGroup)?.removeView(host.view)
                            host.view
                        },
                        modifier = if (playing || chrome.preview != null) Modifier.fillMaxSize() else Modifier.size(1.dp),
                    )
                }
                if (topLevel) {
                    // The menu lies over the screen: opening it doesn't push (and redraw) the
                    // page, and the page is clipped so its zooming backdrop can't spill under it.
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().padding(start = RAIL_WIDTH).clipToBounds()) { Screen(nav, current) }
                        Rail(current, profile, profiles.size > 1, chrome, onSelect = { nav.top(it) })
                    }
                } else {
                    Screen(nav, current)
                }
                if (current !is TvDest.Play) {
                    app.mosalsalat.ui.components.OfflineBanner(Modifier.align(Alignment.BottomCenter))
                }
                chrome.quickMenu?.let { s -> TvQuickMenu(s, nav, onDismiss = { chrome.quickMenu = null }) }
                if (chrome.quickProfiles) TvQuickProfiles(nav, onDismiss = { chrome.quickProfiles = false })
                // First start: favourite countries and genres (people who already watch skip it).
                var setup by remember {
                    mutableStateOf(!container.settings.setupDone && container.userData.data.value.lastWatched.isEmpty())
                }
                if (setup && !splash && current == TvDest.Section(null)) TvFirstSetup(onDone = { setup = false })
                CurtainHost()
                if (splash) TvSplash(onDone = { splash = false })
            }
        }
    }
}

/** Each screen fades in briefly (and starts fresh: nothing carries over from the screen before). */
@Composable
private fun Screen(nav: TvNav, dest: TvDest) {
    key(dest) {
        val alpha = remember { Animatable(0f) }
        LaunchedEffect(Unit) { alpha.animateTo(1f, tween(140)) }
        Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value }) { ScreenContent(nav, dest) }
    }
}

@Composable
private fun ScreenContent(nav: TvNav, dest: TvDest) {
    when (dest) {
        is TvDest.Section -> TvHomeScreen(nav, dest.kind)
        TvDest.Search -> TvSearchScreen(nav)
        TvDest.MyList -> TvMyListScreen(nav)
        TvDest.Settings -> TvSettingsScreen(nav)
        TvDest.Profiles -> TvProfilesScreen(nav)
        TvDest.Dedication -> TvDedicationScreen(nav)
        TvDest.Licenses -> TvLicensesScreen()
        TvDest.Ramadan -> TvRamadanScreen(nav)
        TvDest.Schedule -> TvScheduleScreen(nav)
        TvDest.Moments -> TvMomentsScreen(nav)
        is TvDest.Detail -> TvSeriesScreen(nav, dest.id)
        is TvDest.Person -> TvPersonScreen(nav, dest.name)
        is TvDest.Play -> TvPlayerScreen(nav, dest.seriesId, dest.videoId, dest.at)
    }
}

/** Side menu: icons only, expanding with labels while it has focus. */
@Composable
internal fun Rail(current: TvDest, profile: Profile, showProfile: Boolean, chrome: TvChrome, onSelect: (TvDest) -> Unit) {
    val focusedItems = remember { mutableStateListOf<Int>() }
    val expanded = focusedItems.isNotEmpty()
    LaunchedEffect(expanded) { chrome.railHasFocus = expanded }
    val kids = LocalKids.current
    val items = railItems.filter { !kids || it.forKids }
    val width by animateDpAsState(if (expanded) RAIL_WIDTH_OPEN else RAIL_WIDTH, label = "rail")
    val railColor = MaterialTheme.colorScheme.surfaceContainer
    // Solid colours only: nothing behind the menu (art, a muted preview) shows through it.
    val selectedColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f).compositeOver(railColor)
    // Centred when it fits; scrolls (to the focused entry) when the screen is short or the text is big,
    // instead of squeezing the last entries until their icons disappear.
    Box(
        Modifier
            .fillMaxHeight()
            .width(width)
            .shadow(if (expanded) 24.dp else 0.dp)
            .drawBehind {
                // (Solid all the same: nothing shows through.)
                val lit = chrome.light?.value?.copy(alpha = 0.2f)?.compositeOver(railColor)
                if (lit == null) drawRect(railColor)
                else {
                    val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
                    drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(if (rtl) listOf(lit, railColor) else listOf(railColor, lit)))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(vertical = 16.dp, horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.padding(start = 10.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(40.dp))
            if (expanded) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 6.dp))
            }
        }
        val entries = buildList {
            if (showProfile) add(null)
            addAll(items)
        }
        entries.forEachIndexed { i, item ->
            val dest = item?.dest ?: TvDest.Profiles
            val selected = dest == current
            var focused by remember { mutableStateOf(false) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(if (selected || (current !in items.map { it.dest } && item?.dest == TvDest.Section(null))) Modifier.focusRequester(chrome.railFocus) else Modifier)
                    .onFocusChanged {
                        focused = it.isFocused
                        if (it.isFocused) { if (i !in focusedItems) focusedItems.add(i) } else focusedItems.remove(i)
                    }
                    .tvFocus(Corners.panel, scale = 1.03f, glow = false,
                        accentColor = MaterialTheme.colorScheme.onPrimary,
                        // Hold OK on the profile picture: switch profile right here.
                        onLongClick = if (item == null) ({ chrome.quickProfiles = true }) else null,
                        onClick = { onSelect(dest) })
                    .background(
                        when {
                            focused -> MaterialTheme.colorScheme.primary
                            selected -> selectedColor
                            else -> Color.Transparent
                        },
                        Corners.panel,
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val tint = if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                if (item == null) {
                    ProfileAvatar(profile, 28.dp)
                } else {
                    // Named for TalkBack (and tests) while the label beside it is hidden.
                    Icon(item.icon, if (expanded) null else stringResource(item.label), tint = tint, modifier = Modifier.size(26.dp))
                }
                if (expanded) {
                    Spacer(Modifier.width(14.dp))
                    Text(
                        if (item == null) profileName(profile) else stringResource(item.label),
                        color = tint, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    }
}

private val RAIL_WIDTH = 88.dp
private val RAIL_WIDTH_OPEN = 240.dp

/** Start-up animation: the TV in the icon switches on. */
@Composable
private fun TvSplash(onDone: () -> Unit) {
    val iconAlpha = remember { Animatable(0f) }
    val lineWidth = remember { Animatable(0f) }
    val open = remember { Animatable(0f) }
    val flash = remember { Animatable(0f) }
    val textAlpha = remember { Animatable(0f) }
    val all = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        iconAlpha.animateTo(1f, tween(300))
        lineWidth.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
        launch { flash.animateTo(1f, tween(120)); flash.animateTo(0f, tween(380)) }
        open.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
        textAlpha.animateTo(1f, tween(350))
        delay(500)
        all.animateTo(0f, tween(400))
        onDone()
    }
    Box(
        Modifier.fillMaxSize().alpha(all.value).background(Color(0xFF0B0B0F))
            .arabesque(MaterialTheme.colorScheme.primary, 0.06f * textAlpha.value, 64.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(220.dp).alpha(iconAlpha.value).scale(0.9f + 0.1f * open.value)) {
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize())
                // The screen area of the icon: dark until the "power on" line opens it.
                Box(Modifier.fillMaxSize().drawWithContent {
                    val l = size.width * 0.322f
                    val r = size.width * 0.678f
                    val t = size.height * 0.392f
                    val b = size.height * 0.645f
                    val cy = (t + b) / 2
                    val half = (b - t) / 2 * open.value
                    // Black covers above and below the opening.
                    drawRect(Color(0xFF141010), Offset(l, t), Size(r - l, (cy - half) - t))
                    drawRect(Color(0xFF141010), Offset(l, cy + half), Size(r - l, b - (cy + half)))
                    if (open.value < 1f) {
                        val w = (r - l) * lineWidth.value
                        drawRect(Color.White.copy(alpha = 1f - open.value), Offset((l + r) / 2 - w / 2, cy - 1.5f), Size(w, 3f))
                    }
                    drawRect(Color.White.copy(alpha = flash.value * 0.85f), Offset(l, t), Size(r - l, b - t))
                })
            }
            Text(stringResource(R.string.app_name), style = titleLettering(54f), color = Color(0xFFF3C76A),
                modifier = Modifier.alpha(textAlpha.value).padding(top = 4.dp))
        }
    }
}

@Composable
fun profileName(p: Profile): String = p.name.ifBlank { stringResource(R.string.tv_profile_main) }

@Composable
fun ProfileAvatar(p: Profile, size: Dp) {
    Box(
        Modifier.size(size).background(Color(Profile.COLORS[p.avatar.mod(Profile.COLORS.size)]), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(p.emoji, style = TextStyle(fontSize = (size.value * 0.55f).sp))
    }
}

/** Open-source licences and the TMDB credit, on TV. */
@Composable
private fun TvLicensesScreen() {
    Column(Modifier.fillMaxSize()) {
        Text(stringResource(R.string.licenses_title), style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = TvPadH, end = TvPadH, top = 32.dp))
        app.mosalsalat.ui.about.LicensesList(
            Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = TvPadH, vertical = 20.dp),
        )
    }
}

/** The dedication on TV: the words roll slowly; OK or Back closes it. */
@Composable
private fun TvDedicationScreen(nav: TvNav) {
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) {
        delay(200)
        runCatching { focus.requestFocus() }
    }
    Box(Modifier.fillMaxSize()) {
        DedicationContent(autoScroll = true)
        TvButton(
            stringResource(R.string.dedication_continue), Icons.Filled.Favorite, primary = true,
            onClick = { nav.back() },
            modifier = Modifier.align(Alignment.TopEnd).padding(TvPadH).focusRequester(focus),
        )
    }
}

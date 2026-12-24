@file:OptIn(ExperimentalSharedTransitionApi::class)

package app.mosalsalat.ui

import app.mosalsalat.ui.components.CurtainHost
import app.mosalsalat.ui.components.Curtain
import app.mosalsalat.ui.theme.Motion
import app.mosalsalat.ui.theme.Corners
import androidx.compose.animation.AnimatedContentTransitionScope
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import app.mosalsalat.ui.settings.RemoteScreen
import app.mosalsalat.ui.components.UpdateDialog
import app.mosalsalat.ui.components.CrashReportDialog
import app.mosalsalat.ui.player.LocalPhonePlayerHost
import app.mosalsalat.ui.player.PhonePlayerHost
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalContext
import app.mosalsalat.ui.about.LicensesScreen
import app.mosalsalat.ui.dedication.DedicationScreen
import app.mosalsalat.LocalContainer
import android.net.Uri
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.mosalsalat.R
import app.mosalsalat.data.continueWatching
import app.mosalsalat.core.Filter
import app.mosalsalat.ui.browse.BrowseScreen
import app.mosalsalat.ui.components.LocalNavScope
import app.mosalsalat.ui.components.LocalSharedScope
import app.mosalsalat.ui.detail.SeriesScreen
import app.mosalsalat.ui.home.HomeScreen
import app.mosalsalat.ui.mylist.MyListScreen
import app.mosalsalat.ui.person.PersonScreen
import app.mosalsalat.ui.player.PlayerScreen
import app.mosalsalat.ui.search.SearchScreen
import app.mosalsalat.ui.settings.SettingsScreen
import app.mosalsalat.ui.stats.StatsScreen

object Routes {
    const val HOME = "home"
    const val BROWSE = "browse"
    const val SEARCH = "search"
    const val MY_LIST = "mylist"
    const val SETTINGS = "settings"
    const val STATS = "stats"
    const val DEDICATION = "dedication"
    const val LICENSES = "licenses"
    const val REMOTE = "remote"
    const val RAMADAN = "ramadan"
    const val SCHEDULE = "schedule"
    const val YEAR = "year"
    const val LIST = "list/{id}"
    fun list(id: String) = "list/$id"
    const val SERIES = "series/{id}?k={k}"
    const val PERSON = "person/{name}"
    /** t: the second to start at (a saved scene), else where the viewer left off. */
    const val PLAYER = "player/{sid}/{vid}?t={t}"
    private const val BROWSE_PATTERN =
        "browse?country={country}&genre={genre}&ramadan={ramadan}&decade={decade}&channel={channel}&status={status}&person={person}&kind={kind}&lang={lang}&audio={audio}"

    val browsePattern get() = BROWSE_PATTERN
    val browseArgs = listOf("country", "genre", "ramadan", "decade", "channel", "status", "person", "kind", "lang", "audio")

    fun series(id: String, sharedKey: String? = null) =
        "series/$id" + (sharedKey?.let { "?k=" + Uri.encode(it) } ?: "")

    fun person(name: String) = "person/" + Uri.encode(name)
    fun player(seriesId: String, videoId: String, at: Int? = null) = "player/$seriesId/$videoId" + (at?.let { "?t=$it" } ?: "")

    fun browse(filter: Filter): String {
        val params = buildList {
            if (filter.countries.isNotEmpty()) add("country=" + Uri.encode(filter.countries.joinToString(",")))
            filter.genres.firstOrNull()?.let { add("genre=" + Uri.encode(it)) }
            filter.ramadan?.let { add("ramadan=$it") }
            filter.decade?.let { add("decade=$it") }
            filter.channelId?.let { add("channel=" + Uri.encode(it)) }
            filter.status?.let { add("status=$it") }
            filter.person?.let { add("person=" + Uri.encode(it)) }
            filter.kind?.let { add("kind=$it") }
            filter.lang?.let { add("lang=$it") }
            filter.audio?.let { add("audio=$it") }
        }
        return if (params.isEmpty()) BROWSE else "$BROWSE?" + params.joinToString("&")
    }
}

/** The bottom-bar tab whose first page is on screen was tapped again (route of that tab). */
object TabReselect {
    val events = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 1)
}

/** Scrolls a tab's first page back to the top when its tab is tapped again. */
@Composable
fun ScrollToTopOnReselect(route: String, scrollToTop: suspend () -> Unit) {
    val scroll by androidx.compose.runtime.rememberUpdatedState(scrollToTop)
    LaunchedEffect(route) { TabReselect.events.collect { if (it == route) scroll() } }
}

/** Callbacks screens use to move around. */
class Nav(private val controller: NavHostController, private val currentTab: () -> String = { Routes.HOME }) {
    /**
     * Opens [route] from the screen on top only once that screen is fully shown, so a quick
     * double tap (or a tap during the page animation) doesn't open the same page twice,
     * which then needed Back twice.
     */
    private fun go(route: String): Boolean {
        if (controller.currentBackStackEntry?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == false) return false
        controller.navigate(route)
        return true
    }

    fun openSeries(id: String, sharedKey: String? = null) { go(Routes.series(id, sharedKey)) }
    fun openPerson(name: String) { go(Routes.person(name)) }
    /** (The page changes at once, under the curtain.) */
    fun play(seriesId: String, videoId: String, at: Int? = null) {
        if (go(Routes.player(seriesId, videoId, at))) Curtain.raise(seriesId, videoId)
    }
    fun browse(filter: Filter) { go(Routes.browse(filter)) }
    fun settings() { go(Routes.SETTINGS) }
    fun stats() { go(Routes.STATS) }
    fun dedication() { go(Routes.DEDICATION) }
    fun licenses() { go(Routes.LICENSES) }
    fun remote() { go(Routes.REMOTE) }
    fun ramadan() { go(Routes.RAMADAN) }
    fun schedule() { go(Routes.SCHEDULE) }
    fun year() { go(Routes.YEAR) }
    fun openList(id: String) { go(Routes.list(id)) }
    fun back() { controller.popBackStack() }

    /** The player moves on to another series (a play queue): replaces the player page. */
    fun replacePlay(seriesId: String, videoId: String) = replace(Routes.player(seriesId, videoId))

    /** From the player's end card: Back doesn't return to the episode that has ended. */
    fun replaceWithSeries(id: String) = replace(Routes.series(id))

    private fun replace(route: String) {
        val current = controller.currentBackStackEntry?.destination?.id
        controller.navigate(route) {
            if (current != null) popUpTo(current) { inclusive = true }
        }
    }

    /** Links from outside the app (notifications, the TV, widgets): opened even during start-up. */
    fun openLink(route: String) = controller.navigate(route)

    /**
     * Bottom bar. Another tab: switch to it, where it was left. The tab already in use:
     * back to its first page (a series opened from Home -> Home again). Without this,
     * the saved tab state brought the same series straight back.
     */
    fun tab(route: String) {
        if (route == currentTab()) {
            val pattern = if (route == Routes.BROWSE) Routes.browsePattern else route
            val root = runCatching { controller.getBackStackEntry(pattern) }.getOrNull()
            if (root != null) {
                if (controller.currentBackStackEntry?.id != root.id) controller.popBackStack(root.destination.id, inclusive = false)
                else TabReselect.events.tryEmit(route)   // already there: back to the top of the page
                return
            }
        }
        controller.navigate(route) {
            popUpTo(controller.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
}

private data class Tab(val route: String, val label: Int, val icon: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, R.string.nav_home, Icons.Filled.Home),
    Tab(Routes.BROWSE, R.string.nav_browse, Icons.Filled.Explore),
    Tab(Routes.SEARCH, R.string.nav_search, Icons.Filled.Search),
    Tab(Routes.MY_LIST, R.string.nav_mylist, Icons.Filled.Bookmarks),
)

/** The status bar and bottom bar space around the pages (the app Scaffold's padding). */
private val LocalChromePadding = staticCompositionLocalOf { PaddingValues(0.dp) }

/**
 * Room the floating bottom bar takes over a page that is drawn under it: such pages add it
 * to the bottom padding of their lists, so the last row can scroll clear of the bar.
 */
val LocalBarSpace = compositionLocalOf { 0.dp }

/** How far the bottom bar has slid away while scrolling: 0 shown, 1 hidden. Read it only while drawing. */
val LocalBarHidden = staticCompositionLocalOf<State<Float>> { androidx.compose.runtime.mutableFloatStateOf(0f) }

/**
 * A destination whose content can take part in shared-element transitions.
 * [underTop]: drawn up to the top edge, under the status bar (Home's full-bleed banner).
 * [underBar]: drawn under the floating bottom bar (adds [LocalBarSpace] to its lists).
 * Each page keeps its own padding, so pages don't jump while one fades into another.
 */
private fun NavGraphBuilder.screen(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    underTop: Boolean = false,
    underBar: Boolean = false,
    content: @Composable (NavBackStackEntry) -> Unit,
) {
    composable(
        route,
        arguments = arguments,
        // Short: a page takes taps only once its animation is over (see Nav.go).
        enterTransition = { fadeIn(Motion.pageIn()) + scaleIn(Motion.pageIn(), initialScale = 0.97f) },
        exitTransition = { fadeOut(Motion.pageOut()) },
        popEnterTransition = { fadeIn(Motion.pageIn()) },
        // (Also what the back gesture previews, following the finger: the page shrinks and slides
        // towards the edge while the one under it shows.)
        popExitTransition = {
            fadeOut(Motion.pageOut()) + scaleOut(Motion.pageOut(), targetScale = 0.92f) +
                slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, Motion.pageOut()) { it / 12 }
        },
    ) { entry ->
        val navScope = this
        val chrome = LocalChromePadding.current
        val dir = LocalLayoutDirection.current
        Box(
            Modifier.fillMaxSize().padding(
                start = chrome.calculateStartPadding(dir),
                end = chrome.calculateEndPadding(dir),
                top = if (underTop) 0.dp else chrome.calculateTopPadding(),
                bottom = if (underBar) 0.dp else chrome.calculateBottomPadding(),
            ),
        ) {
            CompositionLocalProvider(
                LocalNavScope provides navScope,
                LocalBarSpace provides if (underBar) chrome.calculateBottomPadding() else 0.dp,
            ) { content(entry) }
        }
    }
}

/** A tab's icon (lit in the accent colour while it is the current one) with its name under it. */
@Composable
private fun TabFace(tab: Tab, selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .background(if (selected) colors.primary else Color.Transparent, Corners.panel)
            .padding(horizontal = 16.dp, vertical = 3.dp),
    ) {
        Icon(tab.icon, null, tint = if (selected) colors.onPrimary else colors.onSurfaceVariant,
            modifier = Modifier.size(22.dp))
    }
    Text(
        stringResource(tab.label),
        style = MaterialTheme.typography.labelMedium,
        color = if (selected) colors.primary else colors.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 2.dp, start = 2.dp, end = 2.dp),
    )
}

/**
 * The bottom bar: a rounded bar floating over the page, in the theme's colours, with the
 * current tab lit in the accent colour. It slides away (by [hidden], drawn only: nothing is
 * laid out again) while a page scrolls down and comes back when it scrolls up.
 */
@Composable
private fun FloatingBar(currentTab: String, hidden: State<Float>, onTab: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().graphicsLayer { translationY = hidden.value * size.height }) {
        app.mosalsalat.ui.components.OfflineBanner()
        Surface(
            shape = Corners.sheet,
            color = colors.surfaceContainerHigh,
            contentColor = colors.onSurface,
            shadowElevation = 4.dp,
            modifier = Modifier.navigationBarsPadding().padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 10.dp).fillMaxWidth(),
        ) {
            Row(Modifier.selectableGroup().padding(horizontal = 6.dp, vertical = 6.dp)) {
                tabs.forEach { tab ->
                    val selected = currentTab == tab.route
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(Corners.sheet)
                            .selectable(selected = selected, onClick = { onTab(tab.route) }, role = Role.Tab)
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        TabFace(tab, selected)
                    }
                }
            }
        }
    }
}

/**
 * Tablets, unfolded phones and phones lying down: the tabs in a menu down the side instead of a
 * bar at the bottom, so the page keeps its height. It stays while the page scrolls.
 */
@Composable
private fun SideMenu(currentTab: String, onTab: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainer, contentColor = colors.onSurface) {
        Column(
            Modifier
                .fillMaxHeight()
                .windowInsetsPadding(
                    WindowInsets.systemBars.union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Vertical + WindowInsetsSides.Start),
                )
                .width(SIDE_MENU_WIDTH)
                .verticalScroll(rememberScrollState())
                .selectableGroup()
                .padding(horizontal = 6.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            tabs.forEach { tab ->
                val selected = currentTab == tab.route
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(Corners.sheet)
                        .selectable(selected = selected, onClick = { onTab(tab.route) }, role = Role.Tab)
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) { TabFace(tab, selected) }
            }
        }
    }
}

val SIDE_MENU_WIDTH = 88.dp

/** From this width the tabs are in a menu at the side. */
const val SIDE_MENU_FROM_DP = 600

@Composable
fun AppRoot(
    openSeriesId: String?,
    openMyList: Boolean,
    openPlay: Pair<String, String>?,
    openSearch: Boolean = false,
    openContinue: Boolean = false,
    onDeepLinkHandled: () -> Unit,
) {
    val controller = rememberNavController()
    val backStack by controller.currentBackStackEntryAsState()
    val route = backStack?.destination?.route.orEmpty()
    SideEffect {
        app.mosalsalat.util.CrashLog.screen = "phone " + route.substringBefore('?').substringBefore('/').ifEmpty { "start" }
        app.mosalsalat.util.CrashLog.video = if (route.startsWith("player")) "playing" else "none"
    }
    // The tab the pages on screen belong to (stays lit while a series from it is open).
    var currentTab by rememberSaveable { mutableStateOf(Routes.HOME) }
    LaunchedEffect(route) { tabs.firstOrNull { it.route == route.substringBefore('?') }?.let { currentTab = it.route } }
    val nav = remember(controller) { Nav(controller) { currentTab } }
    val showBar = !route.startsWith("player") && route != Routes.DEDICATION
    // The bar slides away while a page scrolls down and back when it scrolls up (or another page opens).
    val barHidden = remember { mutableStateOf(false) }
    val barShift = remember { Animatable(0f) }
    LaunchedEffect(route) { barHidden.value = false }
    LaunchedEffect(Unit) {
        snapshotFlow { barHidden.value }.collectLatest { h -> barShift.animateTo(if (h) 1f else 0f, Motion.cloth()) }
    }
    val barScroll = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                when {
                    consumed.y < -4f -> barHidden.value = true
                    consumed.y > 4f || available.y > 4f -> barHidden.value = false
                }
                return Offset.Zero
            }
        }
    }
    val container = LocalContainer.current

    // One YouTube player for the app, started just after launch (not during it) and
    // made again when the subtitle setting changes.
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val playerConfig by container.settings.playerConfig.collectAsStateWithLifecycle()
    // Data saver (480p): taken into account when the player is (re)started, never in the middle of an episode.
    val saverMode by container.settings.dataSaver.collectAsStateWithLifecycle()
    val metered by container.connectivity.metered.collectAsStateWithLifecycle()
    var saveData by remember { mutableStateOf(container.dataSaverActive()) }
    LaunchedEffect(saverMode, metered, route) {
        if (!route.startsWith("player")) saveData = app.mosalsalat.data.DataSaver.active(saverMode, metered)
    }
    var playerHost by remember { mutableStateOf<PhonePlayerHost?>(null) }
    LaunchedEffect(playerConfig, saveData) {
        if (playerHost == null) {
            // Starting the player's web view takes a moment of the main thread: not while the
            // home screen is being scrolled, but when a series or player opens, or the app is idle.
            withTimeoutOrNull(6_000) {
                snapshotFlow { backStack?.destination?.route.orEmpty() }
                    .first { it.startsWith("series") || it.startsWith("player") }
            }
            awaitMainThreadIdle()
        }
        playerHost = PhonePlayerHost(context, container.settings, saveData)
    }
    DisposableEffect(lifecycleOwner, playerHost) {
        val host = playerHost
        host?.let { lifecycleOwner.lifecycle.addObserver(it.view) }
        onDispose {
            host?.let {
                lifecycleOwner.lifecycle.removeObserver(it.view)
                it.view.release()
            }
        }
    }

    // First start: favourite countries and genres, once the dedication has been seen
    // (people who already watch skip it).
    var setup by remember {
        mutableStateOf(!container.settings.setupDone && container.userData.data.value.lastWatched.isEmpty())
    }
    if (setup && route == Routes.HOME && container.settings.dedicationShown) {
        app.mosalsalat.ui.components.FirstSetupDialog(onDone = { setup = false })
    }

    // Not paired with a TV yet and exactly one on this Wi-Fi: offer to pair with it.
    app.mosalsalat.ui.settings.PairPrompt(enabled = route == Routes.HOME && !setup)

    // After a crash: offer to send the report.
    CrashReportDialog()
    // A new version on GitHub Releases: offer to install it.
    UpdateDialog()
    // "Add to a list" from a long-press menu or a series page.
    app.mosalsalat.ui.mylist.AddToListHost()

    // Navigating before the screens are set up crashes ("navigation graph has not been set"),
    // so deep links and the first-start dedication wait for the first screen to exist.
    // The dedication opens by itself the first time.
    LaunchedEffect(Unit) {
        controller.currentBackStackEntryFlow.first()
        if (!container.settings.dedicationShown && openPlay == null && openSeriesId == null) {
            container.settings.dedicationShown = true
            nav.openLink(Routes.DEDICATION)
        }
    }

    LaunchedEffect(openSeriesId, openMyList, openPlay, openSearch, openContinue) {
        if (openSeriesId == null && !openMyList && openPlay == null && !openSearch && !openContinue) return@LaunchedEffect
        controller.currentBackStackEntryFlow.first()
        when {
            openSearch -> { nav.tab(Routes.SEARCH); onDeepLinkHandled() }
            openContinue -> {
                // The catalog may still be loading at start: wait for it (briefly).
                // (and for the recently watched series' episodes, which arrive just after).
                val item = withTimeoutOrNull(10_000) {
                    container.catalog.state.first { st ->
                        st.index?.let { container.userData.data.value.continueWatching(it).isNotEmpty() } == true
                    }.index?.let { container.userData.data.value.continueWatching(it).firstOrNull() }
                }
                if (item != null) nav.openLink(Routes.player(item.series.id, item.ref.episode.v)) else nav.tab(Routes.MY_LIST)
                onDeepLinkHandled()
            }
            openPlay != null -> { nav.openLink(Routes.player(openPlay.first, openPlay.second)); onDeepLinkHandled() }
            openSeriesId != null -> { nav.openLink(Routes.series(openSeriesId, null)); onDeepLinkHandled() }
            openMyList -> { nav.tab(Routes.MY_LIST); onDeepLinkHandled() }
        }
    }

    // Wide screens: the tabs are down the side, and only the offline notice is at the bottom.
    val sideMenu = LocalConfiguration.current.screenWidthDp >= SIDE_MENU_FROM_DP
    val layoutDirection = LocalLayoutDirection.current
    CompositionLocalProvider(LocalPhonePlayerHost provides playerHost) {
    Row(Modifier.fillMaxSize()) {
    if (sideMenu && showBar) SideMenu(currentTab, onTab = { nav.tab(it) })
    Scaffold(
        modifier = Modifier.weight(1f),
        bottomBar = {
            if (showBar && sideMenu) {
                Column(Modifier.navigationBarsPadding()) { app.mosalsalat.ui.components.OfflineBanner() }
            } else if (showBar) {
                FloatingBar(currentTab, barShift.asState(), onTab = { nav.tab(it) })
            }
        },
    ) { inner ->
        // The menu already keeps clear of the system bars on its side.
        val padding = if (!sideMenu || !showBar) inner else PaddingValues(
            top = inner.calculateTopPadding(), bottom = inner.calculateBottomPadding(),
            end = inner.calculateEndPadding(layoutDirection),
        )
        SharedTransitionLayout {
            CompositionLocalProvider(
                LocalSharedScope provides this,
                LocalChromePadding provides padding,
                LocalBarHidden provides barShift.asState(),
            ) {
                NavHost(
                    navController = controller,
                    startDestination = Routes.HOME,
                    modifier = Modifier.consumeWindowInsets(padding).nestedScroll(barScroll),
                ) {
                    screen(Routes.HOME, underTop = true, underBar = true) { HomeScreen(nav) }
                    screen(
                        Routes.browsePattern,
                        arguments = Routes.browseArgs.map { name ->
                            navArgument(name) { type = NavType.StringType; nullable = true; defaultValue = null }
                        },
                        underBar = true,
                    ) { entry ->
                        val a = entry.arguments
                        val initial = Filter(
                            countries = a?.getString("country")?.split(',')?.filter { it.isNotBlank() }?.toSet().orEmpty(),
                            genres = setOfNotNull(a?.getString("genre")),
                            ramadan = a?.getString("ramadan")?.toIntOrNull(),
                            decade = a?.getString("decade")?.toIntOrNull(),
                            channelId = a?.getString("channel"),
                            status = a?.getString("status"),
                            person = a?.getString("person"),
                            kind = a?.getString("kind"),
                            lang = a?.getString("lang"),
                            audio = a?.getString("audio"),
                        )
                        BrowseScreen(nav, initial)
                    }
                    screen(Routes.SEARCH, underBar = true) { SearchScreen(nav) }
                    screen(Routes.MY_LIST) { MyListScreen(nav) }
                    screen(Routes.SETTINGS) { SettingsScreen(nav) }
                    screen(Routes.STATS) { StatsScreen(nav) }
                    screen(Routes.DEDICATION) { DedicationScreen(onBack = nav::back) }
                    screen(Routes.LICENSES) { LicensesScreen(onBack = nav::back) }
                    screen(Routes.REMOTE) { RemoteScreen(onBack = nav::back) }
                    screen(Routes.RAMADAN) { app.mosalsalat.ui.ramadan.RamadanScreen(nav) }
                    screen(Routes.SCHEDULE) { app.mosalsalat.ui.schedule.ScheduleScreen(nav) }
                    screen(Routes.YEAR) { app.mosalsalat.ui.stats.YearScreen(nav) }
                    screen(Routes.LIST, arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                        app.mosalsalat.ui.mylist.ListScreen(nav, entry.arguments?.getString("id").orEmpty())
                    }
                    screen(
                        Routes.SERIES,
                        arguments = listOf(
                            navArgument("id") { type = NavType.StringType },
                            navArgument("k") { type = NavType.StringType; nullable = true; defaultValue = null },
                        ),
                        underTop = true,
                        underBar = true,
                    ) { entry ->
                        SeriesScreen(nav, entry.arguments?.getString("id").orEmpty(), entry.arguments?.getString("k"))
                    }
                    screen(Routes.PERSON, arguments = listOf(navArgument("name") { type = NavType.StringType })) { entry ->
                        PersonScreen(nav, entry.arguments?.getString("name").orEmpty())
                    }
                    screen(
                        Routes.PLAYER,
                        arguments = listOf(
                            navArgument("sid") { type = NavType.StringType },
                            navArgument("vid") { type = NavType.StringType },
                            navArgument("t") { type = NavType.StringType; nullable = true; defaultValue = null },
                        ),
                    ) { entry ->
                        PlayerScreen(nav, entry.arguments?.getString("sid").orEmpty(), entry.arguments?.getString("vid").orEmpty(),
                            startAt = entry.arguments?.getString("t")?.toIntOrNull())
                    }
                }
            }
        }
    }
    }
    }
    CurtainHost()
}

/** Suspends until the main thread has nothing else to do (no input, drawing or messages pending). */
private suspend fun awaitMainThreadIdle() = suspendCancellableCoroutine { cont ->
    android.os.Looper.myQueue().addIdleHandler {
        if (cont.isActive) cont.resume(Unit)
        false
    }
}

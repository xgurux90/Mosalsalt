package app.mosalsalat.ui

import android.net.Uri
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.mosalsalat.R
import app.mosalsalat.core.Filter
import app.mosalsalat.ui.browse.BrowseScreen
import app.mosalsalat.ui.detail.SeriesScreen
import app.mosalsalat.ui.home.HomeScreen
import app.mosalsalat.ui.mylist.MyListScreen
import app.mosalsalat.ui.player.PlayerScreen
import app.mosalsalat.ui.search.SearchScreen
import app.mosalsalat.ui.settings.SettingsScreen

object Routes {
    const val HOME = "home"
    const val BROWSE = "browse"
    const val SEARCH = "search"
    const val MY_LIST = "mylist"
    const val SETTINGS = "settings"
    const val SERIES = "series/{id}"
    const val PLAYER = "player/{sid}/{vid}"
    private const val BROWSE_PATTERN =
        "browse?country={country}&genre={genre}&ramadan={ramadan}&decade={decade}&channel={channel}&status={status}&person={person}"

    val browsePattern get() = BROWSE_PATTERN
    val browseArgs = listOf("country", "genre", "ramadan", "decade", "channel", "status", "person")

    fun series(id: String) = "series/$id"
    fun player(seriesId: String, videoId: String) = "player/$seriesId/$videoId"

    fun browse(filter: Filter): String {
        val params = buildList {
            if (filter.countries.isNotEmpty()) add("country=" + Uri.encode(filter.countries.joinToString(",")))
            filter.genres.firstOrNull()?.let { add("genre=" + Uri.encode(it)) }
            filter.ramadan?.let { add("ramadan=$it") }
            filter.decade?.let { add("decade=$it") }
            filter.channelId?.let { add("channel=" + Uri.encode(it)) }
            filter.status?.let { add("status=$it") }
            filter.person?.let { add("person=" + Uri.encode(it)) }
        }
        return if (params.isEmpty()) BROWSE else "$BROWSE?" + params.joinToString("&")
    }
}

/** Callbacks screens use to move around. */
class Nav(private val controller: NavHostController) {
    fun openSeries(id: String) = controller.navigate(Routes.series(id))
    fun play(seriesId: String, videoId: String) = controller.navigate(Routes.player(seriesId, videoId))
    fun browse(filter: Filter) = controller.navigate(Routes.browse(filter))
    fun settings() = controller.navigate(Routes.SETTINGS)
    fun back() { controller.popBackStack() }
    fun replacePlayer(seriesId: String, videoId: String) {
        controller.navigate(Routes.player(seriesId, videoId)) {
            popUpTo(Routes.PLAYER) { inclusive = true }
        }
    }
    fun tab(route: String) = controller.navigate(route) {
        popUpTo(controller.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

private data class Tab(val route: String, val label: Int, val icon: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, R.string.nav_home, Icons.Filled.Home),
    Tab(Routes.BROWSE, R.string.nav_browse, Icons.Filled.Explore),
    Tab(Routes.SEARCH, R.string.nav_search, Icons.Filled.Search),
    Tab(Routes.MY_LIST, R.string.nav_mylist, Icons.Filled.Bookmarks),
)

@Composable
fun AppRoot(openSeriesId: String?, openMyList: Boolean, onDeepLinkHandled: () -> Unit) {
    val controller = rememberNavController()
    val nav = Nav(controller)
    val backStack by controller.currentBackStackEntryAsState()
    val route = backStack?.destination?.route.orEmpty()
    val showBar = !route.startsWith("player")

    LaunchedEffect(openSeriesId, openMyList) {
        when {
            openSeriesId != null -> { nav.openSeries(openSeriesId); onDeepLinkHandled() }
            openMyList -> { nav.tab(Routes.MY_LIST); onDeepLinkHandled() }
        }
    }

    Scaffold(
        bottomBar = {
            if (showBar) {
                NavigationBar {
                    tabs.forEach { tab ->
                        val selected = route.substringBefore('?') == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { if (tab.route == Routes.BROWSE) nav.tab(Routes.BROWSE) else nav.tab(tab.route) },
                            icon = { Icon(tab.icon, null) },
                            label = { Text(stringResource(tab.label)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = controller,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
        ) {
            composable(Routes.HOME) { HomeScreen(nav) }
            composable(
                Routes.browsePattern,
                arguments = Routes.browseArgs.map { name ->
                    navArgument(name) { type = NavType.StringType; nullable = true; defaultValue = null }
                },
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
                )
                BrowseScreen(nav, initial)
            }
            composable(Routes.SEARCH) { SearchScreen(nav) }
            composable(Routes.MY_LIST) { MyListScreen(nav) }
            composable(Routes.SETTINGS) { SettingsScreen(nav) }
            composable(Routes.SERIES, arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                SeriesScreen(nav, entry.arguments?.getString("id").orEmpty())
            }
            composable(
                Routes.PLAYER,
                arguments = listOf(
                    navArgument("sid") { type = NavType.StringType },
                    navArgument("vid") { type = NavType.StringType },
                ),
            ) { entry ->
                PlayerScreen(nav, entry.arguments?.getString("sid").orEmpty(), entry.arguments?.getString("vid").orEmpty())
            }
        }
    }
}

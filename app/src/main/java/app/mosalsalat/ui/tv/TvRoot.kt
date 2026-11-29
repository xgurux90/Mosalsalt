package app.mosalsalat.ui.tv

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.mosalsalat.R
import app.mosalsalat.core.Series

/** True on Android TV / Google TV devices. */
fun isTelevision(context: Context): Boolean {
    val ui = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    return ui?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}

/** Screens of the TV interface. */
sealed interface TvDest {
    data class Section(val kind: String?) : TvDest
    data object Search : TvDest
    data object MyList : TvDest
    data object Settings : TvDest
    data class Detail(val id: String) : TvDest
    data class Person(val name: String) : TvDest
    data class Play(val seriesId: String, val videoId: String) : TvDest
}

/** Simple back stack for the TV screens. */
class TvNav {
    val stack = mutableStateListOf<TvDest>(TvDest.Section(null))
    val current: TvDest get() = stack.last()
    fun go(dest: TvDest) { stack.add(dest) }
    fun top(dest: TvDest) { stack.clear(); stack.add(dest) }
    fun back(): Boolean = if (stack.size > 1) { stack.removeAt(stack.lastIndex); true } else false
    fun replaceTop(dest: TvDest) { stack[stack.lastIndex] = dest }
}

private data class RailItem(val dest: TvDest, val label: Int, val icon: ImageVector)

private val railItems = listOf(
    RailItem(TvDest.Search, R.string.nav_search, Icons.Filled.Search),
    RailItem(TvDest.Section(null), R.string.nav_home, Icons.Filled.Home),
    RailItem(TvDest.Section(Series.KIND_SERIES), R.string.tab_series, Icons.Filled.Movie),
    RailItem(TvDest.Section(Series.KIND_SHOW), R.string.tab_shows, Icons.Filled.LiveTv),
    RailItem(TvDest.Section(Series.KIND_CARTOON), R.string.tab_cartoons, Icons.Filled.ChildCare),
    RailItem(TvDest.MyList, R.string.nav_mylist, Icons.Filled.Bookmarks),
    RailItem(TvDest.Settings, R.string.settings, Icons.Filled.Settings),
)

/** The whole TV app: a left menu (top-level screens) and full-screen detail / player. */
@Composable
fun TvRoot() {
    val nav = remember { TvNav() }
    val current = nav.current
    BackHandler(enabled = nav.stack.size > 1) { nav.back() }

    val topLevel = current is TvDest.Section || current is TvDest.Search || current is TvDest.MyList || current is TvDest.Settings
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (topLevel) {
            Row(Modifier.fillMaxSize()) {
                Rail(current, onSelect = { nav.top(it) })
                Box(Modifier.weight(1f).fillMaxHeight()) { Screen(nav, current) }
            }
        } else {
            Screen(nav, current)
        }
    }
}

@Composable
private fun Screen(nav: TvNav, dest: TvDest) {
    when (dest) {
        is TvDest.Section -> TvHomeScreen(nav, dest.kind)
        TvDest.Search -> TvSearchScreen(nav)
        TvDest.MyList -> TvMyListScreen(nav)
        TvDest.Settings -> TvSettingsScreen()
        is TvDest.Detail -> TvSeriesScreen(nav, dest.id)
        is TvDest.Person -> TvPersonScreen(nav, dest.name)
        is TvDest.Play -> TvPlayerScreen(nav, dest.seriesId, dest.videoId)
    }
}

/** Left menu: icons only, expanding with labels while it has focus. */
@Composable
private fun Rail(current: TvDest, onSelect: (TvDest) -> Unit) {
    val focusedItems = remember { mutableStateListOf<Int>() }
    val expanded = focusedItems.isNotEmpty()
    Column(
        Modifier
            .fillMaxHeight()
            .animateContentSize()
            .width(if (expanded) 230.dp else 84.dp)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(vertical = 24.dp, horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Text(
            if (expanded) stringResource(R.string.app_name) else "م",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 14.dp, bottom = 24.dp),
        )
        railItems.forEachIndexed { i, item ->
            val selected = item.dest == current
            var focused by remember { mutableStateOf(false) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .onFocusChanged {
                        focused = it.isFocused
                        if (it.isFocused) { if (i !in focusedItems) focusedItems.add(i) } else focusedItems.remove(i)
                    }
                    .tvFocus(RoundedCornerShape(14.dp), scale = 1.03f, onClick = { onSelect(item.dest) })
                    .background(
                        when {
                            focused -> MaterialTheme.colorScheme.primary
                            selected -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surfaceContainer
                        },
                        RoundedCornerShape(14.dp),
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val tint = if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                Icon(item.icon, null, tint = tint, modifier = Modifier.size(24.dp))
                if (expanded) {
                    Spacer(Modifier.width(14.dp))
                    Text(stringResource(item.label), color = tint, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

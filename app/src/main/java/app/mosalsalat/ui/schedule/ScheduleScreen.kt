@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package app.mosalsalat.ui.schedule

import android.Manifest
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import app.mosalsalat.ui.components.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.CatalogIndex
import app.mosalsalat.core.Series
import app.mosalsalat.core.WeekSchedule
import app.mosalsalat.data.CatalogRefreshWorker
import app.mosalsalat.data.Notifications
import app.mosalsalat.data.UserData
import app.mosalsalat.data.followed
import app.mosalsalat.data.newEpisodes
import app.mosalsalat.ui.Nav
import app.mosalsalat.ui.components.PosterImage
import app.mosalsalat.ui.currentLocale
import app.mosalsalat.ui.plural
import app.mosalsalat.ui.ramadan.timeOfDay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.TimeZone

/** Whose episodes the schedule lists. */
enum class ScheduleShow(val label: Int) {
    MINE(R.string.schedule_mine), SERIES(R.string.schedule_series), SHOWS(R.string.schedule_shows);

    fun of(index: CatalogIndex, user: UserData): List<Series> {
        val airing = index.catalog.series.filter { it.airs != null }
        return when (this) {
            MINE -> user.followed().let { mine -> airing.filter { it.id in mine } }
            SERIES -> airing.filter { !it.isShow && it.id !in user.disliked }
            SHOWS -> airing.filter { it.isShow && it.id !in user.disliked }
        }
    }
}

/** The week from today in the phone's time zone. */
fun weekOf(series: List<Series>, nowSeconds: Long): List<WeekSchedule.Day> =
    WeekSchedule.week(series, nowSeconds, TimeZone.getDefault().getOffset(nowSeconds * 1000) / 1000)

/** "Today · Tuesday 22 December". [position]: 0 is today. */
@Composable
fun dayTitle(day: WeekSchedule.Day, position: Int): String {
    val locale = currentLocale()
    val date = remember(day.day, locale) {
        SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(day.day * 86_400_000L + 12 * 3_600_000L))
    }
    return when (position) {
        0 -> stringResource(R.string.schedule_today) + " · " + date
        1 -> stringResource(R.string.schedule_tomorrow) + " · " + date
        else -> date
    }
}

/** Which series have a new episode on each of the next seven days, and at about what time. */
@Composable
fun ScheduleScreen(nav: Nav) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val index = state.index
    var show by rememberSaveable { mutableStateOf(ScheduleShow.MINE) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.schedule_title), Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = nav::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        if (index == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        val now = remember(index) { System.currentTimeMillis() / 1000 }
        val mine = remember(index, user.myList, user.reminders, user.lastWatched, user.ratings) { ScheduleShow.MINE.of(index, user) }
        // Nothing of the viewer's own has a known day: the running series instead of an empty page.
        val instead = show == ScheduleShow.MINE && mine.isEmpty()
        val week = remember(index, show, mine, user.ratings) {
            weekOf(if (show == ScheduleShow.MINE && !instead) mine else (if (instead) ScheduleShow.SERIES else show).of(index, user), now)
        }
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScheduleShow.entries.forEach {
                    FilterChip(selected = show == it, onClick = { show = it }, label = { Text(stringResource(it.label)) })
                }
            }
            ScheduleList(week, now, user, note = instead, onOpen = { nav.openSeries(it.id) })
        }
    }
}

@Composable
internal fun ScheduleList(week: List<WeekSchedule.Day>, now: Long, user: UserData, note: Boolean, onOpen: (Series) -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val remind: (Series) -> Unit = { s ->
        val adding = s.id !in user.reminders
        container.userData.toggleReminder(s)
        container.catalog.state.value.index?.let { CatalogRefreshWorker.scheduleReminder(context, it, container.userData.data.value) }
        if (adding && Build.VERSION.SDK_INT >= 33 && !Notifications.canNotify(context)) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        if (note) item(key = "note") {
            Text(stringResource(R.string.schedule_none_mine), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        week.forEachIndexed { i, day ->
            stickyHeader(key = "day-${day.day}", contentType = "day") {
                Text(
                    dayTitle(day, i),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (i == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
                        .padding(horizontal = 16.dp, vertical = 10.dp).semantics { heading() },
                )
            }
            if (day.items.isEmpty()) {
                item(key = "none-${day.day}", contentType = "none") {
                    Text(stringResource(R.string.schedule_none_day), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                }
            } else {
                items(day.items, key = { "${day.day}-${it.first.id}" }, contentType = { "series" }) { (s, at) ->
                    ScheduleRow(s, at, now, user.newEpisodes(s), s.id in user.reminders, onOpen = { onOpen(s) }, onRemind = { remind(s) })
                }
            }
        }
        item(key = "about") {
            Text(stringResource(R.string.schedule_note), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
        }
    }
}

@Composable
private fun ScheduleRow(series: Series, at: Long, now: Long, fresh: Int, reminding: Boolean, onOpen: () -> Unit, onRemind: () -> Unit) {
    val out = WeekSchedule.isOut(series, at, now)
    val time = remember(at) { timeOfDay(at) }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(time, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 2,
            color = if (out) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
            modifier = Modifier.width(64.dp))
        PosterImage(series, Modifier.width(48.dp), showBadges = false)
        Column(Modifier.weight(1f)) {
            Text(series.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            val state = when {
                out -> stringResource(R.string.schedule_out)
                fresh > 0 -> plural(R.plurals.new_episodes_badge, fresh, fresh)
                else -> null
            }
            if (state != null) {
                Text(state, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
        IconButton(onClick = onRemind) {
            if (reminding) {
                Icon(Icons.Filled.NotificationsActive, stringResource(R.string.schedule_remind_on, series.title),
                    tint = MaterialTheme.colorScheme.primary)
            } else {
                Icon(Icons.Outlined.Notifications, stringResource(R.string.schedule_remind_off, series.title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

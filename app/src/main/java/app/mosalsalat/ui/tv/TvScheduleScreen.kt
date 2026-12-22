package app.mosalsalat.ui.tv

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.WeekSchedule
import app.mosalsalat.data.CurrentProfile
import app.mosalsalat.ui.components.LoadEpisodes
import app.mosalsalat.ui.components.episodeLabel
import app.mosalsalat.ui.mylist.localClock
import app.mosalsalat.ui.mylist.momentsIn
import app.mosalsalat.ui.ramadan.timeOfDay
import app.mosalsalat.ui.schedule.ScheduleShow
import app.mosalsalat.ui.schedule.dayTitle
import app.mosalsalat.ui.schedule.weekOf
import app.mosalsalat.util.YouTubeLinks

/** The week's episodes on the TV: one row per day, each poster with its time or "Out now". */
@Composable
fun TvScheduleScreen(nav: TvNav) {
    val container = LocalContainer.current
    val kids = LocalKids.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val index = state.index ?: return
    val memory = nav.memoryFor(TvDest.Schedule)
    val now = remember(index) { System.currentTimeMillis() / 1000 }
    var chosen by rememberSaveable { mutableStateOf<ScheduleShow?>(null) }
    // The viewer's own series, unless none of them has a known day.
    val show = chosen ?: remember(index) { if (ScheduleShow.MINE.of(index, user).isEmpty()) ScheduleShow.SERIES else ScheduleShow.MINE }
    val week = remember(index, show, kids, user.myList, user.reminders) {
        weekOf(show.of(index, user).filter { !kids || CurrentProfile.sees(it) }, now)
    }
    val outNow = stringResource(R.string.schedule_out)
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { memory.restoreFocus(first) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenTitle(stringResource(R.string.schedule_title))
        Row(Modifier.padding(start = TvPadH, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ScheduleShow.entries.forEach {
                TvButton(stringResource(it.label), null, primary = it == show, onClick = { chosen = it },
                    modifier = if (it == show) Modifier.focusRequester(first) else Modifier)
            }
        }
        if (week.all { it.items.isEmpty() }) {
            Text(stringResource(R.string.schedule_none_day), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = TvPadH))
        }
        week.forEachIndexed { i, day ->
            if (day.items.isNotEmpty()) {
                val labels = remember(day) {
                    day.items.associate { (s, at) -> s.id to if (WeekSchedule.isOut(s, at, now)) outNow else timeOfDay(at) }
                }
                TvSeriesRow(dayTitle(day, i), "day-${day.day}", day.items.map { it.first }, memory,
                    onFocus = {}, onOpen = { nav.go(TvDest.Detail(it.id)) }, badge = { labels[it.id] })
            }
        }
        Text(stringResource(R.string.schedule_note), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = TvPadH, vertical = 16.dp))
    }
}

/** The scenes saved while watching: OK plays from that second, holding OK removes one. */
@Composable
fun TvMomentsScreen(nav: TvNav) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val kids = LocalKids.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val index = state.index ?: return
    val memory = nav.memoryFor(TvDest.Moments)
    LoadEpisodes(user.savedMoments.map { it.seriesId })
    val moments = remember(index, user.moments, kids) { user.momentsIn(index).filter { !kids || CurrentProfile.sees(it.series) } }
    val removed = stringResource(R.string.moment_removed)
    val first = remember { FocusRequester() }
    LaunchedEffect(moments.isNotEmpty()) { memory.restoreFocus(first) }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle(stringResource(R.string.moments_title))
        if (moments.isEmpty()) {
            Text(stringResource(R.string.moments_tv_empty), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(TvPadH).focusRequester(first).tvFocusTrap())
            return@Column
        }
        TvRowFrame(stringResource(R.string.moments_tv_hint)) {
            LazyRow(
                state = memory.row("moments"),
                contentPadding = PaddingValues(horizontal = TvPadH, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                itemsIndexed(moments, key = { _, m -> m.moment.key }) { i, m ->
                    TvWideCard(
                        image = YouTubeLinks.thumbnail(m.moment.videoId, "hqdefault"),
                        title = m.series.title,
                        subtitle = localClock(m.moment.second) + " · " + episodeLabel(m.series, m.ref.season.n, m.ref.episode.n),
                        progress = 0f,
                        onClick = { nav.go(TvDest.Play(m.moment.seriesId, m.moment.videoId, m.moment.second)) },
                        onFocus = { if (it) memory.onFocused("moments", m.moment.key, i) },
                        onLongClick = {
                            container.userData.removeMoment(m.moment)
                            Toast.makeText(context, removed, Toast.LENGTH_SHORT).show()
                        },
                        modifier = memory.modifierFor("moments", m.moment.key, i)
                            .then(if (i == 0) Modifier.focusRequester(first) else Modifier),
                    )
                }
            }
        }
    }
}

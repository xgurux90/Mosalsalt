package app.mosalsalat.ui.tv

import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import app.mosalsalat.ui.theme.Corners
import app.mosalsalat.data.followed
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.ComingSeries
import app.mosalsalat.core.RamadanGuide
import app.mosalsalat.core.RamadanSeason
import app.mosalsalat.ui.components.flagOf
import app.mosalsalat.ui.components.rememberCached
import app.mosalsalat.ui.ramadan.localToday
import coil3.compose.AsyncImage

/**
 * The Ramadan page on the TV (as on the phone): countdown or day of Ramadan, today's
 * episodes, the season's series by country, and the series announced but not on YouTube
 * yet, each with "Remind me when it's here".
 */
@Composable
fun TvRamadanScreen(nav: TvNav) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val index = state.index ?: return
    val season = index.catalog.ramadan ?: return
    val memory = nav.memoryFor(TvDest.Ramadan)
    val today = remember { localToday() }
    val series = rememberCached("tv.ramadan", index, season.year) { RamadanGuide.seasonSeries(index, season) }
    val tonight = remember(series, user.myList, user.reminders) {
        if (season.phase(today) == RamadanSeason.Phase.DURING) RamadanGuide.tonight(series, System.currentTimeMillis() / 1000, user.followed())
        else emptyList()
    }
    val byCountry = remember(series) {
        series.groupBy { it.countries.firstOrNull() ?: "" }.filterKeys { it.isNotEmpty() }
            .filterValues { it.size >= 3 }.entries.sortedByDescending { it.value.size }
    }
    val coming = if (season.phase(today) != RamadanSeason.Phase.AFTER) season.coming else emptyList()
    var open by remember { mutableStateOf<ComingSeries?>(null) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { memory.restoreFocus(first) }
    val openSeries: (app.mosalsalat.core.Series) -> Unit = { nav.go(TvDest.Detail(it.id)) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        // The sky across the whole screen, fading into the page above the rows.
        val page = MaterialTheme.colorScheme.background
        Box(Modifier.fillMaxWidth().height(250.dp)) {
            app.mosalsalat.ui.ramadan.RamadanSky(season, today, Modifier.matchParentSize(), moon = 40.dp)
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(18.dp)
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(page.copy(alpha = 0f), page))))
            Column(Modifier.padding(start = TvPadH, end = 220.dp, top = TvPadV + 16.dp)) {
                Text(stringResource(R.string.ramadan_title, season.year), style = MaterialTheme.typography.titleLarge,
                    color = app.mosalsalat.ui.ramadan.MoonGold, modifier = Modifier.semantics { heading() })
                Text(app.mosalsalat.ui.ramadan.ramadanHeadline(season, today), style = MaterialTheme.typography.displaySmall,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = androidx.compose.ui.graphics.Color.White)
                if (season.phase(today) == RamadanSeason.Phase.BEFORE) {
                    Text(app.mosalsalat.ui.ramadan.ramadanStarts(season), style = MaterialTheme.typography.titleMedium,
                        color = androidx.compose.ui.graphics.Color(0xE6FFFFFF))
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        var firstUsed = false
        fun firstFocus(): FocusRequester? = if (firstUsed) null else first.also { firstUsed = true }
        if (tonight.isNotEmpty()) {
            val times = remember(tonight) { tonight.associate { it.first.id to it.second } }
            val outNow = stringResource(R.string.schedule_out)
            TvSeriesRow(stringResource(R.string.ramadan_tonight), "tonight", tonight.map { it.first }, memory,
                onFocus = {}, onOpen = openSeries, firstFocus = firstFocus(),
                badge = { s -> times[s.id]?.let { app.mosalsalat.ui.ramadan.timeOfDay(it) } ?: outNow })
        }
        if (series.isNotEmpty()) {
            TvSeriesRow(stringResource(R.string.ramadan_on_app, season.year), "season", series.take(40), memory,
                onFocus = {}, onOpen = openSeries, firstFocus = firstFocus())
        }
        if (coming.isNotEmpty()) {
            TvRowFrame(stringResource(R.string.ramadan_coming)) {
                val focus = firstFocus()
                LazyRow(
                    state = memory.row("coming"),
                    contentPadding = PaddingValues(horizontal = TvPadH, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    itemsIndexed(coming, key = { _, c -> c.tmdbId }) { i, c ->
                        TvComingCard(c, c.tmdbId in user.comingReminders, onClick = { open = c },
                            modifier = memory.modifierFor("coming", c.tmdbId.toString(), i)
                                .then(if (i == 0 && focus != null) Modifier.focusRequester(focus) else Modifier),
                            onFocus = { if (it) memory.onFocused("coming", c.tmdbId.toString(), i) })
                    }
                }
            }
        }
        if (byCountry.size > 1) {
            byCountry.forEach { (code, list) ->
                TvSeriesRow(flagOf(code) + "  " + app.mosalsalat.ui.countryLabel(code), "c-$code", list, memory,
                    onFocus = {}, onOpen = openSeries, firstFocus = firstFocus())
            }
        }
        if (series.isEmpty() && coming.isEmpty()) {
            Text(stringResource(R.string.ramadan_empty), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(TvPadH).focusRequester(first).tvFocusTrap())
        }
    }
    open?.let { TvComingDialog(it, onDismiss = { open = null }) }
}

/** An announced series: poster, title, flags, and a bell when its reminder is on. */
@Composable
private fun TvComingCard(item: ComingSeries, reminding: Boolean, onClick: () -> Unit, modifier: Modifier, onFocus: (Boolean) -> Unit) {
    Column(Modifier.width(150.dp)) {
        Box(
            modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .tvFocus(onFocus = onFocus, onClick = onClick)
                .semantics {
                    contentDescription = item.title + (if (reminding) ", 🔔" else "")
                },
        ) {
            AsyncImage(item.poster, null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(Corners.card)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh))
            if (reminding) {
                Icon(Icons.Filled.NotificationsActive, null, tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(26.dp))
            }
        }
        Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp))
        Text(item.countries.joinToString(" ") { flagOf(it) }, style = MaterialTheme.typography.bodySmall)
    }
}

/** About an announced series, with "Remind me when it's here" (as on the phone). */
@Composable
private fun TvComingDialog(item: ComingSeries, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val user by container.userData.data.collectAsStateWithLifecycle()
    val reminding = item.tmdbId in user.comingReminders
    val context = LocalContext.current
    val permission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, Corners.sheet).padding(28.dp)
                .widthIn(max = 640.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(item.title + "  " + item.countries.joinToString(" ") { flagOf(it) }, style = MaterialTheme.typography.titleLarge)
            item.overview?.let { Text(it, style = tvReading()) }
            Text(stringResource(R.string.ramadan_coming_note), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                TvButton(
                    stringResource(if (reminding) R.string.ramadan_reminding else R.string.ramadan_remind),
                    if (reminding) Icons.Filled.NotificationsActive else Icons.Filled.Notifications,
                    primary = !reminding,
                    onClick = {
                        if (!reminding && android.os.Build.VERSION.SDK_INT >= 33 &&
                            !app.mosalsalat.data.Notifications.canNotify(context)) {
                            permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                        container.userData.toggleComingReminder(item.tmdbId)
                    },
                    modifier = Modifier.focusRequester(focus),
                )
                TvButton(stringResource(R.string.close), null, onClick = onDismiss)
            }
        }
    }
}

@file:OptIn(ExperimentalMaterial3Api::class)

package app.mosalsalat.ui.ramadan

import app.mosalsalat.data.followed
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.ComingSeries
import app.mosalsalat.core.Filter
import app.mosalsalat.core.RamadanGuide
import app.mosalsalat.core.RamadanSeason
import app.mosalsalat.ui.Nav
import app.mosalsalat.ui.components.EmptyState
import app.mosalsalat.ui.components.SectionHeader
import app.mosalsalat.ui.components.SeriesRow
import app.mosalsalat.ui.components.flagOf
import app.mosalsalat.ui.components.rowPosterWidth
import coil3.compose.AsyncImage
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Today in the device's time zone, as days since 1970-01-01. */
fun localToday(): Long {
    val now = System.currentTimeMillis()
    return RamadanGuide.localDay(now, TimeZone.getDefault().getOffset(now))
}

/** "Ramadan 2027 in 61 days" / "Day 5 of Ramadan 2027" / "Ramadan 2027 is over". */
@Composable
fun ramadanHeadline(season: RamadanSeason, today: Long): String = when (season.phase(today)) {
    RamadanSeason.Phase.BEFORE -> season.daysUntil(today).let { pluralStringResource(R.plurals.ramadan_days_left, it, it, season.year) }
    RamadanSeason.Phase.DURING -> season.night(today).let {
        if (it == 1) stringResource(R.string.ramadan_first_day) else stringResource(R.string.ramadan_day, it, season.year)
    }
    RamadanSeason.Phase.AFTER -> stringResource(R.string.ramadan_over, season.year)
}

/** The first day as the phone writes dates ("Starts 8 Feb 2027"). */
@Composable
fun ramadanStarts(season: RamadanSeason): String {
    val date = Date(RamadanSeason.epochDay(season.start) * 86_400_000L + 12 * 3_600_000L)
    val format = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault())
    format.timeZone = TimeZone.getTimeZone("UTC")
    return stringResource(R.string.ramadan_starts, format.format(date))
}

/** A local time of day ("9:30 PM") for an epoch second. */
fun timeOfDay(epochSeconds: Long): String =
    DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date(epochSeconds * 1000))

/** Tonight's episodes: the viewer's own series first, each with its usual time or "Out now". */
@Composable
fun TonightRow(tonight: List<Pair<app.mosalsalat.core.Series, Long?>>, rowKey: String, onOpen: (app.mosalsalat.core.Series, String) -> Unit) {
    val times = remember(tonight) { tonight.associate { it.first.id to it.second } }
    SeriesRow(stringResource(R.string.ramadan_tonight), tonight.map { it.first }, rowKey, onOpen,
        badge = { s -> times[s.id]?.let { timeOfDay(it) } ?: stringResource(R.string.schedule_out) })
}

private val NightSky = Brush.linearGradient(listOf(Color(0xFF0E2A3A), Color(0xFF173F4E), Color(0xFF3A2A12)))

/** The countdown / "day N of Ramadan" card at the top of Home and of the Ramadan page. */
@Composable
fun RamadanBanner(season: RamadanSeason, today: Long, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(NightSky)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("☾", style = MaterialTheme.typography.displaySmall, color = Color(0xFFF3C969))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(ramadanHeadline(season, today), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold, color = Color.White)
                val sub = when (season.phase(today)) {
                    RamadanSeason.Phase.BEFORE -> listOfNotNull(
                        ramadanStarts(season),
                        season.coming.size.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.ramadan_announced, it, it) },
                    ).joinToString(" • ")
                    else -> null
                }
                if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = Color(0xCCFFFFFF))
                if (onClick != null) {
                    Text(stringResource(R.string.ramadan_open), style = MaterialTheme.typography.labelLarge,
                        color = Color(0xFFF3C969), modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

/** A series announced for Ramadan, not on YouTube yet: its poster (or title) and country. */
@Composable
fun ComingCard(item: ComingSeries, reminding: Boolean, onClick: () -> Unit, width: androidx.compose.ui.unit.Dp) {
    Column(Modifier.width(width).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (item.poster != null) {
                AsyncImage(item.poster, item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(item.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(8.dp))
            }
            if (reminding) {
                Surface(shape = RoundedCornerShape(50), color = Color(0xE6000000), modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)) {
                    Icon(Icons.Filled.NotificationsActive, null, tint = Color(0xFFF3C969), modifier = Modifier.padding(4.dp))
                }
            }
        }
        Text(item.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp))
        Text(item.countries.joinToString(" ") { flagOf(it) }, style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 2.dp))
    }
}

/** About an announced series, with "Remind me when it's here". */
@Composable
fun ComingDialog(item: ComingSeries, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val user by container.userData.data.collectAsStateWithLifecycle()
    val reminding = item.tmdbId in user.comingReminders
    val context = LocalContext.current
    val permission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { }
    val askPermission = {
        if (android.os.Build.VERSION.SDK_INT >= 33 && !app.mosalsalat.data.Notifications.canNotify(context)) {
            permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.title + "  " + item.countries.joinToString(" ") { flagOf(it) }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item.overview?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                Text(stringResource(R.string.ramadan_coming_note), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            if (reminding) {
                OutlinedButton(onClick = { container.userData.toggleComingReminder(item.tmdbId) }) {
                    Icon(Icons.Filled.NotificationsActive, null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.ramadan_reminding))
                }
            } else {
                Button(onClick = { askPermission(); container.userData.toggleComingReminder(item.tmdbId) }) {
                    Icon(Icons.Filled.Notifications, null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.ramadan_remind))
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

/** The Ramadan page: countdown or day of Ramadan, today's episodes, the season's series, announced ones. */
@Composable
fun RamadanScreen(nav: Nav) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val index = state.index
    val season = index?.catalog?.ramadan
    val today = remember { localToday() }
    var open by remember { mutableStateOf<ComingSeries?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { if (season != null) Text(stringResource(R.string.ramadan_title, season.year)) },
                navigationIcon = {
                    IconButton(onClick = nav::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        if (index == null || season == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (index == null) CircularProgressIndicator() else EmptyState(stringResource(R.string.ramadan_empty))
            }
            return@Scaffold
        }
        val series = remember(index, season) { RamadanGuide.seasonSeries(index, season) }
        val nowSeconds = remember { System.currentTimeMillis() / 1000 }
        val tonight = remember(series, user.myList, user.reminders) {
            if (season.phase(today) == RamadanSeason.Phase.DURING) RamadanGuide.tonight(series, nowSeconds, user.followed()) else emptyList()
        }
        val open2: (app.mosalsalat.core.Series, String) -> Unit = { s, key -> nav.openSeries(s.id, key) }
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "banner") { RamadanBanner(season, today, Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
            if (tonight.isNotEmpty()) {
                item(key = "tonight") {
                    TonightRow(tonight, "rtonight", open2)
                }
            }
            if (series.isNotEmpty()) {
                item(key = "season") {
                    SeriesRow(stringResource(R.string.ramadan_on_app, season.year), series.take(30), "rseason", open2,
                        onSeeAll = { nav.browse(Filter(ramadan = season.year)) })
                }
                // By country, for the bigger seasons.
                val byCountry = series.groupBy { it.countries.firstOrNull() ?: "" }.filterKeys { it.isNotEmpty() }
                    .filterValues { it.size >= 3 }.entries.sortedByDescending { it.value.size }
                if (byCountry.size > 1) {
                    byCountry.forEach { (code, list) ->
                        item(key = "c-$code") {
                            SeriesRow(flagOf(code) + "  " + app.mosalsalat.ui.countryLabel(code), list, "rc$code", open2,
                                onSeeAll = { nav.browse(Filter(ramadan = season.year, countries = setOf(code))) })
                        }
                    }
                }
            }
            val coming = season.coming
            if (coming.isNotEmpty() && season.phase(today) != RamadanSeason.Phase.AFTER) {
                item(key = "coming") {
                    SectionHeader(stringResource(R.string.ramadan_coming))
                    val width = rowPosterWidth()
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(coming, key = { it.tmdbId }) { c ->
                            ComingCard(c, c.tmdbId in user.comingReminders, onClick = { open = c }, width = width)
                        }
                    }
                }
            }
            if (series.isEmpty() && coming.isEmpty()) {
                item(key = "empty") { Spacer(Modifier.height(24.dp)); EmptyState(stringResource(R.string.ramadan_empty)) }
            }
        }
    }
    open?.let { ComingDialog(it, onDismiss = { open = null }) }
}

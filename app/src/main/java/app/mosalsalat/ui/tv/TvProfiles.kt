package app.mosalsalat.ui.tv

import androidx.compose.material.icons.filled.VisibilityOff

import androidx.compose.material.icons.filled.Visibility

import app.mosalsalat.ui.components.SafePinning
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import app.mosalsalat.ui.theme.titleLettering
import app.mosalsalat.ui.components.arabesque
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.Series
import app.mosalsalat.data.Profile
import app.mosalsalat.data.resumePoint
import app.mosalsalat.ui.seriesMeta
import app.mosalsalat.util.YouTubeLinks

/** Hold-OK menu for a title. */
@Composable
fun TvQuickMenu(listed: Series, nav: TvNav, onDismiss: () -> Unit) {
    val series = app.mosalsalat.ui.components.rememberWithEpisodes(listed)
    val container = LocalContainer.current
    val context = LocalContext.current
    val user by container.userData.data.collectAsStateWithLifecycle()
    val resume = remember(series, user) { user.resumePoint(series) }
    val inList = series.id in user.myList
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    fun close(action: () -> Unit) { onDismiss(); action() }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .widthIn(max = 520.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(24.dp))
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(series.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(seriesMeta(series), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (resume != null) {
                TvButton(
                    if (resume.isContinue) stringResource(R.string.continue_episode, resume.ref.episode.n)
                    else stringResource(R.string.play_episode, resume.ref.episode.n),
                    Icons.Filled.PlayArrow, primary = true,
                    onClick = { close { nav.go(TvDest.Play(series.id, resume.ref.episode.v)) } },
                    modifier = Modifier.fillMaxWidth().focusRequester(first),
                )
            }
            TvButton(stringResource(R.string.tv_details), Icons.Filled.Info, onClick = { close { nav.go(TvDest.Detail(series.id)) } },
                modifier = Modifier.fillMaxWidth().then(if (resume == null) Modifier.focusRequester(first) else Modifier))
            TvButton(
                stringResource(if (inList) R.string.remove_from_mylist else R.string.add_mylist),
                if (inList) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                onClick = { close { container.userData.toggleMyList(series) } },
                modifier = Modifier.fillMaxWidth(),
            )
            // The user's own lists: tick or untick this series in each.
            user.activeLists.forEach { (id, l) ->
                val listed = series.id in l.items
                TvButton(
                    l.name, if (listed) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                    onClick = { container.userData.toggleInList(id, series.id) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            TvButton(stringResource(R.string.mark_series_watched), Icons.Filled.DoneAll,
                onClick = { close { container.userData.markSeriesWatched(series) } }, modifier = Modifier.fillMaxWidth())
            if (series.id in user.lastWatched) {
                TvButton(stringResource(R.string.tv_remove_continue), Icons.Filled.RemoveCircleOutline,
                    onClick = { close { container.userData.removeFromHistory(series.id) } }, modifier = Modifier.fillMaxWidth())
            }
            resume?.let { r ->
                TvButton(stringResource(R.string.open_youtube), Icons.AutoMirrored.Filled.OpenInNew, onClick = {
                    close { YouTubeLinks.open(context, r.ref.episode.v, r.ref.season.playlistId, r.ref.indexInSeason, r.startSeconds) }
                }, modifier = Modifier.fillMaxWidth())
            }
            val hidden = user.ratings[series.id] == -1
            TvButton(stringResource(if (hidden) R.string.show_again else R.string.not_interested),
                if (hidden) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                onClick = { close { container.userData.rate(series.id, -1) } }, modifier = Modifier.fillMaxWidth())
            TvButton(stringResource(R.string.cancel), Icons.Filled.Close, onClick = onDismiss, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** "Who's watching?" */
@Composable
fun TvProfilesScreen(nav: TvNav) {
    val container = LocalContainer.current
    val profiles by container.profiles.profiles.collectAsStateWithLifecycle()
    val current by container.profiles.current.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var askPinFor by remember { mutableStateOf<Profile?>(null) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    val choose: (Profile) -> Unit = { p ->
        container.profiles.select(p.id)
        nav.top(TvDest.Section(null))
    }

    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .arabesque(MaterialTheme.colorScheme.primary, 0.05f, 64.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.tv_who_watching), style = titleLettering(48f))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(36.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 48.dp, vertical = 40.dp),
            ) {
                itemsIndexed(profiles, key = { _, p -> p.id }) { _, p ->
                    ProfileTile(p, Modifier.then(if (p.id == current.id) Modifier.focusRequester(first) else Modifier)) {
                        // Leaving a kids profile needs the parent PIN (if one is set).
                        if (current.kids && !p.kids && container.settings.hasParentPin) askPinFor = p else choose(p)
                    }
                }
                item(key = "add") {
                    SafePinning {
                        Column(Modifier.width(150.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.size(130.dp).tvFocus(CircleShape, onClick = { adding = true })
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.Filled.Add, null, Modifier.size(56.dp)) }
                            Text(stringResource(R.string.tv_add_profile), style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(top = 12.dp))
                        }
                    }
                }
            }
        }
    }
    if (adding) {
        if (current.kids && container.settings.hasParentPin) {
            PinDialog(stringResource(R.string.pin_enter), onDismiss = { adding = false }) { entered ->
                container.settings.checkParentPin(entered).also { ok -> if (ok) { adding = false; askPinFor = null } }
            }
        } else {
            AddProfileDialog(onDismiss = { adding = false })
        }
    }
    askPinFor?.let { target ->
        PinDialog(stringResource(R.string.pin_enter), onDismiss = { askPinFor = null }) { entered ->
            (container.settings.checkParentPin(entered)).also { ok -> if (ok) { askPinFor = null; choose(target) } }
        }
    }
}

/**
 * Four-digit PIN pad for the remote. [onDone] gets the digits and returns whether
 * they are accepted; if not, the pad clears and says so.
 */
@Composable
fun PinDialog(title: String, onDismiss: () -> Unit, onDone: (String) -> Boolean) {
    var digits by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun press(d: Char) {
        if (digits.length >= 4) return
        digits += d
        wrong = false
        if (digits.length == 4) {
            wrong = !onDone(digits)
            digits = ""
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(24.dp)).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                (0 until 4).joinToString("  ") { if (it < digits.length) "●" else "○" },
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            if (wrong) Text(stringResource(R.string.pin_wrong), color = MaterialTheme.colorScheme.error)
            // Digits laid out left to right like a phone keypad, whatever the language.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    listOf("123", "456", "789").forEachIndexed { r, row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEachIndexed { c, d ->
                                TvButton(d.toString(), null, onClick = { press(d) },
                                    modifier = if (r == 0 && c == 0) Modifier.focusRequester(focus) else Modifier)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvButton("⌫", null, onClick = { digits = digits.dropLast(1) })
                        TvButton("0", null, onClick = { press('0') })
                        TvButton(stringResource(R.string.cancel), null, onClick = onDismiss)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileTile(p: Profile, modifier: Modifier, onClick: () -> Unit) {
    SafePinning {
        Column(modifier.width(150.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.tvFocus(CircleShape, scale = 1.12f, onClick = onClick)) { ProfileAvatar(p, 130.dp) }
            Text(profileName(p), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 12.dp))
            if (p.kids) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.ChildCare, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.tv_kids), color = MaterialTheme.colorScheme.secondary,
                        style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 4.dp))
                }
            }
        }
    }
}

@Composable
fun AddProfileDialog(onDismiss: () -> Unit) {
    val container = LocalContainer.current
    var name by remember { mutableStateOf("") }
    var avatar by remember { mutableIntStateOf(1) }
    var kids by remember { mutableStateOf(false) }
    val nameFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { nameFocus.requestFocus() } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.widthIn(max = 640.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(24.dp))
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.tv_add_profile), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(20) }, singleLine = true,
                label = { Text(stringResource(R.string.tv_profile_name)) },
                modifier = Modifier.fillMaxWidth().focusRequester(nameFocus),
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(Profile.AVATARS.indices.toList()) { i ->
                    val p = Profile("x", "", i)
                    SafePinning {
                        Box(
                            Modifier.tvFocus(CircleShape, onClick = { avatar = i })
                                .background(if (avatar == i) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                                .padding(4.dp),
                        ) { ProfileAvatar(p, 56.dp) }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                TvButton(stringResource(R.string.tv_kids_profile), if (kids) Icons.Filled.Check else Icons.Filled.ChildCare,
                    primary = kids, onClick = { kids = !kids })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                TvButton(stringResource(R.string.save), Icons.Filled.Check, primary = true, onClick = {
                    if (name.isNotBlank()) {
                        container.profiles.add(name, avatar, kids)
                        onDismiss()
                    }
                })
                TvButton(stringResource(R.string.cancel), null, onClick = onDismiss)
            }
        }
    }
}

/** Profiles section in TV Settings. */
@Composable
fun TvProfilesSettings() {
    val container = LocalContainer.current
    val profiles by container.profiles.profiles.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<Profile?>(null) }
    var settingPin by remember { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = TvPadH), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        profiles.forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProfileAvatar(p, 40.dp)
                Text(profileName(p) + if (p.kids) "  · " + stringResource(R.string.tv_kids) else "",
                    style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 14.dp).width(220.dp))
                if (!p.isMain) {
                    TvButton(stringResource(R.string.remove), Icons.Filled.Delete, onClick = { confirmDelete = p })
                }
            }
            if (p.kids && !container.profiles.current.value.kids) app.mosalsalat.ui.settings.KidsAllowedTv(p)
        }
        Row { TvButton(stringResource(R.string.tv_add_profile), Icons.Filled.Add, onClick = { adding = true }) }
        // Parent PIN: needed to leave a kids profile.
        var pinSet by remember { mutableStateOf(container.settings.hasParentPin) }
        Text(stringResource(if (pinSet) R.string.pin_is_set else R.string.pin_help),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        // Daily viewing limit for kids profiles.
        Text(stringResource(R.string.kids_limit_title), style = MaterialTheme.typography.titleSmall)
        var limit by remember { mutableStateOf(container.kidsTime.dailyMinutes) }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            app.mosalsalat.data.KidsTime.CHOICES.forEach { m ->
                TvButton(if (m == 0) stringResource(R.string.kids_limit_off) else stringResource(R.string.minutes, m),
                    if (limit == m) Icons.Filled.Check else null, primary = limit == m,
                    onClick = { limit = m; container.kidsTime.dailyMinutes = m })
            }
        }
        Text(stringResource(R.string.kids_limit_help), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            TvButton(stringResource(if (pinSet) R.string.pin_change else R.string.pin_set), Icons.Filled.Lock,
                onClick = { settingPin = true })
            if (pinSet) {
                TvButton(stringResource(R.string.pin_remove), Icons.Filled.LockOpen, onClick = {
                    container.settings.setParentPin("")
                    pinSet = false
                })
            }
        }
        if (settingPin) {
            var first by remember { mutableStateOf<String?>(null) }
            PinDialog(
                stringResource(if (first == null) R.string.pin_new else R.string.pin_repeat),
                onDismiss = { settingPin = false },
            ) { entered ->
                val prev = first
                when {
                    prev == null -> { first = entered; true }
                    prev == entered -> {
                        container.settings.setParentPin(entered)
                        pinSet = true
                        settingPin = false
                        true
                    }
                    else -> { first = null; false }
                }
            }
        }
    }
    if (adding) AddProfileDialog(onDismiss = { adding = false })
    confirmDelete?.let { p ->
        Dialog(onDismissRequest = { confirmDelete = null }) {
            Column(
                Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(24.dp)).padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(stringResource(R.string.tv_delete_profile, profileName(p)), style = MaterialTheme.typography.titleMedium)
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    TvButton(stringResource(R.string.cancel), null, onClick = { confirmDelete = null }, modifier = Modifier.focusRequester(focus))
                    TvButton(stringResource(R.string.remove), Icons.Filled.Delete, onClick = {
                        container.profiles.remove(p.id)
                        confirmDelete = null
                    })
                }
            }
        }
    }
}

/**
 * Quick profile switch: holding OK on the profile picture in the side menu shows the
 * profiles here; choosing one switches straight away (leaving a kids profile with a
 * parent PIN still goes through the PIN on the profiles screen).
 */
@Composable
fun TvQuickProfiles(nav: TvNav, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val profiles by container.profiles.profiles.collectAsStateWithLifecycle()
    val current by container.profiles.current.collectAsStateWithLifecycle()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    androidx.activity.compose.BackHandler { onDismiss() }
    Box(Modifier.fillMaxSize().background(Color(0xE6000000)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(28.dp)) {
            Text(stringResource(R.string.tv_switch_profile), style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold, color = Color.White)
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                profiles.forEachIndexed { i, p ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.then(if (p.id == current.id || (i == 0 && profiles.none { it.id == current.id })) Modifier.focusRequester(first) else Modifier)
                                .tvFocus(CircleShape, scale = 1.12f, onClick = {
                                    when {
                                        p.id == current.id -> onDismiss()
                                        current.kids && !p.kids && container.settings.hasParentPin -> {
                                            onDismiss()
                                            nav.go(TvDest.Profiles)
                                        }
                                        else -> {
                                            container.profiles.select(p.id)
                                            onDismiss()
                                            nav.top(TvDest.Section(null))
                                        }
                                    }
                                }),
                        ) { ProfileAvatar(p, 110.dp) }
                        Text(profileName(p), style = MaterialTheme.typography.titleMedium, color = Color.White,
                            fontWeight = if (p.id == current.id) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.padding(top = 10.dp))
                    }
                }
            }
        }
    }
}

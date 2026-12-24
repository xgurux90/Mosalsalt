@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.mosalsalat.ui.settings

import androidx.compose.ui.semantics.heading

import androidx.compose.ui.semantics.semantics

import app.mosalsalat.ui.plural
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.FilledTonalButton
import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import app.mosalsalat.ui.components.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.BuildConfig
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.data.Notifications
import app.mosalsalat.data.RefreshOutcome
import app.mosalsalat.data.Settings
import app.mosalsalat.ui.about.TmdbAttribution
import app.mosalsalat.ui.Nav
import app.mosalsalat.ui.currentLocale
import app.mosalsalat.ui.relativeTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(nav: Nav) {
    val container = LocalContainer.current
    val settings = container.settings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val kids = container.profiles.current.collectAsStateWithLifecycle().value.kids
    val state by container.catalog.state.collectAsStateWithLifecycle()
    var autoplay by remember { mutableStateOf(settings.autoplayNext) }
    var notify by remember { mutableStateOf(settings.notifyNewEpisodes) }
    var url by remember { mutableStateOf(settings.catalogUrl) }
    val lang = currentLocale().language
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = nav::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Section(stringResource(R.string.tv_profiles))
            ProfilesSection()

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Section(stringResource(R.string.settings_language))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = lang == "ar", onClick = {
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ar"))
                }, label = { Text(stringResource(R.string.lang_ar)) })
                FilterChip(selected = lang == "en", onClick = {
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en"))
                }, label = { Text(stringResource(R.string.lang_en)) })
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Section(stringResource(R.string.settings_home_countries))
            var homeCountries by remember { mutableStateOf(settings.homeCountries) }
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                app.mosalsalat.ui.Labels.allCountries.forEach { code ->
                    FilterChip(
                        selected = code in homeCountries,
                        onClick = {
                            homeCountries = if (code in homeCountries) homeCountries - code
                            else app.mosalsalat.ui.Labels.allCountries.filter { it in homeCountries || it == code }
                            settings.homeCountries = homeCountries
                        },
                        label = { Text("${app.mosalsalat.ui.components.flagOf(code)} ${app.mosalsalat.ui.countryLabel(code)}") },
                    )
                }
            }
            Text(stringResource(R.string.settings_home_countries_help), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Section(stringResource(R.string.settings_theme))
            val theme by settings.theme.collectAsStateWithLifecycle()
            Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = theme == Settings.THEME_AUTO, onClick = { settings.setTheme(Settings.THEME_AUTO) },
                    label = { Text(stringResource(R.string.theme_auto)) })
                for ((value, label) in listOf(
                    Settings.THEME_VELVET to R.string.theme_velvet,
                    Settings.THEME_MAJLIS to R.string.theme_majlis,
                    Settings.THEME_PAPER to R.string.theme_paper,
                    Settings.THEME_BLACK to R.string.theme_black,
                )) {
                    FilterChip(selected = theme == value, onClick = { settings.setTheme(value) },
                        label = { Text(stringResource(label)) },
                        leadingIcon = { app.mosalsalat.ui.theme.ThemeSwatch(value) })
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    FilterChip(selected = theme == Settings.THEME_DYNAMIC, onClick = { settings.setTheme(Settings.THEME_DYNAMIC) },
                        label = { Text(stringResource(R.string.theme_dynamic)) })
                }
            }

            Section(stringResource(R.string.settings_data_saver))
            val saver by settings.dataSaver.collectAsStateWithLifecycle()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((value, label) in listOf(
                    app.mosalsalat.data.DataSaver.AUTO to R.string.data_saver_auto,
                    app.mosalsalat.data.DataSaver.ALWAYS to R.string.data_saver_always,
                    app.mosalsalat.data.DataSaver.OFF to R.string.data_saver_off,
                )) {
                    FilterChip(selected = saver == value, onClick = { settings.setDataSaver(value) }, label = { Text(stringResource(label)) })
                }
            }
            Text(stringResource(R.string.data_saver_help), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)

            Section(stringResource(R.string.settings_text_size))
            val textScale by settings.textScale.collectAsStateWithLifecycle()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Settings.TEXT_SCALES.forEachIndexed { i, sc ->
                    FilterChip(selected = textScale == sc, onClick = { settings.setTextScale(sc) },
                        label = { Text(stringResource(TEXT_SIZE_LABELS[i])) })
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Section(stringResource(R.string.settings_playback))
            SwitchRow(stringResource(R.string.settings_autoplay), autoplay) {
                autoplay = it; settings.autoplayNext = it
            }
            var curtain by remember { mutableStateOf(settings.curtain) }
            SwitchRow(stringResource(R.string.settings_curtain), curtain) { curtain = it; settings.curtain = it }
            Text(stringResource(R.string.settings_subtitles), style = MaterialTheme.typography.bodyLarge)
            var subtitles by remember { mutableStateOf(settings.subtitles) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((value, label) in listOf(Settings.SUBS_OFF to R.string.subs_off, "ar" to R.string.lang_ar, "en" to R.string.lang_en)) {
                    FilterChip(selected = subtitles == value, onClick = { subtitles = value; settings.subtitles = value },
                        label = { Text(stringResource(label)) })
                }
            }
            Text(stringResource(R.string.settings_subtitles_help), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            SwitchRow(stringResource(R.string.settings_notifications), notify) {
                notify = it; settings.notifyNewEpisodes = it
                if (it && Build.VERSION.SDK_INT >= 33 && !Notifications.canNotify(context)) {
                    notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            if (!kids) {   // a kids profile can't change the catalog, history, sync or backups
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Section(stringResource(R.string.settings_catalog))
            val count = state.index?.catalog?.series?.size ?: 0
            Text(
                plural(
                    R.plurals.catalog_info, count, count,
                    if (state.lastUpdated > 0) relativeTime(state.lastUpdated) else stringResource(R.string.catalog_never),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            state.error?.let {
                Text(stringResource(R.string.catalog_error, it), color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
            }
            val updatedText = stringResource(R.string.updated_ok)
            val upToDateText = stringResource(R.string.up_to_date)
            Button(
                onClick = {
                    scope.launch {
                        when (container.catalog.refresh()) {
                            RefreshOutcome.UPDATED -> toast(updatedText)
                            RefreshOutcome.UNCHANGED -> toast(upToDateText)
                            RefreshOutcome.FAILED -> Unit
                        }
                    }
                },
                enabled = !state.refreshing,
            ) {
                Text(stringResource(if (state.refreshing) R.string.refreshing else R.string.refresh))
            }
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text(stringResource(R.string.settings_catalog_url)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    settings.catalogUrlOverride = if (url.trim() == BuildConfig.CATALOG_URL) "" else url
                    settings.catalogEtag = null
                    container.catalog.refreshAsync()
                }) { Text(stringResource(R.string.save)) }
                TextButton(onClick = {
                    url = BuildConfig.CATALOG_URL
                    settings.catalogUrlOverride = ""
                }) { Text(stringResource(R.string.reset)) }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            val clearedText = stringResource(R.string.history_cleared)
            OutlinedButton(onClick = { container.userData.clearHistory(); toast(clearedText) }) {
                Text(stringResource(R.string.settings_clear_history))
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            ArrangeHome()
            HiddenSeries()

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Section(stringResource(R.string.sync_title))
            TvSyncSection(onRemote = { nav.remote() })

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Section(stringResource(R.string.backup_title))
            Text(stringResource(R.string.backup_help), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val doneExport = stringResource(R.string.backup_done)
            val doneImport = stringResource(R.string.restore_done)
            val failImport = stringResource(R.string.restore_failed)
            // Files are read and written off the main thread; a backup is never more than a few MB.
            val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
                uri ?: return@rememberLauncherForActivityResult
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.openOutputStream(uri)?.use { it.write(container.userData.exportJson().toByteArray()) }
                        }.isSuccess
                    }
                    toast(if (ok) doneExport else failImport)
                }
            }
            val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                uri ?: return@rememberLauncherForActivityResult
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        val text = runCatching {
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                val bytes = input.readNBytesCompat(MAX_BACKUP_BYTES + 1)
                                if (bytes.size > MAX_BACKUP_BYTES) null else String(bytes)
                            }
                        }.getOrNull()
                        text != null && container.userData.importJson(text)
                    }
                    toast(if (ok) doneImport else failImport)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { exportLauncher.launch("mosalsalat-backup.json") }) {
                    Text(stringResource(R.string.backup_export))
                }
                OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }) {
                    Text(stringResource(R.string.backup_import))
                }
            }

            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            FilledTonalButton(onClick = { nav.dedication() }) {
                Icon(Icons.Filled.Favorite, null, tint = Color(0xFFE5484D))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.dedication_entry))
            }
            Section(stringResource(R.string.settings_about))
            Text(stringResource(R.string.about_body), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.made_by, AUTHOR), style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodySmall)
            val upToDate = stringResource(R.string.update_none)
            if (app.mosalsalat.data.Updater.enabled) {
                OutlinedButton(onClick = {
                    scope.launch { if (container.updater.check(force = true) == null) toast(upToDate) }
                }) { Text(stringResource(R.string.update_check)) }
            }
            TmdbAttribution(Modifier.fillMaxWidth().padding(top = 4.dp))
            OutlinedButton(onClick = { nav.licenses() }) { Text(stringResource(R.string.licenses_title)) }
        }
    }
}

/** Series marked "Not interested", each with a way back. */
/** Settings > Arrange Home: show / hide each part of Home and move it up or down. */
@Composable
private fun ArrangeHome() {
    val settings = LocalContainer.current.settings
    val S = app.mosalsalat.ui.home.HomeSections
    val order = S.order.filter { it in S.PHONE }
    val hidden = S.hidden
    Section(stringResource(R.string.arrange_home))
    Text(stringResource(R.string.arrange_home_help), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    order.forEachIndexed { i, key ->
        val shown = key !in hidden
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Checkbox(
                checked = shown,
                onCheckedChange = { settings.homeHidden = if (it) hidden - key else hidden + key },
            )
            Text(stringResource(S.title(key)), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                color = if (shown) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            fun move(by: Int) {
                // moves within the whole list (TV-only parts keep their place)
                val all = S.order.toMutableList()
                val target = order.getOrNull(i + by) ?: return
                val a = all.indexOf(key); val b = all.indexOf(target)
                all[a] = target; all[b] = key
                settings.homeOrder = all
            }
            androidx.compose.material3.IconButton(onClick = { move(-1) }, enabled = i > 0) {
                androidx.compose.material3.Icon(Icons.Filled.KeyboardArrowUp,
                    stringResource(R.string.move_up))
            }
            androidx.compose.material3.IconButton(onClick = { move(1) }, enabled = i < order.lastIndex) {
                androidx.compose.material3.Icon(Icons.Filled.KeyboardArrowDown,
                    stringResource(R.string.move_down))
            }
        }
    }
    if (S.order != S.DEFAULT || hidden.isNotEmpty()) {
        TextButton(onClick = { settings.homeOrder = emptyList(); settings.homeHidden = emptySet() }) {
            Text(stringResource(R.string.reset_order))
        }
    }
}

@Composable
private fun HiddenSeries() {
    val container = LocalContainer.current
    val user by container.userData.data.collectAsStateWithLifecycle()
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val hidden = user.disliked.mapNotNull { state.index?.byId?.get(it) }.sortedBy { it.title }
    Section(stringResource(R.string.hidden_series))
    Text(stringResource(R.string.hidden_series_help), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (hidden.isEmpty()) {
        Text(stringResource(R.string.hidden_none), style = MaterialTheme.typography.bodyMedium)
    }
    for (series in hidden) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(series.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            TextButton(onClick = { container.userData.rate(series.id, -1) }) { Text(stringResource(R.string.show_again)) }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary, modifier = Modifier.semantics { heading() })
}

@Composable
private fun SwitchRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** The app's author (GitHub name). */
const val AUTHOR = "xgurux90"

/** Labels for Settings.TEXT_SCALES. */
internal val TEXT_SIZE_LABELS = listOf(R.string.text_size_normal, R.string.text_size_large, R.string.text_size_larger)

private const val MAX_BACKUP_BYTES = 20 * 1024 * 1024

/** Reads at most [limit] bytes (InputStream.readNBytes needs Android 13). */
private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(64 * 1024)
    while (out.size() < limit) {
        val n = read(buf, 0, minOf(buf.size, limit - out.size()))
        if (n < 0) break
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}

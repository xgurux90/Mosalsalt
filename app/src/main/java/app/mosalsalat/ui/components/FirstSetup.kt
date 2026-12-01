package app.mosalsalat.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.ui.Labels
import app.mosalsalat.ui.countryLabel
import app.mosalsalat.ui.genreLabel

/**
 * First start (phone): which countries and kinds of drama you like, in a few taps.
 * Home then shows those rows first. Can be skipped; Settings changes it later.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FirstSetupDialog(onDone: () -> Unit) {
    val settings = LocalContainer.current.settings
    val countries = remember { mutableStateListOf<String>().apply { addAll(settings.homeCountries) } }
    val genres = remember { mutableStateListOf<String>().apply { addAll(settings.favouriteGenres) } }
    fun finish(save: Boolean) {
        if (save) {
            if (countries.isNotEmpty()) settings.homeCountries = Labels.allCountries.filter { it in countries }
            settings.favouriteGenres = Labels.setupGenres.filter { it in genres }
        }
        settings.setupDone = true
        onDone()
    }
    Dialog(onDismissRequest = { finish(false) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.setup_body), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.setup_countries), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Labels.allCountries.forEach { c ->
                        FilterChip(selected = c in countries, onClick = { if (c in countries) countries.remove(c) else countries.add(c) },
                            label = { Text("${flagOf(c)} ${countryLabel(c)}") })
                    }
                }
                Text(stringResource(R.string.setup_genres), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Labels.setupGenres.forEach { g ->
                        FilterChip(selected = g in genres, onClick = { if (g in genres) genres.remove(g) else genres.add(g) },
                            label = { Text(genreLabel(g)) })
                    }
                }
                Spacer(Modifier.padding(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = { finish(false) }) { Text(stringResource(R.string.setup_skip)) }
                    Button(onClick = { finish(true) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.setup_done)) }
                }
            }
        }
    }
}

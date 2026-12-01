package app.mosalsalat.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.ui.Labels
import app.mosalsalat.ui.components.flagOf
import app.mosalsalat.ui.countryLabel
import app.mosalsalat.ui.genreLabel

/** First start on the TV: favourite countries and genres, chosen with the remote. */
@Composable
fun TvFirstSetup(onDone: () -> Unit) {
    val settings = LocalContainer.current.settings
    val countries = remember { mutableStateListOf<String>().apply { addAll(settings.homeCountries) } }
    val genres = remember { mutableStateListOf<String>().apply { addAll(settings.favouriteGenres) } }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    fun finish(save: Boolean) {
        if (save) {
            if (countries.isNotEmpty()) settings.homeCountries = Labels.allCountries.filter { it in countries }
            settings.favouriteGenres = Labels.setupGenres.filter { it in genres }
        }
        settings.setupDone = true
        onDone()
    }
    androidx.activity.compose.BackHandler { finish(false) }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.97f))) {
        Column(Modifier.padding(horizontal = TvPadH, vertical = 48.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.setup_body), style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.setup_countries), style = MaterialTheme.typography.titleLarge)
            LazyRow(contentPadding = PaddingValues(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(Labels.allCountries) { c ->
                    val on = c in countries
                    TvButton("${flagOf(c)} ${countryLabel(c)}", if (on) Icons.Filled.Check else null, primary = on,
                        onClick = { if (on) countries.remove(c) else countries.add(c) },
                        modifier = if (c == Labels.allCountries.first()) Modifier.focusRequester(first) else Modifier)
                }
            }
            Text(stringResource(R.string.setup_genres), style = MaterialTheme.typography.titleLarge)
            LazyRow(contentPadding = PaddingValues(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(Labels.setupGenres) { g ->
                    val on = g in genres
                    TvButton(genreLabel(g), if (on) Icons.Filled.Check else null, primary = on,
                        onClick = { if (on) genres.remove(g) else genres.add(g) })
                }
            }
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TvButton(stringResource(R.string.setup_done), Icons.Filled.Check, primary = true, onClick = { finish(true) })
                TvButton(stringResource(R.string.setup_skip), null, onClick = { finish(false) })
            }
        }
    }
}

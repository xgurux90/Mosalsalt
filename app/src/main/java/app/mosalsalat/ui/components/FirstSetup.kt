package app.mosalsalat.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.FirstTaste
import app.mosalsalat.core.Series
import app.mosalsalat.data.Settings
import app.mosalsalat.ui.Labels
import app.mosalsalat.ui.countryLabel
import app.mosalsalat.ui.genreLabel
import app.mosalsalat.ui.theme.Corners
import app.mosalsalat.ui.theme.colorSchemeFor

private const val STEPS = 3

/**
 * First start (phone), in three short steps: the colours (the app changes as you tap), posters of
 * series you like, and the rows that follow from them. Any step can be skipped; Settings changes it later.
 */
@Composable
fun FirstSetupDialog(firstStep: Int = 0, onDone: () -> Unit) {
    val container = LocalContainer.current
    val settings = container.settings
    val state by container.catalog.state.collectAsStateWithLifecycle()
    var step by rememberSaveable { mutableIntStateOf(firstStep) }
    val liked = remember { mutableStateListOf<Series>() }
    val countries = remember { mutableStateListOf<String>().apply { addAll(settings.homeCountries) } }
    val genres = remember { mutableStateListOf<String>().apply { addAll(settings.favouriteGenres) } }
    val posters = remember(state.index) {
        state.index?.let { FirstTaste.posters(it.catalog.series, settings.homeCountries) }
    }
    fun finish(save: Boolean) {
        if (save) {
            if (countries.isNotEmpty()) settings.homeCountries = Labels.allCountries.filter { it in countries }
            settings.favouriteGenres = Labels.setupGenres.filter { it in genres }
            val rated = container.userData.data.value.ratings
            liked.forEach { if (rated[it.id] != 1) container.userData.rate(it.id, 1) }
        }
        settings.setupDone = true
        onDone()
    }
    fun next() {
        if (step == 1) {
            // What the tapped posters say; still open to change in the last step.
            FirstTaste.genres(liked, Labels.setupGenres).forEach { if (it !in genres) genres.add(it) }
            FirstTaste.countries(liked, Labels.allCountries).forEach { if (it !in countries) countries.add(it) }
        }
        if (step == STEPS - 1) finish(true) else step++
    }
    Dialog(
        // (Back goes to the step before.)
        onDismissRequest = { if (step > 0) step-- else finish(false) },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().padding(top = 20.dp, bottom = 12.dp)) {
                StepLine(step, Modifier.padding(horizontal = 24.dp))
                AnimatedContent(step, Modifier.weight(1f), label = "step",
                    transitionSpec = { fadeIn() togetherWith fadeOut() }) { at ->
                    when (at) {
                        0 -> ThemeStep(settings)
                        1 -> PosterStep(posters, liked)
                        else -> RowsStep(countries, genres)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = { finish(false) }) { Text(stringResource(R.string.setup_skip)) }
                    Button(onClick = { next() }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(if (step == STEPS - 1) R.string.setup_done else R.string.setup_next))
                    }
                }
            }
        }
    }
}

/** Three short lines: how far along. */
@Composable
private fun StepLine(step: Int, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(STEPS) { i ->
            Box(Modifier.weight(1f).height(3.dp).background(
                if (i <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest, Corners.pill))
        }
    }
}

@Composable
private fun StepTitle(title: Int, body: Int, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(stringResource(title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() })
        Text(stringResource(body), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun ThemeStep(settings: Settings) {
    val theme by settings.theme.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        StepTitle(R.string.setup_theme_title, R.string.setup_theme_body)
        val choices = listOf(
            Settings.THEME_VELVET to R.string.theme_velvet,
            Settings.THEME_MAJLIS to R.string.theme_majlis,
            Settings.THEME_PAPER to R.string.theme_paper,
            Settings.THEME_BLACK to R.string.theme_black,
        )
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            choices.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    row.forEach { (value, label) ->
                        ThemeCard(value, stringResource(label), theme == value, Modifier.weight(1f)) { settings.setTheme(value) }
                    }
                }
            }
        }
    }
}

/** A small Home in the colours of [theme]. */
@Composable
private fun ThemeCard(theme: String, label: String, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = colorSchemeFor(theme)
    val ring = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Column(
        modifier.clip(Corners.sheet).selectable(selected = chosen, role = Role.RadioButton, onClick = onClick)
            .border(if (chosen) 2.dp else 1.dp, ring, Corners.sheet).background(c.background).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(56.dp).background(c.surfaceContainerHigh, Corners.card), contentAlignment = Alignment.BottomStart) {
            Box(Modifier.padding(8.dp).size(width = 44.dp, height = 12.dp).background(c.primary, Corners.pill))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(3) { Box(Modifier.weight(1f).height(38.dp).background(c.surfaceContainer, Corners.card)) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = c.onBackground, modifier = Modifier.weight(1f))
            if (chosen) Icon(Icons.Filled.Check, null, tint = c.primary, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun PosterStep(posters: List<Series>?, liked: MutableList<Series>) {
    Column(Modifier.fillMaxSize()) {
        StepTitle(R.string.setup_title, R.string.setup_posters_body, Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 12.dp))
        if (posters == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Column
        }
        LazyVerticalGrid(
            columns = posterColumns(posters.size),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(posters, key = { it.id }) { s ->
                val on = s in liked
                Box(Modifier.clip(Corners.card).toggleable(value = on, role = Role.Checkbox) { if (it) liked.add(s) else liked.remove(s) }) {
                    PosterImage(s, Modifier.fillMaxWidth(), showBadges = false)
                    if (on) {
                        Box(Modifier.matchParentSize().background(Color(0x73000000)).border(3.dp, MaterialTheme.colorScheme.primary, Corners.card),
                            contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.background(MaterialTheme.colorScheme.primary, Corners.pill).padding(6.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RowsStep(countries: MutableList<String>, genres: MutableList<String>) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        StepTitle(R.string.setup_rows_title, R.string.setup_body)
        Text(stringResource(R.string.setup_genres), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Labels.setupGenres.forEach { g ->
                FilterChip(selected = g in genres, onClick = { if (g in genres) genres.remove(g) else genres.add(g) },
                    label = { Text(genreLabel(g)) })
            }
        }
        Text(stringResource(R.string.setup_countries), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Labels.allCountries.forEach { c ->
                FilterChip(selected = c in countries, onClick = { if (c in countries) countries.remove(c) else countries.add(c) },
                    label = { Text("${flagOf(c)} ${countryLabel(c)}") })
            }
        }
    }
}

@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.mosalsalat.ui.components

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material.icons.filled.Tune
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mosalsalat.R
import app.mosalsalat.core.CatalogIndex
import app.mosalsalat.core.Filter
import app.mosalsalat.core.Series
import app.mosalsalat.core.SortOrder
import app.mosalsalat.ui.audioLabel
import app.mosalsalat.ui.Labels
import app.mosalsalat.ui.countryLabel
import app.mosalsalat.ui.decadeLabel
import app.mosalsalat.ui.genreLabel
import app.mosalsalat.ui.statusLabel

/** A chip that opens a menu of options; `null` means "any". */
@Composable
fun <T> DropdownChip(
    label: String,
    selected: T?,
    options: List<Pair<T, String>>,
    onSelect: (T?) -> Unit,
    allowAny: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == selected }?.second
    Box {
        FilterChip(
            selected = selected != null && allowAny,
            onClick = { open = true },
            label = { Text(if (selectedLabel != null) selectedLabel else label, maxLines = 1) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(18.dp)) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (allowAny) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.filter_any)) },
                    onClick = { onSelect(null); open = false },
                    leadingIcon = { if (selected == null) Icon(Icons.Filled.Check, null) },
                )
            }
            options.forEach { (value, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = { onSelect(value); open = false },
                    leadingIcon = { if (value == selected) Icon(Icons.Filled.Check, null) },
                )
            }
        }
    }
}

/**
 * All browse categories in one horizontally scrolling bar:
 * Syria / Egypt / Jordan quick chips, then country, genre, Ramadan season,
 * era, channel, status and sort menus.
 */
@Composable
fun FilterBar(
    index: CatalogIndex,
    filter: Filter,
    onChange: (Filter) -> Unit,
    modifier: Modifier = Modifier,
    showSort: Boolean = true,
    /** Wrap onto several lines (the filters sheet) instead of one scrolling line. */
    wrap: Boolean = false,
) {
    if (wrap) {
        androidx.compose.foundation.layout.FlowRow(
            modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) { FilterChips(index, filter, onChange, showSort) }
    } else {
        Row(
            modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { FilterChips(index, filter, onChange, showSort) }
    }
}

@Composable
private fun FilterChips(index: CatalogIndex, filter: Filter, onChange: (Filter) -> Unit, showSort: Boolean) {
    run {
        Labels.kinds.forEach { k ->
            FilterChip(
                selected = filter.kind == k,
                onClick = { onChange(filter.copy(kind = if (filter.kind == k) null else k, genres = emptySet())) },
                label = { Text(stringResource(Labels.kindRes(k))) },
            )
        }
        if (!filter.isEmpty) {
            AssistChip(
                onClick = { onChange(Filter(sort = filter.sort, kind = filter.kind)) },
                label = { Text(stringResource(R.string.filter_clear)) },
                leadingIcon = { Icon(Icons.Filled.Close, null, Modifier.size(18.dp)) },
            )
        }
        filter.person?.let { person ->
            InputChip(
                selected = true,
                onClick = { onChange(filter.copy(person = null)) },
                label = { Text(person) },
                leadingIcon = { Icon(Icons.Filled.Person, null, Modifier.size(18.dp)) },
                trailingIcon = { Icon(Icons.Filled.Close, null, Modifier.size(16.dp)) },
            )
        }
        Labels.favouriteCountries.forEach { code ->
            FilterChip(
                selected = code in filter.countries,
                onClick = {
                    val c = if (code in filter.countries) filter.countries - code else filter.countries + code
                    onChange(filter.copy(countries = c))
                },
                label = { Text(countryLabel(code)) },
            )
        }
        val otherCountries = index.countries.map { it.value }.filter { it !in Labels.favouriteCountries }
        if (otherCountries.isNotEmpty()) {
            val selectedOther = filter.countries.firstOrNull { it !in Labels.favouriteCountries }
            DropdownChip(
                label = stringResource(R.string.filter_country),
                selected = selectedOther,
                options = otherCountries.map { it to countryLabel(it) },
                onSelect = { v ->
                    val base = filter.countries.filter { it in Labels.favouriteCountries }.toSet()
                    onChange(filter.copy(countries = if (v == null) base else base + v))
                },
            )
        }
        if (index.hasEnglish) {
            DropdownChip(
                label = stringResource(R.string.filter_language),
                selected = filter.lang,
                options = listOf(Series.LANG_AR to stringResource(R.string.lang_arabic),
                    Series.LANG_EN to stringResource(R.string.lang_english)),
                onSelect = { onChange(filter.copy(lang = it)) },
            )
        }
        if (index.hasAudio && (filter.kind == null || filter.kind == Series.KIND_SERIES || filter.audio != null)) {
            DropdownChip(
                label = stringResource(R.string.filter_audio),
                selected = filter.audio,
                options = listOf(Series.AUDIO_DUBBED, Series.AUDIO_SUBTITLED, Series.AUDIO_ORIGINAL).map { it to audioLabel(it).orEmpty() },
                onSelect = { onChange(filter.copy(audio = it)) },
            )
        }
        DropdownChip(
            label = stringResource(R.string.filter_genre),
            selected = filter.genres.firstOrNull(),
            options = index.genresFor(filter.kind).map { it.value to genreLabel(it.value) + " (${it.count})" },
            onSelect = { onChange(filter.copy(genres = setOfNotNull(it))) },
        )
        if (index.ramadanSeasons.isNotEmpty()) {
            DropdownChip(
                label = stringResource(R.string.filter_ramadan),
                selected = filter.ramadan,
                options = index.ramadanSeasons.map { it.value to stringResource(R.string.ramadan_badge, it.value) },
                onSelect = { onChange(filter.copy(ramadan = it)) },
            )
        }
        if (index.decades.isNotEmpty()) {
            DropdownChip(
                label = stringResource(R.string.filter_decade),
                selected = filter.decade,
                options = index.decades.map { it.value to decadeLabel(it.value) },
                onSelect = { onChange(filter.copy(decade = it)) },
            )
        }
        if (index.channelFacets.size > 1) {
            DropdownChip(
                label = stringResource(R.string.filter_channel),
                selected = filter.channelId,
                options = index.channelFacets.map { it.value to (index.channels[it.value]?.title ?: it.value) },
                onSelect = { onChange(filter.copy(channelId = it)) },
            )
        }
        DropdownChip(
            label = stringResource(R.string.filter_status),
            selected = filter.status,
            options = listOf(Series.STATUS_ONGOING, Series.STATUS_COMPLETE).map { it to statusLabel(it) },
            onSelect = { onChange(filter.copy(status = it)) },
        )
        if (showSort) {
            DropdownChip(
                label = stringResource(R.string.filter_sort),
                selected = filter.sort,
                options = SortOrder.entries.map { it to stringResource(Labels.sortRes(it)) },
                onSelect = { onChange(filter.copy(sort = it ?: SortOrder.RECENT)) },
                allowAny = false,
            )
        }
    }
}

/** Opens the sheet with every filter; says how many are on. */
@Composable
fun FiltersButton(filter: Filter, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val active = filter.activeCount
    FilterChip(
        selected = active > 0,
        onClick = onClick,
        label = { Text(if (active > 0) "${stringResource(R.string.filters)} ($active)" else stringResource(R.string.filters)) },
        leadingIcon = { Icon(Icons.Filled.Tune, null, Modifier.size(18.dp)) },
        modifier = modifier,
    )
}

/** Every filter, wrapped onto lines; the results behind it change with them. */
@Composable
fun FilterSheet(
    index: CatalogIndex,
    filter: Filter,
    count: Int,
    onChange: (Filter) -> Unit,
    showSort: Boolean = true,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            stringResource(R.string.filters),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() },
        )
        Text(
            app.mosalsalat.ui.plural(R.plurals.series_count, count, count),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        )
        FilterBar(index, filter, onChange, showSort = showSort, wrap = true)
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            Spacer(Modifier.weight(1f))
            Button(onClick = onDismiss) { Text(stringResource(R.string.done)) }
        }
    }
}

/** Plain text tabs: the chosen one stronger, with a short line under it in the accent colour. */
@Composable
fun TextTabs(
    labels: List<String>, selected: Int, modifier: Modifier = Modifier,
    /** The colour of the others; stronger where the tabs lie on a picture. */
    quiet: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onSelect: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.selectableGroup()) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            Column(
                Modifier.clip(app.mosalsalat.ui.theme.Corners.card)
                    .selectable(selected = on, onClick = { onSelect(i) }, role = Role.Tab)
                    .padding(start = 12.dp, end = 12.dp, top = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    color = if (on) colors.onSurface else quiet)
                Box(
                    Modifier.padding(top = 6.dp, bottom = 6.dp).size(width = 24.dp, height = 3.dp)
                        .background(if (on) colors.primary else androidx.compose.ui.graphics.Color.Transparent,
                            app.mosalsalat.ui.theme.Corners.pill),
                )
            }
        }
    }
}

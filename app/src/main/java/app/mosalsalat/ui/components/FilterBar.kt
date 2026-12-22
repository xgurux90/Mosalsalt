@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.mosalsalat.ui.components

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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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

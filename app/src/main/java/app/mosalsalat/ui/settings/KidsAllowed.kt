package app.mosalsalat.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.ArabicText
import app.mosalsalat.core.Series
import app.mosalsalat.data.Profile
import app.mosalsalat.data.isForKids
import app.mosalsalat.ui.tv.TvButton

/**
 * The series the chooser offers: the chosen ones first, then children's titles, then
 * (only while searching) everything else that matches.
 */
internal fun kidsCandidates(all: List<Series>, chosen: Collection<String>, query: String): List<Series> {
    val q = ArabicText.normalize(query.trim())
    fun matches(s: Series) = q.isEmpty() || ArabicText.normalize(s.title).contains(q) ||
        (s.titleEn?.let { ArabicText.normalize(it).contains(q) } ?: false)
    val (picked, rest) = all.filter(::matches).partition { it.id in chosen }
    val (kids, others) = rest.partition { it.isForKids() }
    return picked.sortedBy { it.title } + kids + if (q.isEmpty()) emptyList() else others.take(80)
}

@Composable
private fun allSeries(): List<Series> {
    val state by LocalContainer.current.catalog.fullState.collectAsStateWithLifecycle()
    return state.index?.catalog?.series.orEmpty()
}

/** Phone: "what this profile sees" for one kids profile. */
@Composable
fun KidsAllowedPhone(p: Profile) {
    val store = LocalContainer.current.profiles
    var choosing by remember { mutableStateOf(false) }
    Column(Modifier.padding(start = 40.dp, bottom = 6.dp)) {
        Text(stringResource(R.string.kids_allowed_title), style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth().clickable { store.setAllowed(p.id, null) }, verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = p.allowed == null, onClick = null)
            Text(stringResource(R.string.kids_allowed_auto), modifier = Modifier.padding(start = 8.dp))
        }
        Row(Modifier.fillMaxWidth().clickable { choosing = true }, verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = p.allowed != null, onClick = null)
            Text(stringResource(R.string.kids_allowed_choose), modifier = Modifier.padding(start = 8.dp))
        }
        p.allowed?.let { ids ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(pluralStringResource(R.plurals.kids_allowed_count, ids.size, ids.size),
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { choosing = true }) { Text(stringResource(R.string.kids_allowed_edit)) }
            }
            Text(stringResource(R.string.kids_allowed_help), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (choosing) {
        val all = allSeries()
        val chosen = remember { mutableStateListOf<String>().apply { addAll(p.allowed.orEmpty()) } }
        var query by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text(stringResource(R.string.kids_allowed_edit)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true,
                        label = { Text(stringResource(R.string.kids_allowed_search)) }, modifier = Modifier.fillMaxWidth())
                    Text(pluralStringResource(R.plurals.kids_allowed_count, chosen.size, chosen.size),
                        style = MaterialTheme.typography.bodySmall)
                    val shown = remember(all, query) { kidsCandidates(all, chosen.toList(), query) }
                    LazyColumn(Modifier.heightIn(max = 380.dp)) {
                        items(shown, key = { it.id }) { s ->
                            val on = s.id in chosen
                            Row(Modifier.fillMaxWidth().clickable { if (on) chosen.remove(s.id) else chosen.add(s.id) },
                                verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = on, onCheckedChange = null, modifier = Modifier.padding(8.dp))
                                Text(s.title, maxLines = 1)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { store.setAllowed(p.id, chosen.toList()); choosing = false }) {
                    Text(stringResource(R.string.done))
                }
            },
            dismissButton = { TextButton(onClick = { choosing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** TV: the same choice, with focusable buttons and a list dialog. */
@Composable
fun KidsAllowedTv(p: Profile) {
    val store = LocalContainer.current.profiles
    var choosing by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.kids_allowed_title), style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(160.dp))
        TvButton(stringResource(R.string.kids_allowed_auto),
            if (p.allowed == null) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
            primary = p.allowed == null, onClick = { store.setAllowed(p.id, null) })
        TvButton(
            stringResource(R.string.kids_allowed_choose) +
                (p.allowed?.let { "  (" + it.size + ")" } ?: ""),
            if (p.allowed != null) Icons.Filled.Edit else Icons.Filled.CheckBoxOutlineBlank,
            primary = p.allowed != null, onClick = { choosing = true })
    }
    if (choosing) {
        val all = allSeries()
        val chosen = remember { mutableStateListOf<String>().apply { addAll(p.allowed.orEmpty()) } }
        var query by remember { mutableStateOf("") }
        Dialog(onDismissRequest = { choosing = false }) {
            Column(
                Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(24.dp)).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(stringResource(R.string.kids_allowed_edit), style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true,
                    label = { Text(stringResource(R.string.kids_allowed_search)) }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    TvButton(stringResource(R.string.done), null, primary = true, onClick = {
                        store.setAllowed(p.id, chosen.toList()); choosing = false
                    })
                    TvButton(stringResource(R.string.cancel), null, onClick = { choosing = false })
                    Text(pluralStringResource(R.plurals.kids_allowed_count, chosen.size, chosen.size),
                        style = MaterialTheme.typography.bodySmall)
                }
                val shown = remember(all, query) { kidsCandidates(all, chosen.toList(), query) }
                LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(shown, key = { it.id }) { s ->
                        val on = s.id in chosen
                        TvButton(s.title, if (on) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                            onClick = { if (on) chosen.remove(s.id) else chosen.add(s.id) },
                            modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

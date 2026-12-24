package app.mosalsalat.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.data.KidsTime
import app.mosalsalat.data.Profile
import app.mosalsalat.ui.tv.PinDialog
import app.mosalsalat.ui.tv.ProfileAvatar
import app.mosalsalat.ui.tv.profileName

/**
 * Profiles on the phone (the same as on the TV): each has its own list and progress;
 * a kids profile only shows cartoons and children's programmes, and leaving it needs
 * the parent PIN when one is set.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ProfilesSection() {
    val container = LocalContainer.current
    val store = container.profiles
    val profiles by store.profiles.collectAsStateWithLifecycle()
    val current by store.current.collectAsStateWithLifecycle()
    var askPinFor by remember { mutableStateOf<Profile?>(null) }
    var adding by remember { mutableStateOf(false) }
    var settingPin by remember { mutableStateOf(false) }
    var pinSet by remember { mutableStateOf(container.settings.hasParentPin) }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        profiles.forEach { p ->
            Row(
                Modifier.fillMaxWidth().clickable {
                    if (current.kids && !p.kids && container.settings.hasParentPin) askPinFor = p else store.select(p.id)
                }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = p.id == current.id, onClick = null)
                Spacer(Modifier.width(8.dp))
                ProfileAvatar(p, 32.dp)
                Spacer(Modifier.width(10.dp))
                Text(profileName(p) + if (p.kids) "  · " + stringResource(R.string.tv_kids) else "",
                    style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                if (!p.isMain && !current.kids) {
                    TextButton(onClick = { store.remove(p.id) }) { Text(stringResource(R.string.remove)) }
                }
            }
            if (p.kids && !current.kids) KidsAllowedPhone(p)
        }
        if (!current.kids) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { adding = true }) { Text(stringResource(R.string.tv_add_profile)) }
                OutlinedButton(onClick = { settingPin = true }) {
                    Text(stringResource(if (pinSet) R.string.pin_change else R.string.pin_set))
                }
                if (pinSet) {
                    TextButton(onClick = { container.settings.setParentPin(""); pinSet = false }) {
                        Text(stringResource(R.string.pin_remove))
                    }
                }
            }
            Text(stringResource(if (pinSet) R.string.pin_is_set else R.string.pin_help),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // Daily viewing limit for kids profiles.
            Text(stringResource(R.string.kids_limit_title), style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(top = 8.dp))
            var limit by remember { mutableStateOf(container.kidsTime.dailyMinutes) }
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KidsTime.CHOICES.forEach { m ->
                    app.mosalsalat.ui.components.FilterChip(
                        selected = limit == m,
                        onClick = { limit = m; container.kidsTime.dailyMinutes = m },
                        label = { Text(if (m == 0) stringResource(R.string.kids_limit_off) else stringResource(R.string.minutes, m)) },
                    )
                }
            }
            Text(stringResource(R.string.kids_limit_help), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    askPinFor?.let { target ->
        PinDialog(stringResource(R.string.pin_enter), onDismiss = { askPinFor = null }) { entered ->
            (container.settings.checkParentPin(entered)).also { ok -> if (ok) { askPinFor = null; store.select(target.id) } }
        }
    }
    if (settingPin) {
        var first by remember { mutableStateOf<String?>(null) }
        PinDialog(stringResource(if (first == null) R.string.pin_new else R.string.pin_repeat), onDismiss = { settingPin = false }) { entered ->
            val prev = first
            when {
                prev == null -> { first = entered; true }
                prev == entered -> { container.settings.setParentPin(entered); pinSet = true; settingPin = false; true }
                else -> { first = null; false }
            }
        }
    }
    if (adding) {
        var name by remember { mutableStateOf("") }
        var kids by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.tv_add_profile)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it.take(20) }, singleLine = true,
                        label = { Text(stringResource(R.string.tv_profile_name)) })
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.tv_kids_profile), modifier = Modifier.weight(1f))
                        Switch(checked = kids, onCheckedChange = { kids = it })
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    store.add(name, if (kids) 7 else 1, kids)
                    adding = false
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

package app.mosalsalat.ui.settings

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.data.FoundTv
import kotlinx.coroutines.launch

/** Phone settings: pair with the TV once, then My List and progress sync by themselves. */
@Composable
fun TvSyncSection(onRemote: () -> Unit = {}) {
    val container = LocalContainer.current
    val sync = container.syncClient
    val scope = rememberCoroutineScope()
    var paired by remember { mutableStateOf(sync.pairedTvName) }
    val last by sync.lastSync.collectAsStateWithLifecycle()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<List<FoundTv>?>(null) }
    var chosen by remember { mutableStateOf<FoundTv?>(null) }
    val notFound = stringResource(R.string.sync_no_tv)
    val failed = stringResource(R.string.sync_failed)
    val done = stringResource(R.string.sync_done)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            if (paired == null) stringResource(R.string.sync_help)
            else stringResource(R.string.sync_paired, paired!!) + " · " +
                (if (last > 0) DateUtils.getRelativeTimeSpanString(last).toString() else stringResource(R.string.catalog_never)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (paired == null) {
                Button(enabled = !busy, onClick = {
                    busy = true
                    message = null
                    scope.launch {
                        val tvs = sync.discover()
                        busy = false
                        if (tvs.isEmpty()) message = notFound else if (tvs.size == 1) chosen = tvs[0] else found = tvs
                    }
                }) { Text(stringResource(R.string.sync_find_tv)) }
            } else {
                Button(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        message = if (sync.sync()) done else failed
                        busy = false
                    }
                }) { Text(stringResource(R.string.sync_now)) }
                OutlinedButton(onClick = onRemote) { Text(stringResource(R.string.remote_open)) }
                OutlinedButton(onClick = { sync.unpair(); paired = null }) { Text(stringResource(R.string.sync_unpair)) }
            }
            if (busy) CircularProgressIndicator(Modifier)
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary) }
    }

    found?.let { list ->
        AlertDialog(
            onDismissRequest = { found = null },
            title = { Text(stringResource(R.string.sync_choose_tv)) },
            text = {
                Column {
                    list.forEach { tv ->
                        TextButton(onClick = { found = null; chosen = tv }, modifier = Modifier.fillMaxWidth()) { Text(tv.name) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { found = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    chosen?.let { tv ->
        PairCodeDialog(tv, onDismiss = { chosen = null }, onPaired = { synced ->
            paired = tv.name
            chosen = null
            message = if (synced) done else failed
        })
    }
}

/** The 6-digit code shown on the TV; pairs, then syncs once ([onPaired] gets whether that worked). */
@Composable
fun PairCodeDialog(tv: FoundTv, onDismiss: () -> Unit, onPaired: (synced: Boolean) -> Unit) {
    val sync = LocalContainer.current.syncClient
    val scope = rememberCoroutineScope()
    var code by remember(tv) { mutableStateOf("") }
    var wrong by remember(tv) { mutableStateOf(false) }
    var busy by remember(tv) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sync_enter_code, tv.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.sync_code_where), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.filter(Char::isDigit).take(6); wrong = false },
                    singleLine = true,
                    isError = wrong,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
                if (wrong) Text(stringResource(R.string.pin_wrong), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = code.length == 6 && !busy, onClick = {
                busy = true
                scope.launch {
                    if (sync.pair(tv, code)) onPaired(sync.sync()) else wrong = true
                    busy = false
                }
            }) { Text(stringResource(R.string.sync_pair)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Not paired yet and exactly one TV with the app on this Wi-Fi: offer to pair with it
 * (asked again after a month when declined). Shown on the phone's Home.
 */
@Composable
fun PairPrompt(enabled: Boolean) {
    val sync = LocalContainer.current.syncClient
    var found by remember { mutableStateOf<FoundTv?>(null) }
    var askCode by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (sync.pairedTvName != null || !sync.shouldOfferPairing()) return@LaunchedEffect
        kotlinx.coroutines.delay(4_000)   // after the app has settled
        sync.discover().singleOrNull()?.let { found = it }
    }
    val tv = found ?: return
    if (!enabled) return
    if (askCode) {
        PairCodeDialog(tv, onDismiss = { askCode = false; found = null; sync.declinePairingOffer() }, onPaired = { found = null })
        return
    }
    AlertDialog(
        onDismissRequest = { found = null; sync.declinePairingOffer() },
        title = { Text(stringResource(R.string.pair_prompt_title, tv.name)) },
        text = { Text(stringResource(R.string.pair_prompt_body)) },
        confirmButton = { TextButton(onClick = { askCode = true }) { Text(stringResource(R.string.sync_pair)) } },
        dismissButton = { TextButton(onClick = { found = null; sync.declinePairingOffer() }) { Text(stringResource(R.string.pair_prompt_later)) } },
    )
}

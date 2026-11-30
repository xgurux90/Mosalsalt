package app.mosalsalat.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import kotlinx.coroutines.launch

/** "A new version is available": what's new, then download and install it in one tap. */
@Composable
fun UpdateDialog() {
    val updater = LocalContainer.current.updater
    LaunchedEffect(Unit) { updater.check() }
    val show by updater.dialog.collectAsStateWithLifecycle()
    val update by updater.available.collectAsStateWithLifecycle()
    val progress by updater.progress.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    val u = update
    if (!show || u == null) return
    AlertDialog(
        onDismissRequest = { if (progress == null) updater.closeDialog() },
        title = { Text(stringResource(R.string.update_title, u.version)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (u.notes.isNotBlank()) {
                    Text(stringResource(R.string.update_whats_new), style = MaterialTheme.typography.titleSmall)
                    Text(u.notes, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()))
                }
                progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()) }
                if (failed) Text(stringResource(R.string.update_failed), color = MaterialTheme.colorScheme.error)
                Text(stringResource(R.string.update_keeps_data), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(enabled = progress == null, onClick = {
                failed = false
                scope.launch { failed = !updater.downloadAndInstall(u) }
            }) { Text(stringResource(R.string.update_now)) }
        },
        dismissButton = {
            TextButton(enabled = progress == null, onClick = { updater.closeDialog() }) { Text(stringResource(R.string.update_later)) }
        },
    )
}

package app.mosalsalat.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.data.RemoteStatus
import app.mosalsalat.data.TvRemote
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The phone as a remote for the TV app (over the home Wi-Fi, like sync). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteScreen(onBack: () -> Unit) {
    val sync = LocalContainer.current.syncClient
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<RemoteStatus?>(null) }
    var tick by remember { mutableStateOf(0) }
    // What the TV is playing, every 1.5 seconds while this screen is open.
    LaunchedEffect(tick) {
        while (true) {
            val s = sync.status()
            status = s
            delay(1_500)
        }
    }
    fun send(cmd: String) = scope.launch { sync.remote(cmd); tick++ }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.remote_title, sync.pairedTvName ?: "TV")) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
        )
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            val s = status
            if (s == null) {
                Text(stringResource(R.string.remote_nothing),
                    style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(s.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(s.episode, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (s.duration > 0) {
                    LinearProgressIndicator(progress = { (s.second.toFloat() / s.duration).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth())
                    Text("${clock(s.second)} / ${clock(s.duration)}", style = MaterialTheme.typography.labelLarge)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(onClick = { send(TvRemote.PREVIOUS) }) { Icon(Icons.Filled.SkipPrevious, stringResource(R.string.previous_episode)) }
                FilledTonalIconButton(onClick = { send(TvRemote.BACK) }) { Icon(Icons.Filled.Replay10, stringResource(R.string.remote_back10)) }
                FilledIconButton(onClick = { send(TvRemote.TOGGLE) }, modifier = Modifier.size(72.dp)) {
                    Icon(if (s?.playing == true) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        stringResource(R.string.remote_play_pause), Modifier.size(40.dp))
                }
                FilledTonalIconButton(onClick = { send(TvRemote.FORWARD) }) { Icon(Icons.Filled.Forward10, stringResource(R.string.remote_fwd10)) }
                FilledTonalIconButton(onClick = { send(TvRemote.NEXT) }) { Icon(Icons.Filled.SkipNext, stringResource(R.string.next_episode)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = { send(TvRemote.SUBTITLES) }) {
                    Icon(Icons.Filled.ClosedCaption, null)
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.settings_subtitles) + ": " + stringResource(
                        when (s?.subtitles) { "ar" -> R.string.lang_ar; "en" -> R.string.lang_en; else -> R.string.subs_off },
                    ))
                }
                FilledTonalButton(onClick = { send(TvRemote.STOP) }) {
                    Icon(Icons.Filled.Stop, null)
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.remote_stop))
                }
            }
        }
    }
}

private fun clock(seconds: Int): String {
    val h = seconds / 3600
    val m = seconds % 3600 / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

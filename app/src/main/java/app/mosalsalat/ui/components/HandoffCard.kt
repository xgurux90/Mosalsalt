package app.mosalsalat.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.R
import app.mosalsalat.core.CatalogIndex
import app.mosalsalat.data.Handoff

/** "Continue from the TV": the episode just stopped there, at the same second (phone Home). */
@Composable
fun HandoffCard(index: CatalogIndex, onPlay: (seriesId: String, videoId: String) -> Unit) {
    val offer by Handoff.offer.collectAsStateWithLifecycle()
    val o = offer ?: return
    val series = index.byId[o.seriesId] ?: return
    val n = series.find(o.videoId)?.episode?.n
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Tv, null, Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.handoff_from_tv), style = MaterialTheme.typography.labelLarge)
                Text(
                    listOfNotNull(series.title, n?.let { stringResource(R.string.episode_n, it) }, clock(o.seconds)).joinToString(" · "),
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Button(onClick = { Handoff.dismiss(); onPlay(o.seriesId, o.videoId) }) {
                Icon(Icons.Filled.PlayArrow, null)
                Text(stringResource(R.string.handoff_continue))
            }
            IconButton(onClick = { Handoff.dismiss() }) { Icon(Icons.Filled.Close, stringResource(R.string.close)) }
        }
    }
}

/** 754 -> "12:34". */
fun clock(seconds: Int): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

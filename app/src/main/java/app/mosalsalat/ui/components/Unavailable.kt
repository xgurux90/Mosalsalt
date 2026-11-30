package app.mosalsalat.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.mosalsalat.R
import kotlinx.coroutines.delay

/**
 * Shown while a page waits for its series or episodes. Instead of a spinner that never
 * ends, it says so when the title isn't in the catalog any more ([missing], e.g. an old
 * notification or home-screen link) or when the episodes haven't arrived after a while
 * (no connection), with a button back.
 */
@Composable
fun WaitingOrUnavailable(missing: Boolean, onBack: () -> Unit, modifier: Modifier = Modifier) {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(15_000)
        slow = true
    }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val message = when {
            missing -> R.string.title_unavailable
            slow -> R.string.episodes_load_failed
            else -> null
        }
        if (message == null) {
            CircularProgressIndicator()
        } else {
            val focus = remember { FocusRequester() }
            Column(
                Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Text(stringResource(message), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                Button(onClick = onBack, modifier = Modifier.focusRequester(focus)) { Text(stringResource(R.string.back)) }
            }
            // TV: the remote lands on the button.
            LaunchedEffect(message) { runCatching { focus.requestFocus() } }
        }
    }
}

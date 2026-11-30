package app.mosalsalat.ui.player

import app.mosalsalat.ui.plural
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.data.KidsTime
import app.mosalsalat.ui.tv.PinDialog

/** Over the video when a kids profile's time for today is used up; a parent can add more. */
@Composable
fun KidsTimeUp(onExtended: () -> Unit, tv: Boolean = false) {
    val container = LocalContainer.current
    var askPin by remember { mutableStateOf(false) }
    fun extend() {
        container.kidsTime.extend(KidsTime.EXTEND_MINUTES)
        onExtended()
    }
    Box(Modifier.fillMaxSize().background(Color(0xEE0B0B0F)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(24.dp)) {
            Text("🌙", style = MaterialTheme.typography.displayMedium)
            Text(stringResource(R.string.kids_time_up), style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center)
            Text(stringResource(R.string.kids_time_up_body), color = Color(0xCCFFFFFF), textAlign = TextAlign.Center)
            if (tv) {
                val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                app.mosalsalat.ui.tv.TvButton(plural(R.plurals.kids_time_more, KidsTime.EXTEND_MINUTES, KidsTime.EXTEND_MINUTES), null,
                    onClick = { if (container.settings.parentPin.isEmpty()) extend() else askPin = true },
                    modifier = androidx.compose.ui.Modifier.focusRequester(focus))
            } else {
                Button(onClick = { if (container.settings.parentPin.isEmpty()) extend() else askPin = true }) {
                    Text(plural(R.plurals.kids_time_more, KidsTime.EXTEND_MINUTES, KidsTime.EXTEND_MINUTES))
                }
            }
        }
    }
    if (askPin) {
        PinDialog(stringResource(R.string.pin_enter), onDismiss = { askPin = false }) { entered ->
            (entered == container.settings.parentPin).also { ok -> if (ok) { askPin = false; extend() } }
        }
    }
}

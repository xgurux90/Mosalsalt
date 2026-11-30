package app.mosalsalat.ui.tv

import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.mosalsalat.R
import app.mosalsalat.util.CrashLog
import app.mosalsalat.util.Reports
import app.mosalsalat.util.qrCode

/**
 * On TV there is no share sheet: show a QR code that opens a pre-filled GitHub issue
 * on the phone (used for crash reports and "Report a problem").
 */
@Composable
fun TvQrReportDialog(title: String, body: String, issueTitle: String, issueBody: String, onDismiss: () -> Unit) {
    val qr = remember(issueTitle, issueBody) { qrCode(Reports.issueUrl(issueTitle, issueBody.take(900)), 400) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Row(
            Modifier.widthIn(max = 900.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(24.dp))
                .padding(32.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TvButton(stringResource(R.string.close), null, primary = true, onClick = onDismiss,
                    modifier = Modifier.focusRequester(focus))
            }
            Box(Modifier.background(Color.White, RoundedCornerShape(12.dp)).padding(10.dp)) {
                Image(qr, null, filterQuality = FilterQuality.None, modifier = Modifier.size(220.dp))
            }
        }
    }
}

/** After a crash on the TV: offer the report as a QR code for the phone. */
@Composable
fun TvCrashReportDialog() {
    val context = LocalContext.current
    var report by remember { mutableStateOf(CrashLog.pending(context)) }
    val text = report ?: return
    TvQrReportDialog(
        title = stringResource(R.string.crash_title),
        body = stringResource(R.string.crash_body_tv),
        issueTitle = stringResource(R.string.crash_subject),
        issueBody = "```\n$text\n```",
        onDismiss = { CrashLog.clear(context); report = null },
    )
}

/** "Report a problem" on TV: pick what's wrong, then scan the QR code with the phone. */
@Composable
fun TvProblemReport(series: app.mosalsalat.core.Series, onDismiss: () -> Unit) {
    var reason by remember { mutableStateOf<String?>(null) }
    val reasons = app.mosalsalat.util.PROBLEM_REASONS.map { stringResource(it) }
    val chosen = reason
    if (chosen == null) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        Dialog(onDismissRequest = onDismiss) {
            Column(
                Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(24.dp)).padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(stringResource(R.string.problem_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                reasons.forEachIndexed { i, r ->
                    TvButton(r, null, onClick = { reason = r },
                        modifier = if (i == 0) Modifier.focusRequester(focus) else Modifier)
                }
                TvButton(stringResource(R.string.cancel), null, onClick = onDismiss)
            }
        }
    } else {
        val (t, b) = app.mosalsalat.util.problemReport(series, chosen)
        TvQrReportDialog(stringResource(R.string.problem_title), stringResource(R.string.problem_tv_scan), t, b, onDismiss)
    }
}

/** On TV: "A new version is available", with what's new and a one-press update. */
@Composable
fun TvUpdateDialog() {
    val updater = app.mosalsalat.LocalContainer.current.updater
    LaunchedEffect(Unit) { updater.check() }
    val show by updater.dialog.collectAsStateWithLifecycle()
    val update by updater.available.collectAsStateWithLifecycle()
    val progress by updater.progress.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    val u = update
    if (!show || u == null) return
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Dialog(onDismissRequest = { if (progress == null) updater.closeDialog() },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.widthIn(max = 760.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(24.dp))
                .padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(stringResource(R.string.update_title, u.version), style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold)
            if (u.notes.isNotBlank()) {
                Text(u.notes, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 10)
            }
            progress?.let {
                androidx.compose.material3.LinearProgressIndicator(progress = { it },
                    modifier = Modifier.fillMaxWidth())
            }
            if (failed) Text(stringResource(R.string.update_failed), color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                TvButton(stringResource(R.string.update_now), null, primary = true, modifier = Modifier.focusRequester(focus),
                    onClick = { if (progress == null) scope.launch { failed = !updater.downloadAndInstall(u) } })
                TvButton(stringResource(R.string.update_later), null, onClick = { if (progress == null) updater.closeDialog() })
            }
        }
    }
}

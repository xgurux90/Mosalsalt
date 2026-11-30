package app.mosalsalat.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mosalsalat.R
import app.mosalsalat.util.CrashLog
import app.mosalsalat.util.Reports

/** After a crash: offers to send the saved report (share sheet or GitHub). Nothing is sent by itself. */
@Composable
fun CrashReportDialog() {
    val context = LocalContext.current
    var report by remember { mutableStateOf(CrashLog.pending(context)) }
    val text = report ?: return
    val subject = stringResource(R.string.crash_subject)
    fun done() { CrashLog.clear(context); report = null }
    AlertDialog(
        onDismissRequest = { done() },
        title = { Text(stringResource(R.string.crash_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.crash_body))
                Text(text.lineSequence().firstOrNull { it.contains("Exception") || it.contains("Error") } ?: "",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3)
            }
        },
        confirmButton = {
            TextButton(onClick = { Reports.share(context, subject, text); done() }) { Text(stringResource(R.string.crash_send)) }
        },
        dismissButton = {
            Column {
                TextButton(onClick = { Reports.openIssue(context, subject, "```\n$text\n```"); done() }) {
                    Text(stringResource(R.string.crash_github))
                }
                TextButton(onClick = { done() }) { Text(stringResource(R.string.crash_no)) }
            }
        },
    )
}

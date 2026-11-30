package app.mosalsalat.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.mosalsalat.R
import app.mosalsalat.core.Series
import app.mosalsalat.util.PROBLEM_REASONS
import app.mosalsalat.util.Reports
import app.mosalsalat.util.problemReport

/** Choose what is wrong with [series]; opens a pre-filled GitHub issue in the browser. */
@Composable
fun ProblemReportDialog(series: Series, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val reasons = PROBLEM_REASONS.map { stringResource(it) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.problem_title)) },
        text = {
            Column {
                reasons.forEach { reason ->
                    TextButton(onClick = {
                        val (t, b) = problemReport(series, reason)
                        Reports.openIssue(context, t, b)
                        onDismiss()
                    }, modifier = Modifier.fillMaxWidth()) { Text(reason, modifier = Modifier.fillMaxWidth()) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

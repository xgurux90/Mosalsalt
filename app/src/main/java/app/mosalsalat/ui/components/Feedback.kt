package app.mosalsalat.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.Series
import app.mosalsalat.data.UserData

/** "Loved it" / "Not for me" / "Remind me", plus when new episodes air and how popular it is. */
@Composable
fun SeriesFeedback(series: Series, user: UserData, onToggleReminder: () -> Unit, modifier: Modifier = Modifier) {
    val container = LocalContainer.current
    val rating = user.ratings[series.id] ?: 0
    val reminded = series.id in user.reminders
    val airs = series.airs?.takeIf { series.isOngoing && it.days.isNotEmpty() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(
                selected = rating > 0,
                onClick = { container.userData.rate(series.id, 1) },
                label = { Text(stringResource(R.string.rate_love)) },
                leadingIcon = { Icon(if (rating > 0) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, null, Modifier.size(18.dp)) },
            )
            FilterChip(
                selected = rating < 0,
                onClick = { container.userData.rate(series.id, -1) },
                label = { Text(stringResource(R.string.rate_dislike)) },
                leadingIcon = { Icon(if (rating < 0) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown, null, Modifier.size(18.dp)) },
            )
            if (airs != null) {
                FilterChip(
                    selected = reminded,
                    onClick = onToggleReminder,
                    label = { Text(stringResource(if (reminded) R.string.reminder_on else R.string.remind_me)) },
                    leadingIcon = {
                        Icon(if (reminded) Icons.Filled.NotificationsActive else Icons.Outlined.NotificationsNone, null, Modifier.size(18.dp))
                    },
                )
            }
        }
        airs?.let {
            Text(airsLabel(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        }
        if (series.rerun && series.isOngoing) {
            Text(stringResource(R.string.rerun_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        popularityText(series)?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "1.2M views on YouTube · +80K this week", or null without counts. */
@Composable
fun popularityText(series: Series): String? {
    if (series.views <= 0) return null
    val total = stringResource(R.string.views_count, shortCount(series.views))
    return if (series.weekViews > 0) "$total · " + stringResource(R.string.views_week, shortCount(series.weekViews)) else total
}

package app.mosalsalat.ui.components

import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.mosalsalat.ui.theme.Corners

/*
 * The app's chips: Material's, filled with a soft colour instead of drawn as an outline, so a
 * page with several of them stays calm. Import these instead of Material's.
 */

/** A choice that is on or off; the chosen one is lit in the accent colour. */
@Composable
fun FilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    androidx.compose.material3.FilterChip(
        selected = selected, onClick = onClick, label = label, modifier = modifier, enabled = enabled,
        leadingIcon = leadingIcon, trailingIcon = trailingIcon, shape = Corners.pill, border = null,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = c.surfaceContainerHighest, labelColor = c.onSurface, iconColor = c.onSurfaceVariant,
            selectedContainerColor = c.primary, selectedLabelColor = c.onPrimary,
            selectedLeadingIconColor = c.onPrimary, selectedTrailingIconColor = c.onPrimary,
        ),
    )
}

/** Something to follow: a genre, a country, a word to search for. */
@Composable
fun SuggestionChip(
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    icon: (@Composable () -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    androidx.compose.material3.SuggestionChip(
        onClick = onClick, label = label, modifier = modifier, icon = icon, shape = Corners.pill, border = null,
        colors = SuggestionChipDefaults.suggestionChipColors(
            containerColor = c.surfaceContainerHighest, labelColor = c.onSurface, iconContentColor = c.onSurfaceVariant,
        ),
    )
}

/** A small action beside other chips. */
@Composable
fun AssistChip(
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    androidx.compose.material3.AssistChip(
        onClick = onClick, label = label, modifier = modifier, leadingIcon = leadingIcon, trailingIcon = trailingIcon,
        shape = Corners.pill, border = null,
        colors = AssistChipDefaults.assistChipColors(
            containerColor = c.surfaceContainerHighest, labelColor = c.onSurface,
            leadingIconContentColor = c.onSurfaceVariant, trailingIconContentColor = c.onSurfaceVariant,
        ),
    )
}

package app.mosalsalat.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.core.Series

/**
 * [series] with its episodes: the series list at start has no episodes (they come from
 * small episode files when needed), so screens that show or play episodes load them
 * here. Returns the given series until they arrive, then the full one.
 */
@Composable
fun rememberWithEpisodes(series: Series): Series {
    val catalog = LocalContainer.current.catalog
    LaunchedEffect(series.id, series.hasEpisodes) {
        if (!series.hasEpisodes) catalog.ensureEpisodes(listOf(series.id))
    }
    val state by catalog.state.collectAsStateWithLifecycle()
    return state.index?.byId?.get(series.id)?.takeIf { it.hasEpisodes } ?: series
}

/** Loads the episodes of these series (e.g. continue watching on the home screen). */
@Composable
fun LoadEpisodes(ids: Collection<String>) {
    val catalog = LocalContainer.current.catalog
    LaunchedEffect(ids.toSet()) { catalog.ensureEpisodes(ids) }
}

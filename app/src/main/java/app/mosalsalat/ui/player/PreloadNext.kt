package app.mosalsalat.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.mosalsalat.LocalContainer
import app.mosalsalat.util.YouTubeLinks
import coil3.imageLoader
import coil3.request.ImageRequest

/**
 * In the last 90 seconds of an episode, gets ready what the next one needs, so "Up next"
 * and the switch to it don't wait for the network: its picture, and — when it belongs to
 * another series (a play queue) — that series' episode list.
 *
 * (YouTube's embedded player can't buffer a second video in advance; the player itself is
 * already kept and reused between episodes.)
 */
@Composable
fun PreloadNext(second: () -> Int, duration: () -> Int, nextVideo: String?, nextSeries: String?) {
    if (nextVideo == null) return
    val container = LocalContainer.current
    val context = LocalContext.current
    val nearEnd by remember { derivedStateOf { duration() > 60 && duration() - second() in 1..90 } }
    LaunchedEffect(nearEnd, nextVideo, nextSeries) {
        if (!nearEnd) return@LaunchedEffect
        context.imageLoader.enqueue(ImageRequest.Builder(context).data(YouTubeLinks.thumbnail(nextVideo)).build())
        nextSeries?.let { runCatching { container.catalog.ensureEpisodes(listOf(it)) } }
    }
}

package app.mosalsalat.ui.dedication

import app.mosalsalat.ui.plural
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.Series
import app.mosalsalat.ui.components.PosterImage
import app.mosalsalat.ui.components.arabesque
import app.mosalsalat.ui.theme.titleLettering
import kotlinx.coroutines.delay

/** What the two of us have watched in the app. */
private data class Together(val series: List<Series>, val episodes: Int, val hours: Int)

/**
 * A dedication to Farah: a few words about every series we watched together, the
 * posters of those series, and how much we watched.
 * [footer] adds a close button on TV.
 */
@Composable
fun DedicationContent(
    modifier: Modifier = Modifier,
    footer: (@Composable () -> Unit)? = null,
    autoScroll: Boolean = false,
) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val together = remember(state.index, user) {
        val index = state.index
        val series = user.lastWatched.entries.sortedByDescending { it.value.at }.mapNotNull { index?.byId?.get(it.key) }
        val episodes = (user.watched + user.progress.filter { it.value.pos > 60 }.keys).size
        val seconds = user.progress.entries.sumOf { (v, p) -> if (v in user.watched && p.dur > 0) p.dur.toLong() else p.pos.toLong() }
        Together(series, episodes, (seconds / 3600).toInt())
    }
    val gold = MaterialTheme.colorScheme.primary
    val heartbeat = rememberInfiniteTransition(label = "heart")
    val beat = heartbeat.animateFloat(
        1f, 1.14f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "beat",
    )

    Box(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF1C1208), MaterialTheme.colorScheme.background)))
            .arabesque(gold, 0.06f, 52.dp),
    ) {
        val scroll = rememberScrollState()
        // On TV the words roll slowly upwards, like the closing credits of a series.
        if (autoScroll) {
            LaunchedEffect(scroll.maxValue) {
                if (scroll.maxValue > 0) {
                    delay(3500)
                    scroll.animateScrollTo(scroll.maxValue, tween(scroll.maxValue * 28, easing = LinearEasing))
                }
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(vertical = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Filled.Favorite, null, tint = Color(0xFFE5484D),
                modifier = Modifier.size(54.dp).graphicsLayer { scaleX = beat.value; scaleY = beat.value },
            )
            Text(stringResource(R.string.dedication_title), style = titleLettering(60f), color = Color(0xFFF3C76A),
                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
            Text(stringResource(R.string.dedication_subtitle), style = MaterialTheme.typography.titleMedium,
                color = gold, textAlign = TextAlign.Center)
            Box(Modifier.padding(vertical = 22.dp).width(60.dp).height(2.dp).background(gold, RoundedCornerShape(1.dp)))
            Text(
                stringResource(R.string.dedication_body),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 19.sp, lineHeight = 34.sp),
                color = Color(0xFFF1E9DC),
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 620.dp).padding(horizontal = 28.dp),
            )
            if (together.series.isNotEmpty()) {
                Spacer(Modifier.height(30.dp))
                Text(stringResource(R.string.dedication_wall), style = titleLettering(30f), color = Color(0xFFF3C76A))
                Text(
                    listOf(plural(R.plurals.series_count, together.series.size, together.series.size), plural(R.plurals.episodes_count, together.episodes, together.episodes), plural(R.plurals.hours_together, together.hours, together.hours)).joinToString(" • "),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                )
                PosterWall(together.series.take(30), 104.dp)
            }
            Spacer(Modifier.height(26.dp))
            Text(stringResource(R.string.dedication_sign), style = titleLettering(36f), color = Color(0xFFF3C76A))
            Icon(Icons.Filled.Favorite, null, tint = Color(0xFFE5484D), modifier = Modifier.padding(top = 4.dp).size(22.dp))
            footer?.let {
                Spacer(Modifier.height(24.dp))
                it()
            }
        }
    }
}

/** The posters of our series, drifting slowly sideways (no focus needed on TV). */
@Composable
private fun PosterWall(series: List<Series>, width: Dp) {
    val state = rememberLazyListState()
    LaunchedEffect(series) {
        if (series.size < 4) return@LaunchedEffect
        while (true) {
            state.animateScrollBy(600f, tween(12_000, easing = LinearEasing))
            if (!state.canScrollForward) {
                delay(1500)
                state.animateScrollToItem(0)
            }
        }
    }
    LazyRow(
        state = state,
        userScrollEnabled = true,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        items(series, key = { it.id }) { s ->
            PosterImage(s, Modifier.width(width), showBadges = false)
        }
    }
}

/** Phone screen with a back arrow. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DedicationScreen(onBack: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        DedicationContent()
        IconButton(onClick = onBack, modifier = Modifier.padding(8.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = Color.White)
        }
    }
}

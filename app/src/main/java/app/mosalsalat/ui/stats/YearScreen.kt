@file:OptIn(ExperimentalMaterial3Api::class)

package app.mosalsalat.ui.stats

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mosalsalat.LocalContainer
import app.mosalsalat.R
import app.mosalsalat.core.Series
import app.mosalsalat.data.YearReview
import app.mosalsalat.ui.Nav
import app.mosalsalat.ui.components.EmptyArt
import app.mosalsalat.ui.components.EmptyState
import app.mosalsalat.ui.components.LoadEpisodes
import app.mosalsalat.ui.components.arabesque
import app.mosalsalat.ui.localNumber
import app.mosalsalat.ui.theme.titleLettering
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The year in series as one card, and a button that shares it as a picture. */
@Composable
fun YearScreen(nav: Nav) {
    val container = LocalContainer.current
    val state by container.catalog.state.collectAsStateWithLifecycle()
    val user by container.userData.data.collectAsStateWithLifecycle()
    val index = state.index
    LoadEpisodes(user.lastWatched.keys)
    val year = remember { YearReview.yearFor(System.currentTimeMillis()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.year_title)) },
                navigationIcon = {
                    IconButton(onClick = nav::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        if (index == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        val review = remember(index, user.progress, user.watched) { YearReview.of(index, user, year) }
        if (review.isEmpty) {
            Box(Modifier.fillMaxSize().padding(padding)) {
                EmptyState(stringResource(R.string.year_empty, localNumber(year)), art = EmptyArt.STATS)
            }
            return@Scaffold
        }
        YearPage(review, Modifier.padding(padding))
    }
}

@Composable
internal fun YearPage(review: YearReview, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()
    val shareTitle = stringResource(R.string.share)
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        YearCard(
            review,
            Modifier.widthIn(max = 420.dp).clip(RoundedCornerShape(24.dp)).drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            },
        )
        Button(onClick = {
            scope.launch {
                runCatching { sharePicture(context, layer.toImageBitmap().asAndroidBitmap(), "year-${review.year}", shareTitle) }
                    .onFailure { Log.w("YearCard", "could not share", it) }
            }
        }) {
            Icon(Icons.Filled.Share, null)
            Spacer(Modifier.width(8.dp))
            Text(shareTitle)
        }
        Text(stringResource(R.string.year_note), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The card itself (what gets shared): time watched, the most-watched series and the actors seen most. */
@Composable
internal fun YearCard(review: YearReview, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(
                colors.primary.copy(alpha = 0.24f).compositeOver(colors.surfaceContainer), colors.surfaceContainer, colors.background)))
            .arabesque(colors.primary, 0.06f)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.year_title), style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                Text(localNumber(review.year), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold,
                    color = colors.primary)
            }
            Text(stringResource(R.string.app_name), style = titleLettering(22f, shadow = false), color = colors.primary)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Figure(localNumber(((review.seconds + 1_800) / 3_600).toInt()), stringResource(R.string.year_hours), Modifier.weight(1f))
            Figure(localNumber(review.episodes), stringResource(R.string.stats_episodes), Modifier.weight(1f))
            Figure(localNumber(review.seriesCount), stringResource(R.string.year_series_count), Modifier.weight(1f))
        }
        Text(stringResource(R.string.year_top), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            color = colors.onSurface)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val top = review.series.take(3)
            top.forEachIndexed { i, (s, _) ->
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CardPicture(s)
                    Text(localNumber(i + 1) + ". " + s.title, style = MaterialTheme.typography.labelLarge, color = colors.onSurface,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            repeat(3 - top.size) { Spacer(Modifier.weight(1f)) }
        }
        review.series.drop(3).forEachIndexed { i, (s, _) ->
            Text(localNumber(i + 4) + ". " + s.title, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (review.people.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.year_people), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    color = colors.onSurface)
                Text(review.people.joinToString(" · "), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun Figure(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary, maxLines = 1)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** A poster that can be drawn into a picture on every Android version (hardware bitmaps can't, before Android 9). */
@Composable
private fun CardPicture(series: Series) {
    val context = LocalContext.current
    val image = series.poster ?: series.backdrop ?: series.thumb
    Box(
        Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        if (image != null) {
            AsyncImage(
                remember(image) { ImageRequest.Builder(context).data(image).allowHardware(false).build() },
                null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Saves [bitmap] in the app's cache and opens Android's share sheet with it. */
private suspend fun sharePicture(context: Context, bitmap: Bitmap, name: String, title: String) {
    val file = withContext(Dispatchers.IO) {
        val hardware = Build.VERSION.SDK_INT >= 26 && bitmap.config == Bitmap.Config.HARDWARE
        val picture = if (hardware) bitmap.copy(Bitmap.Config.ARGB_8888, false) else bitmap
        File(context.cacheDir, "share").apply { mkdirs() }.resolve("$name.png").also { f ->
            f.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = android.content.ClipData.newRawUri(name, uri)   // the share sheet shows a preview
    context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
}

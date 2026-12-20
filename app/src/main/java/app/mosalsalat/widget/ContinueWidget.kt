package app.mosalsalat.widget

import androidx.core.net.toUri
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.mosalsalat.MainActivity
import app.mosalsalat.MosalsalatApp
import app.mosalsalat.R
import app.mosalsalat.data.ContinueItem
import app.mosalsalat.data.continueWatching
import app.mosalsalat.util.YouTubeLinks
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Velvet's rose gold (the widget can't follow the app's theme). */
private val Gold = Color(0xFFECB59E)
private val Panel = Color(0xFF16181E)
private val TextMain = Color(0xFFE8E6E3)
private val TextDim = Color(0xFFB9B5AE)

/** Home-screen widget: episode pictures and progress of up to three series you're watching. */
class ContinueWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = (context.applicationContext as MosalsalatApp).container
        val index = container.catalog.state.value.index
            ?: withTimeoutOrNull(4_000) { container.catalog.state.first { it.index != null }.index }
        val items = index?.let { container.userData.data.value.continueWatching(it).take(3) }.orEmpty()
        val pictures = items.map { loadPicture(context, YouTubeLinks.thumbnail(it.ref.episode.v)) }
        provideContent { Content(context, items, pictures) }
    }

    private suspend fun loadPicture(context: Context, url: String): Bitmap? = withTimeoutOrNull(5_000) {
        val request = ImageRequest.Builder(context).data(url).size(320, 180).allowHardware(false).build()
        context.imageLoader.execute(request).image?.toBitmap()
    }

    @Composable
    private fun Content(context: Context, items: List<ContinueItem>, pictures: List<Bitmap?>) {
        Column(
            GlanceModifier
                .fillMaxSize()
                .cornerRadius(20.dp)
                .background(ColorProvider(Panel))
                .padding(12.dp)
                .clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    ImageProvider(R.drawable.ic_notification), null,
                    modifier = GlanceModifier.size(18.dp),
                    colorFilter = ColorFilter.tint(ColorProvider(Gold)),
                )
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    context.getString(R.string.row_continue),
                    style = TextStyle(color = ColorProvider(Gold), fontWeight = FontWeight.Bold, fontSize = 15.sp),
                )
            }
            Spacer(GlanceModifier.height(8.dp))
            if (items.isEmpty()) {
                Text(context.getString(R.string.widget_empty), style = TextStyle(color = ColorProvider(TextDim), fontSize = 13.sp))
            } else {
                Row(GlanceModifier.fillMaxWidth()) {
                    items.forEachIndexed { i, item ->
                        if (i > 0) Spacer(GlanceModifier.width(8.dp))
                        Card(context, item, pictures.getOrNull(i), GlanceModifier.defaultWeight())
                    }
                }
            }
        }
    }

    @Composable
    private fun Card(context: Context, item: ContinueItem, picture: Bitmap?, modifier: GlanceModifier) {
        val intent = Intent(context, MainActivity::class.java)
            .setData(("mosalsalat://play/${item.series.id}/${item.ref.episode.v}").toUri())
            .putExtra(MainActivity.EXTRA_PLAY_SERIES, item.series.id)
            .putExtra(MainActivity.EXTRA_PLAY_VIDEO, item.ref.episode.v)
        Column(modifier.clickable(actionStartActivity(intent))) {
            Box(GlanceModifier.fillMaxWidth().height(64.dp).cornerRadius(10.dp).background(ColorProvider(Color(0xFF2A2D36))),
                contentAlignment = Alignment.Center) {
                if (picture != null) {
                    Image(ImageProvider(picture), item.series.title, contentScale = ContentScale.Crop,
                        modifier = GlanceModifier.fillMaxSize().cornerRadius(10.dp))
                }
                Image(
                    ImageProvider(R.drawable.ic_widget_play), null,
                    modifier = GlanceModifier.size(26.dp),
                )
            }
            if (item.fraction > 0f) {
                Spacer(GlanceModifier.height(4.dp))
                LinearProgressIndicator(
                    progress = item.fraction,
                    modifier = GlanceModifier.fillMaxWidth().height(3.dp),
                    color = ColorProvider(Gold),
                    backgroundColor = ColorProvider(Color(0x33FFFFFF)),
                )
            }
            Spacer(GlanceModifier.height(4.dp))
            Text(item.series.title, maxLines = 1,
                style = TextStyle(color = ColorProvider(TextMain), fontWeight = FontWeight.Bold, fontSize = 12.sp))
            Text(context.getString(R.string.episode_n, item.ref.episode.n), maxLines = 1,
                style = TextStyle(color = ColorProvider(TextDim), fontSize = 11.sp))
        }
    }
}

class ContinueWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ContinueWidget()
}

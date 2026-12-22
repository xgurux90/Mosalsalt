package app.mosalsalat.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.mosalsalat.MainActivity
import app.mosalsalat.MosalsalatApp
import app.mosalsalat.R
import app.mosalsalat.core.CatalogIndex
import app.mosalsalat.core.Series
import app.mosalsalat.data.UserData
import app.mosalsalat.data.newEpisodes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What the widget shows: series of My List with new episodes, and else which one is due next. */
internal data class NewInList(val fresh: List<Pair<Series, Int>>, val next: Pair<Series, Long>?)

/** The [limit] series of My List whose new episodes came last; [NewInList.next] only when there are none. */
internal fun newInList(index: CatalogIndex, user: UserData, nowSeconds: Long, limit: Int = 3): NewInList {
    val mine = user.myList.keys.mapNotNull { index.byId[it] }
    val fresh = mine.map { it to user.newEpisodes(it) }.filter { it.second > 0 }.sortedByDescending { it.first.updatedAt }.take(limit)
    val next = if (fresh.isNotEmpty()) null
    else mine.mapNotNull { s -> s.airs?.nextAfter(nowSeconds)?.let { s to it } }.minByOrNull { it.second }
    return NewInList(fresh, next)
}

/** Home-screen widget: up to three series of My List with new episodes. */
class NewEpisodesWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = (context.applicationContext as MosalsalatApp).container
        val index = container.catalog.state.value.index
            ?: withTimeoutOrNull(4_000) { container.catalog.state.first { it.index != null }.index }
        val now = System.currentTimeMillis() / 1000
        val shown = index?.let { newInList(it, container.userData.data.value, now) } ?: NewInList(emptyList(), null)
        val pictures = shown.fresh.map { (s, _) -> loadPicture(context, s.poster ?: s.backdrop ?: s.thumb, 240, 240) }
        provideContent { Content(context, shown, pictures) }
    }

    @Composable
    private fun Content(context: Context, shown: NewInList, pictures: List<Bitmap?>) {
        val myList = Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_MY_LIST)
        WidgetFrame(context, R.string.widget_new_title, myList) {
            if (shown.fresh.isEmpty()) {
                val dim = TextStyle(color = ColorProvider(TextDim), fontSize = 13.sp)
                Text(context.getString(R.string.widget_new_empty), style = dim)
                shown.next?.let { (s, at) ->
                    Spacer(GlanceModifier.height(4.dp))
                    Text(context.getString(R.string.widget_new_next, s.title, dayAndTime(at)),
                        style = TextStyle(color = ColorProvider(TextMain), fontSize = 13.sp))
                }
            } else {
                Row(GlanceModifier.fillMaxWidth()) {
                    shown.fresh.forEachIndexed { i, (s, n) ->
                        if (i > 0) Spacer(GlanceModifier.width(8.dp))
                        Card(context, s, n, pictures.getOrNull(i), GlanceModifier.defaultWeight())
                    }
                }
            }
        }
    }

    @Composable
    private fun Card(context: Context, series: Series, count: Int, picture: Bitmap?, modifier: GlanceModifier) {
        val intent = Intent(context, MainActivity::class.java)
            .setData("mosalsalat://new/${series.id}".toUri())   // one intent per series
            .putExtra(MainActivity.EXTRA_SERIES_ID, series.id)
        Column(modifier.clickable(actionStartActivity(intent))) {
            Box(GlanceModifier.fillMaxWidth().height(76.dp).cornerRadius(10.dp).background(ColorProvider(PictureGround))) {
                if (picture != null) {
                    Image(ImageProvider(picture), series.title, contentScale = ContentScale.Crop,
                        modifier = GlanceModifier.fillMaxSize().cornerRadius(10.dp))
                }
            }
            Spacer(GlanceModifier.height(4.dp))
            Text(series.title, maxLines = 1,
                style = TextStyle(color = ColorProvider(TextMain), fontWeight = FontWeight.Bold, fontSize = 12.sp))
            Text(context.resources.getQuantityString(R.plurals.new_episodes_badge, count, count), maxLines = 1,
                style = TextStyle(color = ColorProvider(Gold), fontSize = 11.sp))
        }
    }

    /** "Thu 9:00 PM". */
    private fun dayAndTime(epochSeconds: Long): String {
        val date = Date(epochSeconds * 1000)
        return SimpleDateFormat("EEEE", Locale.getDefault()).format(date) + " " +
            DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(date)
    }
}

class NewEpisodesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NewEpisodesWidget()
}

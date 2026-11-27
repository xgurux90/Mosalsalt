package app.mosalsalat.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.mosalsalat.MainActivity
import app.mosalsalat.MosalsalatApp
import app.mosalsalat.R
import app.mosalsalat.data.ContinueItem
import app.mosalsalat.data.continueWatching
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Home-screen widget: the next episode of up to three series you're watching. */
class ContinueWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = (context.applicationContext as MosalsalatApp).container
        val index = container.catalog.state.value.index
            ?: withTimeoutOrNull(4_000) { container.catalog.state.first { it.index != null }.index }
        val items = index?.let { container.userData.data.value.continueWatching(it).take(3) }.orEmpty()
        provideContent { Content(context, items) }
    }

    @Composable
    private fun Content(context: Context, items: List<ContinueItem>) {
        Column(
            GlanceModifier
                .fillMaxSize()
                .cornerRadius(18.dp)
                .background(ColorProvider(Color(0xFF16181E)))
                .padding(12.dp)
                .clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
        ) {
            Text(
                context.getString(R.string.row_continue),
                style = TextStyle(color = ColorProvider(Color(0xFFE2A63B)), fontWeight = FontWeight.Bold, fontSize = 15.sp),
            )
            Spacer(GlanceModifier.height(6.dp))
            if (items.isEmpty()) {
                Text(context.getString(R.string.widget_empty),
                    style = TextStyle(color = ColorProvider(Color(0xFFB9B5AE)), fontSize = 13.sp))
            }
            items.forEach { item ->
                val intent = Intent(context, MainActivity::class.java)
                    .setData(Uri.parse("mosalsalat://play/${item.series.id}/${item.ref.episode.v}"))
                    .putExtra(MainActivity.EXTRA_PLAY_SERIES, item.series.id)
                    .putExtra(MainActivity.EXTRA_PLAY_VIDEO, item.ref.episode.v)
                Column(GlanceModifier.fillMaxWidth().padding(vertical = 4.dp).clickable(actionStartActivity(intent))) {
                    Text(item.series.title, maxLines = 1,
                        style = TextStyle(color = ColorProvider(Color(0xFFE8E6E3)), fontWeight = FontWeight.Medium, fontSize = 14.sp))
                    Text("▶ " + context.getString(R.string.episode_n, item.ref.episode.n), maxLines = 1,
                        style = TextStyle(color = ColorProvider(Color(0xFFB9B5AE)), fontSize = 12.sp))
                }
            }
        }
    }
}

class ContinueWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ContinueWidget()
}

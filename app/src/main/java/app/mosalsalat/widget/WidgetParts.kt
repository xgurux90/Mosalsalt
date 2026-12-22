package app.mosalsalat.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.mosalsalat.R
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.withTimeoutOrNull

/** Velvet's rose gold (a widget can't follow the app's theme). */
internal val Gold = Color(0xFFECB59E)
internal val Panel = Color(0xFF16181E)
internal val TextMain = Color(0xFFE8E6E3)
internal val TextDim = Color(0xFFB9B5AE)
internal val PictureGround = Color(0xFF2A2D36)

/** Both home-screen widgets with the latest data (called when the app is left and after a background refresh). */
suspend fun updateWidgets(context: Context) {
    runCatching { ContinueWidget().updateAll(context) }
    runCatching { NewEpisodesWidget().updateAll(context) }
}

internal suspend fun loadPicture(context: Context, url: String?, width: Int = 320, height: Int = 180): Bitmap? {
    url ?: return null
    return withTimeoutOrNull(5_000) {
        val request = ImageRequest.Builder(context).data(url).size(width, height).allowHardware(false).build()
        context.imageLoader.execute(request).image?.toBitmap()
    }
}

/** The dark panel both widgets are drawn on, headed by the app's mark and a title; a tap anywhere opens [open]. */
@Composable
internal fun WidgetFrame(context: Context, @StringRes title: Int, open: Intent, content: @Composable () -> Unit) {
    Column(
        GlanceModifier
            .fillMaxSize()
            .cornerRadius(20.dp)
            .background(ColorProvider(Panel))
            .padding(12.dp)
            .clickable(actionStartActivity(open)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                ImageProvider(R.drawable.ic_notification), null,
                modifier = GlanceModifier.size(18.dp),
                colorFilter = ColorFilter.tint(ColorProvider(Gold)),
            )
            Spacer(GlanceModifier.width(6.dp))
            Text(
                context.getString(title),
                style = TextStyle(color = ColorProvider(Gold), fontWeight = FontWeight.Bold, fontSize = 15.sp),
            )
        }
        Spacer(GlanceModifier.height(8.dp))
        content()
    }
}

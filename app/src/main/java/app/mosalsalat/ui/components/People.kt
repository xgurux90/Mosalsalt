package app.mosalsalat.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.palette.graphics.Palette
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Round photo of an actor, or their initials when there is no photo. */
@Composable
fun PersonAvatar(name: String, photo: String?, size: Dp, modifier: Modifier = Modifier) {
    val palette = listOf(Color(0xFF4A3510), Color(0xFF12413D), Color(0xFF3B2A4D), Color(0xFF4D2A2A), Color(0xFF233B4D))
    val bg = palette[(name.hashCode() and 0x7fffffff) % palette.size]
    Box(
        modifier.size(size).clip(CircleShape).shimmer(),
        contentAlignment = Alignment.Center,
    ) {
        if (photo != null) {
            AsyncImage(photo, name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Box(Modifier.fillMaxSize().clip(CircleShape).then(Modifier), contentAlignment = Alignment.Center) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) { drawCircle(bg) }
                Text(
                    name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1) },
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value / 3).sp,
                )
            }
        }
    }
}

/** Horizontal row of cast members with photos. */
@Composable
fun PeopleRow(names: List<String>, photos: Map<String, String>, onClick: (String) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(names, key = { it }) { name ->
            Column(
                Modifier.width(76.dp).clip(MaterialTheme.shapes.small).clickable { onClick(name) }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PersonAvatar(name, photos[name], 64.dp)
                Text(
                    name,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/** Colours already worked out, so moving back and forth doesn't redo the work. */
private val colorCache = object : LinkedHashMap<String, Color>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Color>?) = size > 300
}

/** Main colour of an image (for tinting a screen), animated when it arrives. */
@Composable
fun rememberImageColor(url: String?, fallback: Color, vivid: Boolean = false, known: Int? = null): Color {
    val context = LocalContext.current
    val cacheKey = "$url|$vivid"
    // Start from the colour the catalog measured (darkened for backgrounds), not grey.
    val start = known?.let {
        val c = Color(0xFF000000.toInt() or it)
        if (vivid) c else androidx.compose.ui.graphics.lerp(c, Color.Black, 0.45f)
    }
    var color by remember(url, vivid) { mutableStateOf(colorCache[cacheKey] ?: start ?: fallback) }
    LaunchedEffect(url, vivid) {
        if (url == null || colorCache.containsKey(cacheKey)) return@LaunchedEffect
        val request = ImageRequest.Builder(context).data(url).allowHardware(false).size(96).build()
        val bitmap = context.imageLoader.execute(request).image?.toBitmap() ?: return@LaunchedEffect
        val palette = withContext(Dispatchers.Default) { Palette.from(bitmap).generate() }
        val swatch = if (vivid) {
            palette.vibrantSwatch ?: palette.lightVibrantSwatch ?: palette.mutedSwatch ?: palette.dominantSwatch
        } else {
            palette.darkVibrantSwatch ?: palette.darkMutedSwatch ?: palette.dominantSwatch
        }
        swatch?.let {
            color = Color(it.rgb)
            colorCache[cacheKey] = color
        }
    }
    return animateColorAsState(color, tween(600), label = "image-color").value
}

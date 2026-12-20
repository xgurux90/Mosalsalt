package app.mosalsalat.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mosalsalat.core.Series
import app.mosalsalat.ui.currentLocale
import app.mosalsalat.ui.theme.PlexArabic
import app.mosalsalat.ui.theme.TitleFont

/**
 * A big outlined rank number, drawn behind the posters of a Top 10 row: the theme's accent
 * outline over a soft solid fill, in the app language's digits (١ ٢ ٣ in Arabic).
 */
@Composable
fun RankNumber(rank: Int, modifier: Modifier = Modifier, size: TextUnit = 112.sp) {
    val locale = currentLocale()
    val arabic = locale.language == "ar"
    // A direct digit swap: cheaper than loading the system number formatter on the first frame.
    val text = remember(rank, arabic) {
        val digits = rank.toString()
        if (arabic) String(CharArray(digits.length) { '\u0660' + (digits[it] - '0') }) else digits
    }
    val font = if (arabic) TitleFont else PlexArabic
    val colors = MaterialTheme.colorScheme
    val base = TextStyle(fontSize = size, fontFamily = font, fontWeight = FontWeight.Black, lineHeight = size)
    Box(modifier) {
        // Fill first (a dark tint of the accent over the page), the outline on top.
        Text(
            text,
            modifier = Modifier.clearAndSetSemantics {},   // the outline below reads the number
            softWrap = false, maxLines = 1, overflow = TextOverflow.Visible,
            style = base.copy(
                color = colors.primary.copy(alpha = 0.18f).compositeOver(colors.background),
            ),
        )
        Text(text, style = base.copy(color = colors.primary, drawStyle = Stroke(width = 5f)),
            softWrap = false, maxLines = 1, overflow = TextOverflow.Visible)
    }
}

/** "Most watched this week": posters that overlap big rank numbers, 1 to 10. */
@Composable
fun Top10Row(title: String, series: List<Series>, onOpen: (Series, String) -> Unit, posterWidth: Dp = 108.dp) {
    if (series.isEmpty()) return
    SectionHeader(title)
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(series, key = { _, s -> s.id }, contentType = { _, _ -> "top10" }) { i, s ->
            val key = "top10/${s.id}"
            // The number sits at the start; the poster covers its far side.
            Box(Modifier.width(posterWidth + 46.dp)) {
                RankNumber(i + 1, modifier = Modifier.align(Alignment.BottomStart).padding(bottom = 34.dp))
                PosterCard(s, onClick = { onOpen(s, key) }, width = posterWidth, sharedKey = key,
                    modifier = Modifier.align(Alignment.TopEnd))
            }
        }
    }
}

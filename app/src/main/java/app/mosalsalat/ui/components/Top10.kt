package app.mosalsalat.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mosalsalat.core.Series

/** A big outlined rank number, as drawn beside the posters of a Top 10 row. */
@Composable
fun RankNumber(rank: Int, modifier: Modifier = Modifier, size: TextUnit = 96.sp) {
    val outline = MaterialTheme.colorScheme.primary
    Box(modifier) {
        // Outline drawn under a dark fill: readable on any background.
        Text(
            rank.toString(),
            style = TextStyle(fontSize = size, fontWeight = FontWeight.Black, color = outline, drawStyle = Stroke(width = 6f)),
        )
        Text(
            rank.toString(),
            modifier = Modifier.clearAndSetSemantics {},   // the outline above already reads the number
            style = TextStyle(
                fontSize = size, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.background,
                shadow = Shadow(Color(0x66000000), Offset(0f, 4f), 8f),
            ),
        )
    }
}

/** "Most watched this week": posters with large rank numbers, 1 to 10. */
@Composable
fun Top10Row(title: String, series: List<Series>, onOpen: (Series, String) -> Unit, posterWidth: Dp = 108.dp) {
    if (series.isEmpty()) return
    SectionHeader(title)
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        itemsIndexed(series, key = { _, s -> s.id }, contentType = { _, _ -> "top10" }) { i, s ->
            val key = "top10/${s.id}"
            Row(verticalAlignment = Alignment.Bottom) {
                RankNumber(i + 1, modifier = Modifier.offset(x = 10.dp).padding(bottom = 30.dp))
                PosterCard(s, onClick = { onOpen(s, key) }, width = posterWidth, sharedKey = key)
            }
        }
    }
}

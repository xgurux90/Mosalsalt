package app.mosalsalat.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** The app's corner sizes: every rounded thing uses one of these. */
object Corners {
    /** Small marks on pictures. */
    val tag = RoundedCornerShape(6.dp)

    /** Posters, pictures, list rows, keys. */
    val card = RoundedCornerShape(12.dp)

    /** Buttons, blocks of the page, tiles. */
    val panel = RoundedCornerShape(16.dp)

    /** Sheets, dialogs, the bottom bar. */
    val sheet = RoundedCornerShape(24.dp)

    /** Fully round ends. */
    val pill = RoundedCornerShape(50)
}

internal val AppShapes = Shapes(
    extraSmall = Corners.tag,
    small = Corners.card,
    medium = Corners.card,
    large = Corners.panel,
    extraLarge = Corners.sheet,
)

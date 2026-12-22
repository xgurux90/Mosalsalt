package app.mosalsalat.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.mosalsalat.R

/**
 * The parts of Home that can be moved or hidden (Settings > Arrange Home), on phone and TV.
 * The banner at the top stays where it is. A part added in a later version goes where it is
 * in [DEFAULT], next to the part it follows there.
 */
object HomeSections {
    const val CONTINUE = "continue"
    const val ALMOST = "almost"
    const val MY_LIST = "mylist"
    const val TOP10 = "top10"
    const val FOR_YOU = "foryou"
    const val NEW = "new"
    const val KINDS = "kinds"
    const val RAMADAN = "ramadan"
    const val CLASSICS = "classics"
    const val COUNTRIES = "countries"
    const val WORLD = "world"
    const val TOP = "top"
    const val ONGOING = "ongoing"
    const val GENRES = "genres"
    const val MOODS = "moods"
    const val SHORT = "short"
    const val DECADES = "decades"

    val DEFAULT = listOf(CONTINUE, ALMOST, MY_LIST, TOP10, FOR_YOU, NEW, KINDS, RAMADAN, CLASSICS, COUNTRIES, WORLD, TOP,
        ONGOING, GENRES, MOODS, SHORT, DECADES)

    /** Parts the phone Home has (the TV has no "ongoing", "short" or "decades" rows; the phone no "kinds"). */
    val PHONE = DEFAULT - KINDS
    val TV = DEFAULT - setOf(ONGOING, SHORT, DECADES)

    /** Saved order (Settings) and hidden parts; read by both Homes. */
    var order by mutableStateOf(DEFAULT)
    var hidden by mutableStateOf(emptySet<String>())

    /** [saved] with unknown keys dropped and missing ones put back after the part they follow by default. */
    fun ordered(saved: List<String>): List<String> {
        val out = saved.filter { it in DEFAULT }.distinct().toMutableList()
        DEFAULT.forEachIndexed { i, key ->
            if (key in out) return@forEachIndexed
            val before = DEFAULT.subList(0, i).lastOrNull { it in out }
            out.add(if (before == null) 0 else out.indexOf(before) + 1, key)
        }
        return out
    }

    /** Where a TV row (its key) belongs. */
    fun ofTvRow(rowKey: String): String = when {
        rowKey == "loved" -> FOR_YOU
        rowKey.startsWith("kind-") -> KINDS
        rowKey.startsWith("world-") -> WORLD
        rowKey.startsWith("country-") -> COUNTRIES
        rowKey.startsWith("genre-") -> GENRES
        rowKey.startsWith("mood-") -> MOODS
        else -> rowKey
    }

    fun title(key: String): Int = when (key) {
        CONTINUE -> R.string.row_continue
        ALMOST -> R.string.row_almost_done
        MY_LIST -> R.string.section_mylist
        TOP10 -> R.string.row_top10
        FOR_YOU -> R.string.section_for_you
        NEW -> R.string.row_new_week
        KINDS -> R.string.section_kinds
        RAMADAN -> R.string.section_ramadan
        CLASSICS -> R.string.row_cartoon_classics
        COUNTRIES -> R.string.section_countries
        WORLD -> R.string.section_world
        TOP -> R.string.row_top_rated
        ONGOING -> R.string.row_ongoing
        GENRES -> R.string.row_genres
        MOODS -> R.string.section_moods
        SHORT -> R.string.row_short
        else -> R.string.section_decades
    }
}

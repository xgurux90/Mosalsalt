package app.mosalsalat.core

import kotlin.math.PI
import kotlin.math.cos

/**
 * The moon as it looks on an evening, from how many days old it is. Ramadan starts with a new
 * moon, so the season's own (announced) first day gives the age: no date of its own is used.
 */
object Moon {
    /** Days from one new moon to the next. */
    const val MONTH = 29.53

    /** Age in days on the evening of [today]: about a day and a half on Ramadan's first evening. */
    fun age(season: RamadanSeason, today: Long): Double {
        val a = (today - RamadanSeason.epochDay(season.start) + 1.5) % MONTH
        return if (a < 0) a + MONTH else a
    }

    /** How much of the disc is lit: 0 new, 1 full. */
    fun lit(age: Double): Double = (1 - cos(2 * PI * age / MONTH)) / 2

    /** Growing (lit on the right, seen from the Arab world) or shrinking (lit on the left). */
    fun growing(age: Double): Boolean = age < MONTH / 2
}

/** Nights of the season: 29 or 30. */
val RamadanSeason.nights: Int
    get() = (RamadanSeason.epochDay(end) - RamadanSeason.epochDay(start) + 1).toInt()

/** Lanterns lit by [today]: none before the season, one more each night, all of them after it. */
fun RamadanSeason.lanternsLit(today: Long): Int = when (phase(today)) {
    RamadanSeason.Phase.BEFORE -> 0
    RamadanSeason.Phase.DURING -> night(today).coerceIn(1, nights)
    RamadanSeason.Phase.AFTER -> nights
}

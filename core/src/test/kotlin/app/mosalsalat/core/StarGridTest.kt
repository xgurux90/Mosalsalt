package app.mosalsalat.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StarGridTest {
    @Test fun rowsOfAboutTheSameLength() {
        assertEquals(1 to 10, StarGrid.of(10)!!.let { it.rows to it.columns })
        assertEquals(2 to 8, StarGrid.of(15)!!.let { it.rows to it.columns })
        assertEquals(3 to 10, StarGrid.of(30)!!.let { it.rows to it.columns })
        assertEquals(3 to 11, StarGrid.of(31)!!.let { it.rows to it.columns })
        assertEquals(5 to 12, StarGrid.of(60)!!.let { it.rows to it.columns })
    }

    @Test fun onlyWhatFitsAtAGlance() {
        assertNull(StarGrid.of(0)); assertNull(StarGrid.of(1)); assertNull(StarGrid.of(61)); assertNull(StarGrid.of(400))
    }

    @Test fun everyEpisodeHasItsPlace() {
        for (n in StarGrid.MIN..StarGrid.MAX) {
            val g = StarGrid.of(n)!!
            val places = (0 until n).map { g.row(it) to g.column(it) }
            assertEquals(n, places.toSet().size)
            assertTrue(places.all { (r, c) -> r < g.rows && c < g.columns }, "$n")
            assertTrue(places.last().first == g.rows - 1, "$n: no empty row")
        }
    }

    @Test fun linksJoinNeighboursOnly() {
        val g = StarGrid.of(15)!!   // 8 + 7
        assertTrue(g.links().all { (a, b) -> b < 15 && (b - a == 1 && g.row(a) == g.row(b) || b - a == 8) })
        assertEquals(7 + 6 + 7, g.links().size)
    }
}

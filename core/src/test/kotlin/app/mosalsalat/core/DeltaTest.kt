package app.mosalsalat.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class DeltaTest {
    private fun s(id: String, updated: Long, title: String = id) = Series(id = id, title = title, updatedAt = updated)

    @Test fun appliesChangesAndRemovals() {
        val base = Catalog(generatedAt = "T1", people = mapOf("a" to "1"), series = listOf(s("1", 30), s("2", 20), s("3", 10)))
        val delta = CatalogDelta(
            base = "T1", generatedAt = "T2", people = mapOf("b" to "2"),
            series = listOf(s("2", 40, "new title"), s("4", 5)), removed = listOf("3"),
        )
        val out = base.withDelta(delta)
        assertEquals(listOf("2", "1", "4"), out.series.map { it.id })
        assertEquals("new title", out.series.first().title)
        assertEquals(mapOf("a" to "1", "b" to "2"), out.people)
        assertEquals("T2", out.generatedAt)
    }

    @Test fun ignoresADeltaForAnotherBase() {
        val base = Catalog(generatedAt = "T1", series = listOf(s("1", 1)))
        assertSame(base, base.withDelta(CatalogDelta(base = "T0", series = listOf(s("9", 9)))))
    }

    @Test fun parsesThePipelineFormat() {
        val d = CatalogDelta.parse("""{"version":1,"base":"T1","generatedAt":"T2","channels":[],"people":{},
            "series":[{"id":"x","title":"t","seasons":[]}],"removed":["y"]}""".byteInputStream())
        assertEquals("x", d.series.single().id)
        assertEquals(listOf("y"), d.removed)
    }
}

package app.mosalsalat.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The catalog job (Python, cbor2) writes the series list and episode files in CBOR;
 * these bytes were produced by it, so the app must read them exactly.
 */
class CborTest {
    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private val index = hex(
        "a56776657273696f6e016b67656e6572617465644174625431686368616e6e656c7381a362696463554331657469746c6568d982d986d8a7d8a9" +
            "69636f756e7472696573816253596670656f706c65a16dd8aad98ad98520d8add8b3d9867168747470733a2f2f696d672f702e6a70676673" +
            "657269657381ac6269646b7338623033386635373935657469746c656ad8a7d984d986d8afd98566726174696e67fb401c00000000000064" +
            "796561721907e069636f756e7472696573816253596673746174757368636f6d706c657465646b696e646673657269657365766965777" +
            "31b0000001cbe991a14656f6c646572006c756e6b6e6f776e4669656c648201026461697273a36464617973820003616812616d181e6773" +
            "6561736f6e7381a3616e016a706c61796c697374496463504c316163181e",
    )
    private val shard = hex(
        "a2646261736562543166736572696573a16b733862303338663537393581a3616e016a706c61796c697374496463504c316865706973" +
            "6f64657382a6617663616263616e016164190a8c61701a59682f0061746ad8b9d986d988d8a7d986617368d985d984d8aed8b5a3617663" +
            "646566616e02617801",
    )

    @Test fun readsTheSeriesList() {
        val c = Catalog.parseCbor(index)
        val s = c.series.single()
        assertEquals("T1", c.generatedAt)
        assertEquals("الندم", s.title)
        assertEquals(7.0, s.rating)
        assertEquals(123456789012L, s.views)
        assertEquals(listOf(0, 3), s.airs?.days)
        assertEquals(30, s.episodeCount)        // from the season's count, episodes not loaded yet
        assertFalse(s.hasEpisodes)
        assertEquals("https://img/p.jpg", c.people["تيم حسن"])
    }

    @Test fun readsAnEpisodeFile() {
        val sh = EpisodeShard.parseCbor(shard)
        assertEquals("T1", sh.base)
        val eps = sh.series.getValue("s8b038f5795").single().episodes
        assertEquals(listOf("abc", "def"), eps.map { it.v })
        assertEquals("عنوان", eps[0].title)
        assertEquals(1_500_000_000L, eps[0].p)
        assertFalse(eps[1].embeddable)
        assertEquals("8b", EpisodeShard.of("s8b038f5795"))
        val full = Catalog.parseCbor(index).series.single().copy(seasons = sh.series.getValue("s8b038f5795"))
        assertTrue(full.hasEpisodes)
        assertEquals("def", full.episodeAfter("abc")?.episode?.v)
        assertEquals(1, full.indexOf("def"))
    }
}

class PeopleShardTest {
    @org.junit.Test
    fun shardMatchesTheCatalogJob() {
        // pipeline: hashlib.md5("عادل إمام".encode()).hexdigest()[:2]
        org.junit.Assert.assertEquals("9a", PeopleShard.of("عادل إمام"))
    }

    @org.junit.Test
    fun age() {
        org.junit.Assert.assertEquals(86, PersonInfo(born = "1940-05-17").age("2026-12-03"))
        org.junit.Assert.assertEquals(85, PersonInfo(born = "1940-12-17").age("2026-12-03"))
        org.junit.Assert.assertEquals(58, PersonInfo(born = "1946-11-18", died = "2005-03-27").age("2026-12-03"))
        org.junit.Assert.assertEquals(59, PersonInfo(born = "1946", died = "2005").age("2026-12-03"))
        org.junit.Assert.assertNull(PersonInfo(bio = "x").age("2026-12-03"))
    }
}

package app.mosalsalat.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class NumbersTest {
    private val arabic = '\u0660'

    @Test fun bigCountsUseTheRightUnit() {
        assertEquals("950" to CountUnit.ONE, compactCount(950, '0'))
        assertEquals("12" to CountUnit.THOUSAND, compactCount(12_345, '0'))
        assertEquals("1.2" to CountUnit.MILLION, compactCount(1_234_567, '0'))
        assertEquals("2" to CountUnit.MILLION, compactCount(2_000_000, '0'))
        assertEquals("5" to CountUnit.BILLION, compactCount(4_990_200_000, '0'))
        assertEquals("1" to CountUnit.BILLION, compactCount(999_990_000, '0'))   // not "1000 million"
    }

    @Test fun arabicDigits() {
        assertEquals("٢٠٢٥", withDigits("2025", arabic))
        assertEquals("٨٫٤", oneDecimal(8.4, arabic))
        assertEquals("٨٫٠", oneDecimal(8.0, arabic))
        assertEquals("١٫٢" to CountUnit.MILLION, compactCount(1_234_567, arabic))
        assertEquals("2025", withDigits("2025", '0'))
    }

    @Test fun missingEpisodesAreCounted() {
        assertEquals(5, missingCount("12-15, 20"))
        assertEquals(1, missingCount("7"))
        assertEquals(0, missingCount(null))
    }
}

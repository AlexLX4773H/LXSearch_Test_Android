package com.example.lxsearch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CellValueTest {

    @Test
    fun parsesReadableSizes() {
        assertEquals(15360.0, parseSize("15.0 KB")!!, 0.001)
        assertEquals(2.5 * 1024 * 1024, parseSize("2.5 MB")!!, 0.001)
        assertEquals(0.0, parseSize("0.0 B")!!, 0.001)
        assertEquals(1024.0 * 1024 * 1024, parseSize("1 gb")!!, 0.001)
        assertNull(parseSize("15 KBs"))
        assertNull(parseSize("KB"))
        assertNull(parseSize(""))
    }

    @Test
    fun parsesPlainNumbers() {
        assertEquals(12.0, parseNumber("12")!!, 0.0)
        assertEquals(-3.0, parseNumber("-3")!!, 0.0)
        assertEquals(1234.0, parseNumber("1,234")!!, 0.0)
        assertEquals(1.25, parseNumber(" 1.25 ")!!, 0.0)
        assertNull(parseNumber("1.2.3"))
        assertNull(parseNumber("12a"))
        assertNull(parseNumber(""))
    }

    @Test
    fun detectsColumnKinds() {
        assertEquals(ColumnKind.SIZE, detectColumnKind(listOf("15.0 KB", "", "2.0 MB")))
        assertEquals(ColumnKind.NUMBER, detectColumnKind(listOf("1", "20", "", "3.5")))
        assertEquals(ColumnKind.TEXT, detectColumnKind(listOf("1", "twenty")))
        assertEquals(ColumnKind.TEXT, detectColumnKind(listOf("", " ")))
    }

    private val kb = 1024.0
    private val mb = 1024.0 * 1024

    private fun assertRange(min: Double?, max: Double?, inSizeUnits: Boolean, actual: NumberRange?) {
        assertNotNull(actual)
        if (min == null) assertNull(actual!!.min) else assertEquals(min, actual!!.min!!, 0.001)
        if (max == null) assertNull(actual.max) else assertEquals(max, actual.max!!, 0.001)
        assertEquals(inSizeUnits, actual.inSizeUnits)
    }

    @Test
    fun readsARangeOfPlainNumbers() {
        assertRange(2.0, 5.0, false, parseRange("2", "5"))
        assertRange(1234.0, 1250.5, false, parseRange(" 1,234 ", "1250.5"))
    }

    @Test
    fun readsARangeOfSizes() {
        assertRange(3.12 * kb, 35 * mb, true, parseRange("3.12 KB", "35MB"))
        assertRange(512.0, 1024 * mb, true, parseRange("512 b", "1 gb"))
    }

    @Test
    fun aBareNumberTakesTheOtherBoxsUnit() {
        assertRange(2 * mb, 5 * mb, true, parseRange("2", "5 MB"))
        assertRange(2 * kb, 3 * kb, true, parseRange("2 kb", "3"))
    }

    @Test
    fun anEmptyBoxLeavesThatEndOpen() {
        assertRange(10.0, null, false, parseRange("10", ""))
        assertRange(null, 2 * mb, true, parseRange(" ", "2 MB"))
        assertRange(null, null, false, parseRange("", ""))
    }

    @Test
    fun fromLargerThanToIsSwapped() {
        assertRange(2.0, 9.0, false, parseRange("9", "2"))
        assertRange(1 * mb, 3 * mb, true, parseRange("3 MB", "1 MB"))
    }

    @Test
    fun anUnreadableBoxMakesTheRangeUnreadable() {
        assertNull(parseRange("3 KBs", ""))
        assertNull(parseRange("abc", "5"))
        assertNull(parseRange("1", "1.2.3"))
    }

    @Test
    fun describesARange() {
        assertEquals("Between 2 and 5", describeRange(NumberRange(2.0, 5.0, false), ColumnKind.NUMBER))
        assertEquals("At least 1,234", describeRange(NumberRange(1234.0, null, false), ColumnKind.NUMBER))
        assertEquals("At most 2.5", describeRange(NumberRange(null, 2.5, false), ColumnKind.NUMBER))
        assertEquals("Any value", describeRange(NumberRange(null, null, false), ColumnKind.NUMBER))
        assertEquals(
            "Between 3.12 KB and 35.0 MB",
            describeRange(NumberRange(3.12 * kb, 35 * mb, true), ColumnKind.SIZE),
        )
        // Size columns always read as sizes; number columns do when a unit was typed (raw byte counts).
        assertEquals("Between 2.0 B and 5.0 B", describeRange(NumberRange(2.0, 5.0, false), ColumnKind.SIZE))
        assertEquals("At least 3.0 KB", describeRange(NumberRange(3 * kb, null, true), ColumnKind.NUMBER))
    }
}

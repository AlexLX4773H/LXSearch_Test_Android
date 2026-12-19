package com.example.lxsearch.core

import org.junit.Assert.assertEquals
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
}

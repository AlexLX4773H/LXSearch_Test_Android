package com.example.lxsearch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalOrderTest {

    private fun sorted(vararg names: String) = names.toList().sortedWith(NaturalOrderComparator)

    @Test
    fun unpaddedNumbersSortNumerically() {
        assertEquals(listOf("1.jpg", "2.jpg", "3.jpg", "10.jpg", "11.jpg", "100.jpg"),
            sorted("10.jpg", "100.jpg", "2.jpg", "1.jpg", "11.jpg", "3.jpg"))
    }

    @Test
    fun paddedNumbersSortTheSame() {
        assertEquals(listOf("01.png", "02.png", "09.png", "10.png"), sorted("10.png", "02.png", "09.png", "01.png"))
    }

    @Test
    fun mixedPaddingInterleavesByValue() {
        assertEquals(listOf("1", "02", "3", "010"), sorted("010", "3", "02", "1"))
    }

    @Test
    fun prefixedNames() {
        assertEquals(listOf("page_9.jpg", "page_10.jpg", "page_100.jpg"), sorted("page_100.jpg", "page_10.jpg", "page_9.jpg"))
    }

    @Test
    fun textComparesCaseInsensitively() {
        assertEquals(listOf("a2", "B1", "b3"), sorted("b3", "B1", "a2"))
    }

    @Test
    fun equalValueTieBreakIsStableAndTotal() {
        assertTrue(NaturalOrderComparator.compare("1", "01") < 0)
        assertTrue(NaturalOrderComparator.compare("01", "1") > 0)
        assertEquals(0, NaturalOrderComparator.compare("x01", "x01"))
    }

    @Test
    fun hugeDigitRunsDoNotOverflow() {
        assertEquals(listOf("99999999999999999999", "100000000000000000000"),
            sorted("100000000000000000000", "99999999999999999999"))
    }

    @Test
    fun shorterPrefixFirst() {
        assertEquals(listOf("page", "page1", "page2"), sorted("page2", "page1", "page"))
    }
}

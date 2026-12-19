package com.example.lxsearch.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SelectionRangeTest {

    private val keys = listOf("a", "b", "c", "d", "e", "f")

    @Test
    fun twoPicksFillTheGap() {
        assertEquals(setOf("b", "c", "d", "e"), selectRange(keys, setOf("b", "e")))
    }

    @Test
    fun pickOrderDoesNotMatter() {
        assertEquals(selectRange(keys, linkedSetOf("b", "e")), selectRange(keys, linkedSetOf("e", "b")))
    }

    @Test
    fun extraPicksInsideTheRangeAreKept() {
        assertEquals(setOf("a", "b", "c", "d"), selectRange(keys, setOf("a", "c", "d")))
    }

    @Test
    fun zeroOrOnePickIsUnchanged() {
        assertEquals(emptySet<String>(), selectRange(keys, emptySet()))
        assertEquals(setOf("c"), selectRange(keys, setOf("c")))
    }

    @Test
    fun keysNotInTheListAreKeptButIgnoredForBounds() {
        assertEquals(setOf("gone", "c"), selectRange(keys, setOf("gone", "c")))
        assertEquals(setOf("gone", "b", "c", "d"), selectRange(keys, setOf("gone", "b", "d")))
    }
}

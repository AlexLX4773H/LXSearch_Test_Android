package com.example.lxsearch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TableQueryTest {

    private val table = TableData(
        columns = listOf("Name", "Pages", "Language"),
        rows = listOf(
            listOf("Alpha", "10", "English"), // 0
            listOf("beta", "2", "Japanese"),  // 1
            listOf("Gamma", "100", "English"), // 2
            listOf("delta", "9", ""),          // 3
        ),
    )

    @Test
    fun noQueryKeepsOriginalOrder() {
        assertEquals(listOf(0, 1, 2, 3), TableQuery().apply(table))
        assertFalse(TableQuery().hasActiveFilters)
    }

    @Test
    fun sortsNumbersNumerically() {
        assertEquals(listOf(1, 3, 0, 2), TableQuery(sortColumn = 1).apply(table))
        assertEquals(listOf(2, 0, 3, 1), TableQuery(sortColumn = 1, ascending = false).apply(table))
    }

    @Test
    fun sortsTextCaseInsensitively() {
        assertEquals(listOf(0, 1, 3, 2), TableQuery(sortColumn = 0).apply(table))
    }

    @Test
    fun containsFilterIgnoresCase() {
        val q = TableQuery().withFilter(0, ColumnFilter.Contains("A"))
        assertEquals(listOf(0, 1, 2, 3), q.apply(table))
        assertEquals(listOf(2), TableQuery().withFilter(0, ColumnFilter.Contains("mm")).apply(table))
    }

    @Test
    fun valuesFilterMatchesExactly() {
        val q = TableQuery().withFilter(2, ColumnFilter.Values(setOf("English", "")))
        assertEquals(listOf(0, 2, 3), q.apply(table))
    }

    @Test
    fun globalSearchCombinesWithFiltersAndSort() {
        val q = TableQuery(sortColumn = 1, ascending = false, search = "english")
            .withFilter(0, ColumnFilter.Contains("a"))
        assertTrue(q.hasActiveFilters)
        assertEquals(listOf(2, 0), q.apply(table))
    }

    @Test
    fun withFilterNullRemovesFilter() {
        val q = TableQuery().withFilter(0, ColumnFilter.Contains("x")).withFilter(0, null)
        assertTrue(q.filters.isEmpty())
    }

    @Test
    fun distinctValuesAreSortedAndCapped() {
        assertEquals(listOf("", "English", "Japanese"), TableQuery.distinctValues(table, 2))
        assertNull(TableQuery.distinctValues(table, 0, limit = 3))
    }
}

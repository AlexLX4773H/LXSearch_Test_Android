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

    private val stats = TableData(
        columns = listOf("Name", "Total Size", "Score"),
        rows = listOf(
            listOf("a", "15.0 KB", "1.5"),  // 0
            listOf("b", "2.0 MB", "10"),    // 1
            listOf("c", "", "1.25"),        // 2
            listOf("d", "512.0 B", ""),     // 3
        ),
    )

    @Test
    fun sizeColumnsSortByBytesWithBlanksLast() {
        assertEquals(listOf(3, 0, 1, 2), TableQuery(sortColumn = 1).apply(stats))
        assertEquals(listOf(1, 0, 3, 2), TableQuery(sortColumn = 1, ascending = false).apply(stats))
    }

    @Test
    fun decimalColumnsSortByValueWithBlanksLast() {
        assertEquals(listOf(2, 0, 1, 3), TableQuery(sortColumn = 2).apply(stats))
        assertEquals(listOf(1, 0, 2, 3), TableQuery(sortColumn = 2, ascending = false).apply(stats))
    }

    @Test
    fun columnKindsAreDetected() {
        assertEquals(listOf(ColumnKind.TEXT, ColumnKind.SIZE, ColumnKind.NUMBER), stats.columnKinds)
    }

    @Test
    fun distinctValuesOfSizeColumnAreInValueOrder() {
        assertEquals(listOf("512.0 B", "15.0 KB", "2.0 MB", ""), TableQuery.distinctValues(stats, 1))
    }

    @Test
    fun queryRoundTripsThroughJson() {
        val query = TableQuery(sortColumn = 2, ascending = false, search = "eng")
            .withFilter(0, ColumnFilter.Contains("al"))
            .withFilter(2, ColumnFilter.Values(setOf("English", "")))
            .withFilter(1, ColumnFilter.Range("3.12 KB", ""))
        assertEquals(query, TableQuery.fromJson(query.toJson()))
        assertEquals(TableQuery(), TableQuery.fromJson(TableQuery().toJson()))
    }

    @Test
    fun numberRangeKeepsBothEnds() {
        val q = TableQuery().withFilter(1, ColumnFilter.Range("2", "10"))
        assertEquals(listOf(0, 1, 3), q.apply(table))
    }

    @Test
    fun sizeRangeComparesBytesAndDropsBlankCells() {
        assertEquals(listOf(0), TableQuery().withFilter(1, ColumnFilter.Range("1 KB", "1 MB")).apply(stats))
        assertEquals(listOf(0, 3), TableQuery().withFilter(1, ColumnFilter.Range("", "15 KB")).apply(stats))
    }

    @Test
    fun openEndedRangeKeepsEverythingPastItsEnd() {
        assertEquals(listOf(0, 2), TableQuery().withFilter(1, ColumnFilter.Range("10", "")).apply(table))
    }

    @Test
    fun rangeWithUnitsWorksOnARawByteColumn() {
        val bytes = TableData(
            columns = listOf("Name", "Total Bytes"),
            rows = listOf(listOf("a", "2048"), listOf("b", "5000000"), listOf("c", "100")),
        )
        assertEquals(listOf(0), TableQuery().withFilter(1, ColumnFilter.Range("1 KB", "1 MB")).apply(bytes))
    }

    @Test
    fun rangeCombinesWithSearchAndSort() {
        val q = TableQuery(sortColumn = 1, ascending = false, search = "english")
            .withFilter(1, ColumnFilter.Range("9", ""))
        assertEquals(listOf(2, 0), q.apply(table))
    }

    @Test
    fun anUnreadableRangeIsIgnored() {
        assertEquals(listOf(0, 1, 2, 3), TableQuery().withFilter(1, ColumnFilter.Range("abc", "")).apply(table))
    }
}

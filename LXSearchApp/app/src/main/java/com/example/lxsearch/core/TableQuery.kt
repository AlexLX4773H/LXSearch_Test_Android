package com.example.lxsearch.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Per-column filter in the report viewer, like Excel's column filter. */
@Serializable
sealed interface ColumnFilter {
    /** Keep rows whose cell contains [text], case-insensitively. */
    @Serializable
    data class Contains(val text: String) : ColumnFilter

    /** Keep rows whose cell is exactly one of [values]. */
    @Serializable
    data class Values(val values: Set<String>) : ColumnFilter

    /**
     * Keep rows whose number or size lies between [from] and [to] as typed (see [parseRange]),
     * inclusive; blank cells are dropped. Stores the text so the sheet can show it again.
     */
    @Serializable
    data class Range(val from: String, val to: String) : ColumnFilter
}

/** Sort + filter state of a table. Immutable; [apply] returns the visible row indices in order. */
@Serializable
data class TableQuery(
    val sortColumn: Int? = null,
    val ascending: Boolean = true,
    val search: String = "",
    val filters: Map<Int, ColumnFilter> = emptyMap(),
) {
    val hasActiveFilters: Boolean get() = filters.isNotEmpty() || search.isNotBlank()

    fun withFilter(column: Int, filter: ColumnFilter?): TableQuery =
        copy(filters = if (filter == null) filters - column else filters + (column to filter))

    fun apply(table: TableData): List<Int> {
        val needle = search.trim().lowercase()
        // Built once (ranges are read here, not per row); a range that can't be read is left out.
        val cellTests = filters.mapNotNull { (column, filter) ->
            cellTest(filter, table.columnKinds.getOrElse(column) { ColumnKind.TEXT })?.let { column to it }
        }
        val visible = table.rows.indices.filter { index ->
            val row = table.rows[index]
            val matchesSearch = needle.isEmpty() || row.any { it.lowercase().contains(needle) }
            matchesSearch && cellTests.all { (column, test) -> test(row.getOrElse(column) { "" }) }
        }
        val column = sortColumn ?: return visible
        val kind = table.columnKinds.getOrElse(column) { ColumnKind.TEXT }
        if (kind == ColumnKind.TEXT) {
            val byCell = compareBy<Int, String>(NaturalOrderComparator) { table.rows[it].getOrElse(column) { "" } }
            return visible.sortedWith(if (ascending) byCell else byCell.reversed())
        }
        // Numbers and sizes sort by value; blank or unparseable cells stay at the end either way.
        val values = visible.associateWith { numericValue(kind, table.rows[it].getOrElse(column) { "" }) }
        val (withValue, without) = visible.partition { values[it] != null }
        val byValue = compareBy<Int> { values.getValue(it)!! }
        return withValue.sortedWith(if (ascending) byValue else byValue.reversed()) + without
    }

    private fun cellTest(filter: ColumnFilter, kind: ColumnKind): ((String) -> Boolean)? = when (filter) {
        is ColumnFilter.Contains -> { cell -> filter.text.isBlank() || cell.contains(filter.text.trim(), ignoreCase = true) }
        is ColumnFilter.Values -> { cell -> cell in filter.values }
        is ColumnFilter.Range -> parseRange(filter.from, filter.to)?.let { range ->
            { cell ->
                val value = numericValue(kind, cell)
                value != null && (range.min == null || value >= range.min) && (range.max == null || value <= range.max)
            }
        }
    }

    /** JSON form, so the viewer can keep the query across navigation (rememberSaveable). */
    fun toJson(): String = Json.encodeToString(serializer(), this)

    companion object {
        fun fromJson(json: String): TableQuery = Json.decodeFromString(serializer(), json)

        /** Distinct values of a column, natural-sorted, or null if there are more than [limit]. */
        fun distinctValues(table: TableData, column: Int, limit: Int = 300): List<String>? {
            val values = LinkedHashSet<String>()
            for (row in table.rows) {
                values.add(row.getOrElse(column) { "" })
                if (values.size > limit) return null
            }
            val kind = table.columnKinds.getOrElse(column) { ColumnKind.TEXT }
            if (kind == ColumnKind.TEXT) return values.sortedWith(NaturalOrderComparator)
            return values.sortedWith(compareBy(nullsLast()) { numericValue(kind, it) })
        }
    }
}

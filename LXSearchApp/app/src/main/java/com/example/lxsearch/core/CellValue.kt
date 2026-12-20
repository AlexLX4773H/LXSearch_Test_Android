package com.example.lxsearch.core

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** What a report column holds, which decides how it sorts. */
enum class ColumnKind { TEXT, NUMBER, SIZE }

private val SIZE_PATTERN = Regex("""^\s*(\d+(?:\.\d+)?)\s*(B|KB|MB|GB|TB)\s*$""", RegexOption.IGNORE_CASE)
private val NUMBER_PATTERN = Regex("""^\s*[-+]?(?:\d{1,3}(?:,\d{3})+|\d+)(?:\.\d+)?\s*$""")
private val SIZE_UNITS = listOf("B", "KB", "MB", "GB", "TB")

/** Bytes for a readable size like "15.0 KB" (the app's [convertBytesToReadableSize] format), else null. */
fun parseSize(cell: String): Double? {
    val match = SIZE_PATTERN.matchEntire(cell) ?: return null
    return toBytes(match.groupValues[1].toDouble(), SIZE_UNITS.indexOf(match.groupValues[2].uppercase()))
}

private fun toBytes(number: Double, unit: Int): Double {
    var bytes = number
    repeat(unit) { bytes *= 1024 }
    return bytes
}

/** A plain number such as "12", "-3", "1,234" or "1.25", else null. */
fun parseNumber(cell: String): Double? {
    if (!NUMBER_PATTERN.matches(cell)) return null
    return cell.trim().replace(",", "").toDoubleOrNull()
}

/** SIZE or NUMBER when every non-blank cell parses as one (and there is at least one), else TEXT. */
fun detectColumnKind(cells: List<String>): ColumnKind {
    val values = cells.filter { it.isNotBlank() }
    return when {
        values.isEmpty() -> ColumnKind.TEXT
        values.all { parseSize(it) != null } -> ColumnKind.SIZE
        values.all { parseNumber(it) != null } -> ColumnKind.NUMBER
        else -> ColumnKind.TEXT
    }
}

/** Sortable value of [cell] for a column of [kind]; null for TEXT columns and blank/unparseable cells. */
fun numericValue(kind: ColumnKind, cell: String): Double? = when (kind) {
    ColumnKind.TEXT -> null
    ColumnKind.NUMBER -> parseNumber(cell)
    ColumnKind.SIZE -> parseSize(cell)
}

/**
 * A From/To range typed in the report filter, inclusive; a null end is open. Values are plain
 * numbers, or bytes when [inSizeUnits] (a unit such as KB or MB was typed).
 */
data class NumberRange(val min: Double?, val max: Double?, val inSizeUnits: Boolean)

/** One typed end of a range: its number and, if a unit was typed, the unit's index in [SIZE_UNITS]. */
private class TypedBound(val number: Double, val unit: Int?)

private fun parseBound(text: String): TypedBound? {
    SIZE_PATTERN.matchEntire(text)?.let { match ->
        return TypedBound(match.groupValues[1].toDouble(), SIZE_UNITS.indexOf(match.groupValues[2].uppercase()))
    }
    return parseNumber(text)?.let { TypedBound(it, null) }
}

/**
 * Reads the From and To boxes: each a plain number ("2", "1,234") or a size ("3.12 KB", "35MB"),
 * or blank for an open end. A bare number takes the other box's unit ("2" to "5 MB" is 2–5 MB),
 * and the ends are swapped if From is larger. Null if either box can't be read.
 */
fun parseRange(from: String, to: String): NumberRange? {
    val low = if (from.isBlank()) null else parseBound(from) ?: return null
    val high = if (to.isBlank()) null else parseBound(to) ?: return null
    val sharedUnit = low?.unit ?: high?.unit
    fun valueOf(bound: TypedBound?): Double? {
        if (bound == null) return null
        val unit = bound.unit ?: sharedUnit ?: return bound.number
        return toBytes(bound.number, unit)
    }
    val min = valueOf(low)
    val max = valueOf(high)
    val inSizeUnits = sharedUnit != null
    return if (min != null && max != null && min > max) NumberRange(max, min, inSizeUnits)
    else NumberRange(min, max, inSizeUnits)
}

/**
 * How the filter read a range, e.g. "Between 3.12 KB and 35.0 MB" or "At least 10". Values show as
 * sizes in size columns, and in number columns when a unit was typed (raw byte counts).
 */
fun describeRange(range: NumberRange, kind: ColumnKind): String {
    val asSize = kind == ColumnKind.SIZE || range.inSizeUnits
    val numberFormat = DecimalFormat("#,##0.##", DecimalFormatSymbols(Locale.US))
    fun show(value: Double): String =
        if (asSize) convertBytesToReadableSize(Math.round(value)) else numberFormat.format(value)
    val min = range.min
    val max = range.max
    return when {
        min != null && max != null -> "Between ${show(min)} and ${show(max)}"
        min != null -> "At least ${show(min)}"
        max != null -> "At most ${show(max)}"
        else -> "Any value"
    }
}

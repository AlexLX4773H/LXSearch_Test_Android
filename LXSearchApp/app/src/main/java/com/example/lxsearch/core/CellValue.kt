package com.example.lxsearch.core

/** What a report column holds, which decides how it sorts. */
enum class ColumnKind { TEXT, NUMBER, SIZE }

private val SIZE_PATTERN = Regex("""^\s*(\d+(?:\.\d+)?)\s*(B|KB|MB|GB|TB)\s*$""", RegexOption.IGNORE_CASE)
private val NUMBER_PATTERN = Regex("""^\s*[-+]?(?:\d{1,3}(?:,\d{3})+|\d+)(?:\.\d+)?\s*$""")
private val SIZE_UNITS = listOf("B", "KB", "MB", "GB", "TB")

/** Bytes for a readable size like "15.0 KB" (the app's [convertBytesToReadableSize] format), else null. */
fun parseSize(cell: String): Double? {
    val match = SIZE_PATTERN.matchEntire(cell) ?: return null
    val unit = SIZE_UNITS.indexOf(match.groupValues[2].uppercase())
    var bytes = match.groupValues[1].toDouble()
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

package com.example.lxsearch.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

/** A rectangular table: every row has exactly `columns.size` cells. */
data class TableData(val columns: List<String>, val rows: List<List<String>>) {
    /** Kind of each column (text, number or size), worked out once from its cells. */
    val columnKinds: List<ColumnKind> by lazy {
        columns.indices.map { c -> detectColumnKind(rows.map { it.getOrElse(c) { "" } }) }
    }
}

/**
 * Parses a Python list literal such as "['item1', 'item2']" into its items.
 * Shared by the search engine (CSV list columns) and the report viewer (display).
 */
fun parsePythonListString(input: String): List<String> {
    val trimmed = input.trim()
    if (trimmed == "[]" || trimmed.isEmpty()) return emptyList()
    val inner = trimmed.removePrefix("[").removeSuffix("]")
    return inner.split(",").map { it.trim().removeSurrounding("'").removeSurrounding("\"") }
        .filter { it.isNotEmpty() }
}

/** Turns the app's output files (CSV, JSON, TXT) into [TableData] for the report viewer. */
object ReportParser {

    private const val QUOTES = "'\""

    fun parse(file: File): TableData {
        val text = file.readText(Charsets.UTF_8).removePrefix("\uFEFF")
        return when (file.extension.lowercase()) {
            "csv" -> parseCsv(text)
            "json" -> parseJson(text)
            else -> parseTxt(text, file.name)
        }
    }

    // ---------------------------------------------------------------- CSV

    fun parseCsv(text: String): TableData {
        val firstLine = text.lineSequence().firstOrNull() ?: return TableData(emptyList(), emptyList())
        val records = if (firstLine.contains(LIST_CSV_DELIMITER)) {
            text.lineSequence().filter { it.isNotBlank() }.map { it.split(LIST_CSV_DELIMITER) }.toList()
        } else {
            parseRfc4180(text)
        }
        if (records.isEmpty()) return TableData(emptyList(), emptyList())
        val header = records.first().map { it.trim() }
        val listColumns = header.map { it in LIST_CSV_HEADERS_THAT_ARE_LIST }
        val rows = records.drop(1).map { row ->
            row.mapIndexed { i, cell -> if (listColumns.getOrElse(i) { false }) listCell(cell) else prettifyCell(cell) }
        }
        return rectangular(header, rows)
    }

    /**
     * A cell of a known list column, written either Kotlin-style "[a, b]" (the app's own CSVs) or
     * Python-style "['a', 'b']": shown as "a, b".
     */
    fun listCell(cell: String): String {
        val trimmed = cell.trim()
        if (!trimmed.startsWith("[") || !trimmed.endsWith("]")) return cell
        return parsePythonListString(trimmed).joinToString(", ")
    }

    /** Comma-separated values with double-quote escaping; quoted fields may contain commas and newlines. */
    private fun parseRfc4180(text: String): List<List<String>> {
        val records = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                when {
                    c == '"' && i + 1 < text.length && text[i + 1] == '"' -> { field.append('"'); i++ }
                    c == '"' -> inQuotes = false
                    else -> field.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ',' -> { row.add(field.toString()); field.clear() }
                    '\r' -> {}
                    '\n' -> {
                        row.add(field.toString()); field.clear()
                        if (row.any { it.isNotEmpty() }) records.add(row)
                        row = mutableListOf()
                    }
                    else -> field.append(c)
                }
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString())
            if (row.any { it.isNotEmpty() }) records.add(row)
        }
        return records
    }

    /** "['a', 'b']" → "a, b"; "[]" → ""; anything else unchanged. */
    fun prettifyCell(cell: String): String {
        val trimmed = cell.trim()
        if (trimmed == "[]") return ""
        val looksLikeList = trimmed.length >= 4 && trimmed.startsWith("[") && trimmed.endsWith("]") &&
            trimmed[1] in QUOTES && trimmed[trimmed.length - 2] in QUOTES
        return if (looksLikeList) parsePythonListString(trimmed).joinToString(", ") else cell
    }

    // ---------------------------------------------------------------- JSON

    fun parseJson(text: String): TableData {
        return when (val root = Json.parseToJsonElement(text)) {
            is JsonArray -> arrayToTable(root)
            is JsonObject -> objectToTable(root)
            else -> TableData(listOf("Value"), listOf(listOf(cellText(root))))
        }
    }

    private fun arrayToTable(array: JsonArray): TableData {
        if (array.isNotEmpty() && array.all { it is JsonObject }) {
            val columns = linkedSetOf<String>()
            array.forEach { columns.addAll((it as JsonObject).keys) }
            val rows = array.map { element ->
                val obj = element as JsonObject
                columns.map { key -> obj[key]?.let(::cellText) ?: "" }
            }
            return TableData(columns.toList(), rows)
        }
        return TableData(listOf("Value"), array.map { listOf(cellText(it)) })
    }

    private fun objectToTable(obj: JsonObject): TableData {
        if (obj.isNotEmpty() && obj.values.all { it is JsonObject }) {
            val inner = linkedSetOf<String>()
            obj.values.forEach { inner.addAll((it as JsonObject).keys) }
            val rows = obj.map { (key, value) ->
                val o = value as JsonObject
                listOf(key) + inner.map { k -> o[k]?.let(::cellText) ?: "" }
            }
            return TableData(listOf("Key") + inner, rows)
        }
        return TableData(listOf("Key", "Value"), obj.map { (k, v) -> listOf(k, cellText(v)) })
    }

    private fun cellText(element: JsonElement): String = when (element) {
        is JsonNull -> ""
        is JsonPrimitive -> element.content
        is JsonArray -> element.joinToString(", ") { cellText(it) }
        is JsonObject -> element.toString()
    }

    // ---------------------------------------------------------------- TXT

    fun parseTxt(text: String, fileName: String): TableData {
        val lines = text.lines().filter { it.isNotBlank() }
        if (fileName.equals("list.txt", ignoreCase = true)) {
            val rows = lines.map { line ->
                val parts = line.split(" ::: ", limit = 2)
                listOf(parts[0].trim(), parts.getOrElse(1) { "" }.trim())
            }
            return TableData(listOf("Name Pressed", "Path"), rows)
        }
        return TableData(listOf("Line"), lines.map { listOf(it) })
    }

    // ---------------------------------------------------------------- helpers

    /** Pads/truncates every row to the header width; extra cells get generated column names. */
    private fun rectangular(header: List<String>, rows: List<List<String>>): TableData {
        val width = maxOf(header.size, rows.maxOfOrNull { it.size } ?: 0)
        val columns = List(width) { i -> header.getOrNull(i)?.takeIf { it.isNotEmpty() } ?: "Column ${i + 1}" }
        val padded = rows.map { row -> List(width) { i -> row.getOrElse(i) { "" } } }
        return TableData(columns, padded)
    }
}

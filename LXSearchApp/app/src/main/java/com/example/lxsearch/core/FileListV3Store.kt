package com.example.lxsearch.core

import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter

/** Reads and writes filename_list_v3.csv, the state the V3 delta update starts from. */
internal object FileListV3Store {

    /**
     * Rows of [file] in [V3_LIST_CSV_HEADERS] column order, matched by header name so a file
     * written with other columns still loads (missing columns are blank). Lines with the wrong
     * number of cells are dropped; the next scan adds those galleries again. Empty if absent.
     */
    fun read(file: File): List<List<String>> {
        if (!file.exists()) return emptyList()
        val lines = file.readLines(Charsets.UTF_8).filter { it.isNotEmpty() }
        if (lines.isEmpty()) return emptyList()
        val header = lines.first().removePrefix("\uFEFF").split(LIST_CSV_DELIMITER)
        val sourceColumn = V3_LIST_CSV_HEADERS.map { header.indexOf(it) }
        return lines.drop(1).mapNotNull { line ->
            val cells = line.split(LIST_CSV_DELIMITER)
            if (cells.size != header.size) null else sourceColumn.map { i -> if (i >= 0) cells[i] else "" }
        }
    }

    /** Writes [rows] (already in V3 column order) to a .tmp file, then swaps it in. */
    fun write(file: File, rows: List<List<String>>) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        try {
            BufferedWriter(FileWriter(temp, Charsets.UTF_8)).use { writer ->
                writer.write(V3_LIST_CSV_HEADERS.joinToString(LIST_CSV_DELIMITER.toString()))
                writer.newLine()
                for (row in rows) {
                    writer.write(row.joinToString(LIST_CSV_DELIMITER.toString()) { sanitize(it) })
                    writer.newLine()
                }
            }
            safeAtomicReplace(temp, file)
        } catch (t: Throwable) {
            temp.delete()
            throw t
        }
    }

    /** Keeps a cell on one line and inside its column, so the file can be read back. */
    fun sanitize(cell: String): String =
        cell.replace('\r', ' ').replace('\n', ' ').replace(LIST_CSV_DELIMITER, ' ')
}

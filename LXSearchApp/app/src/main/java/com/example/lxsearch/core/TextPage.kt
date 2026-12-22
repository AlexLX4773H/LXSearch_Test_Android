package com.example.lxsearch.core

import java.io.File
import java.io.RandomAccessFile

internal data class TextPage(val content: String, val pageCount: Long)

private const val PAGE_BYTES = 16 * 1024L

/** Read a bounded slice, moving shared page boundaries before any split UTF-8 character. */
internal fun readTextPage(file: File, page: Long): TextPage = RandomAccessFile(file, "r").use { input ->
    val size = input.length()
    val count = if (size == 0L) 1L else (size - 1) / PAGE_BYTES + 1
    require(page in 0 until count) { "File size changed. Reopen the file." }

    fun boundary(offset: Long): Long {
        if (offset == 0L || offset >= size) return minOf(offset, size)
        var pos = offset
        while (pos > offset - 3) {
            input.seek(pos)
            if (input.read() !in 0x80..0xbf) break
            pos--
        }
        return pos
    }

    val start = boundary(page * PAGE_BYTES)
    val end = boundary((page + 1) * PAGE_BYTES)
    input.seek(start)
    val bytes = ByteArray((end - start).toInt())
    input.readFully(bytes)
    val text = bytes.toString(Charsets.UTF_8)
    TextPage(if (page == 0L) text.removePrefix("\uFEFF") else text, count)
}

package com.example.lxsearch.ui.searchview

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

internal enum class FolderSort(val label: String) {
    NAME("Name (A to Z)"),
    LARGEST("Size (largest first)"),
    SMALLEST("Size (smallest first)"),
    NEWEST("Date modified (newest first)"),
    OLDEST("Date modified (oldest first)");

    val bySize get() = this == LARGEST || this == SMALLEST
}

internal data class BrowserEntry(
    val file: File,
    val isDirectory: Boolean,
    val childCount: Int,
    val sizeBytes: Long,
    val modifiedMillis: Long? = null,
)

/** Recursively count file bytes on the IO dispatcher, allowing navigation to cancel the scan. */
internal suspend fun folderSize(folder: File): Long? {
    val context = currentCoroutineContext()
    context.ensureActive()
    return try {
        if (!folder.isDirectory) return null
        var total = 0L
        val visited = mutableSetOf<String>()
        folder.walkTopDown().onEnter {
            context.ensureActive()
            visited.add(it.canonicalPath)
        }.onFail { _, error -> throw error }.forEach {
            context.ensureActive()
            if (it.isFile) total += it.length()
        }
        total
    } catch (_: java.io.IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}

/** Input is already in natural name order, folders first. Stable ties preserve that order. */
internal fun sortFolders(
    entries: List<BrowserEntry>,
    sort: FolderSort,
    sizes: Map<File, Long?>,
): List<BrowserEntry> {
    if (sort == FolderSort.NAME) return entries
    val (folders, files) = entries.partition { it.isDirectory }
    val descending = sort == FolderSort.LARGEST || sort == FolderSort.NEWEST
    fun metric(entry: BrowserEntry) = if (sort.bySize) sizes[entry.file] else entry.modifiedMillis
    val knownFirst = compareBy<BrowserEntry> { metric(it) == null }
    val order = if (descending) knownFirst.thenByDescending(::metric) else knownFirst.thenBy(::metric)
    return folders.sortedWith(order) + files
}

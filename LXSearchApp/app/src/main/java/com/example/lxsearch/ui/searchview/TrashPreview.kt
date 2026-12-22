package com.example.lxsearch.ui.searchview

import com.example.lxsearch.core.TrashManager
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

internal data class TrashPreview(val totalBytes: Long?, val folderBytes: Map<File, Long?>)

internal suspend fun trashPreview(fileBytes: Long, folders: List<File>): TrashPreview {
    val sizes = folders.associateWith { folder ->
        currentCoroutineContext().ensureActive()
        try {
            if (folder.isDirectory) TrashManager.sizeOf(folder) else null
        } catch (_: SecurityException) {
            null
        }
    }
    val total = if (null in sizes.values) null else fileBytes + sizes.values.filterNotNull().sum()
    return TrashPreview(total, sizes)
}

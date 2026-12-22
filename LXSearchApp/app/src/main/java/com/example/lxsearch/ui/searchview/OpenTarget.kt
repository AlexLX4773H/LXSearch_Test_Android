package com.example.lxsearch.ui.searchview

import com.example.lxsearch.core.LocalMedia
import java.io.File

/**
 * Opens a local path the way Search and View does: folders in the browser, text files and .cbz/.zip in the reader,
 * an image in the reader at that page, any other file via its containing folder.
 *
 * @param kind The path's [LocalMedia.classify] result, if already known (it touches the disk).
 * @return false if the path can't be opened on this device (SMB or missing).
 */
fun openLocalPath(
    path: String,
    onOpenFolder: (String) -> Unit,
    onOpenReader: (sourcePath: String, startEntry: String?) -> Unit,
    kind: LocalMedia.Kind = LocalMedia.classify(path),
): Boolean {
    val file = File(path)
    when (kind) {
        LocalMedia.Kind.FOLDER -> onOpenFolder(path)
        LocalMedia.Kind.ARCHIVE, LocalMedia.Kind.TEXT -> onOpenReader(path, null)
        LocalMedia.Kind.IMAGE -> onOpenReader(file.parent ?: path, file.name)
        LocalMedia.Kind.OTHER -> onOpenFolder(file.parent ?: return false)
        LocalMedia.Kind.SMB, LocalMedia.Kind.MISSING -> return false
    }
    return true
}

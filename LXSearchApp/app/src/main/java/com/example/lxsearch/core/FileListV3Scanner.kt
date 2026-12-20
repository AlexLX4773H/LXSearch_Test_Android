package com.example.lxsearch.core

import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.CancellationException

/** One gallery found by the V3 scan, with only the facts that are cheap to collect. */
internal data class GalleryCandidate(
    val path: String,
    /** The folder name, or the archive's file name with its extension. */
    val leafName: String,
    /** What the gallery is listed as: its own name, or an ancestor's when its own is a default chapter name. */
    val displayName: String,
    val isArchive: Boolean,
    /** Last-modified time in [FileListV3Scanner.MODIFIED_FORMAT]. */
    val modified: String,
    /** Folders: image file names directly inside. Archives: empty (pages are counted from the zip). */
    val imageNames: List<String>,
    /** Folders: number of entries listed in the folder. */
    val entryCount: Int,
    val hasSubfolders: Boolean,
    /** Archives: file size. Folders: 0 (image sizes are only read when the row is rebuilt). */
    val archiveBytes: Long,
    /** Folders: the ComicInfo file seen in the listing, if any. */
    val comicInfoName: String?,
    /** The ancestor the display name came from, or null when the gallery uses its own name. */
    val namedAfter: File?,
)

/**
 * Walks the V3 roots and finds leaf galleries: folders with images directly inside, and .cbz/.zip
 * files. Each folder is listed once (names only); only names without a known file extension are
 * checked for being a folder, which keeps the walk fast on large libraries.
 */
internal class FileListV3Scanner(chapterPatterns: List<String>) {

    data class Scan(val galleries: List<GalleryCandidate>, val scannedRoots: List<String>)

    private val chapterRegexes = chapterPatterns.mapNotNull { runCatching { Regex(it) }.getOrNull() }
    private val dateFormat = SimpleDateFormat(MODIFIED_FORMAT, Locale.US)

    /** The same test V2 uses to skip chapter folders: the name, lowercased or pressed, fully matches a pattern. */
    fun isDefaultChapterName(name: String): Boolean {
        val lower = name.lowercase().trim()
        val pressed = stringPress(name)
        return chapterRegexes.any { it.matches(lower) || it.matches(pressed) }
    }

    /**
     * Scans each of [roots] that exists. Roots that are missing are left out of
     * [Scan.scannedRoots], so the caller can keep their rows.
     */
    fun scan(roots: List<String>, isCancelled: () -> Boolean, onProgress: (String, Int) -> Unit): Scan {
        val galleries = mutableListOf<GalleryCandidate>()
        val scanned = mutableListOf<String>()
        for (rootPath in roots) {
            throwIfCancelled(isCancelled)
            val root = File(rootPath)
            if (!root.isDirectory) continue
            onProgress("Scanning $rootPath", galleries.size)
            walk(root, galleries, isCancelled)
            scanned += rootPath
        }
        onProgress("Found ${galleries.size} galleries", galleries.size)
        return Scan(galleries, scanned)
    }

    private fun walk(root: File, out: MutableList<GalleryCandidate>, isCancelled: () -> Boolean) {
        val pending = ArrayDeque<File>().apply { add(root) }
        while (pending.isNotEmpty()) {
            throwIfCancelled(isCancelled)
            val dir = pending.removeLast()
            val names = dir.list() ?: continue
            val visible = names.filter { !it.startsWith(".") }
            val subfolders = LocalMedia.subfolders(dir, names)
            pending.addAll(subfolders)

            val images = visible.filter { LocalMedia.isImage(it) }
            // A root is a container, never a gallery of its own.
            if (images.isNotEmpty() && dir != root) {
                out += folderGallery(dir, root, names, images, subfolders.isNotEmpty())
            }
            for (name in visible) {
                if (LocalMedia.isReadableArchive(name)) out += archiveGallery(File(dir, name), root)
            }
        }
    }

    private fun folderGallery(
        dir: File,
        root: File,
        names: Array<String>,
        images: List<String>,
        hasSubfolders: Boolean,
    ): GalleryCandidate {
        val (displayName, namedAfter) = displayName(dir.name, dir.parentFile, root)
        return GalleryCandidate(
            path = dir.absolutePath,
            leafName = dir.name,
            displayName = displayName,
            isArchive = false,
            modified = dateFormat.format(Date(dir.lastModified())),
            imageNames = images,
            entryCount = names.size,
            hasSubfolders = hasSubfolders,
            archiveBytes = 0L,
            comicInfoName = names.firstOrNull { ComicInfoParser.isComicInfoName(it) },
            namedAfter = namedAfter,
        )
    }

    private fun archiveGallery(file: File, root: File): GalleryCandidate {
        val (displayName, namedAfter) = displayName(file.nameWithoutExtension, file.parentFile, root)
        return GalleryCandidate(
            path = file.absolutePath,
            leafName = file.name,
            displayName = displayName,
            isArchive = true,
            modified = dateFormat.format(Date(file.lastModified())),
            imageNames = emptyList(),
            entryCount = 0,
            hasSubfolders = false,
            archiveBytes = file.length(),
            comicInfoName = null,
            namedAfter = namedAfter,
        )
    }

    /**
     * The name a gallery is listed under and the ancestor it came from. A default chapter name
     * ("Chapter 1", "Oneshot") is replaced by the nearest ancestor below [root] whose name isn't one;
     * if there is none, the gallery keeps its own name.
     */
    private fun displayName(ownName: String, parent: File?, root: File): Pair<String, File?> {
        if (!isDefaultChapterName(ownName)) return ownName to null
        var ancestor = parent
        while (ancestor != null && ancestor != root) {
            if (!isDefaultChapterName(ancestor.name)) return ancestor.name to ancestor
            ancestor = ancestor.parentFile
        }
        return ownName to null
    }

    companion object {
        const val MODIFIED_FORMAT = "yyyy-MM-dd HH:mm:ss"

        /** Absolute, de-duplicated roots, without any root that sits inside another (it's scanned with that one). */
        fun normalizeRoots(roots: List<String>): List<String> {
            val absolute = roots.map { File(it).absolutePath }.distinct()
            return absolute.filter { root -> absolute.none { other -> other != root && isInside(root, other) } }
        }

        /** Whether [path] is strictly inside the folder [root]. */
        fun isInside(path: String, root: String): Boolean =
            path.startsWith(root.trimEnd(File.separatorChar) + File.separator)

        fun throwIfCancelled(isCancelled: () -> Boolean) {
            if (isCancelled()) throw CancellationException("Create File List (V3) aborted by user")
        }
    }
}

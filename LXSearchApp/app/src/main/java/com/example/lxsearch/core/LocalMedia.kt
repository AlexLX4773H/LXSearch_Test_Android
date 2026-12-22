package com.example.lxsearch.core

import java.io.File
import java.io.FileNotFoundException
import java.util.zip.ZipFile

/** Listing and classification of local folders, text files, images and .cbz/.zip archives for the viewer. */
object LocalMedia {

    enum class Kind { FOLDER, ARCHIVE, IMAGE, TEXT, OTHER, SMB, MISSING }

    /** Archives the reader can open (java.util.zip only handles zip-based formats). */
    val READABLE_ARCHIVE_EXTENSIONS = setOf(".cbz", ".zip")

    /** One page of a reader source: an image file in a folder, or an entry inside a zip. */
    sealed interface Page {
        val name: String

        /** Unique within one source (zip entry names can repeat across subfolders). */
        val key: String

        data class FilePage(val file: File) : Page {
            override val name: String get() = file.name
            override val key: String get() = file.path
        }

        data class ZipPage(val zipPath: String, val entryName: String) : Page {
            override val name: String get() = entryName.substringAfterLast('/')
            override val key: String get() = entryName
        }
    }

    fun extensionOf(name: String): String =
        if (name.contains('.')) "." + name.substringAfterLast('.').lowercase() else ""

    private val textExtensions = setOf(
        ".xml", ".json", ".jsonl", ".txt", ".csv", ".tsv", ".log", ".md", ".markdown",
        ".yaml", ".yml", ".toml", ".ini", ".conf", ".cfg", ".properties", ".nfo", ".url",
        ".html", ".htm", ".css", ".js", ".sql", ".srt", ".vtt", ".xsd", ".xsl",
    )

    fun isText(name: String): Boolean = extensionOf(name) in textExtensions

    fun isImage(name: String): Boolean = extensionOf(name) in IMAGE_EXTENSIONS

    fun isReadableArchive(name: String): Boolean = extensionOf(name) in READABLE_ARCHIVE_EXTENSIONS

    /** The folder one level above [path], or null at the top of what can be listed. Touches the disk. */
    fun parentFolder(path: String): String? =
        File(path).absoluteFile.parentFile?.takeIf { it.list() != null }?.absolutePath

    /** One folder in a path shown as breadcrumbs. */
    data class Crumb(val label: String, val path: String)

    /**
     * [path] and the folders above it, top first, up to the highest one [parentFolder] can reach
     * (where the browser's up button stops). The top crumb is labelled with its full path, the
     * others with their folder name. Touches the disk.
     */
    fun breadcrumbs(path: String): List<Crumb> {
        val folders = generateSequence(File(path).absolutePath) { parentFolder(it) }.toList().asReversed()
        return folders.mapIndexed { index, folder ->
            Crumb(if (index == 0) folder else File(folder).name, folder)
        }
    }

    /** The folder holding the reader's pages: an archive's folder, or the image folder itself. */
    fun readerFolder(sourcePath: String): String {
        val source = File(sourcePath)
        return if (isReadableArchive(source.name)) source.parent ?: sourcePath else sourcePath
    }

    fun isSmbPath(path: String): Boolean = path.startsWith("\\\\") || path.startsWith("//")

    fun classify(path: String): Kind {
        if (isSmbPath(path)) return Kind.SMB
        val file = File(path)
        return when {
            !file.exists() -> Kind.MISSING
            file.isDirectory -> Kind.FOLDER
            isReadableArchive(file.name) -> Kind.ARCHIVE
            isImage(file.name) -> Kind.IMAGE
            isText(file.name) -> Kind.TEXT
            else -> Kind.OTHER
        }
    }

    /**
     * Result of [probeImages]: image files directly in the folder, and whether an image was found
     * further down. When no images are found, textOnly indicates readable text was found.
     */
    data class ImageProbe(val directImages: Int, val foundBelow: Boolean, val textOnly: Boolean = false) {
        val hasImages: Boolean get() = directImages > 0 || foundBelow
        val hasViewableFiles: Boolean get() = hasImages || textOnly
    }

    /** Extensions that are certainly files, so [probeImages] can skip the isDirectory check for them. */
    internal val KNOWN_FILE_EXTENSIONS = IMAGE_EXTENSIONS + ARCHIVE_EXTENSIONS + textExtensions + setOf(
        ".torrent", ".db",
        ".pdf", ".epub", ".mp4", ".mkv", ".webm", ".avi", ".mp3", ".exe",
    )

    /**
     * Live check for image files, built to be fast on large libraries: one directory listing for the
     * folder itself (names only, no per-file stat), and only if that has no images a breadth-first
     * walk of up to [maxDepth] levels of subfolders that stops at the first image. Unreadable
     * folders count as having no images.
     */
    fun probeImages(folder: File, maxDepth: Int = 2): ImageProbe {
        val names = folder.list() ?: return ImageProbe(0, false)
        val direct = names.count { !it.startsWith(".") && isImage(it) }
        if (direct > 0) return ImageProbe(direct, false)

        var hasText = names.any { !it.startsWith(".") && isText(it) }
        var level = subfolders(folder, names)
        for (depth in 0 until maxDepth) {
            val next = mutableListOf<File>()
            for (dir in level) {
                val childNames = dir.list() ?: continue
                if (childNames.any { !it.startsWith(".") && isImage(it) }) return ImageProbe(0, true)
                if (!hasText) hasText = childNames.any { !it.startsWith(".") && isText(it) }
                if (depth < maxDepth - 1) next += subfolders(dir, childNames)
            }
            if (next.isEmpty()) break
            level = next
        }
        return ImageProbe(0, false, hasText)
    }

    /** Visible subfolders of [parent] from its listed [names]; only names without a known file extension are stat'ed. */
    internal fun subfolders(parent: File, names: Array<String>): List<File> = names
        .filter { !it.startsWith(".") && extensionOf(it) !in KNOWN_FILE_EXTENSIONS }
        .map { File(parent, it) }
        .filter { it.isDirectory }

    /** Children of [folder]: folders first, then files, each in natural order. Hidden files are skipped. */
    fun listChildren(folder: File): List<File> {
        val children = folder.listFiles()?.filter { !it.name.startsWith(".") } ?: return emptyList()
        val byName = compareBy<File, String>(NaturalOrderComparator) { it.name }
        return children.filter { it.isDirectory }.sortedWith(byName) +
            children.filter { !it.isDirectory }.sortedWith(byName)
    }

    /** Readable pages of a folder (its image files) or of a .cbz/.zip (its image entries), natural-sorted. */
    fun pages(source: File): List<Page> = when {
        source.isDirectory -> source.listFiles()
            ?.filter { it.isFile && isImage(it.name) }
            ?.sortedWith(compareBy(NaturalOrderComparator) { it.name })
            ?.map { Page.FilePage(it) }
            ?: emptyList()
        source.isFile && isReadableArchive(source.name) -> ZipFile(source).use { zip ->
            zip.entries().asSequence()
                .filter { !it.isDirectory && isImage(it.name) && !it.name.substringAfterLast('/').startsWith(".") }
                .map { it.name }
                .sortedWith(NaturalOrderComparator)
                .map { Page.ZipPage(source.absolutePath, it) }
                .toList()
        }
        else -> emptyList()
    }

    /** Reads one zip entry fully into memory. */
    fun readZipEntry(zipPath: String, entryName: String): ByteArray =
        ZipFile(zipPath).use { zip ->
            val entry = zip.getEntry(entryName) ?: throw FileNotFoundException("$entryName in $zipPath")
            zip.getInputStream(entry).use { it.readBytes() }
        }
}

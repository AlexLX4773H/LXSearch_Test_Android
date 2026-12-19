package com.example.lxsearch.core

import java.io.File
import java.io.FileNotFoundException
import java.util.zip.ZipFile

/** Listing and classification of local folders, images and .cbz/.zip archives for the viewer. */
object LocalMedia {

    enum class Kind { FOLDER, ARCHIVE, IMAGE, OTHER, SMB, MISSING }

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

    fun isImage(name: String): Boolean = extensionOf(name) in IMAGE_EXTENSIONS

    fun isReadableArchive(name: String): Boolean = extensionOf(name) in READABLE_ARCHIVE_EXTENSIONS

    fun isSmbPath(path: String): Boolean = path.startsWith("\\\\") || path.startsWith("//")

    fun classify(path: String): Kind {
        if (isSmbPath(path)) return Kind.SMB
        val file = File(path)
        return when {
            !file.exists() -> Kind.MISSING
            file.isDirectory -> Kind.FOLDER
            isReadableArchive(file.name) -> Kind.ARCHIVE
            isImage(file.name) -> Kind.IMAGE
            else -> Kind.OTHER
        }
    }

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

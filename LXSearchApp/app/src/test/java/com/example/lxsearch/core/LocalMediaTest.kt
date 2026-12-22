package com.example.lxsearch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LocalMediaTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun zipWith(name: String, entries: Map<String, ByteArray>): File {
        val file = File(temp.root, name)
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (entryName, bytes) ->
                zip.putNextEntry(ZipEntry(entryName))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return file
    }

    @Test
    fun listChildrenPutsFoldersFirstInNaturalOrderAndSkipsHidden() {
        val dir = temp.newFolder("book")
        listOf("10.jpg", "2.jpg", "1.jpg", ".nomedia").forEach { File(dir, it).writeText("x") }
        listOf("Chapter 10", "Chapter 2").forEach { File(dir, it).mkdir() }

        val names = LocalMedia.listChildren(dir).map { it.name }

        assertEquals(listOf("Chapter 2", "Chapter 10", "1.jpg", "2.jpg", "10.jpg"), names)
    }

    @Test
    fun folderPagesAreImagesOnlyNaturallySorted() {
        val dir = temp.newFolder("book")
        listOf("3.png", "ComicInfo.xml", "1.png", "12.webp", "2.JPG").forEach { File(dir, it).writeText("x") }
        File(dir, "sub").mkdir()

        val pages = LocalMedia.pages(dir).map { it.name }

        assertEquals(listOf("1.png", "2.JPG", "3.png", "12.webp"), pages)
    }

    @Test
    fun zipPagesAreImageEntriesNaturallySorted() {
        val zip = zipWith(
            "book.cbz",
            mapOf(
                "ComicInfo.xml" to "<x/>".toByteArray(),
                "pages/10.jpg" to byteArrayOf(10),
                "pages/9.jpg" to byteArrayOf(9),
                "pages/01.jpg" to byteArrayOf(1),
            ),
        )

        val pages = LocalMedia.pages(zip)

        assertEquals(listOf("01.jpg", "9.jpg", "10.jpg"), pages.map { it.name })
        val first = pages.first() as LocalMedia.Page.ZipPage
        assertTrue(LocalMedia.readZipEntry(first.zipPath, first.entryName).contentEquals(byteArrayOf(1)))
    }

    @Test
    fun classifyRecognisesEveryKind() {
        val dir = temp.newFolder("book")
        val archive = zipWith("book.zip", mapOf("1.jpg" to byteArrayOf(1)))
        val image = File(dir, "1.jpg").apply { writeText("x") }
        val text = File(dir, "notes.txt").apply { writeText("x") }
        val rar = File(dir, "book.rar").apply { writeText("x") }

        assertEquals(LocalMedia.Kind.FOLDER, LocalMedia.classify(dir.absolutePath))
        assertEquals(LocalMedia.Kind.ARCHIVE, LocalMedia.classify(archive.absolutePath))
        assertEquals(LocalMedia.Kind.IMAGE, LocalMedia.classify(image.absolutePath))
        assertEquals(LocalMedia.Kind.TEXT, LocalMedia.classify(text.absolutePath))
        assertEquals(LocalMedia.Kind.OTHER, LocalMedia.classify(rar.absolutePath))
        assertEquals(LocalMedia.Kind.MISSING, LocalMedia.classify(File(dir, "gone").absolutePath))
        assertEquals(LocalMedia.Kind.SMB, LocalMedia.classify("""\\192.168.1.2\Share\Book"""))
    }

    /** Creates [relPath] under a fresh folder [root] (empty file), making parent folders. */
    private fun touch(root: File, relPath: String) {
        val f = File(root, relPath)
        f.parentFile?.mkdirs()
        f.writeText("x")
    }

    @Test
    fun probeCountsImagesDirectlyInside() {
        val root = temp.newFolder("direct")
        listOf("1.png", "2.JPG", "3.webp", "info.txt", ".hidden.png").forEach { touch(root, it) }
        assertEquals(LocalMedia.ImageProbe(3, false), LocalMedia.probeImages(root))
    }

    @Test
    fun probeFindsImagesOneAndTwoLevelsDown() {
        val one = temp.newFolder("one")
        touch(one, "Chapter 1/1.png")
        assertEquals(LocalMedia.ImageProbe(0, true), LocalMedia.probeImages(one))

        val two = temp.newFolder("two")
        touch(two, "Ch 1/Pages/1.png")
        touch(two, "Ch 1/notes.txt")
        assertEquals(LocalMedia.ImageProbe(0, true), LocalMedia.probeImages(two))
    }

    @Test
    fun probeStopsAfterTwoLevels() {
        val deep = temp.newFolder("deep")
        touch(deep, "a/b/c/1.png")
        assertFalse(LocalMedia.probeImages(deep).hasImages)
    }

    @Test
    fun probeReportsEmptyAndNonImageFolders() {
        assertFalse(LocalMedia.probeImages(temp.newFolder("empty")).hasImages)
        val junk = temp.newFolder("junk")
        listOf("book.torrent", "readme.txt", "sub/info.json").forEach { touch(junk, it) }
        assertFalse(LocalMedia.probeImages(junk).hasImages)
        assertTrue(LocalMedia.probeImages(junk).textOnly)
        assertFalse(LocalMedia.probeImages(File(temp.root, "does-not-exist")).hasImages)
    }

    @Test
    fun probeLooksInsideFolderNamesWithDots() {
        val series = temp.newFolder("series")
        touch(series, "Vol. 1/001.jpg")
        assertTrue(LocalMedia.probeImages(series).hasImages)
    }

    @Test
    fun parentFolderIsOneLevelUp() {
        val chapter = temp.newFolder("series", "chapter 1")
        assertEquals(File(temp.root, "series").absolutePath, LocalMedia.parentFolder(chapter.absolutePath))
    }

    @Test
    fun parentFolderOfAFilesystemRootIsNull() {
        val root = generateSequence(temp.root.absoluteFile) { it.parentFile }.last()
        assertNull(LocalMedia.parentFolder(root.path))
    }

    @Test
    fun readerFolderOfAnArchiveIsTheFolderItIsIn() {
        val dir = File(temp.root, "x")
        assertEquals(dir.path, LocalMedia.readerFolder(File(dir, "g.zip").path))
        assertEquals(dir.path, LocalMedia.readerFolder(File(dir, "g.CBZ").path))
    }

    @Test
    fun readerFolderOfAnImageFolderIsItself() {
        val gallery = File(temp.root, "x/gallery").path
        assertEquals(gallery, LocalMedia.readerFolder(gallery))
    }

    @Test
    fun breadcrumbsEndWithTheFolderAndItsParents() {
        val chapter = temp.newFolder("series", "chapter 1")
        val crumbs = LocalMedia.breadcrumbs(chapter.absolutePath)
        val series = File(temp.root, "series")
        assertEquals(
            listOf(LocalMedia.Crumb("series", series.absolutePath), LocalMedia.Crumb("chapter 1", chapter.absolutePath)),
            crumbs.takeLast(2),
        )
    }

    @Test
    fun eachBreadcrumbIsTheParentOfTheNext() {
        val chapter = temp.newFolder("series", "chapter 1")
        val crumbs = LocalMedia.breadcrumbs(chapter.absolutePath)
        crumbs.zipWithNext().forEach { (upper, lower) ->
            assertEquals(upper.path, LocalMedia.parentFolder(lower.path))
        }
    }

    @Test
    fun theTopBreadcrumbShowsItsFullPathAndHasNothingAbove() {
        val chapter = temp.newFolder("series", "chapter 1")
        val top = LocalMedia.breadcrumbs(chapter.absolutePath).first()
        assertEquals(top.path, top.label)
        assertNull(LocalMedia.parentFolder(top.path))
    }
}

package com.example.lxsearch.core

import org.junit.Assert.assertEquals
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
        val other = File(dir, "notes.txt").apply { writeText("x") }
        val rar = File(dir, "book.rar").apply { writeText("x") }

        assertEquals(LocalMedia.Kind.FOLDER, LocalMedia.classify(dir.absolutePath))
        assertEquals(LocalMedia.Kind.ARCHIVE, LocalMedia.classify(archive.absolutePath))
        assertEquals(LocalMedia.Kind.IMAGE, LocalMedia.classify(image.absolutePath))
        assertEquals(LocalMedia.Kind.OTHER, LocalMedia.classify(other.absolutePath))
        assertEquals(LocalMedia.Kind.OTHER, LocalMedia.classify(rar.absolutePath))
        assertEquals(LocalMedia.Kind.MISSING, LocalMedia.classify(File(dir, "gone").absolutePath))
        assertEquals(LocalMedia.Kind.SMB, LocalMedia.classify("""\\192.168.1.2\Share\Book"""))
    }
}

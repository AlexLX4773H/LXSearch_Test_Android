package com.example.lxsearch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TrashManagerTest {

    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var library: File
    private lateinit var trash: TrashManager

    @Before
    fun setUp() {
        library = temp.newFolder("library")
        trash = TrashManager(File(temp.root, "trash"))
    }

    private fun bookWithPages(name: String, pages: Int): File =
        File(library, name).apply {
            mkdirs()
            repeat(pages) { File(this, "${it + 1}.jpg").writeBytes(ByteArray(100)) }
        }

    @Test
    fun movesFileToTrashAndListsIt() {
        val file = File(library, "cover.jpg").apply { writeBytes(ByteArray(42)) }

        val item = trash.moveToTrash(file, now = 1000L)

        assertFalse(file.exists())
        assertTrue(item.storedFile.isFile)
        val listed = trash.list().single()
        assertEquals("cover.jpg", listed.name)
        assertEquals(file.absolutePath, listed.originalPath)
        assertEquals(1000L, listed.deletedAt)
        assertEquals(42L, listed.sizeBytes)
        assertFalse(listed.isDirectory)
    }

    @Test
    fun movesFolderWithContents() {
        val book = bookWithPages("Book A", 3)

        val item = trash.moveToTrash(book)

        assertFalse(book.exists())
        assertTrue(item.isDirectory)
        assertEquals(300L, item.sizeBytes)
        assertEquals(3, item.storedFile.listFiles()!!.size)
    }

    @Test
    fun restorePutsItemBackAtOriginalPath() {
        val book = bookWithPages("Book A", 2)
        val item = trash.moveToTrash(book)

        val result = trash.restore(item.id)

        assertFalse(result.renamed)
        assertEquals(book.absoluteFile, result.restoredTo)
        assertEquals(2, book.listFiles()!!.size)
        assertTrue(trash.list().isEmpty())
    }

    @Test
    fun restoreRecreatesMissingParentFolders() {
        val nested = File(library, "Series/Book").apply { mkdirs() }
        val page = File(nested, "1.jpg").apply { writeBytes(ByteArray(10)) }
        val item = trash.moveToTrash(page)
        File(library, "Series").deleteRecursively()

        trash.restore(item.id)

        assertTrue(page.isFile)
    }

    @Test
    fun restoreRenamesWhenOriginalNameIsTaken() {
        val file = File(library, "page.jpg").apply { writeText("old") }
        val first = trash.moveToTrash(file)
        File(library, "page.jpg").writeText("new")
        val second = trash.moveToTrash(File(library, "page.jpg"))
        File(library, "page.jpg").writeText("newest")

        val r1 = trash.restore(first.id)
        val r2 = trash.restore(second.id)

        assertTrue(r1.renamed)
        assertEquals("page (restored).jpg", r1.restoredTo.name)
        assertEquals("old", r1.restoredTo.readText())
        assertEquals("page (restored 2).jpg", r2.restoredTo.name)
        assertEquals("newest", File(library, "page.jpg").readText())
    }

    @Test
    fun listIsNewestFirstAndSurvivesNewManagerInstance() {
        trash.moveToTrash(File(library, "a.txt").apply { writeText("a") }, now = 1L)
        trash.moveToTrash(File(library, "b.txt").apply { writeText("b") }, now = 2L)

        val reopened = TrashManager(File(temp.root, "trash"))

        assertEquals(listOf("b.txt", "a.txt"), reopened.list().map { it.name })
    }

    @Test
    fun deletePermanentlyRemovesOnlyThatItem() {
        val a = trash.moveToTrash(File(library, "a.txt").apply { writeText("a") })
        trash.moveToTrash(File(library, "b.txt").apply { writeText("b") })

        assertTrue(trash.deletePermanently(a.id))

        assertEquals(listOf("b.txt"), trash.list().map { it.name })
    }

    @Test
    fun deletePermanentlyRejectsPathsOutsideTrash() {
        val outside = File(temp.root, "keep").apply { mkdirs() }

        assertFalse(trash.deletePermanently("../keep"))
        assertTrue(outside.exists())
    }

    @Test
    fun emptyTrashRemovesEverything() {
        trash.moveToTrash(bookWithPages("Book A", 1))
        trash.moveToTrash(File(library, "b.txt").apply { writeText("b") })

        assertEquals(2, trash.emptyTrash())
        assertTrue(trash.list().isEmpty())
        assertEquals(0L, trash.totalSize())
    }

    @Test
    fun sameNameTrashedTwiceGetsSeparateSlots() {
        trash.moveToTrash(File(library, "x.jpg").apply { writeText("1") }, now = 5L)
        trash.moveToTrash(File(library, "x.jpg").apply { writeText("2") }, now = 5L)

        val items = trash.list()
        assertEquals(2, items.size)
        assertEquals(setOf("1", "2"), items.map { it.storedFile.readText() }.toSet())
    }
}

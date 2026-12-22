package com.example.lxsearch.ui.searchview

import com.example.lxsearch.core.TrashManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TrashPreviewTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun mixedSelectionMatchesStoredTrashSizes() = runBlocking {
        val cover = temp.newFile("cover.jpg").apply { writeBytes(ByteArray(42)) }
        val book = temp.newFolder("book")
        File(book, "page.jpg").writeBytes(ByteArray(100))
        temp.newFolder("book", "extra").resolve("bonus.jpg").writeBytes(ByteArray(23))
        val empty = temp.newFolder("empty")
        val preview = trashPreview(cover.length(), listOf(book, empty))

        assertEquals(123L, preview.folderBytes[book])
        assertEquals(0L, preview.folderBytes[empty])
        assertEquals(165L, preview.totalBytes)
        val trash = TrashManager(temp.newFolder("trash"))
        listOf(cover, book, empty).forEach { trash.moveToTrash(it) }
        assertEquals(trash.totalSize(), preview.totalBytes)
    }

    @Test
    fun missingFolderMakesTotalUnavailable() = runBlocking {
        val preview = trashPreview(42L, listOf(temp.root.resolve("missing")))
        assertNull(preview.totalBytes)
    }
}

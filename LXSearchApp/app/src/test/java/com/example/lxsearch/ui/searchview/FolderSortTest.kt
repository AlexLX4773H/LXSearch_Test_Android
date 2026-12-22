package com.example.lxsearch.ui.searchview

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FolderSortTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun sizesIncludeNestedFiles() = runBlocking {
        val folder = temp.newFolder("album")
        folder.resolve("cover.jpg").writeBytes(ByteArray(12))
        temp.newFolder("album", "chapter").resolve("page.jpg").writeBytes(ByteArray(30))
        assertEquals(42L, folderSize(folder))
        assertEquals(0L, folderSize(temp.newFolder("empty")))
    }

    @Test
    fun allOrdersKeepFilesInPlaceAndBreakTiesByNaturalName() {
        fun folder(name: String, value: Long?) = BrowserEntry(File(name), true, 0, 0, value)
        val folders = listOf(folder("a", null), folder("b2", 10), folder("b10", 10), folder("c", 2))
        val files = listOf("2.jpg", "10.jpg", "info.xml").mapIndexed { i, name ->
            BrowserEntry(File(name), false, 0, 30L - i)
        }
        val sizes = folders.associate { it.file to it.modifiedMillis?.let { date -> 100L - date } }
        for (sort in FolderSort.entries) {
            val result = sortFolders(folders + files, sort, sizes)
            val expected = when (sort) {
                FolderSort.NAME -> listOf("a", "b2", "b10", "c")
                FolderSort.LARGEST, FolderSort.OLDEST -> listOf("c", "b2", "b10", "a")
                FolderSort.SMALLEST, FolderSort.NEWEST -> listOf("b2", "b10", "c", "a")
            }
            assertEquals(expected, result.take(4).map { it.file.name })
            assertEquals(files, result.drop(4))
        }
    }
}

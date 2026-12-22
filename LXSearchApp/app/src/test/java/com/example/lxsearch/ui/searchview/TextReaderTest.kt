package com.example.lxsearch.ui.searchview

import com.example.lxsearch.core.LocalMedia
import com.example.lxsearch.core.readTextPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TextReaderTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun textFilesOpenDirectlyAndRemainVisibleInSearch() {
        val folder = temp.newFolder("documents")
        for (name in listOf("ComicInfo.XML", "data.Json", "notes.txt", "rows.csv", "readme.md")) {
            val file = folder.resolve(name).apply { writeText("test") }
            var opened: String? = null
            assertTrue(openLocalPath(file.path, { error("Opened folder") }, { path, entry ->
                assertEquals(null, entry)
                opened = path
            }))
            assertEquals(file.path, opened)
        }
        assertTrue(LocalMedia.probeImages(temp.root).hasViewableFiles)
        assertEquals(LocalMedia.Kind.FOLDER, LocalMedia.classify(temp.newFolder("folder.xml").path))
    }

    @Test
    fun preservesMarkupWhitespaceAndUnicodeAcrossPages() {
        val file = temp.newFile("info.xml")
        val text = "<a>\n  " + "x".repeat(16374) + "😀</a>"
        file.writeText("\uFEFF$text")
        val first = readTextPage(file, 0)
        assertEquals(2L, first.pageCount)
        assertEquals(text, first.content + readTextPage(file, 1).content)
    }

    @Test
    fun emptyFileHasOneEmptyPage() {
        assertEquals("", readTextPage(temp.newFile("empty.txt"), 0).content)
    }
}

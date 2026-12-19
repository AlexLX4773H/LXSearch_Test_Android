package com.example.lxsearch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MoveToTempTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun failedMoveIsReportedAndNotCounted() {
        val source = temp.newFolder("src", "Series", "Book")
        val blocked = temp.newFolder("dest", "Series", "Book")
        File(blocked, "existing.jpg").writeText("x") // non-empty target: rename fails

        val logs = MoveToTemp.executeMove(
            mapOf("Book" to MoveToTemp.MoveInfo(source.absolutePath, blocked.absolutePath))
        )

        assertTrue(source.exists())
        assertTrue(logs.any { it.startsWith("ERROR") && it.contains("Book") })
        assertEquals("Moved 0 of 1 items.", logs.last())
    }

    @Test
    fun moveThenRemoveDeletesTheEmptiedParent() {
        val series = temp.newFolder("src", "Series")
        val book = File(series, "Book").apply { mkdirs() }
        val dest = File(temp.root, "dest/Series/Book")

        val moveLogs = MoveToTemp.executeMove(mapOf("Book" to MoveToTemp.MoveInfo(book.absolutePath, dest.absolutePath)))
        val removeLogs = MoveToTemp.executeRemove(mapOf("Series" to series.absolutePath))

        assertEquals("Moved 1 of 1 items.", moveLogs.last())
        assertTrue(dest.isDirectory)
        assertFalse(series.exists())
        assertEquals("Removed 1 of 1 folders.", removeLogs.last())
    }

    @Test
    fun removeAloneCannotDeleteParentThatStillHasChildren() {
        val series = temp.newFolder("src", "Series")
        File(series, "Book").mkdirs()

        val logs = MoveToTemp.executeRemove(mapOf("Series" to series.absolutePath))

        assertTrue(series.exists())
        assertEquals("Removed 0 of 1 folders.", logs.last())
    }
}

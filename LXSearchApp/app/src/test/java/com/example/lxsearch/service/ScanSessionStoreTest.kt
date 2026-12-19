package com.example.lxsearch.service

import com.example.lxsearch.core.MoveToTemp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ScanSessionStoreTest {

    private val scan = MoveToTemp.ScanResult(
        moveItems = mapOf("Book" to MoveToTemp.MoveInfo("/a/Book", "/b/Book")),
        emptyFolders = mapOf("Series" to "/a/Series"),
        logs = listOf("EMPTY: /a/Book"),
    )

    @Before
    fun setUp() {
        ScanSessionStore.clearMoveToTemp()
        LXJobManager.resetToIdle()
        LXJobManager.clearLogs()
    }

    @Test
    fun sessionSurvivesExecutionJobCompleting() {
        // Regression: the screen used to lose its scan when a Move job completed, rendering blank.
        ScanSessionStore.setMoveToTempScan(scan)
        val job = LXJob.MoveToTempMove(scan.moveItems)
        LXJobManager.startJobStateForTesting(job)
        LXJobManager.completeJob("Moved 1 of 1 items.")
        ScanSessionStore.markMoveToTempDone(move = true)

        val session = ScanSessionStore.moveToTemp.value
        assertNotNull(session)
        assertEquals(scan, session!!.scan)
        assertTrue(session.moveDone)
        assertFalse(session.removeDone)
        assertTrue(LXJobManager.jobState.value is JobState.Completed)
    }

    @Test
    fun markDoneAccumulatesAndNewScanResetsFlags() {
        ScanSessionStore.setMoveToTempScan(scan)
        ScanSessionStore.markMoveToTempDone(move = true)
        ScanSessionStore.markMoveToTempDone(remove = true)
        assertTrue(ScanSessionStore.moveToTemp.value!!.moveDone)
        assertTrue(ScanSessionStore.moveToTemp.value!!.removeDone)

        ScanSessionStore.setMoveToTempScan(scan)
        assertFalse(ScanSessionStore.moveToTemp.value!!.moveDone)
        assertFalse(ScanSessionStore.moveToTemp.value!!.removeDone)
    }

    @Test
    fun markDoneWithoutSessionIsIgnored() {
        ScanSessionStore.markMoveToTempDone(move = true)
        assertNull(ScanSessionStore.moveToTemp.value)
    }

    @Test
    fun moveAndRemoveJobCarriesBothPayloads() {
        val job = LXJob.MoveToTempMoveAndRemove(scan.moveItems, scan.emptyFolders)
        assertEquals("Move & Remove Empty", job.title)
        assertEquals(scan.moveItems, job.items)
        assertEquals(scan.emptyFolders, job.folders)
    }
}

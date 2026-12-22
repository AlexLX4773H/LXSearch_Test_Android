package com.example.lxsearch.service

import com.example.lxsearch.core.MoveToTemp
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

class JobQueueTest {
    private val manager = LXJobManager
    private val state get() = manager.queue.value
    private val first = LXJob.CreateFileList(FileListVersion.V1)
    private val second = LXJob.CreateFileList(FileListVersion.V2)
    private val third = LXJob.NameCircle

    @Before fun reset() = manager.resetForTesting()

    @Test fun reorderedJobsPromoteOnceAndKeepLogs() {
        listOf(first, second, third, first, second).forEach(manager::startJobStateForTesting)
        assertEquals(listOf(second, third), state.pending.map { it.job })
        val id = state.pending.last().id
        manager.move(id, -1)
        manager.move(id, -1)
        manager.addLog("first log")
        manager.completeJob("one")
        assertEquals(third, state.active?.job)
        manager.remove(id)
        assertEquals(third, state.active?.job)
        assertTrue("first log" in state.recent.single().logs)
        assertFalse("first log" in manager.recentLogs.value)
        manager.completeJob("two")
        assertEquals(second, state.active?.job)
        manager.completeJob("three")
        assertNull(state.active)
        assertEquals(3, state.recent.size)
    }

    @Test fun failureAndCancellationPauseUntilResumed() {
        for (cancel in listOf(true, false)) {
            val queue = JobQueue()
            listOf(first, second, third).forEach { queue.submit(it) }
            val id = queue.state.value.active!!.id
            if (cancel) queue.cancel(id)
            assertEquals(first, queue.state.value.active?.job)
            queue.finish(JobRecord(id, first.title, if (cancel) "Cancelled" else "Failed", "", emptyList()), false)
            assertTrue(queue.state.value.paused)
            assertNull(queue.state.value.active)
            queue.move(queue.state.value.pending.last().id, -1)
            queue.submit(first)
            queue.remove(queue.state.value.pending.last().id)
            queue.resume()
            queue.resume()
            assertEquals(third, queue.state.value.active?.job)
            assertEquals(second, queue.state.value.pending.single().job)
        }
    }

    @Test fun cancelAndStaleActionsCannotSkipTheNextJob() {
        manager.startJobStateForTesting(first)
        manager.startJobStateForTesting(second)
        val id = state.active!!.id
        manager.cancelJob(id)
        assertTrue(state.cancelling)
        assertEquals(first, state.active?.job)
        manager.notifyJobCancelled()
        assertTrue(state.paused)
        manager.remove(state.pending.single().id)
        assertFalse(state.paused)
        manager.startJobStateForTesting(third)
        manager.cancelJob(id)
        assertFalse(state.cancelling)
    }

    @Test fun concurrentDuplicateRequestsHaveOneActiveJob() {
        val gate = CountDownLatch(1)
        val requests = List(24) { listOf(first, second, third)[it % 3] }
        val threads = requests.map { job ->
            thread { gate.await(); manager.startJobStateForTesting(job) }
        }
        gate.countDown()
        threads.forEach { it.join() }
        val entries = listOf(state.active!!) + state.pending
        assertEquals(3, entries.size)
        assertEquals(requests.toSet(), entries.map { it.job }.toSet())
    }

    @Test fun confirmedSelectionsDoNotFollowNewScans() {
        val items = mapOf("a" to MoveToTemp.MoveInfo("from", "to"))
        val move = LXJob.MoveToTempMove(items)
        manager.startJobStateForTesting(first)
        manager.startJobStateForTesting(move)
        ScanSessionStore.setMoveToTempScan(MoveToTemp.ScanResult(emptyMap(), emptyMap(), emptyList()))
        manager.completeJob("done")
        assertEquals(move, state.active?.job)
        ScanSessionStore.markMoveToTempDone(move = true, expected = move)
        assertFalse(ScanSessionStore.moveToTemp.value!!.moveDone)
        ScanSessionStore.clearMoveToTemp()
    }
}

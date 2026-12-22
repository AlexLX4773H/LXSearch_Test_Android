package com.example.lxsearch.ui.main

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import com.example.lxsearch.service.*
import com.example.lxsearch.ui.JobsScreen
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class JobsScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val manager = LXJobManager

    @After fun cleanUp() {
        manager.resetForTesting()
        ScanSessionStore.clearMoveToTemp()
        ScanSessionStore.clearMoveFromSource()
    }

    @Test fun queueStaysStillAsProgressWrapsAndLogsGrow() {
        manager.startJobStateForTesting(LXJob.NameCircle)
        manager.startJobStateForTesting(LXJob.MoveToTempScan)
        compose.setContent { JobsScreen({}, {}) }
        val heading = compose.onNodeWithText("Queued jobs (1)")
        heading.performScrollTo()
        val initialTop = heading.fetchSemanticsNode().boundsInRoot.top
        repeat(8) { index ->
            val message = if (index % 2 == 0) "Long folder name/".repeat(30) else "Done"
            compose.runOnIdle {
                manager.updateProgress(message, index)
                manager.addLog(message)
            }
            assertEquals(initialTop, heading.fetchSemanticsNode().boundsInRoot.top, 0f)
        }
    }

    @Test fun reorderRemoveAndCancel() {
        manager.startJobStateForTesting(LXJob.NameCircle)
        manager.startJobStateForTesting(LXJob.MoveToTempScan)
        manager.startJobStateForTesting(LXJob.MoveFromSourceScan)
        compose.setContent { JobsScreen({}, {}) }
        compose.onNodeWithContentDescription("Move Move To Temp (Scan) down").performScrollTo().performClick()
        compose.onNodeWithText("1. Move From Source (Scan)").assertExists()
        compose.onAllNodesWithText("Remove")[0].performScrollTo().performClick()
        compose.onNodeWithText("Remove job").performClick()
        compose.onNodeWithText("Queued jobs (1)").assertExists()
        compose.onNodeWithText("Cancel").performScrollTo().performClick()
        compose.onNodeWithText("Cancel job").performClick()
        compose.runOnIdle { manager.notifyJobCancelled() }
        compose.onNodeWithText("Resume Queue").assertExists()
    }

}

class BackgroundQueueTest {
    @Test fun serviceRunsScansInOrderWhenActivityStops() {
        val manager = LXJobManager
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertTrue(manager.startJob(activity, LXJob.MoveToTempScan))
                assertFalse(manager.startJob(activity, LXJob.MoveToTempScan))
                assertTrue(manager.startJob(activity, LXJob.MoveFromSourceScan))
            }
            scenario.moveToState(Lifecycle.State.CREATED)
            val finished = runBlocking {
                withTimeout(60000) { manager.queue.first { it.active == null } }
            }
            val records = finished.recent.reversed()
            manager.resetForTesting()
            ScanSessionStore.clearMoveToTemp()
            ScanSessionStore.clearMoveFromSource()
            assertEquals(listOf(LXJob.MoveToTempScan.title, LXJob.MoveFromSourceScan.title), records.map { it.title })
            assertTrue(records.toString(), records.all { it.status == "Completed" })
        }
    }
}

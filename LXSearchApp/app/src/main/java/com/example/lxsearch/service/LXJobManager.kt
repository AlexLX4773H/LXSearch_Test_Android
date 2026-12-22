package com.example.lxsearch.service

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.example.lxsearch.core.MoveFromSource
import com.example.lxsearch.core.MoveToTemp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** Which Create File List job: V1 basic, V2 enhanced (full rebuilds), V3 delta update with word counts. */
enum class FileListVersion { V1, V2, V3 }

sealed interface LXJob {
    val title: String

    data class CreateFileList(val version: FileListVersion) : LXJob {
        override val title: String = "Create File List (${version.name})"
    }

    data object NameCircle : LXJob {
        override val title: String = "Name-Circle Relations"
    }

    data object MoveToTempScan : LXJob {
        override val title: String = "Move To Temp (Scan)"
    }

    data class MoveToTempMove(val items: Map<String, MoveToTemp.MoveInfo>) : LXJob {
        override val title: String = "Move To Temp"
    }

    data class MoveToTempRemove(val folders: Map<String, String>) : LXJob {
        override val title: String = "Remove Empty Folders"
    }

    data class MoveToTempMoveAndRemove(
        val items: Map<String, MoveToTemp.MoveInfo>,
        val folders: Map<String, String>
    ) : LXJob {
        override val title: String = "Move & Remove Empty"
    }

    data object MoveFromSourceScan : LXJob {
        override val title: String = "Move From Source (Scan)"
    }

    data class MoveFromSourceMove(val items: Map<String, MoveFromSource.MoveInfo>) : LXJob {
        override val title: String = "Move From Source"
    }
}

sealed interface JobState {
    data object Idle : JobState

    data class Running(
        val job: LXJob,
        val progressText: String = "Starting job...",
        val count: Int = 0
    ) : JobState

    data class Completed(
        val job: LXJob,
        val summary: String,
        val resultData: Any? = null
    ) : JobState

    data class Cancelled(
        val job: LXJob
    ) : JobState

    data class Failed(
        val job: LXJob,
        val errorMessage: String
    ) : JobState
}

object LXJobManager {

    private val _jobState = MutableStateFlow<JobState>(JobState.Idle)
    val jobState: StateFlow<JobState> = _jobState.asStateFlow()

    private val _recentLogs = MutableStateFlow<List<String>>(emptyList())
    val recentLogs: StateFlow<List<String>> = _recentLogs.asStateFlow()

    private const val MAX_LOG_LINES = 200

    @Synchronized
    fun addLog(line: String) {
        val current = _recentLogs.value
        val updated = if (current.size >= MAX_LOG_LINES) {
            current.drop(current.size - MAX_LOG_LINES + 1) + line
        } else {
            current + line
        }
        _recentLogs.value = updated
    }

    @Synchronized
    fun clearLogs() {
        _recentLogs.value = emptyList()
    }

    fun isJobRunning(): Boolean = _jobState.value is JobState.Running

    private val scheduler = JobQueue()
    val queue = scheduler.state
    val isCancelled: Boolean get() = queue.value.cancelling || _jobState.value is JobState.Cancelled

    fun startJob(context: Context, job: LXJob): Boolean =
        submit(job) { startService(context) }

    @Synchronized
    private fun submit(job: LXJob, launch: () -> Unit): Boolean {
        val idle = queue.value.active == null && !queue.value.paused
        if (!scheduler.submit(job)) return false
        if (idle) {
            begin()
            launch()
        }
        return true
    }

    @Synchronized
    fun resume(context: Context) {
        if (!queue.value.paused) return
        scheduler.resume()
        begin()
        startService(context)
    }

    private fun startService(context: Context) {
        try {
            ContextCompat.startForegroundService(context, Intent(context, LXJobService::class.java))
        } catch (e: RuntimeException) {
            failJob(e.message ?: "Could not start the background service")
        }
    }

    private fun begin() {
        val job = queue.value.active!!.job
        val message = "Starting ${job.title}..."
        _recentLogs.value = listOf(message)
        _jobState.value = JobState.Running(job, message)
    }

    @Synchronized fun move(id: Long, offset: Int) = scheduler.move(id, offset)
    @Synchronized fun remove(id: Long) = scheduler.remove(id)

    @Synchronized
    fun cancelJob(id: Long) {
        if (queue.value.active?.id != id || isCancelled) return
        scheduler.cancel(id)
        addLog("Cancelling job...")
    }

    @Synchronized
    fun updateProgress(progressText: String, count: Int = 0) {
        val current = _jobState.value as? JobState.Running ?: return
        _jobState.value = current.copy(progressText = progressText, count = count)
    }

    @Synchronized
    fun completeJob(summary: String, resultData: Any? = null) {
        val entry = queue.value.active ?: return
        addLog("✓ $summary")
        finish(entry, JobState.Completed(entry.job, summary, resultData), "Completed", summary)
    }

    @Synchronized
    fun failJob(errorMessage: String) {
        val entry = queue.value.active ?: return
        addLog("ERROR: $errorMessage")
        finish(entry, JobState.Failed(entry.job, errorMessage), "Failed", errorMessage)
    }

    @Synchronized
    fun notifyJobCancelled() {
        val entry = queue.value.active ?: return
        val message = "${entry.job.title} aborted by user."
        addLog(message)
        finish(entry, JobState.Cancelled(entry.job), "Cancelled", message)
    }

    private fun finish(entry: QueueEntry, result: JobState, status: String, summary: String) {
        scheduler.finish(JobRecord(entry.id, entry.job.title, status, summary, recentLogs.value),
            result is JobState.Completed)
        if (queue.value.active != null) begin() else _jobState.value = result
    }

    @Synchronized
    fun resetToIdle() {
        if (!isJobRunning()) _jobState.value = JobState.Idle
    }

    @Synchronized
    internal fun resetForTesting() {
        scheduler.resetForTesting()
        _jobState.value = JobState.Idle
        clearLogs()
    }

    internal fun cancelJobForTesting() = notifyJobCancelled()

    internal fun startJobStateForTesting(job: LXJob) {
        submit(job) {}
    }
}

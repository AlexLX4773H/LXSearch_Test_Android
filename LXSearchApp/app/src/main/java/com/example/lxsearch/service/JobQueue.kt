package com.example.lxsearch.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class QueueEntry(val id: Long, val job: LXJob)
data class JobRecord(val id: Long, val title: String, val status: String, val summary: String, val logs: List<String>)

data class QueueState(
    val active: QueueEntry? = null,
    val pending: List<QueueEntry> = emptyList(),
    val paused: Boolean = false,
    val recent: List<JobRecord> = emptyList(),
    val startedAt: Long = 0L,
    val cancelling: Boolean = false,
) {
    fun contains(job: LXJob) = active?.job == job || pending.any { it.job == job }

    fun label(job: LXJob, action: String): String {
        val index = pending.indexOfFirst { it.job == job }
        return when {
            active?.job == job -> "Running"
            index >= 0 -> "Queued #${index + 1}"
            active != null || paused -> when (job) {
                is LXJob.CreateFileList, LXJob.NameCircle -> "Add to Queue"
                LXJob.MoveFromSourceScan, LXJob.MoveToTempScan -> "Queue Scan"
                else -> "Queue $action"
            }
            else -> action
        }
    }
}

// All transitions, including selecting the next job, are serialized by LXJobManager.
internal class JobQueue {
    private var nextId = 1L
    private val flow = MutableStateFlow(QueueState())
    val state = flow.asStateFlow()
    private var current: QueueState
        get() = flow.value
        set(value) { flow.value = value }

    fun submit(job: LXJob): Boolean {
        if (current.contains(job)) return false
        val entry = QueueEntry(nextId++, job)
        current = if (current.active == null && !current.paused) {
            current.copy(active = entry, startedAt = System.currentTimeMillis())
        } else current.copy(pending = current.pending + entry)
        return true
    }

    fun move(id: Long, offset: Int) {
        val entries = current.pending.toMutableList()
        val from = entries.indexOfFirst { it.id == id }
        if (from < 0 || from + offset !in entries.indices) return
        entries.add(from + offset, entries.removeAt(from))
        current = current.copy(pending = entries)
    }

    fun remove(id: Long) {
        val remaining = current.pending.filterNot { it.id == id }
        current = current.copy(pending = remaining, paused = current.paused && remaining.isNotEmpty())
    }

    fun cancel(id: Long) {
        if (current.active?.id == id) current = current.copy(cancelling = true)
    }

    fun finish(record: JobRecord, success: Boolean) {
        if (current.active?.id != record.id) return
        val paused = !success && current.pending.isNotEmpty()
        val next = if (paused) null else current.pending.firstOrNull()
        current = QueueState(
            active = next,
            pending = if (next == null) current.pending else current.pending.drop(1),
            paused = paused,
            recent = (listOf(record) + current.recent).take(20),
            startedAt = if (next == null) 0 else System.currentTimeMillis()
        )
    }

    fun resume() {
        if (!current.paused) return
        current = current.copy(active = current.pending.first(), pending = current.pending.drop(1),
            paused = false, startedAt = System.currentTimeMillis())
    }

    fun resetForTesting() { current = QueueState() }
}

package com.example.lxsearch.service

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import com.example.lxsearch.MainActivity
import com.example.lxsearch.core.CreateFileListV1
import com.example.lxsearch.core.CreateFileListV2
import com.example.lxsearch.core.CreateFileListV3
import com.example.lxsearch.core.MoveFromSource
import com.example.lxsearch.core.MoveToTemp
import com.example.lxsearch.core.NameCircleRelation
import com.example.lxsearch.data.JobHistoryManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

class LXJobService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var notificationManager: NotificationManager

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createNotificationChannels(this)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "LXSearch:JobExecutionWakeLock"
        ).apply {
            setReferenceCounted(false)
        }
    }

    private var draining = false
    private var interrupted: String? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (draining) return START_NOT_STICKY
        val first = LXJobManager.queue.value.active
        if (first == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(
                this, NotificationHelper.NOTIFICATION_ID_PROGRESS,
                progressNotification(first.job, "Starting..."),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } catch (e: RuntimeException) {
            LXJobManager.failJob(e.message ?: "Foreground service unavailable")
            stopSelf(startId)
            return START_NOT_STICKY
        }
        draining = true
        interrupted = null
        serviceScope.launch { drainQueue() }
        return START_NOT_STICKY
    }

    private fun progressNotification(job: LXJob, text: String) =
        NotificationHelper.buildProgressNotification(
            this, job.title, "$text · ${LXJobManager.queue.value.pending.size} queued"
        )

    // All handoffs and service shutdown occur on the main thread, alongside submissions.
    private suspend fun drainQueue() {
        val progress = serviceScope.launch {
            while (interrupted == null) {
                val running = LXJobManager.jobState.value as? JobState.Running ?: break
                val text = if (LXJobManager.isCancelled) "Cancelling..." else running.progressText
                runCatching {
                    notificationManager.notify(NotificationHelper.NOTIFICATION_ID_PROGRESS,
                        progressNotification(running.job, text))
                }
                delay(1000)
            }
        }
        try {
            while (true) {
                val entry = LXJobManager.queue.value.active ?: break
                try {
                    wakeLock?.acquire(wakeLockTimeoutMs(entry.job))
                    val (summary, data) = withContext(Dispatchers.IO) {
                        checkCancellation()
                        executeJob(entry.job)
                    }
                    checkCancellation()
                    LXJobManager.completeJob(summary, data)
                } catch (e: java.util.concurrent.CancellationException) {
                    val reason = interrupted
                    if (reason != null) LXJobManager.failJob(reason)
                    else LXJobManager.notifyJobCancelled()
                } catch (e: Throwable) {
                    LXJobManager.failJob(interrupted ?: e.message ?: "Unexpected job error")
                } finally {
                    releaseWakeLock()
                }
                val result = LXJobManager.queue.value.recent.firstOrNull { it.id == entry.id } ?: break
                runCatching {
                    NotificationHelper.showCompletionNotification(
                        this, result.title, result.summary, result.status
                    )
                }
            }
        } finally {
            progress.cancel()
            draining = false
            if (interrupted == null) stopServiceNow()
        }
    }

    private fun checkCancellation() {
        if (LXJobManager.isCancelled) throw java.util.concurrent.CancellationException()
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
    }

    private fun stopServiceNow() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        interrupted = "Android background time limit reached. Reopen the app to resume."
        LXJobManager.queue.value.active?.let { LXJobManager.cancelJob(it.id) }
        stopServiceNow()
    }

    private fun executeJob(job: LXJob): Pair<String, Any?> {
        fun updateProgress(text: String, count: Int = 0) {
            LXJobManager.updateProgress(text, count)
            LXJobManager.addLog(text)
        }

        fun recordOperation(logs: List<String>) {
            logs.forEach(LXJobManager::addLog)
            val failure = logs.firstOrNull { it.startsWith("ERROR") }
            if (failure != null) error(logs.last() + " " + failure)
        }

        val outputDir = MainActivity.getOutputDir(this)
        val inputDir = MainActivity.getInputDir(this)

        var summary = ""
        var resultData: Any? = null
        val isCancelledCheck = { LXJobManager.isCancelled }

        // Recheck confirmed paths without adding new matches to the user's selection.
        fun validateTemp(items: Map<String, MoveToTemp.MoveInfo>, folders: Map<String, String>) {
            updateProgress("Checking confirmed folders...")
            val scan = MoveToTemp.scan(::checkCancellation)
            check(items.all { scan.moveItems[it.key] == it.value } &&
                folders.all { scan.emptyFolders[it.key] == it.value }) { "Folders changed. Scan again." }
        }

        when (job) {
            is LXJob.CreateFileList -> {
                when (job.version) {
                    FileListVersion.V1, FileListVersion.V2 -> {
                        val count = if (job.version == FileListVersion.V2) {
                            CreateFileListV2.run(outputDir, inputDir, isCancelled = isCancelledCheck) { progress ->
                                updateProgress("${progress.current}: ${progress.name}", progress.current)
                            }
                        } else {
                            CreateFileListV1.run(outputDir, inputDir, isCancelled = isCancelledCheck) { progress ->
                                updateProgress("${progress.current}: ${progress.name}", progress.current)
                            }
                        }
                        summary = "Processed $count items successfully."
                        resultData = count
                    }
                    FileListVersion.V3 -> {
                        val result = MlKitPageAnalyzer().use { analyzer ->
                            CreateFileListV3.run(outputDir, inputDir, analyzer = analyzer, isCancelled = isCancelledCheck) { progress ->
                                updateProgress(progress.message, progress.current)
                            }
                        }
                        summary = v3Summary(result)
                        resultData = result
                    }
                }
                JobHistoryManager.recordLastRun(this@LXJobService, historyKey(job.version))
            }
            is LXJob.NameCircle -> {
                val r = NameCircleRelation.run(outputDir, inputDir, isCancelled = isCancelledCheck) { progress ->
                    updateProgress(progress.message)
                }
                summary = "Processed ${r.seriesCount} series (${r.duplicateCount} duplicates found)."
                resultData = r
                JobHistoryManager.recordLastRun(this@LXJobService, JobHistoryManager.JobKey.NAME_CIRCLE)
            }
            is LXJob.MoveToTempScan -> {
                updateProgress("Scanning for empty and incomplete folders...")
                val result = MoveToTemp.scan(::checkCancellation)
                summary = "Found ${result.moveItems.size} items to move, ${result.emptyFolders.size} empty folders."
                resultData = result
                ScanSessionStore.setMoveToTempScan(result)
            }
            is LXJob.MoveToTempMove -> {
                validateTemp(job.items, emptyMap())
                updateProgress("Moving ${job.items.size} items to temp...")
                val logs = MoveToTemp.executeMove(job.items, ::checkCancellation)
                recordOperation(logs)
                summary = logs.lastOrNull() ?: "Move finished."
                resultData = logs
                ScanSessionStore.markMoveToTempDone(move = true, expected = job)
            }
            is LXJob.MoveToTempRemove -> {
                validateTemp(emptyMap(), job.folders)
                updateProgress("Removing ${job.folders.size} empty folders...")
                val logs = MoveToTemp.executeRemove(job.folders, ::checkCancellation)
                recordOperation(logs)
                summary = logs.lastOrNull() ?: "Remove finished."
                resultData = logs
                ScanSessionStore.markMoveToTempDone(remove = true, expected = job)
            }
            is LXJob.MoveToTempMoveAndRemove -> {
                validateTemp(job.items, job.folders)
                updateProgress("Moving ${job.items.size} items to temp...")
                val moveLogs = MoveToTemp.executeMove(job.items, ::checkCancellation)
                recordOperation(moveLogs)
                if (isCancelledCheck()) throw java.util.concurrent.CancellationException("Move & Remove aborted by user")
                updateProgress("Removing ${job.folders.size} empty folders...")
                val removeLogs = MoveToTemp.executeRemove(job.folders, ::checkCancellation)
                recordOperation(removeLogs)
                summary = listOfNotNull(moveLogs.lastOrNull(), removeLogs.lastOrNull()).joinToString(" ")
                resultData = moveLogs + removeLogs
                ScanSessionStore.markMoveToTempDone(move = true, remove = true, expected = job)
            }
            is LXJob.MoveFromSourceScan -> {
                updateProgress("Scanning source releases...")
                val result = MoveFromSource.scan(outputDir, inputDir, ::checkCancellation)
                summary = "Matched ${result.items.size} items to series folders."
                resultData = result
                ScanSessionStore.setMoveFromSourceScan(result)
            }
            is LXJob.MoveFromSourceMove -> {
                updateProgress("Checking confirmed sources...")
                val scan = MoveFromSource.scan(outputDir, inputDir, ::checkCancellation)
                check(job.items.all { scan.items[it.key] == it.value }) { "Sources changed. Scan again." }
                updateProgress("Moving ${job.items.size} source items to destinations...")
                val logs = MoveFromSource.executeMove(job.items, ::checkCancellation)
                recordOperation(logs)
                summary = logs.last()
                resultData = logs
                ScanSessionStore.markMoveFromSourceDone(job.items)
            }
        }

        return summary to resultData
    }

    /** V3's first run can OCR a whole library, so it may hold the CPU awake longer than other jobs. */
    private fun wakeLockTimeoutMs(job: LXJob): Long =
        if (job is LXJob.CreateFileList && job.version == FileListVersion.V3) V3_WAKE_LOCK_MS else DEFAULT_WAKE_LOCK_MS

    private fun historyKey(version: FileListVersion): JobHistoryManager.JobKey = when (version) {
        FileListVersion.V1 -> JobHistoryManager.JobKey.CREATE_FILE_LIST_V1
        FileListVersion.V2 -> JobHistoryManager.JobKey.CREATE_FILE_LIST_V2
        FileListVersion.V3 -> JobHistoryManager.JobKey.CREATE_FILE_LIST_V3
    }

    private fun v3Summary(r: CreateFileListV3.Result): String = String.format(
        Locale.getDefault(),
        "%,d galleries · +%,d new · %,d updated · %,d removed · %,d word counts (%,d pending)" +
            " · %,d color checks (%,d pending)",
        r.total, r.added, r.updated, r.removed, r.wordsCounted, r.wordsPending, r.colorChecked, r.colorPending,
    )

    override fun onDestroy() {
        if (draining) {
            interrupted = interrupted ?: "Background service stopped"
            LXJobManager.queue.value.active?.let { LXJobManager.cancelJob(it.id) }
        }
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val DEFAULT_WAKE_LOCK_MS = 30 * 60 * 1000L // 30 minutes max safety limit
        private const val V3_WAKE_LOCK_MS = 3 * 60 * 60 * 1000L // V3 saves progress, so a longer run is safe
    }
}

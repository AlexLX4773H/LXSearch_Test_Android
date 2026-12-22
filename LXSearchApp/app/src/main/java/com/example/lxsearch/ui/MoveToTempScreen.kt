package com.example.lxsearch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lxsearch.service.JobState
import com.example.lxsearch.service.LXJob
import com.example.lxsearch.service.LXJobManager
import com.example.lxsearch.service.ScanSessionStore
import com.example.lxsearch.theme.Background
import com.example.lxsearch.theme.Error
import com.example.lxsearch.theme.OnError
import com.example.lxsearch.theme.OnSurfaceVariant
import com.example.lxsearch.theme.OnTertiary
import com.example.lxsearch.theme.OnTertiaryContainer
import com.example.lxsearch.theme.Primary
import com.example.lxsearch.theme.Surface
import com.example.lxsearch.theme.SurfaceVariant
import com.example.lxsearch.theme.Tertiary
import com.example.lxsearch.theme.TertiaryContainer

private fun LXJob?.isMoveToTempScan() = this is LXJob.MoveToTempScan
private fun LXJob?.isMoveToTempExecution() =
    this is LXJob.MoveToTempMove || this is LXJob.MoveToTempRemove || this is LXJob.MoveToTempMoveAndRemove

private enum class PendingAction { MOVE, REMOVE, MOVE_AND_REMOVE }

@Composable
fun MoveToTempScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val queue by com.example.lxsearch.service.LXJobManager.queue.collectAsState()
    val jobState by LXJobManager.jobState.collectAsState()
    val allLogs by LXJobManager.recentLogs.collectAsState()
    val session by ScanSessionStore.moveToTemp.collectAsState()

    var pendingAction by remember(session) { mutableStateOf<PendingAction?>(null) }

    val job = jobState.jobOrNull
    val isAnyJobRunning = jobState is JobState.Running
    val isScanning = isAnyJobRunning && job.isMoveToTempScan()
    val isExecuting = isAnyJobRunning && job.isMoveToTempExecution()
    val lastExecutionFinished = !isAnyJobRunning && job.isMoveToTempExecution()
    val failure = (jobState as? JobState.Failed)?.takeIf { job.isMoveToTempScan() || job.isMoveToTempExecution() }
    val showLog = (isExecuting || lastExecutionFinished) && allLogs.isNotEmpty()

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Primary)
            }
            Text(
                "Move To Temp",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        Spacer(Modifier.height(12.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceVariant),
        ) {
            Text(
                text = "Finds empty/incomplete folders and moves them to temp/cleanup destinations. Two phases: first move empty items, then remove empty parent folders.",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                modifier = Modifier.padding(12.dp),
            )
        }

        Spacer(Modifier.height(12.dp))

        Button(
            onClick = { LXJobManager.startJob(context, LXJob.MoveToTempScan) },
            enabled = !queue.contains(LXJob.MoveToTempScan),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Tertiary, contentColor = OnTertiary),
        ) {
            if (isScanning) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = OnTertiary, strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Scanning in background...", color = OnTertiary)
            } else {
                val label = if (session == null) "Scan for Empty/Incomplete Folders" else "Scan Again"
                Text(queue.label(LXJob.MoveToTempScan, label), color = OnTertiary, fontWeight = FontWeight.SemiBold)
            }
        }

        failure?.let { JobErrorCard("${it.job.title} failed: ${it.errorMessage}") }

        session?.let { current ->
            val move = LXJob.MoveToTempMove(current.scan.moveItems)
            val remove = LXJob.MoveToTempRemove(current.scan.emptyFolders)
            val both = LXJob.MoveToTempMoveAndRemove(current.scan.moveItems, current.scan.emptyFolders)
            val result = current.scan
            val moveCount = result.moveItems.size
            val removeCount = result.emptyFolders.size

            Spacer(Modifier.height(8.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TertiaryContainer),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Items to Move", color = OnTertiaryContainer)
                        Text("$moveCount", color = OnTertiaryContainer, fontWeight = FontWeight.Bold)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Empty Folders to Remove", color = OnTertiaryContainer)
                        Text("$removeCount", color = OnTertiaryContainer, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { pendingAction = PendingAction.MOVE },
                    enabled = moveCount > 0 && !current.moveDone && !queue.contains(move) && !queue.contains(both),
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Tertiary, contentColor = OnTertiary),
                ) {
                    Text(
                        if (current.moveDone) "Moved ✓" else queue.label(move, "Move ($moveCount)"),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                val removeEnabled = removeCount > 0 && !current.removeDone && !queue.contains(remove) && !queue.contains(both)
                OutlinedButton(
                    onClick = { pendingAction = PendingAction.REMOVE },
                    enabled = removeEnabled,
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Error),
                ) {
                    Text(
                        if (current.removeDone) "Removed ✓" else queue.label(remove, "Remove Empty ($removeCount)"),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { pendingAction = PendingAction.MOVE_AND_REMOVE },
                enabled = (moveCount > 0 || removeCount > 0) && !current.moveDone && !current.removeDone &&
                        !queue.contains(both) && !queue.contains(move) && !queue.contains(remove),
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Tertiary, contentColor = OnTertiary),
            ) {
                Text(queue.label(both, "Move & Remove ($moveCount + $removeCount)"), fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))

            if (showLog) {
                ExecutionLogSection(
                    logs = allLogs,
                    canClear = !isAnyJobRunning,
                    onClear = {
                        LXJobManager.clearLogs()
                        LXJobManager.resetToIdle()
                    },
                )
            }

            Text("Scan Details", style = MaterialTheme.typography.labelMedium, color = OnSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Card(
                modifier = Modifier.fillMaxWidth().weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = Background),
            ) {
                LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                    items(result.logs) { line ->
                        Text(
                            text = line, fontFamily = FontFamily.Monospace, fontSize = 11.sp,
                            color = OnSurfaceVariant, modifier = Modifier.padding(vertical = 1.dp),
                        )
                    }
                }
            }
        }

        // Execution log without a session (e.g. the app process was restarted mid-job).
        if (session == null && showLog) {
            Spacer(Modifier.height(8.dp))
            ExecutionLogSection(
                logs = allLogs,
                canClear = !isAnyJobRunning,
                onClear = {
                    LXJobManager.clearLogs()
                    LXJobManager.resetToIdle()
                },
            )
        }
    }

    val action = pendingAction
    val scan = session?.scan
    if (action != null && scan != null) {
        val moveCount = scan.moveItems.size
        val removeCount = scan.emptyFolders.size
        val (title, message, confirmLabel, isDestructive) = when (action) {
            PendingAction.MOVE -> DialogText(
                "Confirm Move",
                "Move $moveCount items to temp destinations in the background?",
                "Move",
                false,
            )
            PendingAction.REMOVE -> DialogText(
                "Confirm Remove",
                "Remove $removeCount empty folders in the background? This cannot be undone.",
                "Remove",
                true,
            )
            PendingAction.MOVE_AND_REMOVE -> DialogText(
                "Confirm Move & Remove",
                "First move $moveCount items to temp destinations, then remove $removeCount empty parent folders. Removing cannot be undone.",
                "Move & Remove",
                true,
            )
        }
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = { Text(title, fontWeight = FontWeight.Bold, color = if (isDestructive) Error else MaterialTheme.colorScheme.onSurface) },
            text = { Text(message) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingAction = null
                        val newJob = when (action) {
                            PendingAction.MOVE -> LXJob.MoveToTempMove(scan.moveItems.toMap())
                            PendingAction.REMOVE -> LXJob.MoveToTempRemove(scan.emptyFolders.toMap())
                            PendingAction.MOVE_AND_REMOVE -> LXJob.MoveToTempMoveAndRemove(scan.moveItems.toMap(), scan.emptyFolders.toMap())
                        }
                        LXJobManager.startJob(context, newJob)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = if (isDestructive) Error else Tertiary),
                ) { Text(confirmLabel, color = if (isDestructive) OnError else OnTertiary) }
            },
            dismissButton = {
                TextButton(onClick = { pendingAction = null }) { Text("Cancel") }
            },
            containerColor = Surface,
        )
    }
}

private data class DialogText(
    val title: String,
    val message: String,
    val confirmLabel: String,
    val isDestructive: Boolean,
)

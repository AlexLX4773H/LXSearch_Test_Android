package com.example.lxsearch.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import com.example.lxsearch.theme.*

@Composable
fun MoveFromSourceScreen(
    onBack: () -> Unit,
    onNavigateToInputFiles: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val queue by com.example.lxsearch.service.LXJobManager.queue.collectAsState()
    val jobState by LXJobManager.jobState.collectAsState()
    val allLogs by LXJobManager.recentLogs.collectAsState()
    val session by ScanSessionStore.moveFromSource.collectAsState()

    var showMoveDialog by remember(session) { mutableStateOf(false) }

    val job = jobState.jobOrNull
    val isAnyJobRunning = jobState is JobState.Running
    val isScanningJob = isAnyJobRunning && job is LXJob.MoveFromSourceScan
    val isExecutingJob = isAnyJobRunning && job is LXJob.MoveFromSourceMove
    val lastExecutionFinished = !isAnyJobRunning && job is LXJob.MoveFromSourceMove
    val failure = (jobState as? JobState.Failed)?.takeIf { job is LXJob.MoveFromSourceScan || job is LXJob.MoveFromSourceMove }
    val showLog = (isExecutingJob || lastExecutionFinished) && allLogs.isNotEmpty()

    Column(modifier = modifier.fillMaxSize()) {
        // Top bar
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Primary)
            }
            Text(
                "Move From Source",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.weight(1f))
            if (onNavigateToInputFiles != null) {
                IconButton(onClick = { onNavigateToInputFiles("exclude_in_brackets.txt") }) {
                    Icon(Icons.Default.Tune, "Edit bracket rules", tint = Primary)
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Description
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceVariant),
        ) {
            Text(
                text = "Matches source releases to series folders using bracket extraction, ComicInfo metadata, and the name-circle JSON mapping. Requires 'Build Name-Circle Relations' to be run first.",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                modifier = Modifier.padding(12.dp),
            )
        }

        Spacer(Modifier.height(12.dp))

        Button(
            onClick = { LXJobManager.startJob(context, LXJob.MoveFromSourceScan) },
            enabled = !queue.contains(LXJob.MoveFromSourceScan),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Tertiary, contentColor = OnTertiary),
        ) {
            if (isScanningJob) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = OnTertiary, strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Scanning in background...")
            } else {
                Text(queue.label(LXJob.MoveFromSourceScan, if (session == null) "Scan & Match Sources" else "Scan Again"), fontWeight = FontWeight.SemiBold)
            }
        }

        failure?.let { JobErrorCard("${it.job.title} failed: ${it.errorMessage}") }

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

        session?.let { current ->
            val result = current.scan
            Spacer(Modifier.height(8.dp))

            // Summary
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = TertiaryContainer),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Matched Items", color = OnTertiaryContainer)
                    Text("${result.items.size}", color = OnTertiaryContainer, fontWeight = FontWeight.Bold)
                }
            }

            // Move button
            if (result.items.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { showMoveDialog = true },
                    enabled = !current.moveDone && !queue.contains(LXJob.MoveFromSourceMove(result.items)),
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Tertiary, contentColor = OnTertiary),
                ) {
                    Text(
                        if (current.moveDone) "Moved ✓" else queue.label(LXJob.MoveFromSourceMove(result.items), "Move ${result.items.size} Items"),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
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

            // Matched items list
            Text("Match Details", style = MaterialTheme.typography.labelMedium, color = OnSurfaceVariant)
            Spacer(Modifier.height(4.dp))

            if (result.items.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(result.items.entries.toList()) { (name, info) ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = CardDefaults.cardColors(containerColor = SurfaceVariant),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "→ ${info.series}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Secondary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    "[${info.source}: '${info.matchedToken}']",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontSize = 10.sp,
                                    color = OnSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            } else {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceVariant),
                ) {
                    LazyColumn(modifier = Modifier.weight(1f).padding(12.dp)) {
                        items(result.logs) { line ->
                            Text(
                                text = line, fontFamily = FontFamily.Monospace, fontSize = 11.sp,
                                color = OnSurfaceVariant, modifier = Modifier.padding(vertical = 1.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    // Confirmation dialog
    if (showMoveDialog) {
        AlertDialog(
            onDismissRequest = { showMoveDialog = false },
            title = { Text("Confirm Move", fontWeight = FontWeight.Bold) },
            text = { Text("Move ${session?.scan?.items?.size ?: 0} items to their matched series folders in the background?") },
            confirmButton = {
                Button(
                    onClick = {
                        showMoveDialog = false
                        session?.let { LXJobManager.startJob(context, LXJob.MoveFromSourceMove(it.scan.items.toMap())) }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Tertiary),
                ) { Text("Move", color = OnTertiary) }
            },
            dismissButton = {
                TextButton(onClick = { showMoveDialog = false }) { Text("Cancel") }
            },
            containerColor = Surface,
        )
    }
}

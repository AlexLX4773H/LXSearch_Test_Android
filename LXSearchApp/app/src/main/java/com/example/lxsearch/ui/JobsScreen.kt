package com.example.lxsearch.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.lxsearch.service.*
import kotlinx.coroutines.delay

@Composable
fun JobsScreen(onBack: () -> Unit, onOpen: (LXJob) -> Unit, modifier: Modifier = Modifier) {
    val queue = LXJobManager.queue.collectAsState().value
    val context = LocalContext.current
    var removal by remember { mutableStateOf<Long?>(null) }
    var cancellation by remember { mutableStateOf<Long?>(null) }
    val active = queue.active
    Column(modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Jobs", style = MaterialTheme.typography.headlineSmall)
        }
        LazyColumn(
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (queue.paused) item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Queue paused", style = MaterialTheme.typography.titleMedium)
                        queue.recent.firstOrNull()?.let { Text(it.summary) }
                        Button(onClick = { LXJobManager.resume(context) }) { Text("Resume Queue") }
                    }
                }
            }
            if (active != null) item(key = "running-${active.id}") {
                RunningCard(active, queue, { onOpen(active.job) }, { cancellation = active.id })
            }
            item {
                Text("Queued jobs (${queue.pending.size})", style = MaterialTheme.typography.titleMedium)
                if (queue.pending.isEmpty()) {
                    Text(if (active == null) "No running or queued jobs" else "No jobs waiting")
                }
            }
            itemsIndexed(queue.pending, key = { _, entry -> entry.id }) { index, entry ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Text("${index + 1}. ${entry.job.title}", style = MaterialTheme.typography.titleSmall)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { LXJobManager.move(entry.id, -1) },
                                enabled = index > 0
                            ) { Icon(Icons.Default.KeyboardArrowUp, "Move ${entry.job.title} up") }
                            IconButton(
                                onClick = { LXJobManager.move(entry.id, 1) },
                                enabled = index < queue.pending.lastIndex
                            ) { Icon(Icons.Default.KeyboardArrowDown, "Move ${entry.job.title} down") }
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { removal = entry.id }) {
                                Text("Remove", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
            if (queue.recent.isNotEmpty()) item {
                Text("Recent jobs", style = MaterialTheme.typography.titleMedium)
            }
            items(queue.recent, key = { "recent-${it.id}" }) { record ->
                var expanded by remember { mutableStateOf(false) }
                OutlinedCard(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text(record.title, style = MaterialTheme.typography.titleSmall)
                        Text(record.status, color = if (record.status == "Failed")
                            MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                        Text(record.summary, style = MaterialTheme.typography.bodySmall)
                        Text(if (expanded) "Hide log" else "Show log", style = MaterialTheme.typography.labelLarge)
                        if (expanded) ExecutionLogSection(record.logs, false, {})
                    }
                }
            }
        }
    }
    val cancel = active?.takeIf { it.id == cancellation }
    val selected = cancel ?: queue.pending.find { it.id == removal }
    if (selected != null) {
        val action = if (cancel == null) "Remove" else "Cancel"
        val dismiss = { removal = null; cancellation = null }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text("$action ${selected.job.title}?") },
            text = { Text(if (cancel == null) "This job will leave the queue."
                else "Pending jobs will pause. Changes already made will be kept.") },
            confirmButton = {
                TextButton(onClick = {
                    if (cancel == null) LXJobManager.remove(selected.id)
                    else LXJobManager.cancelJob(selected.id)
                    dismiss()
                }) { Text("$action job") }
            },
            dismissButton = { TextButton(onClick = dismiss) { Text("Keep job") } }
        )
    }
}

@Composable
private fun RunningCard(entry: QueueEntry, queue: QueueState, open: () -> Unit, cancel: () -> Unit) {
    val state by LXJobManager.jobState.collectAsState()
    val logs by LXJobManager.recentLogs.collectAsState()
    val seconds by produceState(0L, entry.id) {
        while (true) {
            value = (System.currentTimeMillis() - queue.startedAt).coerceAtLeast(0) / 1000
            delay(1000)
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Running · ${seconds / 60}m ${seconds % 60}s", color = MaterialTheme.colorScheme.primary)
            Text(entry.job.title, style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(Modifier.fillMaxWidth())
            // Keep the queue below stationary as filenames wrap and the log fills.
            Text(
                text = if (queue.cancelling) "Cancelling..." else (state as? JobState.Running)?.progressText.orEmpty(),
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row {
                TextButton(onClick = open) { Text("Details") }
                TextButton(onClick = cancel, enabled = !queue.cancelling) {
                    Text("Cancel", color = MaterialTheme.colorScheme.error)
                }
            }
            ExecutionLogSection(logs, false, {}, logModifier = Modifier.height(144.dp))
        }
    }
}

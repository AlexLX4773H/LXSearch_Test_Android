package com.example.lxsearch.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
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
import com.example.lxsearch.core.CreateFileListV3
import com.example.lxsearch.data.JobHistoryManager
import com.example.lxsearch.service.FileListVersion
import com.example.lxsearch.service.JobState
import com.example.lxsearch.service.LXJob
import com.example.lxsearch.service.LXJobManager
import com.example.lxsearch.theme.*

private fun FileListVersion.historyKey(): JobHistoryManager.JobKey = when (this) {
    FileListVersion.V1 -> JobHistoryManager.JobKey.CREATE_FILE_LIST_V1
    FileListVersion.V2 -> JobHistoryManager.JobKey.CREATE_FILE_LIST_V2
    FileListVersion.V3 -> JobHistoryManager.JobKey.CREATE_FILE_LIST_V3
}

private fun FileListVersion.chipLabel(): String = when (this) {
    FileListVersion.V1 -> "V1 Basic"
    FileListVersion.V2 -> "V2 Enhanced"
    FileListVersion.V3 -> "V3 Delta"
}

private fun FileListVersion.description(): String = when (this) {
    FileListVersion.V1 ->
        "Scans configured directories for folders and files, extracts bracket metadata from names. Outputs filename_list.csv, list.txt, count.txt."
    FileListVersion.V2 ->
        "Enhanced scan with ComicInfo.xml/json parsing, parodies, groups, genre, writer, penciller, file sizes and statistics. Outputs filename_list_v2.csv."
    FileListVersion.V3 ->
        "Updates filename_list_v3.csv in place. One row per gallery (image folder or .cbz/.zip), named after the parent folder when the folder has a default chapter name. Includes ComicInfo, sizes, page counts, average words per page and whether it's in color (both from sampled pages). Only new or changed galleries are read."
}

private fun FileListVersion.actionName(): String = if (this == FileListVersion.V3) "V3 Update" else "${name} Scan"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateFileListScreen(
    onBack: () -> Unit,
    onNavigateToInputFiles: ((String) -> Unit)? = null,
    initialVersion: FileListVersion? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val queue by com.example.lxsearch.service.LXJobManager.queue.collectAsState()
    val jobState by LXJobManager.jobState.collectAsState()
    val allLogs by LXJobManager.recentLogs.collectAsState()

    val currentJob = (jobState as? JobState.Running)?.job as? LXJob.CreateFileList
    val completedJob = (jobState as? JobState.Completed)?.job as? LXJob.CreateFileList
    val cancelledJob = (jobState as? JobState.Cancelled)?.job as? LXJob.CreateFileList

    var version by remember {
        mutableStateOf(
            initialVersion
                ?: currentJob?.version
                ?: completedJob?.version
                ?: cancelledJob?.version
                ?: FileListVersion.V1
        )
    }

    var showCancelDialog by remember(queue.active?.id) { mutableStateOf(false) }

    LaunchedEffect(initialVersion) {
        if (initialVersion != null) {
            version = initialVersion
        }
    }

    LaunchedEffect(currentJob) {
        if (currentJob != null) {
            version = currentJob.version
        }
    }

    val isThisJobRunning = currentJob?.version == version
    val isThisJobCompleted = completedJob?.version == version
    val isThisJobCancelled = cancelledJob?.version == version
    val isAnyJobRunning = jobState is JobState.Running

    val logLines = if (isThisJobRunning || isThisJobCompleted || isThisJobCancelled) allLogs else emptyList()

    val completedResult = if (isThisJobCompleted) (jobState as? JobState.Completed)?.resultData else null

    var lastRunTimestamp by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(version, jobState) {
        lastRunTimestamp = JobHistoryManager.getLastRunFormatted(context, version.historyKey())
    }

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
                "Create File List",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.weight(1f))
            if (onNavigateToInputFiles != null) {
                IconButton(onClick = { onNavigateToInputFiles("exclude_folders_chapter_re.txt") }) {
                    Icon(Icons.Default.Tune, "Edit exclusion rules", tint = Primary)
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Version picker
        val versions = FileListVersion.entries
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            versions.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = version == option,
                    onClick = {
                        if (version != option) {
                            version = option
                            if (!isAnyJobRunning) {
                                LXJobManager.clearLogs()
                                LXJobManager.resetToIdle()
                            }
                        }
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = versions.size),
                    icon = {},
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = PrimaryContainer,
                        activeContentColor = OnPrimaryContainer,
                    ),
                ) {
                    Text(option.chipLabel(), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Description
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceVariant),
        ) {
            Text(
                text = version.description(),
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                modifier = Modifier.padding(12.dp),
            )
        }

        Spacer(Modifier.height(8.dp))

        // Last Run Timestamp
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceVariant.copy(alpha = 0.6f)),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "Last run",
                        tint = Primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Last Run",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = OnSurfaceVariant
                    )
                }
                Text(
                    text = lastRunTimestamp ?: "Never run",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = if (lastRunTimestamp != null) MaterialTheme.colorScheme.onSurface else OnSurfaceVariant.copy(alpha = 0.6f)
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Run / Cancel Action Area
        if (isThisJobRunning) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = Primary.copy(alpha = 0.85f),
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = OnPrimary,
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Running in background...",
                            color = OnPrimary,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Button(
                    onClick = { showCancelDialog = true },
                    modifier = Modifier.height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Cancel",
                        tint = MaterialTheme.colorScheme.onError,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "Cancel",
                        color = MaterialTheme.colorScheme.onError,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        } else {
            Button(
                onClick = {
                    LXJobManager.startJob(context, LXJob.CreateFileList(version))
                },
                enabled = !queue.contains(LXJob.CreateFileList(version)),
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Primary),
            ) {
                Text(queue.label(LXJob.CreateFileList(version), "Run ${version.actionName()}"), color = OnPrimary, fontWeight = FontWeight.SemiBold)
            }
        }

        if (showCancelDialog) {
            AlertDialog(
                onDismissRequest = { showCancelDialog = false },
                title = { Text("Abort ${version.actionName()}?") },
                text = {
                    Text(
                        if (version == FileListVersion.V3)
                            "Are you sure you want to cancel the running job? If reading pages has started, the word counts and color checks finished so far are kept and the next V3 run continues with the rest."
                        else
                            "Are you sure you want to cancel the running job? Scanning will stop immediately and existing index files will be kept untouched."
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showCancelDialog = false
                            queue.active?.let { LXJobManager.cancelJob(it.id) }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("Abort Job", color = MaterialTheme.colorScheme.onError)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCancelDialog = false }) {
                        Text("Keep Running")
                    }
                }
            )
        }

        // Result
        when (completedResult) {
            is Int -> if (completedResult >= 0) {
                Spacer(Modifier.height(8.dp))
                ResultCard(listOf("Total Items Processed" to "$completedResult"))
            }
            is CreateFileListV3.Result -> {
                Spacer(Modifier.height(8.dp))
                ResultCard(
                    listOf(
                        "Galleries" to "%,d".format(completedResult.total),
                        "New" to "%,d".format(completedResult.added),
                        "Updated" to "%,d".format(completedResult.updated),
                        "Removed" to "%,d".format(completedResult.removed),
                        "Word counts done" to "%,d".format(completedResult.wordsCounted),
                        "Word counts pending" to "%,d".format(completedResult.wordsPending),
                        "Color checks done" to "%,d".format(completedResult.colorChecked),
                        "Color checks pending" to "%,d".format(completedResult.colorPending),
                    )
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // Log output
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Log Output",
                style = MaterialTheme.typography.labelMedium,
                color = OnSurfaceVariant,
            )
            if (logLines.isNotEmpty() && !isAnyJobRunning) {
                Text(
                    "Clear",
                    style = MaterialTheme.typography.labelMedium,
                    color = Primary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable {
                        LXJobManager.clearLogs()
                        LXJobManager.resetToIdle()
                    }
                )
            }
        }
        Spacer(Modifier.height(4.dp))

        Card(
            modifier = Modifier.fillMaxWidth().weight(1f),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = Background),
        ) {
            val scrollState = rememberScrollState()
            LaunchedEffect(logLines.size) {
                if (logLines.isNotEmpty()) {
                    scrollState.animateScrollTo(scrollState.maxValue)
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(12.dp),
            ) {
                for (line in logLines) {
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = if (line.startsWith("✓")) Success else OnSurfaceVariant,
                        modifier = Modifier.padding(vertical = 1.dp),
                    )
                }
            }
        }
    }
}

/** Label/value rows summarising the finished job. */
@Composable
private fun ResultCard(rows: List<Pair<String, String>>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = SecondaryContainer),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for ((label, value) in rows) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(label, color = OnSecondaryContainer)
                    Text(value, color = OnSecondaryContainer, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

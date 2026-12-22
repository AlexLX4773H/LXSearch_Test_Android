package com.example.lxsearch.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation3.runtime.NavKey
import com.example.lxsearch.*
import com.example.lxsearch.service.LXJob
import com.example.lxsearch.service.LXJobManager
import com.example.lxsearch.core.TrashManager
import com.example.lxsearch.data.InputFileManager
import com.example.lxsearch.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(
    onNavigate: (NavKey) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val queue by com.example.lxsearch.service.LXJobManager.queue.collectAsState()
    val jobState by LXJobManager.jobState.collectAsState()
    val runningJob = (jobState as? com.example.lxsearch.service.JobState.Running)
    var showCancelDialog by remember(queue.active?.id) { mutableStateOf(false) }
    val trashSummary by produceState<Pair<Int, Long>?>(initialValue = null) {
        value = withContext(Dispatchers.IO) {
            val items = TrashManager(InputFileManager.getTrashDir(context)).list()
            items.size to items.sumOf { it.sizeBytes }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Title
        Text(
            text = "LX Search",
            style = MaterialTheme.typography.headlineLarge,
            color = Primary,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "File Management Tools",
            style = MaterialTheme.typography.bodyMedium,
            color = OnSurfaceVariant,
            modifier = Modifier.padding(bottom = if (runningJob != null) 16.dp else 28.dp)
        )

        FilledTonalButton(
            onClick = { onNavigate(JobsRoute) },
            modifier = Modifier.fillMaxWidth()
        ) {
            val count = if (queue.active == null) 0 else 1
            val status = if (queue.paused) "Paused" else "$count running"
            Text("Jobs   ·   $status   ·   ${queue.pending.size} queued")
        }
        Spacer(Modifier.height(12.dp))

        // Background Running Job Banner
        if (runningJob != null) {
            Card(
                onClick = {
                    when (runningJob.job) {
                        is LXJob.CreateFileList -> onNavigate(CreateFileListRoute(runningJob.job.version))
                        is LXJob.NameCircle -> onNavigate(NameCircleRoute)
                        is LXJob.MoveToTempScan,
                        is LXJob.MoveToTempMove,
                        is LXJob.MoveToTempRemove,
                        is LXJob.MoveToTempMoveAndRemove -> onNavigate(MoveToTempRoute)
                        is LXJob.MoveFromSourceScan,
                        is LXJob.MoveFromSourceMove -> onNavigate(MoveFromSourceRoute)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = PrimaryContainer),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = OnPrimaryContainer
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "JOB RUNNING IN BACKGROUND",
                            style = MaterialTheme.typography.labelSmall,
                            color = Primary,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = runningJob.job.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = OnPrimaryContainer,
                        )
                    }
                    Text(
                        text = "View ›",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = Primary
                    )
                    Spacer(Modifier.width(8.dp))
                    IconButton(
                        onClick = { showCancelDialog = true },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Cancel job",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (showCancelDialog) {
                AlertDialog(
                    onDismissRequest = { showCancelDialog = false },
                    title = { Text("Abort ${runningJob.job.title}?") },
                    text = {
                        Text("Are you sure you want to cancel this running background job? Pending jobs will pause. Changes already made will be kept.")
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
        }

        // ── Build Tools Section ──
        SectionHeader("Build Index")
        Spacer(Modifier.height(8.dp))

        ActionCard(
            title = "Create File List",
            description = "Scan folders and files, extract bracket metadata, and parse ComicInfo (V1 / V2 / V3 with word counts)",
            accentColor = Primary,
            onClick = { onNavigate(CreateFileListRoute()) }
        )
        Spacer(Modifier.height(12.dp))

        ActionCard(
            title = "Build Name-Circle Relations",
            description = "Scan series folders, extract circle/parody names, build mapping JSON",
            accentColor = Secondary,
            onClick = { onNavigate(NameCircleRoute) }
        )

        Spacer(Modifier.height(24.dp))

        // ── Search Section ──
        SectionHeader("Search")
        Spacer(Modifier.height(8.dp))

        ActionCard(
            title = "Search Files",
            description = "Search indexed files by name with multiple modes: default, exact, dash-separated, custom",
            accentColor = Primary,
            onClick = { onNavigate(SearchRoute) }
        )
        Spacer(Modifier.height(12.dp))

        ActionCard(
            title = "Search and View",
            description = "Find a doujinshi in the V1 file list (folders with images only), browse it, read pages and clean up files",
            accentColor = Secondary,
            onClick = { onNavigate(SearchViewRoute) }
        )

        Spacer(Modifier.height(24.dp))

        // ── Reports Section ──
        SectionHeader("Reports")
        Spacer(Modifier.height(8.dp))

        ActionCard(
            title = "View Reports",
            description = "Open the CSV, JSON and TXT outputs as sortable, filterable tables",
            accentColor = Primary,
            onClick = { onNavigate(ReportsRoute) }
        )

        Spacer(Modifier.height(24.dp))

        // ── Move Tools Section ──
        SectionHeader("Move & Cleanup")
        Spacer(Modifier.height(8.dp))

        ActionCard(
            title = "Move To Temp",
            description = "Find empty/incomplete folders and move them to temp destinations",
            accentColor = Tertiary,
            onClick = { onNavigate(MoveToTempRoute) }
        )
        Spacer(Modifier.height(12.dp))

        ActionCard(
            title = "Move From Source",
            description = "Match source releases to series folders and move them to destinations",
            accentColor = Tertiary,
            onClick = { onNavigate(MoveFromSourceRoute) }
        )

        Spacer(Modifier.height(24.dp))

        // ── Configuration Section ──
        SectionHeader("Configuration")
        Spacer(Modifier.height(8.dp))

        ActionCard(
            title = "Edit Input Files",
            description = "Customize folder regexes, bracket filters, and chapter separators",
            accentColor = Secondary,
            onClick = { onNavigate(InputFilesRoute()) }
        )
        Spacer(Modifier.height(12.dp))

        ActionCard(
            title = "Trash",
            description = trashSummary?.let { (count, size) ->
                if (count == 0) "Trash is empty" else "$count items · ${formatBytes(size)} · restore or empty"
            } ?: "Restore deleted files or empty the trash",
            accentColor = Error,
            onClick = { onNavigate(TrashRoute) }
        )

        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = OnSurfaceVariant,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.sp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp)
    )
}

@Composable
private fun ActionCard(
    title: String,
    description: String,
    accentColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = SurfaceVariant,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Accent bar
            Surface(
                modifier = Modifier
                    .width(4.dp)
                    .height(48.dp),
                shape = RoundedCornerShape(2.dp),
                color = accentColor,
            ) {}

            Spacer(Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
            }

            Text(
                text = "›",
                style = MaterialTheme.typography.headlineMedium,
                color = accentColor,
            )
        }
    }
}

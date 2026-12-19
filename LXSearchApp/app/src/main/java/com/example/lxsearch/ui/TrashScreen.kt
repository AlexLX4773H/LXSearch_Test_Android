package com.example.lxsearch.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lxsearch.core.TrashManager
import com.example.lxsearch.data.InputFileManager
import com.example.lxsearch.theme.Error
import com.example.lxsearch.theme.OnError
import com.example.lxsearch.theme.OnSurfaceVariant
import com.example.lxsearch.theme.Outline
import com.example.lxsearch.theme.Primary
import com.example.lxsearch.theme.PrimaryContainer
import com.example.lxsearch.theme.Surface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class TrashConfirm { NONE, DELETE_SELECTED, EMPTY }

/** Lists trashed items; restore or permanently delete a selection, or empty the whole trash. */
@Composable
fun TrashScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val trash = remember { TrashManager(InputFileManager.getTrashDir(context)) }
    val snackbar = remember { SnackbarHostState() }

    var items by remember { mutableStateOf<List<TrashManager.TrashItem>?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var confirm by remember { mutableStateOf(TrashConfirm.NONE) }

    LaunchedEffect(refreshKey) {
        items = withContext(Dispatchers.IO) { trash.list() }
    }

    val selectionMode = selected.isNotEmpty()
    BackHandler(enabled = selectionMode) { selected = emptySet() }

    fun toggle(id: String) {
        selected = if (id in selected) selected - id else selected + id
    }

    /** Runs [block] on IO, then refreshes the list and shows [message]'s result. */
    fun runAction(block: () -> String) {
        items = null
        scope.launch {
            val message = withContext(Dispatchers.IO) { block() }
            selected = emptySet()
            refreshKey++
            snackbar.showSnackbar(message)
        }
    }

    fun restoreSelected() {
        val ids = selected.toList()
        runAction {
            var renamed = 0
            var failed = 0
            ids.forEach { id ->
                runCatching { trash.restore(id) }
                    .onSuccess { if (it.renamed) renamed++ }
                    .onFailure { failed++ }
            }
            buildString {
                append("Restored ${ids.size - failed} item(s)")
                if (renamed > 0) append(", $renamed renamed because the original name was taken")
                if (failed > 0) append(", $failed failed")
            }
        }
    }

    val list = items.orEmpty()
    val totalSize = list.sumOf { it.sizeBytes }

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (selectionMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(PrimaryContainer),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Default.Close, "Cancel selection", tint = Primary) }
                    Text("${selected.size} selected", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = { selected = list.map { it.id }.toSet() }) { Icon(Icons.Default.SelectAll, "Select all", tint = Primary) }
                    IconButton(onClick = ::restoreSelected) { Icon(Icons.Default.Restore, "Restore", tint = Primary) }
                    IconButton(onClick = { confirm = TrashConfirm.DELETE_SELECTED }) {
                        Icon(Icons.Default.DeleteForever, "Delete permanently", tint = Error)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Primary) }
                    Column(Modifier.weight(1f)) {
                        Text("Trash", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        if (items != null) {
                            Text(
                                "${list.size} items · ${formatBytes(totalSize)} · long-press to select",
                                style = MaterialTheme.typography.bodySmall,
                                color = OnSurfaceVariant,
                            )
                        }
                    }
                    TextButton(onClick = { confirm = TrashConfirm.EMPTY }, enabled = list.isNotEmpty()) {
                        Text("Empty Trash", color = if (list.isNotEmpty()) Error else OnSurfaceVariant, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            when {
                items == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Primary)
                }
                list.isEmpty() -> Text("Trash is empty.", color = OnSurfaceVariant, modifier = Modifier.padding(16.dp))
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(list, key = { it.id }) { item ->
                        val isSelected = item.id in selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isSelected) PrimaryContainer.copy(alpha = 0.5f) else Color.Transparent)
                                .combinedClickable(
                                    onClick = { if (selectionMode) toggle(item.id) },
                                    onLongClick = { toggle(item.id) },
                                )
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (selectionMode) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { toggle(item.id) },
                                    colors = CheckboxDefaults.colors(checkedColor = Primary),
                                )
                            }
                            Icon(
                                if (item.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                                contentDescription = null,
                                tint = if (item.isDirectory) Primary else OnSurfaceVariant,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(item.originalPath, fontSize = 11.sp, color = OnSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "Deleted ${formatDateTime(item.deletedAt)} · ${formatBytes(item.sizeBytes)}",
                                    fontSize = 11.sp,
                                    color = OnSurfaceVariant,
                                )
                            }
                        }
                        HorizontalDivider(color = Outline.copy(alpha = 0.4f))
                    }
                }
            }
        }
        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }

    if (confirm != TrashConfirm.NONE) {
        val emptying = confirm == TrashConfirm.EMPTY
        val count = if (emptying) list.size else selected.size
        val size = if (emptying) totalSize else list.filter { it.id in selected }.sumOf { it.sizeBytes }
        AlertDialog(
            onDismissRequest = { confirm = TrashConfirm.NONE },
            title = { Text(if (emptying) "Empty Trash?" else "Delete permanently?", fontWeight = FontWeight.Bold, color = Error) },
            text = { Text("Permanently delete $count item(s) (${formatBytes(size)})? This cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirm = TrashConfirm.NONE
                        if (emptying) {
                            runAction { "Deleted ${trash.emptyTrash()} item(s) permanently" }
                        } else {
                            val ids = selected.toList()
                            runAction { "Deleted ${ids.count { trash.deletePermanently(it) }} item(s) permanently" }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Error, contentColor = OnError),
                ) { Text(if (emptying) "Empty Trash" else "Delete", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirm = TrashConfirm.NONE }) { Text("Cancel") } },
            containerColor = Surface,
        )
    }
}

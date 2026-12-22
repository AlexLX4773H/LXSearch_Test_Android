package com.example.lxsearch.ui.searchview

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFolderUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import com.example.lxsearch.core.LocalMedia
import com.example.lxsearch.core.selectRange
import com.example.lxsearch.core.TrashManager
import com.example.lxsearch.data.InputFileManager
import com.example.lxsearch.theme.Error
import com.example.lxsearch.theme.OnError
import com.example.lxsearch.theme.OnSurfaceVariant
import com.example.lxsearch.theme.Outline
import com.example.lxsearch.theme.Primary
import com.example.lxsearch.theme.PrimaryContainer
import com.example.lxsearch.theme.Secondary
import com.example.lxsearch.theme.Surface
import com.example.lxsearch.theme.SurfaceVariant
import com.example.lxsearch.ui.formatBytes
import com.example.lxsearch.ui.image.AppImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
private fun FolderSortMenu(sort: FolderSort, onChoose: (FolderSort) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.AutoMirrored.Filled.Sort, "Sort folders by ${sort.label}", tint = Primary)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Text("Sort folders by", Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelLarge, color = OnSurfaceVariant)
            FolderSort.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    trailingIcon = { if (option == sort) Text("✓", color = Primary) },
                    onClick = {
                        expanded = false
                        onChoose(option)
                    },
                )
            }
        }
    }
}

private enum class DeleteStep { NONE, CONFIRM, CONFIRM_FOLDERS }

/**
 * Lists a local folder, with its path as tappable breadcrumbs; opens subfolders, images and
 * archives; goes up to the parent folder; multi-select moves items to Trash.
 *
 * @param onGoUp Goes to the parent folder or any folder above it (up button and breadcrumbs).
 */
@Composable
fun FolderBrowserScreen(
    path: String,
    onBack: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onGoUp: (String) -> Unit,
    onOpenReader: (sourcePath: String, startEntry: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val folder = remember(path) { File(path) }
    val imageLoader = AppImageLoader.get(context)
    val snackbar = remember { SnackbarHostState() }

    var sort by rememberSaveable(path) { mutableStateOf(FolderSort.NAME) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var selected by remember(path) { mutableStateOf(setOf<String>()) }
    var deleteStep by remember { mutableStateOf(DeleteStep.NONE) }
    var working by remember { mutableStateOf(false) }
    // This folder and those above it, top first; empty until read. No crumb above hides the up button.
    val crumbs by produceState(emptyList<LocalMedia.Crumb>(), path) {
        value = withContext(Dispatchers.IO) { LocalMedia.breadcrumbs(path) }
    }
    val parent = crumbs.getOrNull(crumbs.lastIndex - 1)?.path

    // Show names and dates immediately. Publish recursive sizes as each folder finishes.
    val sizes = remember(path, refreshKey) { mutableStateMapOf<File, Long?>() }
    var sizesReady by remember(path, refreshKey) { mutableStateOf(false) }
    val listing = key(path, refreshKey) {
        produceState<List<BrowserEntry>?>(null) {
            val children = withContext(Dispatchers.IO) {
                LocalMedia.listChildren(folder).map { f ->
                    if (f.isDirectory) {
                        val modified = f.lastModified().takeIf { it > 0 }
                        BrowserEntry(f, true, f.list()?.size ?: 0, 0L, modified)
                    } else BrowserEntry(f, false, 0, f.length())
                }
            }
            value = children
            withContext(Dispatchers.IO) {
                for (entry in children) {
                    if (entry.isDirectory) sizes[entry.file] = folderSize(entry.file)
                }
            }
            sizesReady = true
        }.value
    }
    val entries = remember(listing, sort, sizesReady) {
        if (sort.bySize && !sizesReady) null else listing?.let { sortFolders(it, sort, sizes) }
    }
    val listState = rememberLazyListState()

    val selectionMode = selected.isNotEmpty()
    BackHandler(enabled = selectionMode) { selected = emptySet() }

    fun toggle(entry: BrowserEntry) {
        val key = entry.file.absolutePath
        selected = if (key in selected) selected - key else selected + key
    }

    fun open(entry: BrowserEntry) {
        val f = entry.file
        when {
            entry.isDirectory -> onOpenFolder(f.absolutePath)
            LocalMedia.isImage(f.name) -> onOpenReader(folder.absolutePath, f.name)
            LocalMedia.isReadableArchive(f.name) || LocalMedia.isText(f.name) -> onOpenReader(f.absolutePath, null)
            else -> Toast.makeText(context, "Can't open this file type", Toast.LENGTH_SHORT).show()
        }
    }

    val orderedKeys = entries.orEmpty().map { it.file.absolutePath }
    val rangeSelection = selectRange(orderedKeys, selected)
    val selectedEntries = entries.orEmpty().filter { it.file.absolutePath in selected }
    val selectedFolders = selectedEntries.filter { it.isDirectory }

    fun performDelete() {
        deleteStep = DeleteStep.NONE
        val targets = selectedEntries.map { it.file }
        working = true
        scope.launch {
            val trash = TrashManager(InputFileManager.getTrashDir(context))
            val failed = withContext(Dispatchers.IO) {
                targets.count { runCatching { trash.moveToTrash(it) }.isFailure }
            }
            working = false
            selected = emptySet()
            refreshKey++
            val moved = targets.size - failed
            snackbar.showSnackbar(
                if (failed == 0) "Moved $moved item(s) to Trash" else "Moved $moved item(s) to Trash, $failed failed"
            )
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (selectionMode) {
                SelectionBar(
                    count = selected.size,
                    onCancel = { selected = emptySet() },
                    canSelectRange = rangeSelection.size > selected.size,
                    onSelectRange = { selected = rangeSelection },
                    onSelectAll = { selected = orderedKeys.toSet() },
                    onDelete = { deleteStep = DeleteStep.CONFIRM },
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Primary) }
                    Column(Modifier.weight(1f)) {
                        Text(
                            folder.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        entries?.let {
                            Text("${it.size} items · long-press to select", style = MaterialTheme.typography.bodySmall, color = OnSurfaceVariant)
                        }
                    }
                    FolderSortMenu(sort) { choice ->
                        if (sort != choice) {
                            sort = choice
                            listState.requestScrollToItem(0)
                        }
                    }
                    parent?.let { up ->
                        IconButton(onClick = { onGoUp(up) }) {
                            Icon(Icons.Default.DriveFolderUpload, "Parent folder", tint = Primary)
                        }
                    }
                }
            }
            // Stays visible while selecting, but can't be tapped then, so a selection isn't lost by accident.
            PathCrumbs(crumbs = crumbs, enabled = !selectionMode, onOpen = onGoUp)
            Spacer(Modifier.height(4.dp))

            val list = entries
            when {
                list == null || working -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Primary)
                }
                list.isEmpty() -> Text("This folder is empty.", color = OnSurfaceVariant, modifier = Modifier.padding(16.dp))
                else -> LazyColumn(Modifier.fillMaxSize(), state = listState) {
                    items(list, key = { it.file.absolutePath }) { entry ->
                        val isSelected = entry.file.absolutePath in selected
                        EntryRow(
                            entry = entry,
                            sizes = sizes,
                            imageLoader = imageLoader,
                            selectionMode = selectionMode,
                            isSelected = isSelected,
                            onClick = { if (selectionMode) toggle(entry) else open(entry) },
                            onLongClick = { toggle(entry) },
                        )
                        HorizontalDivider(color = Outline.copy(alpha = 0.4f))
                    }
                }
            }
        }
        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }

    if (deleteStep == DeleteStep.NONE) return

    // Keep the same scan alive across both confirmation steps.
    val fileBytes = selectedEntries.sumOf { if (it.isDirectory) 0L else it.sizeBytes }
    val preview = if (selectedFolders.isEmpty()) {
        TrashPreview(fileBytes, emptyMap())
    } else {
        produceState<TrashPreview?>(null, selectedEntries) {
            value = withContext(Dispatchers.IO) {
                trashPreview(fileBytes, selectedFolders.map { it.file })
            }
        }.value
    }
    val totalLabel = when {
        preview == null -> "Calculating size…"
        else -> preview.totalBytes?.let { "Total size · ${formatBytes(it)}" } ?: "Size unavailable"
    }

    when (deleteStep) {
        DeleteStep.NONE -> {}
        DeleteStep.CONFIRM -> AlertDialog(
            onDismissRequest = { deleteStep = DeleteStep.NONE },
            title = { Text("Move to Trash?", fontWeight = FontWeight.Bold) },
            text = {
                val files = selectedEntries.size - selectedFolders.size
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(buildString {
                        append("Move ")
                        if (files > 0) append(if (files == 1) "1 file" else "$files files")
                        if (files > 0 && selectedFolders.isNotEmpty()) append(" and ")
                        if (selectedFolders.isNotEmpty()) {
                            append(if (selectedFolders.size == 1) "1 folder" else "${selectedFolders.size} folders")
                        }
                        append(" to Trash?")
                    })
                    Text(totalLabel, fontWeight = FontWeight.Bold)
                    Text("You can restore them from Configuration › Trash.")
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (selectedFolders.isNotEmpty()) deleteStep = DeleteStep.CONFIRM_FOLDERS else performDelete()
                }) { Text("Move to Trash") }
            },
            dismissButton = { TextButton(onClick = { deleteStep = DeleteStep.NONE }) { Text("Cancel") } },
            containerColor = Surface,
        )
        DeleteStep.CONFIRM_FOLDERS -> AlertDialog(
            onDismissRequest = { deleteStep = DeleteStep.NONE },
            title = { Text("You are about to delete ${selectedFolders.size} folder(s)", fontWeight = FontWeight.Bold, color = Error) },
            text = {
                Column {
                    Text("Each folder is moved to Trash with everything inside it:")
                    Spacer(Modifier.height(8.dp))
                    Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                        selectedFolders.forEach { entry ->
                            val size = preview?.let {
                                it.folderBytes[entry.file]?.let(::formatBytes) ?: "Size unavailable"
                            }
                            val details = listOfNotNull("${entry.childCount} items", size).joinToString(" · ")
                            Text("• ${entry.file.name} ($details)", fontSize = 13.sp, color = OnSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(totalLabel, fontWeight = FontWeight.Bold)
                }
            },
            confirmButton = {
                Button(
                    onClick = ::performDelete,
                    colors = ButtonDefaults.buttonColors(containerColor = Error, contentColor = OnError),
                ) { Text("Yes, delete folders", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { deleteStep = DeleteStep.NONE }) { Text("Cancel") } },
            containerColor = Surface,
        )
    }
}

/** The current path as breadcrumbs, kept scrolled to the current folder; folders above it can be tapped. */
@Composable
private fun PathCrumbs(crumbs: List<LocalMedia.Crumb>, enabled: Boolean, onOpen: (String) -> Unit) {
    if (crumbs.isEmpty()) return
    val listState = rememberLazyListState()
    LaunchedEffect(crumbs) { listState.scrollToItem(crumbs.lastIndex) }
    LazyRow(
        state = listState,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
    ) {
        itemsIndexed(crumbs, key = { _, crumb -> crumb.path }) { index, crumb ->
            val isCurrent = index == crumbs.lastIndex
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = enabled && !isCurrent) { onOpen(crumb.path) }
                        .heightIn(min = 36.dp)
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        crumb.label,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                        color = when {
                            isCurrent -> MaterialTheme.colorScheme.onSurface
                            enabled -> Primary
                            else -> OnSurfaceVariant
                        },
                        maxLines = 1,
                    )
                }
                if (!isCurrent) Text("›", style = MaterialTheme.typography.bodySmall, color = OnSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SelectionBar(
    count: Int,
    canSelectRange: Boolean,
    onCancel: () -> Unit,
    onSelectRange: () -> Unit,
    onSelectAll: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(PrimaryContainer),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onCancel) { Icon(Icons.Default.Close, "Cancel selection", tint = Primary) }
        Column(Modifier.weight(1f)) {
            Text("$count selected", fontWeight = FontWeight.SemiBold)
            if (count == 1) {
                Text("Tap another item, then Select range", style = MaterialTheme.typography.bodySmall, color = OnSurfaceVariant)
            }
        }
        IconButton(onClick = onSelectRange, enabled = canSelectRange) {
            Icon(Icons.Default.UnfoldMore, "Select range", tint = if (canSelectRange) Primary else OnSurfaceVariant.copy(alpha = 0.4f))
        }
        IconButton(onClick = onSelectAll) { Icon(Icons.Default.SelectAll, "Select all", tint = Primary) }
        IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, "Delete", tint = Error) }
    }
}

@Composable
private fun EntryRow(
    sizes: Map<File, Long?>,
    entry: BrowserEntry,
    imageLoader: ImageLoader,
    selectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val name = entry.file.name
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isSelected) PrimaryContainer.copy(alpha = 0.5f) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selectionMode) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onClick() },
                colors = CheckboxDefaults.colors(checkedColor = Primary),
            )
        }
        Box(
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)).background(SurfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            when {
                entry.isDirectory -> Icon(Icons.Default.Folder, null, tint = Primary)
                LocalMedia.isImage(name) -> AsyncImage(
                    model = entry.file,
                    imageLoader = imageLoader,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(48.dp),
                )
                LocalMedia.isReadableArchive(name) -> Icon(Icons.Default.Archive, null, tint = Secondary)
                else -> Icon(Icons.AutoMirrored.Filled.InsertDriveFile, null, tint = OnSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                if (entry.isDirectory) "${entry.childCount} items" else formatBytes(entry.sizeBytes),
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
        }
        if (entry.isDirectory) {
            Spacer(Modifier.width(8.dp))
            val size = when {
                entry.file !in sizes -> "…"
                else -> sizes[entry.file]?.let(::formatBytes) ?: "—"
            }
            val date = remember(entry.modifiedMillis) {
                entry.modifiedMillis?.let { DateFormat.getDateInstance(DateFormat.SHORT).format(Date(it)) } ?: "—"
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(size, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Text(date, style = MaterialTheme.typography.bodySmall, color = OnSurfaceVariant)
            }
        }
    }
}

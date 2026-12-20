package com.example.lxsearch.ui.reports

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lxsearch.core.ColumnFilter
import com.example.lxsearch.core.ColumnKind
import com.example.lxsearch.core.LocalMedia
import com.example.lxsearch.core.NumberRange
import com.example.lxsearch.core.TableData
import com.example.lxsearch.core.TableQuery
import com.example.lxsearch.core.describeRange
import com.example.lxsearch.core.parseRange
import com.example.lxsearch.theme.OnSurfaceVariant
import com.example.lxsearch.theme.Primary
import com.example.lxsearch.theme.Surface
import com.example.lxsearch.ui.searchview.openLocalPath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Excel-style column menu: sort, and a filter. Number and size columns filter by a From/To range,
 * with a switch to a value checklist when the column has few distinct values; text columns get the
 * checklist or, with too many values, a "contains" text filter.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColumnFilterSheet(
    table: TableData,
    column: Int,
    query: TableQuery,
    onQueryChange: (TableQuery) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val existing = query.filters[column]
    val kind = table.columnKinds.getOrElse(column) { ColumnKind.TEXT }
    val isNumeric = kind != ColumnKind.TEXT

    // null until computed; empty list means "too many distinct values for a checklist".
    var distinct by remember(column) { mutableStateOf<List<String>?>(null) }
    var checked by remember(column) { mutableStateOf<Set<String>>(emptySet()) }
    var valueSearch by remember(column) { mutableStateOf("") }
    var containsText by remember(column) { mutableStateOf((existing as? ColumnFilter.Contains)?.text ?: "") }
    var rangeFrom by remember(column) { mutableStateOf((existing as? ColumnFilter.Range)?.from ?: "") }
    var rangeTo by remember(column) { mutableStateOf((existing as? ColumnFilter.Range)?.to ?: "") }
    var useRange by remember(column) { mutableStateOf(existing !is ColumnFilter.Values) }
    val range = remember(rangeFrom, rangeTo) { parseRange(rangeFrom, rangeTo) }

    LaunchedEffect(column) {
        val values = withContext(Dispatchers.Default) { TableQuery.distinctValues(table, column) } ?: emptyList()
        distinct = values
        checked = (existing as? ColumnFilter.Values)?.values ?: values.toSet()
    }

    fun sort(ascending: Boolean?) {
        onQueryChange(
            if (ascending == null) query.copy(sortColumn = null) else query.copy(sortColumn = column, ascending = ascending)
        )
    }

    val values = distinct
    // Number and size columns show the range unless switched to a checklist they actually have.
    val showRange = isNumeric && values != null && (useRange || values.isEmpty())

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = Surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text(table.columns[column], style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))

            Text("Sort", style = MaterialTheme.typography.labelMedium, color = OnSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val sortedHere = query.sortColumn == column
                val (ascLabel, descLabel) = when (kind) {
                    ColumnKind.TEXT -> "A → Z" to "Z → A"
                    ColumnKind.NUMBER -> "1 → 9" to "9 → 1"
                    ColumnKind.SIZE -> "Smallest first" to "Largest first"
                }
                FilterChip(selected = sortedHere && query.ascending, onClick = { sort(true) }, label = { Text(ascLabel) })
                FilterChip(selected = sortedHere && !query.ascending, onClick = { sort(false) }, label = { Text(descLabel) })
                if (sortedHere) {
                    FilterChip(selected = false, onClick = { sort(null) }, label = { Text("No sort") })
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Filter", style = MaterialTheme.typography.labelMedium, color = OnSurfaceVariant)
            Spacer(Modifier.height(4.dp))

            if (isNumeric && !values.isNullOrEmpty()) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = useRange,
                        onClick = { useRange = true },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        icon = {},
                    ) { Text("Range") }
                    SegmentedButton(
                        selected = !useRange,
                        onClick = { useRange = false },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        icon = {},
                    ) { Text("Values") }
                }
                Spacer(Modifier.height(8.dp))
            }

            when {
                values == null -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Primary)
                }
                showRange -> RangeFields(
                    kind = kind,
                    from = rangeFrom,
                    to = rangeTo,
                    range = range,
                    onFromChange = { rangeFrom = it },
                    onToChange = { rangeTo = it },
                )
                values.isNotEmpty() -> ValueChecklist(
                    values = values,
                    checked = checked,
                    onCheckedChange = { checked = it },
                    search = valueSearch,
                    onSearchChange = { valueSearch = it },
                )
                else -> OutlinedTextField(
                    value = containsText,
                    onValueChange = { containsText = it },
                    label = { Text("Contains") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = {
                    onQueryChange(query.withFilter(column, null))
                    onDismiss()
                }) { Text("Clear filter") }
                Spacer(Modifier.padding(4.dp))
                Button(
                    enabled = values != null && !(showRange && range == null),
                    onClick = {
                        val filter = when {
                            values == null -> existing
                            showRange -> if (rangeFrom.isBlank() && rangeTo.isBlank()) null
                                else ColumnFilter.Range(rangeFrom.trim(), rangeTo.trim())
                            values.isNotEmpty() -> if (checked.size == values.size) null else ColumnFilter.Values(checked)
                            containsText.isBlank() -> null
                            else -> ColumnFilter.Contains(containsText)
                        }
                        onQueryChange(query.withFilter(column, filter))
                        onDismiss()
                    },
                ) { Text("Apply") }
            }
        }
    }
}

/** From and To boxes for a number or size column, with a line saying how the range was read. */
@Composable
private fun RangeFields(
    kind: ColumnKind,
    from: String,
    to: String,
    range: NumberRange?,
    onFromChange: (String) -> Unit,
    onToChange: (String) -> Unit,
) {
    val example = if (kind == ColumnKind.SIZE) "e.g. 3.12 KB" else "e.g. 2"
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = from,
            onValueChange = onFromChange,
            label = { Text("From") },
            placeholder = { Text(example) },
            singleLine = true,
            isError = from.isNotBlank() && parseRange(from, "") == null,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = to,
            onValueChange = onToChange,
            label = { Text("To") },
            placeholder = { Text(example) },
            singleLine = true,
            isError = to.isNotBlank() && parseRange("", to) == null,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.weight(1f),
        )
    }
    Spacer(Modifier.height(4.dp))
    Text(
        if (range == null) "Use a number or a size like 35 MB" else describeRange(range, kind),
        fontSize = 12.sp,
        color = if (range == null) MaterialTheme.colorScheme.error else OnSurfaceVariant,
    )
}

/** Checklist of a column's distinct values, with a search box and Select all / Clear. */
@Composable
private fun ValueChecklist(
    values: List<String>,
    checked: Set<String>,
    onCheckedChange: (Set<String>) -> Unit,
    search: String,
    onSearchChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = search,
        onValueChange = onSearchChange,
        placeholder = { Text("Search values") },
        singleLine = true,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    )
    val shownValues = values.filter { it.contains(search, ignoreCase = true) }
    Row {
        TextButton(onClick = { onCheckedChange(checked + shownValues) }) { Text("Select all") }
        TextButton(onClick = { onCheckedChange(checked - shownValues.toSet()) }) { Text("Clear") }
        Spacer(Modifier.weight(1f))
        Text(
            "${checked.size} of ${values.size}",
            fontSize = 12.sp,
            color = OnSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterVertically),
        )
    }
    LazyColumn(Modifier.heightIn(max = 280.dp)) {
        items(shownValues) { value ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onCheckedChange(if (value in checked) checked - value else checked + value) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = value in checked,
                    onCheckedChange = { onCheckedChange(if (it) checked + value else checked - value) },
                    colors = CheckboxDefaults.colors(checkedColor = Primary),
                )
                Text(value.ifEmpty { "(blank)" }, fontSize = 13.sp, maxLines = 2)
            }
        }
    }
}

/** Full contents of one row as label/value pairs, with selectable text. */
@Composable
fun RowDetailsDialog(
    table: TableData,
    rowIndex: Int,
    onDismiss: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenReader: (sourcePath: String, startEntry: String?) -> Unit,
) {
    val row = table.rows[rowIndex]
    val context = LocalContext.current
    val locationPath = remember(table, rowIndex) { rowLocation(table, row) }
    // What the path is on this device; null while checking (it touches the disk).
    val locationKind by produceState<LocalMedia.Kind?>(null, locationPath) {
        value = locationPath?.let { withContext(Dispatchers.IO) { LocalMedia.classify(it) } }
    }
    val haptics = LocalHapticFeedback.current

    fun copy(name: String, value: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(name, value))
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        // Android 13+ shows its own "copied" confirmation.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(context, "Copied $name", Toast.LENGTH_SHORT).show()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Row ${rowIndex + 1}", fontWeight = FontWeight.Bold)
                Text("Long-press a value to copy it", style = MaterialTheme.typography.bodySmall, color = OnSurfaceVariant)
            }
        },
        text = {
            Column {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    table.columns.forEachIndexed { index, name ->
                        val value = row.getOrElse(index) { "" }
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .combinedClickable(
                                    enabled = value.isNotEmpty(),
                                    onClick = {},
                                    onLongClick = { copy(name, value) },
                                )
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                        ) {
                            Text(name, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Primary)
                            Text(value.ifEmpty { "—" }, fontSize = 13.sp)
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
                // Outside the scrolling list, so it stays visible just above the buttons.
                val unavailable = when (locationKind) {
                    LocalMedia.Kind.SMB -> "SMB path, not available here"
                    LocalMedia.Kind.MISSING -> "Not found on this device"
                    else -> null
                }
                unavailable?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = OnSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = {
            val kind = locationKind
            if (locationPath != null) {
                TextButton(
                    enabled = kind != null && kind != LocalMedia.Kind.SMB && kind != LocalMedia.Kind.MISSING,
                    onClick = {
                        if (kind != null && openLocalPath(locationPath, onOpenFolder, onOpenReader, kind)) onDismiss()
                    },
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open location")
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        containerColor = Surface,
    )
}

/** The local path a report row points at: its "Folder" column, else the first value that looks like a device path. */
private fun rowLocation(table: TableData, row: List<String>): String? {
    val folderColumn = table.columns.indexOf("Folder")
    if (folderColumn >= 0) return row.getOrNull(folderColumn)?.trim()?.takeIf { it.isNotEmpty() }
    return row.map { it.trim() }.firstOrNull { it.startsWith("/storage/") || it.startsWith("/sdcard/") }
}

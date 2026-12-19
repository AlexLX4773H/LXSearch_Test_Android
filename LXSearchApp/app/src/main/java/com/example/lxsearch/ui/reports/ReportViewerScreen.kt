package com.example.lxsearch.ui.reports

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lxsearch.MainActivity
import com.example.lxsearch.core.ReportParser
import com.example.lxsearch.core.TableData
import com.example.lxsearch.core.TableQuery
import com.example.lxsearch.theme.Error
import com.example.lxsearch.theme.OnSurfaceVariant
import com.example.lxsearch.theme.Outline
import com.example.lxsearch.theme.Primary
import com.example.lxsearch.theme.Surface
import com.example.lxsearch.theme.SurfaceVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

private val ROW_NUMBER_WIDTH = 56.dp
private const val WIDTH_SAMPLE_ROWS = 200

/** A parsed report plus the display width of each column. */
private data class LoadedTable(val table: TableData, val widths: List<Dp>)

/** Saves the sort/filter state across navigation (e.g. Open location → Back). */
private val TableQuerySaver = Saver<TableQuery, String>(save = { it.toJson() }, restore = { TableQuery.fromJson(it) })

/**
 * Keeps the last parsed report in memory, so coming back from Open location doesn't re-parse a
 * large file. Reloads when the file changes on disk.
 */
private object LoadedTableCache {
    private var key: Pair<String, Long>? = null
    private var table: LoadedTable? = null

    @Synchronized
    fun get(file: File): LoadedTable? = table.takeIf { key == file.path to file.lastModified() }

    @Synchronized
    fun put(file: File, loaded: LoadedTable) {
        key = file.path to file.lastModified()
        table = loaded
    }
}

/** Read-only, Excel-like view of one output file with per-column sort and filters. */
@Composable
fun ReportViewerScreen(
    fileName: String,
    onBack: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenReader: (sourcePath: String, startEntry: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val file = remember(fileName) { File(MainActivity.getOutputDir(context), fileName) }
    var loaded by remember(fileName) { mutableStateOf(LoadedTableCache.get(file)) }
    var error by remember(fileName) { mutableStateOf<String?>(null) }
    var query by rememberSaveable(fileName, stateSaver = TableQuerySaver) { mutableStateOf(TableQuery()) }
    var searchInput by rememberSaveable(fileName) { mutableStateOf("") }
    var visible by remember(fileName) { mutableStateOf<List<Int>?>(null) }
    var sheetColumn by remember { mutableStateOf<Int?>(null) }
    var detailRow by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(fileName) {
        if (loaded != null) return@LaunchedEffect
        withContext(Dispatchers.Default) {
            runCatching {
                val table = ReportParser.parse(file)
                LoadedTable(table, columnWidths(table)).also { LoadedTableCache.put(file, it) }
            }
        }.onSuccess { loaded = it }.onFailure { error = "Could not read $fileName: ${it.message}" }
    }

    // Debounce typing in the global search box.
    LaunchedEffect(searchInput) {
        delay(250)
        if (query.search != searchInput) query = query.copy(search = searchInput)
    }

    LaunchedEffect(loaded, query) {
        val table = loaded?.table ?: return@LaunchedEffect
        visible = withContext(Dispatchers.Default) { query.apply(table) }
    }

    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Primary) }
            Column(Modifier.weight(1f)) {
                Text(
                    fileName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val total = loaded?.table?.rows?.size
                val shown = visible?.size
                if (total != null && shown != null) {
                    Text(
                        "$shown of $total rows · ${loaded!!.table.columns.size} columns",
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                    )
                }
            }
        }

        val current = loaded
        when {
            error != null -> Text(error!!, color = Error, modifier = Modifier.padding(16.dp))
            current == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Primary)
            }
            else -> {
                OutlinedTextField(
                    value = searchInput,
                    onValueChange = { searchInput = it },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    placeholder = { Text("Search all columns") },
                    leadingIcon = { Icon(Icons.Default.Search, null, tint = OnSurfaceVariant) },
                    trailingIcon = {
                        if (searchInput.isNotEmpty()) {
                            IconButton(onClick = { searchInput = "" }) { Icon(Icons.Default.Clear, "Clear search", tint = OnSurfaceVariant) }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Primary,
                        unfocusedBorderColor = Outline,
                        focusedContainerColor = SurfaceVariant,
                        unfocusedContainerColor = SurfaceVariant,
                    ),
                )
                if (query.hasActiveFilters || query.sortColumn != null) {
                    AssistChip(
                        onClick = {
                            searchInput = ""
                            query = TableQuery()
                        },
                        label = { Text("Clear all filters & sorting") },
                        leadingIcon = { Icon(Icons.Default.Clear, null, modifier = Modifier.size(16.dp)) },
                        colors = AssistChipDefaults.assistChipColors(labelColor = Primary, leadingIconContentColor = Primary),
                    )
                }
                DataGrid(
                    loaded = current,
                    visible = visible.orEmpty(),
                    query = query,
                    onHeaderClick = { sheetColumn = it },
                    onRowClick = { detailRow = it },
                )
            }
        }
    }

    val table = loaded?.table
    val column = sheetColumn
    if (table != null && column != null) {
        ColumnFilterSheet(
            table = table,
            column = column,
            query = query,
            onQueryChange = { query = it },
            onDismiss = { sheetColumn = null },
        )
    }
    val row = detailRow
    if (table != null && row != null) {
        RowDetailsDialog(
            table = table,
            rowIndex = row,
            onDismiss = { detailRow = null },
            onOpenFolder = onOpenFolder,
            onOpenReader = onOpenReader,
        )
    }
}

@Composable
private fun DataGrid(
    loaded: LoadedTable,
    visible: List<Int>,
    query: TableQuery,
    onHeaderClick: (Int) -> Unit,
    onRowClick: (Int) -> Unit,
) {
    val table = loaded.table
    // One scroll state shared by the header and every row keeps the columns aligned.
    val hScroll = rememberScrollState()

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(SurfaceVariant)) {
            HeaderCell("#", ROW_NUMBER_WIDTH, sorted = null, filtered = false, onClick = null)
            Row(Modifier.horizontalScroll(hScroll)) {
                table.columns.forEachIndexed { index, name ->
                    HeaderCell(
                        text = name,
                        width = loaded.widths[index],
                        sorted = if (query.sortColumn == index) query.ascending else null,
                        filtered = index in query.filters,
                        onClick = { onHeaderClick(index) },
                    )
                }
            }
        }
        if (visible.isEmpty()) {
            Text("No rows match.", color = OnSurfaceVariant, modifier = Modifier.padding(16.dp))
            return
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(count = visible.size, key = { visible[it] }) { position ->
                val rowIndex = visible[position]
                DataRow(
                    rowNumber = rowIndex + 1,
                    cells = table.rows[rowIndex],
                    widths = loaded.widths,
                    shaded = position % 2 == 1,
                    hScroll = hScroll,
                    onClick = { onRowClick(rowIndex) },
                )
            }
        }
    }
}

@Composable
private fun HeaderCell(text: String, width: Dp, sorted: Boolean?, filtered: Boolean, onClick: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .width(width)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            color = if (filtered || sorted != null) Primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (sorted != null) {
            Icon(
                if (sorted) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                contentDescription = if (sorted) "Sorted ascending" else "Sorted descending",
                tint = Primary,
                modifier = Modifier.size(14.dp),
            )
        }
        if (filtered) {
            Icon(Icons.Default.FilterAlt, "Filtered", tint = Primary, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun DataRow(
    rowNumber: Int,
    cells: List<String>,
    widths: List<Dp>,
    shaded: Boolean,
    hScroll: ScrollState,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (shaded) Surface else Color.Transparent)
            .clickable(onClick = onClick),
    ) {
        Text(
            "$rowNumber",
            fontSize = 11.sp,
            color = OnSurfaceVariant,
            modifier = Modifier.width(ROW_NUMBER_WIDTH).padding(horizontal = 8.dp, vertical = 8.dp),
        )
        Row(Modifier.horizontalScroll(hScroll)) {
            cells.forEachIndexed { index, cell ->
                Text(
                    cell,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(widths[index]).padding(horizontal = 8.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/** Estimates column widths from the header and the first rows, clamped to 80–320dp. */
private fun columnWidths(table: TableData): List<Dp> =
    table.columns.mapIndexed { index, header ->
        val longest = maxOf(
            header.length + 3, // room for the sort/filter icons
            table.rows.asSequence().take(WIDTH_SAMPLE_ROWS).maxOfOrNull { it.getOrElse(index) { "" }.length } ?: 0,
        )
        (longest * 7 + 20).coerceIn(80, 320).dp
    }

package com.example.lxsearch.ui.searchview

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lxsearch.MainActivity
import com.example.lxsearch.core.HiddenReason
import com.example.lxsearch.core.LocalMedia
import com.example.lxsearch.core.SearchEngine
import com.example.lxsearch.core.hiddenReason
import com.example.lxsearch.core.isTorrent
import com.example.lxsearch.data.JobHistoryManager
import com.example.lxsearch.theme.Error
import com.example.lxsearch.theme.ErrorContainer
import com.example.lxsearch.theme.OnErrorContainer
import com.example.lxsearch.theme.OnSurfaceVariant
import com.example.lxsearch.theme.Primary
import com.example.lxsearch.theme.Secondary
import com.example.lxsearch.theme.Success
import com.example.lxsearch.theme.SurfaceVariant
import com.example.lxsearch.theme.Tertiary
import com.example.lxsearch.ui.SearchModesHelp
import com.example.lxsearch.ui.SearchQueryField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** A search hit plus what it is on this device and, if so, why it is hidden by default. */
private data class ViewResult(
    val name: String,
    val path: String,
    val kind: LocalMedia.Kind,
    /** Live image check; only set for folders. */
    val probe: LocalMedia.ImageProbe?,
    val hidden: HiddenReason?,
)

private data class ViewResponse(val results: List<ViewResult>, val terms: List<String>) {
    val visible: List<ViewResult> get() = results.filter { it.hidden == null }
    val hidden: List<ViewResult> get() = results.filter { it.hidden != null }
}

private const val V1_CSV_NAME = "filename_list.csv"

/** How many result paths are checked on disk at once. */
private const val PROBE_PARALLELISM = 8

/**
 * Keeps the loaded V1 index for the life of the process, so returning from the browser or reader
 * does not re-read the CSV. Reloads when filename_list.csv changes on disk.
 */
private object V1IndexCache {
    private var engine: SearchEngine? = null
    private var loadedStamp: Long = -1L

    @Synchronized
    fun get(outputDir: File, inputDir: File): SearchEngine? {
        val stamp = File(outputDir, V1_CSV_NAME).lastModified()
        engine?.let { if (stamp == loadedStamp) return it }
        val fresh = SearchEngine()
        if (!fresh.load(outputDir, inputDir, SearchEngine.Source.V1_CSV)) return null
        engine = fresh
        loadedStamp = stamp
        return fresh
    }
}

/** Search hit → view model, checking the path live on disk. Call off the main thread. */
private fun toViewResult(hit: SearchEngine.SearchResult): ViewResult {
    val kind = LocalMedia.classify(hit.folder)
    val probe = if (kind == LocalMedia.Kind.FOLDER) LocalMedia.probeImages(File(hit.folder)) else null
    val size = if (kind == LocalMedia.Kind.ARCHIVE) File(hit.folder).length() else 0L
    return ViewResult(hit.name, hit.folder, kind, probe, hiddenReason(kind, probe?.hasImages ?: false, size))
}

/** Checks all hits on disk in parallel (bounded), dropping .torrent files, keeping the engine's order. */
private suspend fun toViewResults(hits: List<SearchEngine.SearchResult>): List<ViewResult> = coroutineScope {
    val io = Dispatchers.IO.limitedParallelism(PROBE_PARALLELISM)
    hits.filterNot { isTorrent(it.name) || isTorrent(it.folder) }
        .map { hit -> async(io) { toViewResult(hit) } }
        .awaitAll()
}

/**
 * Searches the V1 file list (filename_list.csv) and opens a chosen hit in the folder browser or
 * reader. Each hit is checked live on disk: folders without images (up to two levels down), SMB
 * entries, missing paths and tiny archives are hidden unless the user asks to see them. .torrent
 * files are never shown.
 */
@Composable
fun SearchViewScreen(
    onBack: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenReader: (sourcePath: String, startEntry: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var searchEngine by remember { mutableStateOf<SearchEngine?>(null) }
    var indexBuiltAt by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var lastSearched by rememberSaveable { mutableStateOf<String?>(null) }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    var response by remember { mutableStateOf<ViewResponse?>(null) }
    var searching by remember { mutableStateOf(false) }

    fun runSearch(q: String) {
        val engine = searchEngine ?: return
        lastSearched = q
        searching = true
        scope.launch {
            response = withContext(Dispatchers.IO) {
                val r = engine.search(q)
                ViewResponse(
                    results = toViewResults(r.results).sortedBy { it.kind.ordinal },
                    terms = r.parsedTerms,
                )
            }
            searching = false
        }
    }

    LaunchedEffect(Unit) {
        searchEngine = withContext(Dispatchers.IO) {
            V1IndexCache.get(MainActivity.getOutputDir(context), MainActivity.getInputDir(context))
        }
        val ok = searchEngine != null
        if (ok) {
            indexBuiltAt = withContext(Dispatchers.IO) {
                JobHistoryManager.getLastRunFormatted(context, JobHistoryManager.JobKey.CREATE_FILE_LIST_V1)
            }
        } else {
            loadError = "Could not load $V1_CSV_NAME. Run 'Create File List (V1)' first."
        }
        isLoading = false
        // Coming back from the browser/reader: re-run the previous search so the list is still there.
        lastSearched?.let { if (ok) runSearch(it) }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Primary) }
            Column(Modifier.weight(1f)) {
                Text(
                    "Search and View",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                searchEngine?.let { engine ->
                    Text(
                        listOfNotNull("V1 index", indexBuiltAt, "${engine.getDataCount()} entries").joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        when {
            isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Primary)
            }
            loadError != null -> Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = ErrorContainer),
            ) {
                Text(loadError!!, color = OnErrorContainer, modifier = Modifier.padding(16.dp))
            }
            else -> {
                SearchQueryField(
                    query = query,
                    onQueryChange = { query = it },
                    onSearch = ::runSearch,
                    onClear = {
                        query = ""
                        lastSearched = null
                        response = null
                    },
                )
                Spacer(Modifier.height(8.dp))
                val current = response
                when {
                    searching && current == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Primary)
                    }
                    current == null -> SearchModesHelp()
                    else -> ResultList(
                        response = current,
                        showHidden = showHidden,
                        onToggleHidden = { showHidden = !showHidden },
                        onOpenFolder = onOpenFolder,
                        onOpenReader = onOpenReader,
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultList(
    response: ViewResponse,
    showHidden: Boolean,
    onToggleHidden: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenReader: (String, String?) -> Unit,
) {
    val visible = response.visible
    val hidden = response.hidden
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            "Terms: ${response.terms.joinToString(", ")}",
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            "Count: ${visible.size}",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = if (visible.isNotEmpty()) Success else Error,
        )
    }
    if (hidden.isNotEmpty()) {
        Text(
            buildString {
                append("${hidden.size} empty or unavailable hidden · ")
                append(if (showHidden) "Hide" else "Show")
            },
            style = MaterialTheme.typography.bodySmall,
            color = Primary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clickable(onClick = onToggleHidden)
                .padding(vertical = 6.dp),
        )
    }
    Spacer(Modifier.height(4.dp))
    val shown = if (showHidden) visible + hidden else visible
    if (shown.isEmpty()) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceVariant),
        ) {
            Text(
                if (hidden.isEmpty()) "No results found." else "No folders with images found.",
                modifier = Modifier.padding(16.dp),
                color = OnSurfaceVariant,
            )
        }
        return
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(shown) { result -> ResultCard(result, onOpenFolder, onOpenReader) }
    }
}

@Composable
private fun ResultCard(
    result: ViewResult,
    onOpenFolder: (String) -> Unit,
    onOpenReader: (String, String?) -> Unit,
) {
    val openable = result.hidden == null
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (openable) 1f else 0.5f)
            .clickable(enabled = openable) {
                val file = File(result.path)
                when (result.kind) {
                    LocalMedia.Kind.FOLDER -> onOpenFolder(result.path)
                    LocalMedia.Kind.ARCHIVE -> onOpenReader(result.path, null)
                    LocalMedia.Kind.IMAGE -> onOpenReader(file.parent ?: result.path, file.name)
                    // Unreadable files: show the folder they live in.
                    LocalMedia.Kind.OTHER -> file.parent?.let(onOpenFolder)
                    LocalMedia.Kind.SMB, LocalMedia.Kind.MISSING -> {}
                }
            },
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                kindChip(result.kind)?.let { (label, color) -> Chip(label, color) }
                result.hidden?.let {
                    Spacer(Modifier.width(4.dp))
                    Chip(it.label, Error)
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    result.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(result.path, style = MaterialTheme.typography.bodySmall, color = OnSurfaceVariant, fontSize = 11.sp)
            result.probe?.let { probe ->
                Text(
                    when {
                        probe.directImages > 0 -> "${probe.directImages} images"
                        probe.foundBelow -> "Images in subfolders"
                        else -> "No images"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Secondary,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

/** Label and colour for what a local result is; null for SMB/missing (their reason chip says it). */
private fun kindChip(kind: LocalMedia.Kind): Pair<String, Color>? = when (kind) {
    LocalMedia.Kind.FOLDER -> "Folder" to Primary
    LocalMedia.Kind.ARCHIVE -> "Archive" to Secondary
    LocalMedia.Kind.IMAGE -> "Image" to Secondary
    LocalMedia.Kind.OTHER -> "File" to Tertiary
    LocalMedia.Kind.SMB, LocalMedia.Kind.MISSING -> null
}

@Composable
private fun Chip(label: String, color: Color) {
    Surface(shape = RoundedCornerShape(6.dp), color = color.copy(alpha = 0.18f), contentColor = color) {
        Text(
            label,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

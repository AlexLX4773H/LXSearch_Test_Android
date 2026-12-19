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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lxsearch.MainActivity
import com.example.lxsearch.core.LocalMedia
import com.example.lxsearch.core.SearchEngine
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** A search hit plus what kind of thing it is on this device. */
private data class ViewResult(val name: String, val path: String, val kind: LocalMedia.Kind)

private data class ViewResponse(val results: List<ViewResult>, val terms: List<String>)

/**
 * Keeps the loaded V1 index for the life of the process, so returning from the browser or reader
 * does not re-read the CSV. Reloads when filename_list.csv changes on disk.
 */
private object V1IndexCache {
    private var engine: SearchEngine? = null
    private var loadedStamp: Long = -1L

    @Synchronized
    fun get(outputDir: File, inputDir: File): SearchEngine? {
        val stamp = File(outputDir, "filename_list.csv").lastModified()
        engine?.let { if (stamp == loadedStamp) return it }
        val fresh = SearchEngine()
        if (!fresh.load(outputDir, inputDir, preferCsv = true)) return null
        engine = fresh
        loadedStamp = stamp
        return fresh
    }
}

/**
 * Searches the V1 file list (filename_list.csv) and opens a chosen hit in the folder browser or reader.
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
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var lastSearched by rememberSaveable { mutableStateOf<String?>(null) }
    var response by remember { mutableStateOf<ViewResponse?>(null) }
    var searching by remember { mutableStateOf(false) }

    fun runSearch(q: String) {
        lastSearched = q
        searching = true
        scope.launch {
            val engine = searchEngine ?: return@launch
            response = withContext(Dispatchers.IO) {
                val r = engine.search(q)
                ViewResponse(
                    results = r.results.map { ViewResult(it.name, it.folder, LocalMedia.classify(it.folder)) }
                        .sortedBy { it.kind.ordinal },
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
        if (!ok) loadError = "Could not load filename_list.csv. Run 'Create File List (V1)' first."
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
            Text(
                "Search and View",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.weight(1f))
            searchEngine?.let { engine ->
                Text("${engine.getDataCount()} entries", style = MaterialTheme.typography.bodySmall, color = OnSurfaceVariant)
                Spacer(Modifier.width(8.dp))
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
                    else -> ResultList(current, onOpenFolder, onOpenReader)
                }
            }
        }
    }
}

@Composable
private fun ResultList(
    response: ViewResponse,
    onOpenFolder: (String) -> Unit,
    onOpenReader: (String, String?) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            "Terms: ${response.terms.joinToString(", ")}",
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            "Count: ${response.results.size}",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = if (response.results.isNotEmpty()) Success else Error,
        )
    }
    Spacer(Modifier.height(8.dp))
    if (response.results.isEmpty()) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceVariant),
        ) {
            Text("No results found.", modifier = Modifier.padding(16.dp), color = OnSurfaceVariant)
        }
        return
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(response.results) { result ->
            val openable = result.kind != LocalMedia.Kind.SMB && result.kind != LocalMedia.Kind.MISSING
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
                        KindChip(result.kind)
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
                }
            }
        }
    }
}

@Composable
private fun KindChip(kind: LocalMedia.Kind) {
    val (label, color) = when (kind) {
        LocalMedia.Kind.FOLDER -> "Folder" to Primary
        LocalMedia.Kind.ARCHIVE -> "Archive" to Secondary
        LocalMedia.Kind.IMAGE -> "Image" to Secondary
        LocalMedia.Kind.OTHER -> "File" to Tertiary
        LocalMedia.Kind.SMB -> "SMB, not available" to OnSurfaceVariant
        LocalMedia.Kind.MISSING -> "Not found on device" to Error
    }
    Surface(shape = RoundedCornerShape(6.dp), color = color.copy(alpha = 0.18f), contentColor = color) {
        Text(
            label,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

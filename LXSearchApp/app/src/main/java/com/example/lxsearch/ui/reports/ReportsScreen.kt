package com.example.lxsearch.ui.reports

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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lxsearch.MainActivity
import com.example.lxsearch.theme.OnSurfaceVariant
import com.example.lxsearch.theme.Primary
import com.example.lxsearch.theme.Secondary
import com.example.lxsearch.theme.SurfaceVariant
import com.example.lxsearch.theme.Tertiary
import com.example.lxsearch.ui.formatBytes
import com.example.lxsearch.ui.formatDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private val REPORT_EXTENSIONS = setOf("csv", "json", "txt")

/** Lists the CSV/JSON/TXT files in the app's output folder, newest first. */
@Composable
fun ReportsScreen(
    onBack: () -> Unit,
    onOpenReport: (fileName: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var files by remember { mutableStateOf<List<File>?>(null) }

    LaunchedEffect(Unit) {
        files = withContext(Dispatchers.IO) {
            MainActivity.getOutputDir(context).listFiles()
                ?.filter { it.isFile && it.extension.lowercase() in REPORT_EXTENSIONS }
                ?.sortedByDescending { it.lastModified() }
                ?: emptyList()
        }
    }

    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Primary) }
            Text("Reports", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))

        val list = files
        when {
            list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Primary)
            }
            list.isEmpty() -> Text(
                "No reports yet. Run Create File List or Name-Circle Relations first.",
                color = OnSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(list, key = { it.name }) { file ->
                    Card(
                        onClick = { onOpenReport(file.name) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = SurfaceVariant),
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            TypeChip(file.extension.lowercase())
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(file.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    "${formatBytes(file.length())} · ${formatDateTime(file.lastModified())}",
                                    fontSize = 11.sp,
                                    color = OnSurfaceVariant,
                                )
                            }
                            Text("›", style = MaterialTheme.typography.headlineSmall, color = Primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TypeChip(ext: String) {
    val color = when (ext) {
        "csv" -> Primary
        "json" -> Secondary
        else -> Tertiary
    }
    Surface(shape = RoundedCornerShape(6.dp), color = color.copy(alpha = 0.18f), contentColor = color) {
        Text(
            ext.uppercase(),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp).width(32.dp),
        )
    }
}

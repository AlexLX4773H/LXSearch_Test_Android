package com.example.lxsearch.ui.searchview

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import com.example.lxsearch.core.TextPage
import com.example.lxsearch.core.readTextPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun TextReaderScreen(file: File, onBack: () -> Unit, modifier: Modifier = Modifier) {
    var index by rememberSaveable(file.path) { mutableLongStateOf(0L) }
    Column(modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text(file.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        key(file.path, index) {
            val pageIndex = index
            val result by produceState<Result<TextPage>?>(null) {
                value = withContext(Dispatchers.IO) { runCatching { readTextPage(file, pageIndex) } }
            }
            val page = result?.getOrNull()
            when {
                result == null -> CircularProgressIndicator()
                page == null -> Text("Could not open file. ${result?.exceptionOrNull()?.message.orEmpty()}")
                page.content.isEmpty() -> Text("This file is empty.")
                else -> {
                    SelectionContainer(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        Text(page.content, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    }
                    if (page.pageCount > 1) {
                        Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { index-- }, enabled = index > 0) { Text("Previous") }
                            Text("${index + 1} / ${page.pageCount}")
                            TextButton(onClick = { index++ }, enabled = index + 1 < page.pageCount) { Text("Next") }
                        }
                    }
                }
            }
        }
    }
}

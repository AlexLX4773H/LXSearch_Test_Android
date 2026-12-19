package com.example.lxsearch.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lxsearch.theme.OnPrimary
import com.example.lxsearch.theme.OnSurfaceVariant
import com.example.lxsearch.theme.Outline
import com.example.lxsearch.theme.Primary
import com.example.lxsearch.theme.Secondary
import com.example.lxsearch.theme.SurfaceVariant

/**
 * Search box with Clear + Go while typing, and Paste & Go when empty.
 * [onSearch] receives the query to run (the pasted text for Paste & Go).
 */
@Composable
fun SearchQueryField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth(),
        placeholder = { Text("Enter search query...") },
        leadingIcon = { Icon(Icons.Default.Search, "Search", tint = OnSurfaceVariant) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 4.dp)) {
                    IconButton(onClick = onClear, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Clear, "Clear", tint = OnSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Button(
                        onClick = { onSearch(query) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Primary),
                    ) {
                        Text("Go", color = OnPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                Button(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val clipText = clipboard?.primaryClip?.getItemAt(0)?.text?.toString()
                        if (!clipText.isNullOrBlank()) {
                            val trimmed = clipText.trim()
                            onQueryChange(trimmed)
                            onSearch(trimmed)
                        }
                    },
                    modifier = Modifier.padding(end = 4.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Primary),
                ) {
                    Text("Paste & Go", color = OnPrimary, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                }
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
}

/** Card listing the query prefixes the search engine understands. */
@Composable
fun SearchModesHelp() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text("Search Modes", fontWeight = FontWeight.SemiBold, color = Primary, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            HelpRow("[text]", "Default name search (parsed & pressed)")
            HelpRow("#text", "Exact folder path search")
            HelpRow("-text", "Use '-' as separator")
            HelpRow("@ctext", "Use char 'c' as separator")
            HelpRow("~text~skip~more", "Strip ~...~ blocks before search")
        }
    }
}

@Composable
private fun HelpRow(prefix: String, description: String) {
    Row(modifier = Modifier.padding(vertical = 2.dp)) {
        Text(
            prefix,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = Secondary,
            modifier = Modifier.width(100.dp),
        )
        Text(description, style = MaterialTheme.typography.bodySmall, color = OnSurfaceVariant)
    }
}

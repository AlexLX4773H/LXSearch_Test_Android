package com.example.lxsearch.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lxsearch.service.JobState
import com.example.lxsearch.service.LXJob
import com.example.lxsearch.theme.Background
import com.example.lxsearch.theme.Error
import com.example.lxsearch.theme.ErrorContainer
import com.example.lxsearch.theme.OnErrorContainer
import com.example.lxsearch.theme.OnSurfaceVariant
import com.example.lxsearch.theme.Primary
import com.example.lxsearch.theme.Success

/** The job a state refers to, whether it is running or finished; null when idle. */
val JobState.jobOrNull: LXJob?
    get() = when (this) {
        is JobState.Running -> job
        is JobState.Completed -> job
        is JobState.Failed -> job
        is JobState.Cancelled -> job
        JobState.Idle -> null
    }

/** Header + scrolling monospace log of the current/last execution job. */
@Composable
fun ExecutionLogSection(
    logs: List<String>,
    canClear: Boolean,
    onClear: () -> Unit,
    logModifier: Modifier = Modifier.heightIn(max = 200.dp),
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Execution Log", style = MaterialTheme.typography.labelMedium, color = OnSurfaceVariant)
        if (canClear) {
            Text(
                "Clear",
                style = MaterialTheme.typography.labelMedium,
                color = Primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onClear),
            )
        }
    }
    Spacer(Modifier.height(4.dp))
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Background),
    ) {
        LazyColumn(modifier = logModifier.padding(12.dp)) {
            items(logs) { line ->
                Text(
                    text = line,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = when {
                        line.startsWith("ERROR") || line.startsWith("Cannot") -> Error
                        line.contains("Moved") || line.contains("Removed") || line.startsWith("✓") -> Success
                        else -> OnSurfaceVariant
                    },
                    modifier = Modifier.padding(vertical = 1.dp),
                )
            }
        }
    }
    Spacer(Modifier.height(8.dp))
}

/** Red card shown when the last job of a screen failed. */
@Composable
fun JobErrorCard(message: String) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = ErrorContainer),
    ) {
        Text(
            message,
            color = OnErrorContainer,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(12.dp),
        )
    }
}

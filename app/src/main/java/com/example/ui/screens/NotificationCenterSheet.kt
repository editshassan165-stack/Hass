package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.ActivityLog
import com.example.data.model.LogSeverity
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CharcoalSurface
import com.example.ui.theme.CharcoalSurfaceVariant
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanHighlight
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.OutlineGlow
import com.example.ui.theme.SoftGray

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationCenterSheet(
    logs: List<ActivityLog>,
    onDismiss: () -> Unit,
    onRetryLogAction: (ActivityLog) -> Unit
) {
    var filter by remember { mutableStateOf("ALL") }
    val filtered = remember(logs, filter) {
        when (filter) {
            "ERRORS" -> logs.filter { it.severity == LogSeverity.ERROR.name || it.severity == LogSeverity.WARNING.name }
            "SUCCESS" -> logs.filter { it.severity == LogSeverity.SUCCESS.name }
            else -> logs
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = CharcoalSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ACTIVITY LOG & ALERTS",
                    style = MaterialTheme.typography.titleLarge,
                    color = CyanHighlight
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close notifications", tint = SoftGray)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("ALL", "ERRORS", "SUCCESS").forEach { key ->
                    FilterChip(
                        selected = filter == key,
                        onClick = { filter = key },
                        label = { Text(key) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (filtered.isEmpty()) {
                    item {
                        Text(
                            text = "No activity entries match this filter.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SoftGray,
                            modifier = Modifier.padding(vertical = 24.dp)
                        )
                    }
                } else {
                    items(filtered, key = { it.id }) { log ->
                        val color = when (LogSeverity.fromRaw(log.severity)) {
                            LogSeverity.SUCCESS -> EmeraldSuccess
                            LogSeverity.WARNING -> AmberWarning
                            LogSeverity.ERROR -> CoralError
                            LogSeverity.INFO -> CyanHighlight
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(CharcoalSurfaceVariant)
                                .border(1.dp, OutlineGlow.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = log.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = log.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = SoftGray
                            )
                            if (log.recoverable) {
                                OutlinedButton(
                                    onClick = { onRetryLogAction(log) },
                                    modifier = Modifier.testTag("retry_log_${log.id}")
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Inspect / Retry")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

package com.titan.tunnel.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.titan.tunnel.R
import com.titan.tunnel.core.log.LogBus
import com.titan.tunnel.core.log.LogEntry
import com.titan.tunnel.core.log.LogLevel
import com.titan.tunnel.ui.UiState
import com.titan.tunnel.ui.theme.LocalTitanColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogsScreen(ui: UiState) {
    val c = LocalTitanColors.current
    val ctx = LocalContext.current
    var filter by remember { mutableStateOf<LogLevel?>(null) }
    val entries = ui.logs.filter { filter == null || it.level == filter }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.tab_logs), color = c.text, fontSize = 20.sp,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("titan-logs", LogBus.asText(entries)))
                Toast.makeText(ctx, R.string.logs_copied, Toast.LENGTH_SHORT).show()
            }) { Icon(Icons.Rounded.ContentCopy, stringResource(R.string.copy), tint = c.accent) }
            IconButton(onClick = { LogBus.clear() }) {
                Icon(Icons.Rounded.DeleteSweep, stringResource(R.string.clear), tint = c.danger)
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(filter == null, { filter = null }, { Text(stringResource(R.string.log_all)) })
            FilterChip(filter == LogLevel.INFO, { filter = LogLevel.INFO }, { Text(stringResource(R.string.log_info)) })
            FilterChip(filter == LogLevel.SUCCESS, { filter = LogLevel.SUCCESS }, { Text(stringResource(R.string.log_success)) })
            FilterChip(filter == LogLevel.WARN, { filter = LogLevel.WARN }, { Text(stringResource(R.string.log_warn)) })
            FilterChip(filter == LogLevel.ERROR, { filter = LogLevel.ERROR }, { Text(stringResource(R.string.log_error)) })
        }
        Spacer(Modifier.padding(4.dp))

        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.logs_empty), color = c.textMuted)
            }
        } else {
            LazyColumn(reverseLayout = true, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(entries.asReversed(), key = { it.id }) { e ->
                    LogRow(e, timeFmt)
                }
            }
        }
    }
}

@Composable
private fun LogRow(e: LogEntry, fmt: SimpleDateFormat) {
    val c = LocalTitanColors.current
    val color = when (e.level) {
        LogLevel.INFO -> c.accentAlt
        LogLevel.SUCCESS -> c.success
        LogLevel.WARN -> c.warning
        LogLevel.ERROR -> c.danger
    }
    Row(
        Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
            .background(c.surface).padding(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(Modifier.padding(top = 5.dp).size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.padding(4.dp))
        Column {
            Text(
                "${fmt.format(Date(e.time))}  ${e.tag}", color = c.textMuted, fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(e.message, color = c.text, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

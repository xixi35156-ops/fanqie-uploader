package com.fanqie.uploader.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.fanqie.uploader.data.model.LogLevel
import com.fanqie.uploader.data.repository.NovelRepository
import com.fanqie.uploader.ui.components.SectionHeader
import com.fanqie.uploader.ui.components.SoftCard
import com.fanqie.uploader.ui.components.StatusPill
import com.fanqie.uploader.ui.theme.AmberWarning
import com.fanqie.uploader.ui.theme.LavenderPrimary
import com.fanqie.uploader.ui.theme.MintSuccess
import com.fanqie.uploader.ui.theme.RoseError
import com.fanqie.uploader.util.HashUtils

@Composable
fun LogsScreen(repository: NovelRepository) {
    val context = LocalContext.current
    val logs by repository.logs.collectAsState()
    var filterLevel by remember { mutableStateOf<LogLevel?>(null) }

    val visible = logs.asReversed().filter { filterLevel == null || it.level == filterLevel }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionHeader(
                title = "运行日志（${logs.size}）",
                subtitle = "记录所有导入、质检、暂停、重试及草稿保存结果",
                modifier = Modifier.weight(1f)
            )
            Row {
                TextButton(onClick = {
                    val file = repository.saveExportFile("fanqie_logs_${System.currentTimeMillis()}.txt", repository.exportLogsText())
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(send, "导出运行日志"))
                }) { Text("导出") }
                TextButton(onClick = { repository.clearLogs() }) { Text("清空") }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = filterLevel == null, onClick = { filterLevel = null }, label = { Text("全部") })
            LogLevel.entries.forEach { lvl ->
                FilterChip(selected = filterLevel == lvl, onClick = { filterLevel = lvl }, label = { Text(lvl.label) })
            }
        }
        Spacer(modifier = Modifier.height(6.dp))

        if (visible.isEmpty()) {
            SoftCard {
                Text("暂无匹配的日志记录。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(visible, key = { it.id }) { entry ->
                val color = when (entry.level) {
                    LogLevel.SUCCESS -> MintSuccess
                    LogLevel.WARN -> AmberWarning
                    LogLevel.ERROR -> RoseError
                    LogLevel.INFO -> LavenderPrimary
                }
                SoftCard {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(text = "${entry.level.label} · ${entry.tag}", color = color)
                            Text(
                                HashUtils.formatTimestamp(entry.timestamp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!entry.chapterTitle.isNullOrBlank()) {
                            Text("章节：${entry.chapterTitle}", style = MaterialTheme.typography.bodySmall, color = color)
                        }
                        Text(entry.message, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(14.dp)) }
        }
    }
}

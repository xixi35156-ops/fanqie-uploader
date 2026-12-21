package com.fanqie.uploader.ui.screens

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fanqie.uploader.data.model.TaskState
import com.fanqie.uploader.data.repository.NovelRepository
import com.fanqie.uploader.ui.components.SectionHeader
import com.fanqie.uploader.ui.components.SoftCard
import com.fanqie.uploader.ui.components.StatusPill
import com.fanqie.uploader.ui.theme.AmberWarning
import com.fanqie.uploader.ui.theme.MintSuccess
import com.fanqie.uploader.ui.theme.RoseError
import com.fanqie.uploader.util.HashUtils

@Composable
fun HistoryScreen(repository: NovelRepository) {
    val history by repository.history.collectAsState()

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
                title = "历史记录（${history.size}）",
                subtitle = "本地保存最近 300 条批量草稿任务记录",
                modifier = Modifier.weight(1f)
            )
            if (history.isNotEmpty()) {
                TextButton(onClick = { repository.clearHistory() }) { Text("清空") }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))

        if (history.isEmpty()) {
            SoftCard {
                Text("暂无上传历史记录。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(history, key = { it.id }) { record ->
                val color = when (record.finalState) {
                    TaskState.COMPLETED -> MintSuccess
                    TaskState.ERROR -> RoseError
                    else -> AmberWarning
                }
                SoftCard {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${record.projectTitle} → ${record.targetBookName}",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            StatusPill(text = record.finalState.label, color = color)
                        }
                        Text(
                            "模式：${record.mode.label} · 总计 ${record.totalCount} 章 · 成功 ${record.successCount} · 跳过 ${record.skippedCount} · 失败 ${record.failedCount}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "时间：${HashUtils.formatFullDate(record.startedAt)} - ${HashUtils.formatTimestamp(record.finishedAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (record.summary.isNotBlank()) {
                            Text(record.summary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(14.dp)) }
        }
    }
}

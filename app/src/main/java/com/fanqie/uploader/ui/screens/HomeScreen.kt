package com.fanqie.uploader.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fanqie.uploader.data.model.TaskState
import com.fanqie.uploader.data.model.UploadStatus
import com.fanqie.uploader.data.repository.NovelRepository
import com.fanqie.uploader.ui.components.SectionHeader
import com.fanqie.uploader.ui.components.SoftCard
import com.fanqie.uploader.ui.components.StatTile
import com.fanqie.uploader.ui.components.StatusPill
import com.fanqie.uploader.ui.theme.AmberWarning
import com.fanqie.uploader.ui.theme.LavenderPrimary
import com.fanqie.uploader.ui.theme.MintSuccess
import com.fanqie.uploader.ui.theme.SkyBlueSecondary
import com.fanqie.uploader.util.HashUtils

@Composable
fun HomeScreen(
    repository: NovelRepository,
    onNavigateImport: () -> Unit,
    onNavigateChapters: () -> Unit,
    onNavigateUpload: () -> Unit,
    onNavigateHistory: () -> Unit,
    onNavigateLogs: () -> Unit,
    onNavigateSettings: () -> Unit,
    onNavigateTutorial: () -> Unit
) {
    val projects by repository.projects.collectAsState()
    val activeId by repository.activeProjectId.collectAsState()
    val chapters by repository.chapters.collectAsState()
    val taskState by repository.taskState.collectAsState()

    val savedCount = chapters.count { it.status == UploadStatus.SAVED_DRAFT }
    val issueCount = chapters.count { it.issues.isNotEmpty() }
    val totalWords = chapters.sumOf { it.wordCount.toLong() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(6.dp))
            SoftCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "番茄小说批量上传助手",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "仅本地处理 · 默认只存草稿 · 手机独立运行",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                        StatusPill(text = taskState.state.label, color = LavenderPrimary)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onNavigateImport, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("导入小说")
                        }
                        FilledTonalButton(onClick = onNavigateUpload, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(if (taskState.state == TaskState.PAUSED) "继续上传" else "上传任务")
                        }
                    }
                }
            }
        }

        if (taskState.state != TaskState.IDLE) {
            item {
                SoftCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("当前任务进度", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${taskState.successCount + taskState.skippedCount}/${taskState.totalCount}",
                                style = MaterialTheme.typography.labelMedium,
                                color = LavenderPrimary
                            )
                        }
                        LinearProgressIndicator(
                            progress = { taskState.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                        Text(
                            text = taskState.statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (taskState.state == TaskState.PAUSED && taskState.remainingCount > 0) {
                            Text(
                                text = "支持断点续传：剩余 ${taskState.remainingCount} 章待处理",
                                style = MaterialTheme.typography.bodySmall,
                                color = AmberWarning
                            )
                        }
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatTile("当前章节", "${chapters.size}", Icons.Outlined.AutoStories, LavenderPrimary, Modifier.weight(1f))
                StatTile("已存草稿", "$savedCount", Icons.Outlined.CheckCircle, MintSuccess, Modifier.weight(1f))
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatTile("总字数", formatWords(totalWords), Icons.Outlined.MenuBook, SkyBlueSecondary, Modifier.weight(1f))
                StatTile("待查异常", "$issueCount", Icons.Outlined.WarningAmber, AmberWarning, Modifier.weight(1f))
            }
        }

        item {
            SectionHeader(title = "快捷入口")
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onNavigateHistory, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.History, null, Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("历史")
                }
                OutlinedButton(onClick = onNavigateLogs, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.ReceiptLong, null, Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("日志")
                }
                OutlinedButton(onClick = onNavigateSettings, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Settings, null, Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("设置")
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            FilledTonalButton(onClick = onNavigateTutorial, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.MenuBook, null, Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text("查看使用教程与隐私说明")
            }
        }

        item {
            SectionHeader(
                title = "本地作品库（${projects.size}）",
                subtitle = "点击切换当前操作的作品"
            )
        }

        if (projects.isEmpty()) {
            item {
                SoftCard {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("还没有导入任何小说", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "支持导入 TXT / Markdown / DOCX 或多个章节文件，自动识别分卷与章节编号。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = onNavigateImport) {
                            Text("立即导入")
                        }
                    }
                }
            }
        } else {
            items(projects, key = { it.id }) { project ->
                val isSelected = project.id == activeId
                SoftCard(
                    modifier = Modifier.clickable {
                        repository.selectProject(project.id)
                        onNavigateChapters()
                    },
                    containerColor = if (isSelected) {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = project.title,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isSelected) {
                                    StatusPill(text = "当前", color = SkyBlueSecondary)
                                }
                            }
                            Text(
                                text = "${project.totalChapters} 章 · ${formatWords(project.totalWords)} 字 · 编码 ${project.detectedEncoding}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "更新于 ${HashUtils.formatFullDate(project.updatedAt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                            )
                        }
                        IconButton(onClick = { repository.deleteProject(project.id) }) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "删除项目",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(18.dp)) }
    }
}

private fun formatWords(words: Long): String {
    return when {
        words >= 10000L -> String.format("%.1f万", words / 10000.0)
        else -> words.toString()
    }
}

package com.fanqie.uploader.ui.screens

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fanqie.uploader.data.model.ChapterItem
import com.fanqie.uploader.data.model.UploadStatus
import com.fanqie.uploader.data.repository.NovelRepository
import com.fanqie.uploader.ui.components.SectionHeader
import com.fanqie.uploader.ui.components.SoftCard
import com.fanqie.uploader.ui.components.StatusPill
import com.fanqie.uploader.ui.theme.AmberWarning
import com.fanqie.uploader.ui.theme.LavenderPrimary
import com.fanqie.uploader.ui.theme.MintSuccess
import com.fanqie.uploader.ui.theme.RoseError
import com.fanqie.uploader.ui.theme.SkyBlueSecondary

@Composable
fun ChaptersScreen(
    repository: NovelRepository,
    onNavigateUpload: () -> Unit
) {
    val activeId by repository.activeProjectId.collectAsState()
    val projects by repository.projects.collectAsState()
    val chapters by repository.chapters.collectAsState()
    val settings by repository.settings.collectAsState()

    val project = projects.find { it.id == activeId }

    var searchQuery by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf("ALL") } // ALL, SELECTED, ISSUE, PENDING
    var showRangeDialog by remember { mutableStateOf(false) }
    var editingChapter by remember { mutableStateOf<ChapterItem?>(null) }

    val filtered = chapters.filter { ch ->
        val matchesSearch = searchQuery.isBlank() ||
            ch.title.contains(searchQuery, ignoreCase = true) ||
            ch.volumeTitle.contains(searchQuery, ignoreCase = true) ||
            (ch.chapterNumber?.toString()?.contains(searchQuery) == true)
        val matchesFilter = when (filterMode) {
            "SELECTED" -> ch.selected
            "ISSUE" -> ch.issues.isNotEmpty()
            "PENDING" -> ch.status == UploadStatus.PENDING || ch.status == UploadStatus.FAILED
            else -> true
        }
        matchesSearch && matchesFilter
    }

    val selectedCount = chapters.count { it.selected }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(6.dp))
        SectionHeader(
            title = project?.let { "章节管理 · ${it.title}" } ?: "章节管理",
            subtitle = "已勾选 $selectedCount / ${chapters.size} 章 · 可预览、编辑、排序、质检及按范围勾选"
        )
        Spacer(modifier = Modifier.height(8.dp))

        if (project == null || chapters.isEmpty()) {
            SoftCard {
                Text(
                    "当前没有可管理的章节，请先前往「导入」页面导入小说文件。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Column
        }

        if (project.globalIssues.isNotEmpty()) {
            SoftCard(containerColor = AmberWarning.copy(alpha = 0.1f)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Outlined.WarningAmber, null, tint = AmberWarning, modifier = Modifier.size(18.dp))
                        Text("质检提示", style = MaterialTheme.typography.labelMedium, color = AmberWarning)
                    }
                    project.globalIssues.forEach { issue ->
                        Text("• ${issue.message}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = { Text("搜索章节号、标题或分卷") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(6.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("ALL" to "全部", "SELECTED" to "已选", "ISSUE" to "异常", "PENDING" to "未传").forEach { (key, label) ->
                FilterChip(
                    selected = filterMode == key,
                    onClick = { filterMode = key },
                    label = { Text(label) }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { repository.setAllSelected(true) }) { Text("全选") }
                TextButton(onClick = { repository.setAllSelected(false) }) { Text("清空") }
                TextButton(onClick = { showRangeDialog = true }) { Text("范围") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { repository.sortChaptersByNumber() }) {
                    Icon(Icons.Outlined.Sort, null, Modifier.size(16.dp))
                    Spacer(Modifier.size(2.dp))
                    Text("按号排序")
                }
                Button(onClick = onNavigateUpload, enabled = selectedCount > 0) {
                    Text("去上传")
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(filtered, key = { _, ch -> ch.id }) { _, ch ->
                val actualIdx = chapters.indexOfFirst { it.id == ch.id }
                val statusColor = when (ch.status) {
                    UploadStatus.SAVED_DRAFT -> MintSuccess
                    UploadStatus.FAILED -> RoseError
                    UploadStatus.UPLOADING -> SkyBlueSecondary
                    UploadStatus.SKIPPED_DUPLICATE -> AmberWarning
                    UploadStatus.PAUSED -> AmberWarning
                    UploadStatus.PENDING -> LavenderPrimary
                }
                SoftCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = ch.selected,
                                onCheckedChange = { repository.toggleChapterSelection(ch.id) }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                if (ch.volumeTitle.isNotBlank()) {
                                    Text(
                                        text = ch.volumeTitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SkyBlueSecondary
                                    )
                                }
                                Text(
                                    text = ch.displayTitle(settings.includeChapterNumberInTitle),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "#${actualIdx + 1} · ${ch.wordCount} 字",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(text = ch.status.label, color = statusColor)
                        }

                        if (ch.issues.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                ch.issues.forEach { issue ->
                                    Text(
                                        text = "⚠ ${issue.message}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (issue.type.isSevere) RoseError else AmberWarning
                                    )
                                }
                            }
                        }

                        if (!ch.lastError.isNullOrBlank()) {
                            Text(
                                text = "最近提示：${ch.lastError}",
                                style = MaterialTheme.typography.bodySmall,
                                color = RoseError
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            IconButton(
                                onClick = { if (actualIdx > 0) repository.moveChapter(actualIdx, actualIdx - 1) },
                                enabled = actualIdx > 0
                            ) {
                                Icon(Icons.Outlined.ArrowUpward, contentDescription = "上移", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { if (actualIdx in 0 until chapters.lastIndex) repository.moveChapter(actualIdx, actualIdx + 1) },
                                enabled = actualIdx in 0 until chapters.lastIndex
                            ) {
                                Icon(Icons.Outlined.ArrowDownward, contentDescription = "下移", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { editingChapter = ch }) {
                                Icon(Icons.Outlined.Edit, contentDescription = "预览编辑", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { repository.deleteChapter(ch.id) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(14.dp)) }
        }
    }

    if (showRangeDialog) {
        var startText by remember { mutableStateOf("1") }
        var endText by remember { mutableStateOf(chapters.size.toString()) }
        AlertDialog(
            onDismissRequest = { showRangeDialog = false },
            title = { Text("指定范围勾选章节") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("输入序号范围（1 ~ ${chapters.size}）：", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = startText,
                            onValueChange = { startText = it.filter(Char::isDigit) },
                            label = { Text("起始") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = endText,
                            onValueChange = { endText = it.filter(Char::isDigit) },
                            label = { Text("结束") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val s = startText.toIntOrNull() ?: 1
                    val e = endText.toIntOrNull() ?: chapters.size
                    repository.selectRange(s, e)
                    showRangeDialog = false
                }) { Text("应用") }
            },
            dismissButton = {
                TextButton(onClick = { showRangeDialog = false }) { Text("取消") }
            }
        )
    }

    editingChapter?.let { chapter ->
        val initialBody = remember(chapter.id) {
            repository.getChapterBody(chapter.projectId, chapter.id)
        }
        var titleState by remember(chapter.id) { mutableStateOf(chapter.title) }
        var volumeState by remember(chapter.id) { mutableStateOf(chapter.volumeTitle) }
        var numState by remember(chapter.id) { mutableStateOf(chapter.chapterNumber?.toString().orEmpty()) }
        var bodyState by remember(chapter.id) { mutableStateOf(initialBody) }

        AlertDialog(
            onDismissRequest = { editingChapter = null },
            title = { Text("预览与编辑章节") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = volumeState,
                        onValueChange = { volumeState = it },
                        label = { Text("分卷名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = numState,
                            onValueChange = { numState = it.filter(Char::isDigit) },
                            label = { Text("编号") },
                            singleLine = true,
                            modifier = Modifier.weight(0.35f)
                        )
                        OutlinedTextField(
                            value = titleState,
                            onValueChange = { titleState = it },
                            label = { Text("章节标题") },
                            singleLine = true,
                            modifier = Modifier.weight(0.65f)
                        )
                    }
                    OutlinedTextField(
                        value = bodyState,
                        onValueChange = { bodyState = it },
                        label = { Text("正文（保留原文标点与段落）") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    repository.updateChapterContent(
                        chapterId = chapter.id,
                        newTitle = titleState,
                        newVolume = volumeState,
                        newNumber = numState.toIntOrNull(),
                        newBody = bodyState
                    )
                    editingChapter = null
                }) { Text("保存修改") }
            },
            dismissButton = {
                OutlinedButton(onClick = { editingChapter = null }) { Text("取消") }
            }
        )
    }
}

package com.fanqie.uploader.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fanqie.uploader.data.repository.NovelRepository
import com.fanqie.uploader.ui.components.SectionHeader
import com.fanqie.uploader.ui.components.SoftCard
import com.fanqie.uploader.ui.theme.MintSuccess
import com.fanqie.uploader.ui.theme.RoseError
import kotlinx.coroutines.launch

@Composable
fun ImportScreen(
    repository: NovelRepository,
    onImportSuccess: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var projectTitle by remember { mutableStateOf("") }
    var encoding by remember { mutableStateOf("AUTO") }
    var eachFileOneChapter by remember { mutableStateOf(false) }
    var isImporting by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    val handleUris: (List<Uri>) -> Unit = { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                isImporting = true
                feedback = null
                val result = repository.importFiles(
                    uris = uris,
                    projectTitleOverride = projectTitle.trim().ifBlank { null },
                    encodingPreference = encoding,
                    splitEachFileAsOneChapter = eachFileOneChapter
                )
                isImporting = false
                result.onSuccess { project ->
                    feedback = true to "导入成功：《${project.title}》，识别 ${project.totalChapters} 章，编码 ${project.detectedEncoding}"
                    onImportSuccess()
                }.onFailure { err ->
                    feedback = false to "导入失败：${err.message ?: "未知错误"}"
                }
            }
        }
    }

    val multiFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> handleUris(uris) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(6.dp))
            SectionHeader(
                title = "文件导入",
                subtitle = "支持 TXT、Markdown(.md)、DOCX 及多章文件批量导入，正文分片存储支持百万字小说"
            )
        }

        item {
            SoftCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = projectTitle,
                        onValueChange = { projectTitle = it },
                        label = { Text("作品名称（可选，留空自动使用文件名）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("文件编码", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("AUTO" to "自动识别", "UTF-8" to "UTF-8", "GBK" to "GBK", "GB18030" to "GB18030").forEach { (code, label) ->
                            FilterChip(
                                selected = encoding == code,
                                onClick = { encoding = code },
                                label = { Text(label) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("多文件时每个文件作为一章", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "开启后适合导入 第01章.md、第02章.md 等散装章节文件",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = eachFileOneChapter, onCheckedChange = { eachFileOneChapter = it })
                    }

                    Button(
                        onClick = {
                            multiFilePicker.launch(
                                arrayOf(
                                    "text/plain",
                                    "text/markdown",
                                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                    "application/octet-stream",
                                    "*/*"
                                )
                            )
                        },
                        enabled = !isImporting,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isImporting) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.size(8.dp))
                            Text("正在解析与质检...")
                        } else {
                            Icon(Icons.Outlined.FolderOpen, null, Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text("选择小说文件（可多选）")
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                isImporting = true
                                val demo = repository.importDemoNovel()
                                isImporting = false
                                feedback = true to "已创建示例作品：《${demo.title}》（${demo.totalChapters} 章）"
                                onImportSuccess()
                            }
                        },
                        enabled = !isImporting,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.LibraryBooks, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("加载内置示例小说体验分章管理")
                    }
                }
            }
        }

        feedback?.let { (ok, msg) ->
            item {
                SoftCard(
                    containerColor = if (ok) MintSuccess.copy(alpha = 0.1f) else RoseError.copy(alpha = 0.1f)
                ) {
                    Text(msg, color = if (ok) MintSuccess else RoseError, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        item {
            SoftCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Outlined.Description, null, tint = MaterialTheme.colorScheme.primary)
                        Text("支持的识别格式", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "• 标准章节：第一章、第1章、第001章、第12回、第3节\n" +
                            "• 分卷标题：第一卷 初入云州、第2部 破局\n" +
                            "• 特殊章节：序章、楔子、引子、番外、终章、后记\n" +
                            "• Markdown：# 第一章 标题、## 序章\n" +
                            "• 自动保护：导入时原文件自动备份至应用私有目录，保留原文段落与标点，不做任何改写。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(18.dp)) }
    }
}

package com.fanqie.uploader.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import com.fanqie.uploader.data.model.AiDeclarationOption
import com.fanqie.uploader.data.model.ChapterRule
import com.fanqie.uploader.data.model.DarkModeSetting
import com.fanqie.uploader.data.model.LogLevel
import com.fanqie.uploader.data.model.UploadMode
import com.fanqie.uploader.data.repository.NovelRepository
import com.fanqie.uploader.ui.components.SectionHeader
import com.fanqie.uploader.ui.components.SoftCard
import com.fanqie.uploader.ui.theme.MintSuccess
import com.fanqie.uploader.upload.FanqieAccessibilityService
import java.util.UUID

@Composable
fun SettingsScreen(
    repository: NovelRepository,
    onNavigateTutorial: () -> Unit
) {
    val context = LocalContext.current
    val settings by repository.settings.collectAsState()
    val rules by repository.rules.collectAsState()
    val backups = remember { repository.listBackupFiles() }

    var showAddRuleDialog by remember { mutableStateOf(false) }
    var snapshotMsg by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(6.dp))
            SectionHeader(title = "设置", subtitle = "所有配置与数据均保存在本机私有目录")
        }

        item {
            SoftCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("外观主题", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DarkModeSetting.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.darkMode == mode,
                                onClick = { repository.updateSettings { it.copy(darkMode = mode) } },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                }
            }
        }

        item {
            SoftCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("上传策略", style = MaterialTheme.typography.titleMedium)
                    Text("默认上传模式", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        UploadMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.defaultUploadMode == mode,
                                onClick = { repository.updateSettings { it.copy(defaultUploadMode = mode) } },
                                label = { Text(mode.label) }
                            )
                        }
                    }

                    Text("AI 创作声明处理", style = MaterialTheme.typography.bodySmall)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AiDeclarationOption.entries.forEach { opt ->
                            FilterChip(
                                selected = settings.aiDeclaration == opt,
                                onClick = { repository.updateSettings { it.copy(aiDeclaration = opt) } },
                                label = { Text(opt.label) }
                            )
                        }
                    }

                    SettingSwitchRow(
                        title = "标题中保留「第X章」编号",
                        subtitle = "关闭可避免番茄平台自动编号导致的重复前缀",
                        checked = settings.includeChapterNumberInTitle,
                        onCheckedChange = { v -> repository.updateSettings { it.copy(includeChapterNumberInTitle = v) } }
                    )
                    SettingSwitchRow(
                        title = "跳过已保存草稿的章节",
                        subtitle = "防止重复提交或覆盖已有草稿",
                        checked = settings.skipAlreadyUploaded,
                        onCheckedChange = { v -> repository.updateSettings { it.copy(skipAlreadyUploaded = v) } }
                    )
                    SettingSwitchRow(
                        title = "上传时显示悬浮控制面板",
                        subtitle = "便于在番茄作家助手前台随时暂停或停止",
                        checked = settings.showFloatingWindowOnUpload,
                        onCheckedChange = { v -> repository.updateSettings { it.copy(showFloatingWindowOnUpload = v) } }
                    )
                    SettingSwitchRow(
                        title = "导入时自动备份原始文件",
                        subtitle = "原文件只读副本保存在应用私有 backups 目录",
                        checked = settings.autoBackupOriginalFile,
                        onCheckedChange = { v -> repository.updateSettings { it.copy(autoBackupOriginalFile = v) } }
                    )
                }
            }
        }

        item {
            SoftCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("系统权限与诊断工具", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                                context.startActivity(intent)
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("悬浮窗权限") }
                        OutlinedButton(
                            onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                            modifier = Modifier.weight(1f)
                        ) { Text("无障碍设置") }
                    }
                    OutlinedButton(
                        onClick = {
                            val svc = FanqieAccessibilityService.instance
                            if (svc == null) {
                                snapshotMsg = "请先开启无障碍服务并打开番茄作家助手后再导出节点快照"
                            } else {
                                val text = svc.exportCurrentTreeSnapshot()
                                val file = repository.saveExportFile("a11y_snapshot_${System.currentTimeMillis()}.txt", text)
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                repository.addLog(LogLevel.INFO, "诊断", "已导出无障碍界面节点快照")
                                context.startActivity(Intent.createChooser(send, "导出节点快照"))
                                snapshotMsg = "已导出：${file.name}"
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("导出当前界面无障碍节点快照（排查用）") }
                    snapshotMsg?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MintSuccess)
                    }
                }
            }
        }

        item {
            SoftCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("章节识别规则", style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { showAddRuleDialog = true }) { Text("+ 自定义规则") }
                    }
                    rules.forEach { rule ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rule.name, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    rule.pattern,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            if (!rule.isBuiltIn) {
                                IconButton(onClick = { repository.deleteCustomRule(rule.id) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除规则")
                                }
                            }
                            Switch(
                                checked = rule.enabled,
                                onCheckedChange = { enabled -> repository.saveRule(rule.copy(enabled = enabled)) }
                            )
                        }
                    }
                }
            }
        }

        item {
            SoftCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("本地原始文件备份（${backups.size} 个）", style = MaterialTheme.typography.titleMedium)
                    if (backups.isEmpty()) {
                        Text("暂无备份文件", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        backups.take(8).forEach { f ->
                            Text("• ${f.name} (${f.length() / 1024} KB)", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    TextButton(onClick = onNavigateTutorial) { Text("查看使用教程与隐私说明 →") }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(18.dp)) }
    }

    if (showAddRuleDialog) {
        var name by remember { mutableStateOf("") }
        var pattern by remember { mutableStateOf("^\\s*\\[(\\d+)\\]\\s*(.*)$") }
        AlertDialog(
            onDismissRequest = { showAddRuleDialog = false },
            title = { Text("添加自定义章节正则规则") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("规则名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pattern,
                        onValueChange = { pattern = it },
                        label = { Text("正则表达式（组1编号，组2标题）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank() && pattern.isNotBlank()) {
                        repository.saveRule(
                            ChapterRule(
                                id = "custom_${UUID.randomUUID()}",
                                name = name.trim(),
                                pattern = pattern.trim(),
                                enabled = true,
                                isBuiltIn = false
                            )
                        )
                    }
                    showAddRuleDialog = false
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showAddRuleDialog = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

package com.fanqie.uploader.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.provider.Settings
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.fanqie.uploader.data.model.AiDeclarationOption
import com.fanqie.uploader.data.model.TaskState
import com.fanqie.uploader.data.model.UploadMode
import com.fanqie.uploader.data.model.UploadStatus
import com.fanqie.uploader.data.model.UploadTaskConfig
import com.fanqie.uploader.data.repository.NovelRepository
import com.fanqie.uploader.ui.components.SectionHeader
import com.fanqie.uploader.ui.components.SoftCard
import com.fanqie.uploader.ui.components.StatusPill
import com.fanqie.uploader.ui.theme.AmberWarning
import com.fanqie.uploader.ui.theme.LavenderPrimary
import com.fanqie.uploader.ui.theme.MintSuccess
import com.fanqie.uploader.ui.theme.RoseError
import com.fanqie.uploader.ui.theme.SkyBlueSecondary
import com.fanqie.uploader.upload.FanqieAccessibilityService
import com.fanqie.uploader.upload.FanqieWebBridge
import com.fanqie.uploader.upload.UploadController
import com.fanqie.uploader.util.HashUtils

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun UploadScreen(
    repository: NovelRepository,
    uploadController: UploadController
) {
    val context = LocalContext.current
    val projects by repository.projects.collectAsState()
    val activeId by repository.activeProjectId.collectAsState()
    val chapters by repository.chapters.collectAsState()
    val settings by repository.settings.collectAsState()
    val taskState by uploadController.taskState.collectAsState()
    val awaitingAiChapter by uploadController.awaitingAiConfirm.collectAsState()

    val project = projects.find { it.id == activeId }
    var targetBookName by remember(project?.id) {
        mutableStateOf(project?.targetBookName?.ifBlank { project.title } ?: "")
    }
    var selectedMode by remember(settings.defaultUploadMode) { mutableStateOf(settings.defaultUploadMode) }
    var showConfirmStart by remember { mutableStateOf(false) }
    var showWebView by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val webBridge = remember {
        FanqieWebBridge { webViewRef }
    }

    DisposableEffect(selectedMode, showWebView) {
        if (selectedMode == UploadMode.WEBVIEW_OFFICIAL && showWebView) {
            uploadController.attachWebDriver(webBridge)
        }
        onDispose { }
    }

    val selectedChapters = chapters.filter { it.selected }
    val failedCountInProject = chapters.count { it.status == UploadStatus.FAILED }
    val a11yConnected = FanqieAccessibilityService.isConnected

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(6.dp))
            SectionHeader(
                title = "上传任务",
                subtitle = "默认仅保存草稿，禁止未经确认直接公开发布；请先确认目标作品与登录状态"
            )
        }

        item {
            SoftCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("上传模式", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        UploadMode.entries.forEach { mode ->
                            FilterChip(
                                selected = selectedMode == mode,
                                onClick = { selectedMode = mode },
                                label = { Text(mode.label) }
                            )
                        }
                    }

                    if (selectedMode == UploadMode.WEBVIEW_OFFICIAL) {
                        Text(
                            "推荐模式：直接在本页打开官方番茄作家网页（fanqienovel.com），由你本人登录后进入目标作品的章节管理/新建章节页。不收集账号密码、Cookie 或 Token。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { showWebView = true },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (showWebView) "网页已打开" else "打开官方作家网页")
                            }
                            if (showWebView) {
                                OutlinedButton(onClick = { webViewRef?.reload() }) {
                                    Icon(Icons.Outlined.Refresh, null, Modifier.size(16.dp))
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (a11yConnected) "无障碍服务已连接" else "无障碍服务未开启",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (a11yConnected) MintSuccess else AmberWarning
                            )
                            StatusPill(
                                text = if (a11yConnected) "就绪" else "需开启",
                                color = if (a11yConnected) MintSuccess else AmberWarning
                            )
                        }
                        Text(
                            "注意：检测到手机安装的番茄作家助手为 Flutter 版本，部分界面控件可能不暴露标准 View ID。若无法定位输入框，请改用「官方网页辅助」模式，或在设置中导出节点快照核对。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("开启无障碍")
                            }
                            OutlinedButton(
                                onClick = {
                                    val launch = context.packageManager.getLaunchIntentForPackage("com.bytedance.writer_assistant_flutter")
                                    if (launch != null) context.startActivity(launch)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.OpenInNew, null, Modifier.size(16.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("打开作家助手")
                            }
                        }
                    }
                }
            }
        }

        if (selectedMode == UploadMode.WEBVIEW_OFFICIAL && showWebView) {
            item {
                SoftCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("番茄作家官方网页（请本人登录并进入目标作品）", style = MaterialTheme.typography.labelMedium)
                        AndroidView(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(380.dp)
                                .clip(RoundedCornerShape(12.dp)),
                            factory = { ctx ->
                                val targetUrl = settings.writerWebUrl
                                WebView(ctx).apply {
                                    this.settings.javaScriptEnabled = true
                                    this.settings.domStorageEnabled = true
                                    this.settings.databaseEnabled = true
                                    this.settings.useWideViewPort = true
                                    this.settings.loadWithOverviewMode = true
                                    this.settings.userAgentString = this.settings.userAgentString + " Mobile"
                                    webViewClient = WebViewClient()
                                    webChromeClient = WebChromeClient()
                                    addJavascriptInterface(webBridge, "FanqieUploaderBridge")
                                    loadUrl(targetUrl)
                                    webViewRef = this
                                    uploadController.attachWebDriver(webBridge)
                                }
                            }
                        )
                    }
                }
            }
        }

        item {
            SoftCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("任务配置与确认", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = targetBookName,
                        onValueChange = {
                            targetBookName = it
                            project?.let { p -> repository.updateTargetBookName(p.id, it) }
                        },
                        label = { Text("目标作品名称（用于核对与防误传）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "待上传已勾选章节：${selectedChapters.size} 章 · 失败待重试：$failedCountInProject 章\n" +
                            "策略：仅保存草稿 · AI声明=${settings.aiDeclaration.label} · 跳过已传=${if (settings.skipAlreadyUploaded) "是" else "否"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        when (taskState.state) {
                            TaskState.RUNNING -> {
                                Button(onClick = { uploadController.pauseTask() }, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Outlined.Pause, null, Modifier.size(18.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("暂停")
                                }
                                OutlinedButton(onClick = { uploadController.stopTask() }, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Outlined.Stop, null, Modifier.size(18.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("停止")
                                }
                            }
                            TaskState.PAUSED, TaskState.WAITING_USER -> {
                                Button(onClick = { uploadController.resumeTask() }, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("继续(断点续传)")
                                }
                                OutlinedButton(onClick = { uploadController.stopTask() }, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Outlined.Stop, null, Modifier.size(18.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("停止")
                                }
                            }
                            else -> {
                                Button(
                                    onClick = { showConfirmStart = true },
                                    enabled = project != null && selectedChapters.isNotEmpty() && targetBookName.isNotBlank(),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("开始批量保存草稿")
                                }
                                if (failedCountInProject > 0 && project != null) {
                                    OutlinedButton(onClick = { repository.resetFailedChaptersToPending(project.id) }) {
                                        Text("重置失败")
                                    }
                                }
                            }
                        }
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
                        Text("执行进度", style = MaterialTheme.typography.titleMedium)
                        StatusPill(text = taskState.state.label, color = LavenderPrimary)
                    }

                    LinearProgressIndicator(
                        progress = { taskState.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("成功 ${taskState.successCount}", color = MintSuccess, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        Text("跳过 ${taskState.skippedCount}", color = AmberWarning, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        Text("失败 ${taskState.failedCount}", color = RoseError, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        Text("总计 ${taskState.totalCount}", color = SkyBlueSecondary, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    }

                    if (taskState.currentChapterTitle.isNotBlank()) {
                        Text("当前章节：${taskState.currentChapterTitle}", style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(
                        text = taskState.statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!taskState.pauseReason.isNullOrBlank()) {
                        Text(
                            text = "暂停原因：${taskState.pauseReason}",
                            style = MaterialTheme.typography.bodySmall,
                            color = AmberWarning
                        )
                    }
                    if (taskState.state == TaskState.RUNNING && taskState.remainingCount > 0) {
                        Text(
                            text = "预计剩余时间：约 ${HashUtils.formatDuration(taskState.estimatedRemainingMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = SkyBlueSecondary
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(18.dp)) }
    }

    if (showConfirmStart && project != null) {
        AlertDialog(
            onDismissRequest = { showConfirmStart = false },
            title = { Text("确认启动批量保存草稿") },
            text = {
                Text(
                    "目标作品：$targetBookName\n" +
                        "上传模式：${selectedMode.label}\n" +
                        "章节数量：${selectedChapters.size} 章\n" +
                        "保存策略：仅保存草稿（绝不公开发布）\n\n" +
                        "确认已在目标平台登录并打开对应作品后点击「开始」。"
                )
            },
            confirmButton = {
                Button(onClick = {
                    showConfirmStart = false
                    uploadController.startTask(
                        UploadTaskConfig(
                            projectId = project.id,
                            targetBookName = targetBookName.trim(),
                            mode = selectedMode,
                            chapterIds = selectedChapters.map { it.id },
                            includeChapterNumberInTitle = settings.includeChapterNumberInTitle,
                            skipAlreadyUploaded = settings.skipAlreadyUploaded,
                            maxRetryPerChapter = settings.maxRetryPerChapter,
                            delayBetweenChaptersMs = settings.delayBetweenChaptersMs,
                            draftOnly = true,
                            aiDeclaration = settings.aiDeclaration
                        )
                    )
                }) { Text("确认开始") }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmStart = false }) { Text("取消") }
            }
        )
    }

    awaitingAiChapter?.let { ch ->
        AlertDialog(
            onDismissRequest = { uploadController.submitAiDecision(null) },
            title = { Text("请如实选择 AI 创作声明") },
            text = {
                Text("当前章节：${ch.title}\n\n根据平台规则，涉及 AI 创作声明选项必须由作者本人如实选择。")
            },
            confirmButton = {
                Button(onClick = { uploadController.submitAiDecision(AiDeclarationOption.NO_AI) }) {
                    Text("不包含 AI")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = { uploadController.submitAiDecision(AiDeclarationOption.CONTAINS_AI) }) {
                        Text("包含 AI")
                    }
                    TextButton(onClick = { uploadController.submitAiDecision(null) }) {
                        Text("暂停")
                    }
                }
            }
        )
    }
}

package com.fanqie.uploader.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.fanqie.uploader.data.model.AppSettings
import com.fanqie.uploader.data.model.ChapterItem
import com.fanqie.uploader.data.model.ChapterRule
import com.fanqie.uploader.data.model.HistoryRecord
import com.fanqie.uploader.data.model.LogEntry
import com.fanqie.uploader.data.model.LogLevel
import com.fanqie.uploader.data.model.NovelProject
import com.fanqie.uploader.data.model.TaskState
import com.fanqie.uploader.data.model.UploadStatus
import com.fanqie.uploader.data.model.UploadTaskState
import com.fanqie.uploader.data.store.LocalDataStore
import com.fanqie.uploader.parser.ChapterParser
import com.fanqie.uploader.parser.ParsedChapter
import com.fanqie.uploader.parser.QualityChecker
import com.fanqie.uploader.util.DocxParser
import com.fanqie.uploader.util.EncodingDetector
import com.fanqie.uploader.util.HashUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.util.UUID

class NovelRepository(private val context: Context) {
    private val store = LocalDataStore(context)

    private val _projects = MutableStateFlow(store.loadProjects())
    val projects: StateFlow<List<NovelProject>> = _projects.asStateFlow()

    private val _activeProjectId = MutableStateFlow(_projects.value.firstOrNull()?.id)
    val activeProjectId: StateFlow<String?> = _activeProjectId.asStateFlow()

    private val _chapters = MutableStateFlow<List<ChapterItem>>(
        _activeProjectId.value?.let { store.loadChapters(it) }.orEmpty()
    )
    val chapters: StateFlow<List<ChapterItem>> = _chapters.asStateFlow()

    private val _rules = MutableStateFlow(store.loadRules())
    val rules: StateFlow<List<ChapterRule>> = _rules.asStateFlow()

    private val _settings = MutableStateFlow(store.loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _history = MutableStateFlow(store.loadHistory())
    val history: StateFlow<List<HistoryRecord>> = _history.asStateFlow()

    private val _logs = MutableStateFlow(store.loadLogs())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    private val _taskState = MutableStateFlow(normalizeLoadedTaskState(store.loadTaskState()))
    val taskState: StateFlow<UploadTaskState> = _taskState.asStateFlow()

    private fun normalizeLoadedTaskState(loaded: UploadTaskState): UploadTaskState {
        // Recover cleanly after unexpected app kill or crash
        return if (loaded.state == TaskState.RUNNING || loaded.state == TaskState.WAITING_USER) {
            loaded.copy(
                state = TaskState.PAUSED,
                pauseReason = "检测到上次任务意外中断，可点击「继续」断点续传",
                statusMessage = "已恢复任务进度（第 ${loaded.successCount + loaded.skippedCount}/${loaded.totalCount} 章）"
            )
        } else {
            loaded
        }
    }

    fun selectProject(projectId: String) {
        _activeProjectId.value = projectId
        _chapters.value = store.loadChapters(projectId)
    }

    fun activeProject(): NovelProject? =
        _projects.value.find { it.id == _activeProjectId.value }

    fun getChapterBody(projectId: String, chapterId: String): String =
        store.loadChapterBody(projectId, chapterId)

    suspend fun importFiles(
        uris: List<Uri>,
        projectTitleOverride: String?,
        encodingPreference: String = "AUTO",
        splitEachFileAsOneChapter: Boolean = false
    ): Result<NovelProject> = withContext(Dispatchers.IO) {
        runCatching {
            require(uris.isNotEmpty()) { "未选择任何文件" }

            val projectId = UUID.randomUUID().toString()
            val fileNames = mutableListOf<String>()
            val parsedAll = mutableListOf<ParsedChapter>()
            var lastEncoding = "UTF-8"
            var backupPath: String? = null
            val currentSettings = _settings.value
            val currentRules = _rules.value

            for (uri in uris) {
                val fileName = queryFileName(uri) ?: "novel_${fileNames.size + 1}.txt"
                fileNames.add(fileName)

                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("无法读取文件：$fileName")

                if (currentSettings.autoBackupOriginalFile) {
                    val path = store.backupOriginalBytes(projectId, fileName, bytes)
                    if (backupPath == null) backupPath = path
                }

                val isDocx = fileName.endsWith(".docx", ignoreCase = true)
                val isMarkdown = fileName.endsWith(".md", ignoreCase = true) ||
                    fileName.endsWith(".markdown", ignoreCase = true)

                val text = if (isDocx) {
                    lastEncoding = "DOCX/UTF-8"
                    DocxParser.extractText(ByteArrayInputStream(bytes))
                } else {
                    val decoded = EncodingDetector.decodeBytes(bytes, encodingPreference)
                    lastEncoding = decoded.encodingName
                    decoded.text
                }

                if (splitEachFileAsOneChapter && uris.size > 1) {
                    parsedAll.add(
                        ChapterParser.parseSingleChapterFile(
                            fileName = fileName,
                            rawText = text,
                            rules = currentRules,
                            orderIndex = parsedAll.size
                        )
                    )
                } else {
                    val chunkChapters = ChapterParser.parseText(
                        rawText = text,
                        rules = currentRules,
                        fallbackTitle = ChapterParser.cleanFilenameTitle(fileName),
                        markdownMode = isMarkdown
                    )
                    if (chunkChapters.size == 1 && uris.size > 1) {
                        parsedAll.add(
                            ChapterParser.parseSingleChapterFile(
                                fileName = fileName,
                                rawText = text,
                                rules = currentRules,
                                orderIndex = parsedAll.size
                            )
                        )
                    } else {
                        parsedAll.addAll(chunkChapters)
                    }
                }
            }

            // Re-index and persist sharded chapter bodies
            val items = parsedAll.mapIndexed { idx, parsed ->
                val item = ChapterParser.toChapterItem(projectId, parsed, idx)
                store.saveChapterBody(projectId, item.id, parsed.body)
                item
            }

            val report = QualityChecker.analyze(
                chapters = items,
                bodyProvider = { chId -> store.loadChapterBody(projectId, chId) },
                shortThreshold = currentSettings.shortChapterThreshold,
                longThreshold = currentSettings.longChapterThreshold
            )

            val totalWords = report.chaptersWithIssues.sumOf { it.wordCount.toLong() }
            val derivedTitle = projectTitleOverride?.takeIf { it.isNotBlank() }
                ?: ChapterParser.cleanFilenameTitle(fileNames.first())

            val project = NovelProject(
                id = projectId,
                title = derivedTitle,
                sourceFileNames = fileNames,
                detectedEncoding = lastEncoding,
                totalChapters = report.chaptersWithIssues.size,
                totalWords = totalWords,
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
                backupPath = backupPath,
                globalIssues = report.globalIssues
            )

            store.saveChapters(projectId, report.chaptersWithIssues)
            val newProjects = listOf(project) + _projects.value
            store.saveProjects(newProjects)

            _projects.value = newProjects
            _activeProjectId.value = project.id
            _chapters.value = report.chaptersWithIssues

            addLog(
                level = LogLevel.SUCCESS,
                tag = "导入",
                message = "已导入《${project.title}》，识别 ${project.totalChapters} 章，约 ${totalWords} 字（编码：$lastEncoding）"
            )
            project
        }
    }

    suspend fun importDemoNovel(): NovelProject = withContext(Dispatchers.IO) {
        val demoText = buildString {
            appendLine("第一卷 初入云州")
            appendLine()
            appendLine("第一章 黎明之前的钟声")
            appendLine("清晨的雾气还未散尽，老城的石板路上已经响起了匆忙的脚步声。")
            appendLine("林澈站在阁楼窗前，手里握着一封泛黄的信件，信封上盖着一枚早已停用的徽章。")
            repeat(18) {
                appendLine("远处的钟楼传来沉闷的回响，街角的灯火一盏接一盏熄灭，仿佛在提醒他这一天注定不同寻常。")
            }
            appendLine()
            appendLine("第002章 遗忘的档案室")
            appendLine("档案馆地下二层的空气带着淡淡的纸张霉味，木架上排满了编号斑驳的牛皮卷宗。")
            repeat(18) {
                appendLine("他在第三排书架的最底层摸到了一本没有封皮的旧册子，里面记录着二十年前那场失踪案的真实细节。")
            }
            appendLine()
            appendLine("第三章 暗流涌动")
            appendLine("午后的雨点敲打在茶馆的青瓦上，对面的窗帘微微动了一下。")
            repeat(18) {
                appendLine("“你确定还要继续查下去吗？”对面坐着的陌生人缓缓推过来一枚铜质徽记，声音低得几乎听不见。")
            }
        }
        val projectId = UUID.randomUUID().toString()
        val parsed = ChapterParser.parseText(demoText, _rules.value, "示例小说")
        val items = parsed.mapIndexed { idx, ch ->
            val item = ChapterParser.toChapterItem(projectId, ch, idx)
            store.saveChapterBody(projectId, item.id, ch.body)
            item
        }
        val report = QualityChecker.analyze(
            chapters = items,
            bodyProvider = { store.loadChapterBody(projectId, it) },
            shortThreshold = _settings.value.shortChapterThreshold,
            longThreshold = _settings.value.longChapterThreshold
        )
        val project = NovelProject(
            id = projectId,
            title = "示例作品_雾城来信",
            sourceFileNames = listOf("示例小说.txt"),
            detectedEncoding = "UTF-8",
            totalChapters = report.chaptersWithIssues.size,
            totalWords = report.chaptersWithIssues.sumOf { it.wordCount.toLong() },
            targetBookName = "雾城来信",
            globalIssues = report.globalIssues
        )
        store.saveChapters(projectId, report.chaptersWithIssues)
        val updated = listOf(project) + _projects.value
        store.saveProjects(updated)
        _projects.value = updated
        _activeProjectId.value = project.id
        _chapters.value = report.chaptersWithIssues
        addLog(LogLevel.INFO, "示例", "已创建示例小说《${project.title}》（${project.totalChapters} 章），可用于体验预览与管理功能")
        project
    }

    fun updateTargetBookName(projectId: String, bookName: String) {
        val updated = _projects.value.map {
            if (it.id == projectId) it.copy(targetBookName = bookName.trim(), updatedAt = System.currentTimeMillis())
            else it
        }
        _projects.value = updated
        store.saveProjects(updated)
    }

    fun deleteProject(projectId: String) {
        store.deleteProjectData(projectId)
        val updated = _projects.value.filterNot { it.id == projectId }
        _projects.value = updated
        store.saveProjects(updated)
        if (_activeProjectId.value == projectId) {
            val nextId = updated.firstOrNull()?.id
            _activeProjectId.value = nextId
            _chapters.value = nextId?.let { store.loadChapters(it) }.orEmpty()
        }
        addLog(LogLevel.WARN, "项目", "已删除作品项目（原始备份仍保留在备份目录）")
    }

    fun toggleChapterSelection(chapterId: String) {
        val projectId = _activeProjectId.value ?: return
        val updated = _chapters.value.map {
            if (it.id == chapterId) it.copy(selected = !it.selected) else it
        }
        persistChapters(projectId, updated)
    }

    fun setAllSelected(selected: Boolean) {
        val projectId = _activeProjectId.value ?: return
        val updated = _chapters.value.map { it.copy(selected = selected) }
        persistChapters(projectId, updated)
    }

    fun selectRange(startOneBased: Int, endOneBased: Int) {
        val projectId = _activeProjectId.value ?: return
        val lo = minOf(startOneBased, endOneBased).coerceAtLeast(1)
        val hi = maxOf(startOneBased, endOneBased).coerceAtMost(_chapters.value.size)
        val updated = _chapters.value.mapIndexed { idx, ch ->
            val pos = idx + 1
            ch.copy(selected = pos in lo..hi)
        }
        persistChapters(projectId, updated)
    }

    fun updateChapterContent(
        chapterId: String,
        newTitle: String,
        newVolume: String,
        newNumber: Int?,
        newBody: String
    ) {
        val projectId = _activeProjectId.value ?: return
        store.saveChapterBody(projectId, chapterId, newBody)
        val hash = HashUtils.sha256(HashUtils.normalizeForHash(newBody))
        val words = HashUtils.countNovelWords(newBody)
        val updated = _chapters.value.map {
            if (it.id == chapterId) {
                it.copy(
                    title = newTitle.trim(),
                    volumeTitle = newVolume.trim(),
                    chapterNumber = newNumber,
                    wordCount = words,
                    charCount = newBody.length,
                    contentHash = hash,
                    updatedAt = System.currentTimeMillis()
                )
            } else it
        }
        recheckAndSave(projectId, updated)
        addLog(LogLevel.INFO, "编辑", "已更新章节：$newTitle（$words 字）")
    }

    fun moveChapter(fromIndex: Int, toIndex: Int) {
        val projectId = _activeProjectId.value ?: return
        val list = _chapters.value.toMutableList()
        if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return
        val item = list.removeAt(fromIndex)
        list.add(toIndex, item)
        val reindexed = list.mapIndexed { idx, ch -> ch.copy(orderIndex = idx) }
        persistChapters(projectId, reindexed)
    }

    fun sortChaptersByNumber() {
        val projectId = _activeProjectId.value ?: return
        val sorted = _chapters.value.sortedWith(
            compareBy<ChapterItem> { it.chapterNumber ?: Int.MAX_VALUE }
                .thenBy { it.orderIndex }
        ).mapIndexed { idx, ch -> ch.copy(orderIndex = idx) }
        recheckAndSave(projectId, sorted)
        addLog(LogLevel.INFO, "排序", "已按章节编号重新排序")
    }

    fun deleteChapter(chapterId: String) {
        val projectId = _activeProjectId.value ?: return
        store.deleteChapterBody(projectId, chapterId)
        val remaining = _chapters.value
            .filterNot { it.id == chapterId }
            .mapIndexed { idx, ch -> ch.copy(orderIndex = idx) }
        recheckAndSave(projectId, remaining)
    }

    fun updateChapterStatus(
        projectId: String,
        chapterId: String,
        status: UploadStatus,
        error: String? = null,
        incrementRetry: Boolean = false
    ) {
        val sourceList = if (_activeProjectId.value == projectId) _chapters.value else store.loadChapters(projectId)
        val updated = sourceList.map {
            if (it.id == chapterId) {
                it.copy(
                    status = status,
                    lastError = error,
                    retryCount = if (incrementRetry) it.retryCount + 1 else it.retryCount,
                    updatedAt = System.currentTimeMillis()
                )
            } else it
        }
        store.saveChapters(projectId, updated)
        if (_activeProjectId.value == projectId) {
            _chapters.value = updated
        }
    }

    fun resetFailedChaptersToPending(projectId: String) {
        val sourceList = if (_activeProjectId.value == projectId) _chapters.value else store.loadChapters(projectId)
        val updated = sourceList.map {
            if (it.status == UploadStatus.FAILED || it.status == UploadStatus.PAUSED) {
                it.copy(status = UploadStatus.PENDING, lastError = null)
            } else it
        }
        persistChapters(projectId, updated)
    }

    fun saveTaskState(state: UploadTaskState) {
        _taskState.value = state
        store.saveTaskState(state)
    }

    fun addHistory(record: HistoryRecord) {
        val updated = listOf(record) + _history.value
        _history.value = updated
        store.saveHistory(updated)
    }

    fun clearHistory() {
        _history.value = emptyList()
        store.saveHistory(emptyList())
    }

    fun addLog(level: LogLevel, tag: String, message: String, chapterTitle: String? = null) {
        val entry = LogEntry(
            id = UUID.randomUUID().toString(),
            timestamp = System.currentTimeMillis(),
            level = level,
            tag = tag,
            message = message,
            chapterTitle = chapterTitle
        )
        val updated = (_logs.value + entry).takeLast(1000)
        _logs.value = updated
        store.saveLogs(updated)
    }

    fun clearLogs() {
        _logs.value = emptyList()
        store.saveLogs(emptyList())
    }

    fun exportLogsText(): String {
        return buildString {
            appendLine("=== 番茄小说批量上传助手 运行日志 ===")
            appendLine("导出时间：${HashUtils.formatFullDate(System.currentTimeMillis())}")
            appendLine()
            _logs.value.forEach { entry ->
                val ch = entry.chapterTitle?.let { " [$it]" }.orEmpty()
                appendLine("[${HashUtils.formatTimestamp(entry.timestamp)}] [${entry.level.label}] [${entry.tag}]$ch ${entry.message}")
            }
        }
    }

    fun saveExportFile(name: String, content: String) = store.createExportTextFile(name, content)

    fun listBackupFiles() = store.listBackups()

    fun saveRule(rule: ChapterRule) {
        val current = _rules.value.toMutableList()
        val idx = current.indexOfFirst { it.id == rule.id }
        if (idx >= 0) current[idx] = rule else current.add(rule)
        _rules.value = current
        store.saveRules(current)
    }

    fun deleteCustomRule(ruleId: String) {
        val updated = _rules.value.filterNot { it.id == ruleId && !it.isBuiltIn }
        _rules.value = updated
        store.saveRules(updated)
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        store.saveSettings(updated)
    }

    private fun recheckAndSave(projectId: String, items: List<ChapterItem>) {
        val s = _settings.value
        val report = QualityChecker.analyze(
            chapters = items,
            bodyProvider = { store.loadChapterBody(projectId, it) },
            shortThreshold = s.shortChapterThreshold,
            longThreshold = s.longChapterThreshold
        )
        persistChapters(projectId, report.chaptersWithIssues)
        val totalWords = report.chaptersWithIssues.sumOf { it.wordCount.toLong() }
        val updatedProjects = _projects.value.map {
            if (it.id == projectId) {
                it.copy(
                    totalChapters = report.chaptersWithIssues.size,
                    totalWords = totalWords,
                    globalIssues = report.globalIssues,
                    updatedAt = System.currentTimeMillis()
                )
            } else it
        }
        _projects.value = updatedProjects
        store.saveProjects(updatedProjects)
    }

    private fun persistChapters(projectId: String, items: List<ChapterItem>) {
        store.saveChapters(projectId, items)
        if (_activeProjectId.value == projectId) {
            _chapters.value = items
        }
    }

    private fun queryFileName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}

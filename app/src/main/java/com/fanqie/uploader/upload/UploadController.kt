package com.fanqie.uploader.upload

import android.content.Context
import com.fanqie.uploader.data.model.AiDeclarationOption
import com.fanqie.uploader.data.model.ChapterItem
import com.fanqie.uploader.data.model.HistoryRecord
import com.fanqie.uploader.data.model.LogLevel
import com.fanqie.uploader.data.model.TaskState
import com.fanqie.uploader.data.model.UploadMode
import com.fanqie.uploader.data.model.UploadStatus
import com.fanqie.uploader.data.model.UploadTaskConfig
import com.fanqie.uploader.data.model.UploadTaskState
import com.fanqie.uploader.data.repository.NovelRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

sealed class ChapterSubmitResult {
    data class SavedDraft(val remoteId: String? = null) : ChapterSubmitResult()
    data class SkippedAlreadyExists(val reason: String) : ChapterSubmitResult()
    data class NeedUserIntervention(val reason: String) : ChapterSubmitResult()
    data class RetryableError(val reason: String) : ChapterSubmitResult()
    data class FatalError(val reason: String) : ChapterSubmitResult()
}

interface UploadDriver {
    suspend fun submitChapterDraft(
        targetBookName: String,
        title: String,
        body: String,
        aiDeclaration: AiDeclarationOption
    ): ChapterSubmitResult
}

/**
 * Core batch upload state machine.
 * Enforces:
 * 1. Draft-only policy (never triggers public publish).
 * 2. Sequential confirmation: next chapter starts ONLY after previous chapter confirms SAVED_DRAFT.
 * 3. Crash-safe checkpoint persistence after every state change.
 * 4. Pause/Resume/Stop/Retry and user-intervention handoff (captcha/login/AI declaration/unknown dialog).
 */
class UploadController(
    private val context: Context,
    private val repository: NovelRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var workerJob: Job? = null
    private var pauseSignal: CompletableDeferred<Unit>? = null
    private var activeConfig: UploadTaskConfig? = null

    private val _webDriver = MutableStateFlow<UploadDriver?>(null)
    val webDriver: StateFlow<UploadDriver?> = _webDriver.asStateFlow()

    val taskState: StateFlow<UploadTaskState> = repository.taskState

    private val _awaitingAiConfirm = MutableStateFlow<ChapterItem?>(null)
    val awaitingAiConfirm: StateFlow<ChapterItem?> = _awaitingAiConfirm.asStateFlow()
    private var aiDecisionDeferred: CompletableDeferred<AiDeclarationOption?>? = null

    fun attachWebDriver(driver: UploadDriver?) {
        _webDriver.value = driver
    }

    fun submitAiDecision(option: AiDeclarationOption?) {
        aiDecisionDeferred?.complete(option)
        aiDecisionDeferred = null
        _awaitingAiConfirm.value = null
    }

    fun startTask(config: UploadTaskConfig) {
        if (taskState.value.state == TaskState.RUNNING) {
            repository.addLog(LogLevel.WARN, "任务", "已有任务正在运行中，请先暂停或停止")
            return
        }

        // Enforce draft-only invariant
        val safeConfig = config.copy(draftOnly = true)
        activeConfig = safeConfig

        val project = repository.projects.value.find { it.id == safeConfig.projectId }
        if (project == null) {
            repository.addLog(LogLevel.ERROR, "任务", "找不到目标小说项目")
            return
        }

        val allChapters = repository.chapters.value
        val targetChapters = if (safeConfig.chapterIds.isNotEmpty()) {
            allChapters.filter { it.id in safeConfig.chapterIds }
        } else {
            allChapters.filter { it.selected }
        }

        if (targetChapters.isEmpty()) {
            repository.addLog(LogLevel.WARN, "任务", "没有可上传的章节，请先勾选章节")
            return
        }

        val taskId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val initialState = UploadTaskState(
            taskId = taskId,
            projectId = project.id,
            projectTitle = project.title,
            targetBookName = safeConfig.targetBookName,
            mode = safeConfig.mode,
            state = TaskState.RUNNING,
            currentIndex = 0,
            totalCount = targetChapters.size,
            successCount = 0,
            skippedCount = 0,
            failedCount = 0,
            currentChapterId = targetChapters.first().id,
            currentChapterTitle = targetChapters.first().displayTitle(safeConfig.includeChapterNumberInTitle),
            statusMessage = "准备开始批量保存草稿（共 ${targetChapters.size} 章）",
            pauseReason = null,
            startedAt = now,
            updatedAt = now,
            avgDurationPerChapterMs = 6000L,
            pendingChapterIds = targetChapters.map { it.id }
        )
        repository.saveTaskState(initialState)
        repository.addLog(
            LogLevel.INFO,
            "任务",
            "启动批量草稿任务：《${project.title}》→ 目标作品「${safeConfig.targetBookName}」，模式：${safeConfig.mode.label}，共 ${targetChapters.size} 章"
        )

        if (repository.settings.value.showFloatingWindowOnUpload) {
            FloatingControlService.start(context)
        }

        launchLoop(safeConfig, targetChapters)
    }

    fun resumeTask() {
        val current = taskState.value
        if (current.state != TaskState.PAUSED && current.state != TaskState.WAITING_USER) return

        val projectId = current.projectId ?: return
        val pendingIds = current.pendingChapterIds
        if (pendingIds.isEmpty()) {
            repository.addLog(LogLevel.INFO, "任务", "没有待续传的章节")
            return
        }

        val config = activeConfig ?: UploadTaskConfig(
            projectId = projectId,
            targetBookName = current.targetBookName,
            mode = current.mode,
            chapterIds = pendingIds,
            includeChapterNumberInTitle = repository.settings.value.includeChapterNumberInTitle,
            skipAlreadyUploaded = repository.settings.value.skipAlreadyUploaded,
            maxRetryPerChapter = repository.settings.value.maxRetryPerChapter,
            delayBetweenChaptersMs = repository.settings.value.delayBetweenChaptersMs,
            aiDeclaration = repository.settings.value.aiDeclaration
        )
        activeConfig = config

        // If worker coroutine is alive and suspended on pauseSignal, wake it up.
        val signal = pauseSignal
        if (workerJob?.isActive == true && signal != null) {
            repository.saveTaskState(
                current.copy(
                    state = TaskState.RUNNING,
                    pauseReason = null,
                    statusMessage = "已继续批量保存草稿",
                    updatedAt = System.currentTimeMillis()
                )
            )
            repository.addLog(LogLevel.INFO, "任务", "任务已继续")
            pauseSignal = null
            signal.complete(Unit)
            return
        }

        // Otherwise recover from persisted checkpoint (e.g. after app restart).
        repository.selectProject(projectId)
        val pendingChapters = repository.chapters.value.filter { it.id in pendingIds }
        if (pendingChapters.isEmpty()) {
            finishTask(TaskState.COMPLETED, "所有待上传章节已处理完成")
            return
        }

        repository.saveTaskState(
            current.copy(
                state = TaskState.RUNNING,
                pauseReason = null,
                statusMessage = "正在从断点恢复（剩余 ${pendingChapters.size} 章）",
                updatedAt = System.currentTimeMillis()
            )
        )
        repository.addLog(LogLevel.INFO, "断点续传", "从第 ${current.successCount + current.skippedCount + 1} 章继续执行")

        if (repository.settings.value.showFloatingWindowOnUpload) {
            FloatingControlService.start(context)
        }
        launchLoop(config, pendingChapters)
    }

    fun pauseTask(reason: String = "用户手动暂停") {
        val current = taskState.value
        if (current.state != TaskState.RUNNING && current.state != TaskState.WAITING_USER) return
        if (pauseSignal == null) {
            pauseSignal = CompletableDeferred()
        }
        val next = current.copy(
            state = TaskState.PAUSED,
            pauseReason = reason,
            statusMessage = "已暂停：$reason",
            updatedAt = System.currentTimeMillis()
        )
        repository.saveTaskState(next)
        repository.addLog(LogLevel.WARN, "暂停", reason, current.currentChapterTitle)
        FloatingControlService.notifyState(context, next)
    }

    fun stopTask() {
        aiDecisionDeferred?.complete(null)
        aiDecisionDeferred = null
        _awaitingAiConfirm.value = null
        pauseSignal?.cancel()
        pauseSignal = null
        workerJob?.cancel()
        workerJob = null

        val current = taskState.value
        if (current.state == TaskState.IDLE) return

        finishTask(TaskState.STOPPED, "用户停止了任务（已完成 ${current.successCount}/${current.totalCount} 章，可重新选择未上传章节继续）")
        FloatingControlService.stop(context)
    }

    private fun launchLoop(config: UploadTaskConfig, chaptersQueue: List<ChapterItem>) {
        workerJob?.cancel()
        workerJob = scope.launch {
            var remainingIds = chaptersQueue.map { it.id }.toMutableList()
            var avgMs = taskState.value.avgDurationPerChapterMs.coerceAtLeast(3000L)

            for (chapter in chaptersQueue) {
                waitIfPaused()

                val titleToUse = chapter.displayTitle(config.includeChapterNumberInTitle)
                val curState = taskState.value

                // Skip already uploaded chapters if configured
                if (config.skipAlreadyUploaded && chapter.status == UploadStatus.SAVED_DRAFT) {
                    remainingIds.remove(chapter.id)
                    repository.updateChapterStatus(config.projectId, chapter.id, UploadStatus.SKIPPED_DUPLICATE)
                    val updated = curState.copy(
                        skippedCount = curState.skippedCount + 1,
                        currentIndex = curState.currentIndex + 1,
                        pendingChapterIds = remainingIds.toList(),
                        statusMessage = "已跳过本地记录中已保存草稿的章节：$titleToUse",
                        updatedAt = System.currentTimeMillis()
                    )
                    repository.saveTaskState(updated)
                    repository.addLog(LogLevel.INFO, "跳过", "已存在草稿记录，避免重复上传", titleToUse)
                    continue
                }

                // Resolve AI declaration choice
                val aiOption = if (config.aiDeclaration == AiDeclarationOption.ASK_EVERY_TIME) {
                    val waitState = taskState.value.copy(
                        state = TaskState.WAITING_USER,
                        currentChapterId = chapter.id,
                        currentChapterTitle = titleToUse,
                        pauseReason = "请在弹窗中如实选择 AI 创作声明选项",
                        statusMessage = "等待确认 AI 创作声明：$titleToUse",
                        updatedAt = System.currentTimeMillis()
                    )
                    repository.saveTaskState(waitState)
                    FloatingControlService.notifyState(context, waitState)
                    _awaitingAiConfirm.value = chapter
                    val deferred = CompletableDeferred<AiDeclarationOption?>()
                    aiDecisionDeferred = deferred
                    val picked = deferred.await()
                    if (picked == null) {
                        pauseTask("未选择 AI 创作声明选项，任务已暂停")
                        waitIfPaused()
                        AiDeclarationOption.ASK_EVERY_TIME
                    } else {
                        repository.saveTaskState(
                            taskState.value.copy(
                                state = TaskState.RUNNING,
                                pauseReason = null,
                                statusMessage = "正在保存草稿：$titleToUse",
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                        picked
                    }
                } else {
                    config.aiDeclaration
                }

                val body = repository.getChapterBody(config.projectId, chapter.id)
                if (body.isBlank()) {
                    remainingIds.remove(chapter.id)
                    repository.updateChapterStatus(config.projectId, chapter.id, UploadStatus.FAILED, "章节正文为空")
                    val failState = taskState.value.copy(
                        failedCount = taskState.value.failedCount + 1,
                        currentIndex = taskState.value.currentIndex + 1,
                        pendingChapterIds = remainingIds.toList(),
                        statusMessage = "跳过空章节：$titleToUse",
                        updatedAt = System.currentTimeMillis()
                    )
                    repository.saveTaskState(failState)
                    repository.addLog(LogLevel.ERROR, "空章节", "正文为空，无法上传", titleToUse)
                    continue
                }

                val chapterStartMs = System.currentTimeMillis()
                repository.updateChapterStatus(config.projectId, chapter.id, UploadStatus.UPLOADING)
                repository.saveTaskState(
                    taskState.value.copy(
                        currentChapterId = chapter.id,
                        currentChapterTitle = titleToUse,
                        statusMessage = "正在保存草稿：$titleToUse",
                        updatedAt = chapterStartMs
                    )
                )

                val result = executeWithRetry(config, titleToUse, body, aiOption, chapter.id)

                when (result) {
                    is ChapterSubmitResult.SavedDraft -> {
                        val elapsed = (System.currentTimeMillis() - chapterStartMs).coerceAtLeast(1500L)
                        avgMs = ((avgMs * 0.65) + (elapsed * 0.35)).toLong()
                        remainingIds.remove(chapter.id)
                        repository.updateChapterStatus(config.projectId, chapter.id, UploadStatus.SAVED_DRAFT)
                        val next = taskState.value.copy(
                            successCount = taskState.value.successCount + 1,
                            currentIndex = taskState.value.currentIndex + 1,
                            avgDurationPerChapterMs = avgMs,
                            pendingChapterIds = remainingIds.toList(),
                            statusMessage = "已确认保存草稿：$titleToUse",
                            updatedAt = System.currentTimeMillis()
                        )
                        repository.saveTaskState(next)
                        repository.addLog(LogLevel.SUCCESS, "草稿已保存", "确认保存成功", titleToUse)
                        FloatingControlService.notifyState(context, next)
                    }
                    is ChapterSubmitResult.SkippedAlreadyExists -> {
                        remainingIds.remove(chapter.id)
                        repository.updateChapterStatus(config.projectId, chapter.id, UploadStatus.SKIPPED_DUPLICATE, result.reason)
                        val next = taskState.value.copy(
                            skippedCount = taskState.value.skippedCount + 1,
                            currentIndex = taskState.value.currentIndex + 1,
                            pendingChapterIds = remainingIds.toList(),
                            statusMessage = "已跳过重复章节：$titleToUse",
                            updatedAt = System.currentTimeMillis()
                        )
                        repository.saveTaskState(next)
                        repository.addLog(LogLevel.WARN, "跳过", result.reason, titleToUse)
                    }
                    is ChapterSubmitResult.NeedUserIntervention -> {
                        repository.updateChapterStatus(config.projectId, chapter.id, UploadStatus.PAUSED, result.reason)
                        pauseTask(result.reason)
                        FloatingControlService.notifyAlert(context, "需要人工处理", result.reason)
                        waitIfPaused()
                    }
                    is ChapterSubmitResult.RetryableError,
                    is ChapterSubmitResult.FatalError -> {
                        val msg = when (result) {
                            is ChapterSubmitResult.RetryableError -> result.reason
                            is ChapterSubmitResult.FatalError -> result.reason
                            else -> "未知错误"
                        }
                        remainingIds.remove(chapter.id)
                        repository.updateChapterStatus(config.projectId, chapter.id, UploadStatus.FAILED, msg)
                        val next = taskState.value.copy(
                            failedCount = taskState.value.failedCount + 1,
                            currentIndex = taskState.value.currentIndex + 1,
                            pendingChapterIds = remainingIds.toList(),
                            statusMessage = "保存失败：$titleToUse",
                            updatedAt = System.currentTimeMillis()
                        )
                        repository.saveTaskState(next)
                        repository.addLog(LogLevel.ERROR, "失败", msg, titleToUse)
                        FloatingControlService.notifyState(context, next)

                        if (result is ChapterSubmitResult.FatalError) {
                            pauseTask("遇到严重异常，已自动暂停：$msg")
                            waitIfPaused()
                        }
                    }
                }

                if (remainingIds.isNotEmpty()) {
                    delay(config.delayBetweenChaptersMs.coerceAtLeast(1000L))
                }
            }

            finishTask(
                finalState = TaskState.COMPLETED,
                summary = "批量草稿保存结束：成功 ${taskState.value.successCount}，跳过 ${taskState.value.skippedCount}，失败 ${taskState.value.failedCount}"
            )
            FloatingControlService.notifyAlert(
                context,
                "批量上传任务已完成",
                "成功 ${taskState.value.successCount} 章，跳过 ${taskState.value.skippedCount} 章，失败 ${taskState.value.failedCount} 章"
            )
            FloatingControlService.stop(context)
        }
    }

    private suspend fun executeWithRetry(
        config: UploadTaskConfig,
        title: String,
        body: String,
        aiOption: AiDeclarationOption,
        chapterId: String
    ): ChapterSubmitResult {
        val driver = resolveDriver(config.mode)
            ?: return ChapterSubmitResult.NeedUserIntervention(
                if (config.mode == UploadMode.ACCESSIBILITY_APP) {
                    "请先在系统设置中开启「番茄上传助手」无障碍服务"
                } else {
                    "请先在上传任务页打开并登录「番茄作家官方网页」"
                }
            )

        var lastResult: ChapterSubmitResult = ChapterSubmitResult.RetryableError("尚未执行")
        val attempts = config.maxRetryPerChapter.coerceIn(0, 5) + 1
        for (attempt in 1..attempts) {
            waitIfPaused()
            lastResult = driver.submitChapterDraft(
                targetBookName = config.targetBookName,
                title = title,
                body = body,
                aiDeclaration = aiOption
            )
            if (lastResult !is ChapterSubmitResult.RetryableError) {
                return lastResult
            }
            if (attempt < attempts) {
                repository.updateChapterStatus(
                    config.projectId,
                    chapterId,
                    UploadStatus.UPLOADING,
                    "第 $attempt 次失败，准备重试：${lastResult.reason}",
                    incrementRetry = true
                )
                repository.addLog(
                    LogLevel.WARN,
                    "重试",
                    "第 $attempt/$attempts 次尝试失败：${lastResult.reason}，2 秒后重试",
                    title
                )
                delay(2000L)
            }
        }
        return lastResult
    }

    private fun resolveDriver(mode: UploadMode): UploadDriver? {
        return when (mode) {
            UploadMode.WEBVIEW_OFFICIAL -> _webDriver.value
            UploadMode.ACCESSIBILITY_APP -> FanqieAccessibilityService.instance
        }
    }

    private suspend fun waitIfPaused() {
        val signal = pauseSignal
        if (signal != null) {
            signal.await()
        }
    }

    private fun finishTask(finalState: TaskState, summary: String) {
        val cur = taskState.value
        val now = System.currentTimeMillis()
        val updated = cur.copy(
            state = finalState,
            pauseReason = null,
            statusMessage = summary,
            updatedAt = now
        )
        repository.saveTaskState(updated)
        repository.addLog(
            if (finalState == TaskState.COMPLETED) LogLevel.SUCCESS else LogLevel.WARN,
            "任务结束",
            summary
        )
        if (cur.taskId != null && cur.projectId != null) {
            repository.addHistory(
                HistoryRecord(
                    id = UUID.randomUUID().toString(),
                    taskId = cur.taskId,
                    projectId = cur.projectId,
                    projectTitle = cur.projectTitle,
                    targetBookName = cur.targetBookName,
                    mode = cur.mode,
                    totalCount = cur.totalCount,
                    successCount = cur.successCount,
                    skippedCount = cur.skippedCount,
                    failedCount = cur.failedCount,
                    finalState = finalState,
                    startedAt = cur.startedAt,
                    finishedAt = now,
                    summary = summary
                )
            )
        }
    }
}

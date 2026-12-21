package com.fanqie.uploader.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class UploadStatus(val label: String) {
    PENDING("待上传"),
    UPLOADING("上传中"),
    SAVED_DRAFT("已存草稿"),
    SKIPPED_DUPLICATE("已跳过(重复)"),
    FAILED("失败"),
    PAUSED("已暂停")
}

@Serializable
enum class QualityIssueType(val label: String, val isSevere: Boolean) {
    DUPLICATE_CHAPTER("重复章节", true),
    MISSING_NUMBER("章节号缺失", false),
    EMPTY_CONTENT("空章节", true),
    SHORT_CONTENT("字数偏少", false),
    LONG_CONTENT("字数过多", false),
    GARBLED_TEXT("疑似乱码", true),
    DUPLICATE_TITLE("标题重复", false)
}

@Serializable
enum class UploadMode(val label: String) {
    WEBVIEW_OFFICIAL("官方网页辅助"),
    ACCESSIBILITY_APP("作家助手无障碍")
}

@Serializable
enum class AiDeclarationOption(val label: String) {
    ASK_EVERY_TIME("每次弹窗由我确认"),
    CONTAINS_AI("包含 AI 辅助创作"),
    NO_AI("不包含 AI 创作")
}

@Serializable
enum class TaskState(val label: String) {
    IDLE("空闲"),
    RUNNING("运行中"),
    PAUSED("已暂停"),
    WAITING_USER("等待用户处理"),
    COMPLETED("已完成"),
    STOPPED("已停止"),
    ERROR("异常中断")
}

@Serializable
enum class LogLevel(val label: String) {
    INFO("信息"),
    SUCCESS("成功"),
    WARN("警告"),
    ERROR("错误")
}

@Serializable
data class QualityIssue(
    val type: QualityIssueType,
    val message: String,
    val chapterId: String? = null
)

@Serializable
data class ChapterRule(
    val id: String,
    val name: String,
    val pattern: String,
    val enabled: Boolean = true,
    val isBuiltIn: Boolean = false
)

@Serializable
data class ChapterItem(
    val id: String,
    val projectId: String,
    val orderIndex: Int,
    val volumeTitle: String = "",
    val chapterNumber: Int? = null,
    val rawHeader: String = "",
    val title: String,
    val wordCount: Int = 0,
    val charCount: Int = 0,
    val contentHash: String = "",
    val selected: Boolean = true,
    val status: UploadStatus = UploadStatus.PENDING,
    val lastError: String? = null,
    val remoteDraftId: String? = null,
    val retryCount: Int = 0,
    val issues: List<QualityIssue> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun displayTitle(includeNumber: Boolean): String {
        val cleanTitle = title.trim()
        if (!includeNumber || chapterNumber == null) {
            return cleanTitle.ifEmpty { rawHeader.trim() }
        }
        val numPrefix = "第${chapterNumber}章"
        return if (cleanTitle.startsWith(numPrefix) || cleanTitle.matches(Regex("^第[0-9一二三四五六七八九十百千万零〇两]+[章节回卷集].*"))) {
            cleanTitle
        } else {
            if (cleanTitle.isEmpty()) numPrefix else "$numPrefix $cleanTitle"
        }
    }
}

@Serializable
data class NovelProject(
    val id: String,
    val title: String,
    val sourceFileNames: List<String> = emptyList(),
    val detectedEncoding: String = "UTF-8",
    val totalChapters: Int = 0,
    val totalWords: Long = 0,
    val targetBookName: String = "",
    val targetBookId: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val backupPath: String? = null,
    val globalIssues: List<QualityIssue> = emptyList(),
    val customRuleIds: List<String> = emptyList()
)

@Serializable
data class UploadTaskConfig(
    val projectId: String,
    val targetBookName: String,
    val targetBookId: String = "",
    val mode: UploadMode = UploadMode.WEBVIEW_OFFICIAL,
    val chapterIds: List<String> = emptyList(),
    val includeChapterNumberInTitle: Boolean = false,
    val skipAlreadyUploaded: Boolean = true,
    val maxRetryPerChapter: Int = 2,
    val delayBetweenChaptersMs: Long = 2200L,
    val confirmBeforeStart: Boolean = true,
    val draftOnly: Boolean = true,
    val aiDeclaration: AiDeclarationOption = AiDeclarationOption.ASK_EVERY_TIME
)

@Serializable
data class UploadTaskState(
    val taskId: String? = null,
    val projectId: String? = null,
    val projectTitle: String = "",
    val targetBookName: String = "",
    val mode: UploadMode = UploadMode.WEBVIEW_OFFICIAL,
    val state: TaskState = TaskState.IDLE,
    val currentIndex: Int = 0,
    val totalCount: Int = 0,
    val successCount: Int = 0,
    val skippedCount: Int = 0,
    val failedCount: Int = 0,
    val currentChapterId: String? = null,
    val currentChapterTitle: String = "",
    val statusMessage: String = "尚未开始任务",
    val pauseReason: String? = null,
    val startedAt: Long = 0L,
    val updatedAt: Long = 0L,
    val avgDurationPerChapterMs: Long = 6000L,
    val pendingChapterIds: List<String> = emptyList()
) {
    val progress: Float
        get() = if (totalCount <= 0) 0f else ((successCount + skippedCount + failedCount).toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)

    val remainingCount: Int
        get() = (totalCount - successCount - skippedCount - failedCount).coerceAtLeast(0)

    val estimatedRemainingMs: Long
        get() = remainingCount * avgDurationPerChapterMs.coerceAtLeast(2000L)
}

@Serializable
data class HistoryRecord(
    val id: String,
    val taskId: String,
    val projectId: String,
    val projectTitle: String,
    val targetBookName: String,
    val mode: UploadMode,
    val totalCount: Int,
    val successCount: Int,
    val skippedCount: Int,
    val failedCount: Int,
    val finalState: TaskState,
    val startedAt: Long,
    val finishedAt: Long,
    val summary: String = ""
)

@Serializable
data class LogEntry(
    val id: String,
    val timestamp: Long = System.currentTimeMillis(),
    val level: LogLevel = LogLevel.INFO,
    val tag: String = "系统",
    val message: String,
    val chapterTitle: String? = null
)

@Serializable
data class AppSettings(
    val darkMode: DarkModeSetting = DarkModeSetting.SYSTEM,
    val defaultUploadMode: UploadMode = UploadMode.WEBVIEW_OFFICIAL,
    val includeChapterNumberInTitle: Boolean = false,
    val skipAlreadyUploaded: Boolean = true,
    val delayBetweenChaptersMs: Long = 2200L,
    val maxRetryPerChapter: Int = 2,
    val shortChapterThreshold: Int = 500,
    val longChapterThreshold: Int = 15000,
    val aiDeclaration: AiDeclarationOption = AiDeclarationOption.ASK_EVERY_TIME,
    val showFloatingWindowOnUpload: Boolean = true,
    val autoBackupOriginalFile: Boolean = true,
    val writerWebUrl: String = "https://fanqienovel.com/main/writer/"
)

@Serializable
enum class DarkModeSetting(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色模式"),
    DARK("深色模式")
}

@Serializable
data class AccessibilitySelectorsConfig(
    val targetPackage: String = "com.bytedance.writer_assistant_flutter",
    val chapterManageKeywords: List<String> = listOf("章节管理", "管理章节", "目录", "草稿箱"),
    val newChapterKeywords: List<String> = listOf("新建章节", "写新章节", "新增章节", "写一章"),
    val saveDraftKeywords: List<String> = listOf("保存草稿", "存草稿", "保存", "存为草稿"),
    val titleHintKeywords: List<String> = listOf("章节名", "章节标题", "请输入标题", "输入章节名"),
    val bodyHintKeywords: List<String> = listOf("正文", "请输入正文", "开始创作", "输入正文"),
    val publishForbiddenKeywords: List<String> = listOf("发布", "立即发布", "定时发布", "确认发布", "提交审核"),
    val captchaWarningKeywords: List<String> = listOf("验证码", "安全验证", "请完成验证", "拖动滑块"),
    val loginWarningKeywords: List<String> = listOf("登录", "请先登录", "账号已失效", "重新登录"),
    val aiWarningKeywords: List<String> = listOf("AI创作", "AI辅助", "人工智能生成")
)

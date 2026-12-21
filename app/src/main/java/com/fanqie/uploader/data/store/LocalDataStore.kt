package com.fanqie.uploader.data.store

import android.content.Context
import com.fanqie.uploader.data.model.AppSettings
import com.fanqie.uploader.data.model.ChapterItem
import com.fanqie.uploader.data.model.ChapterRule
import com.fanqie.uploader.data.model.HistoryRecord
import com.fanqie.uploader.data.model.LogEntry
import com.fanqie.uploader.data.model.NovelProject
import com.fanqie.uploader.data.model.UploadTaskState
import com.fanqie.uploader.parser.ChapterParser
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Atomic, zero-server local file store.
 * Chapter bodies are sharded as individual UTF-8 files under files/projects/<projectId>/bodies/
 * so million-word novels never bloat JSON metadata or trigger OOM.
 */
class LocalDataStore(context: Context) {
    private val rootDir = File(context.filesDir, "fanqie_store").apply { mkdirs() }
    private val backupsDir = File(context.filesDir, "backups").apply { mkdirs() }
    private val exportsDir = File(context.filesDir, "exports").apply { mkdirs() }
    private val projectsDir = File(rootDir, "projects").apply { mkdirs() }

    private val projectsFile = File(rootDir, "projects.json")
    private val rulesFile = File(rootDir, "rules.json")
    private val settingsFile = File(rootDir, "settings.json")
    private val historyFile = File(rootDir, "history.json")
    private val logsFile = File(rootDir, "logs.json")
    private val taskStateFile = File(rootDir, "task_state.json")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    fun loadProjects(): List<NovelProject> = readJson(projectsFile, emptyList())

    fun saveProjects(projects: List<NovelProject>) {
        writeAtomic(projectsFile, json.encodeToString(projects))
    }

    fun loadChapters(projectId: String): List<ChapterItem> {
        val metaFile = File(projectDir(projectId), "chapters.json")
        return readJson(metaFile, emptyList())
    }

    fun saveChapters(projectId: String, chapters: List<ChapterItem>) {
        val metaFile = File(projectDir(projectId), "chapters.json")
        writeAtomic(metaFile, json.encodeToString(chapters))
    }

    fun saveChapterBody(projectId: String, chapterId: String, body: String) {
        val file = chapterBodyFile(projectId, chapterId)
        writeAtomic(file, body)
    }

    fun loadChapterBody(projectId: String, chapterId: String): String {
        val file = chapterBodyFile(projectId, chapterId)
        return if (file.exists()) file.readText(Charsets.UTF_8) else ""
    }

    fun deleteChapterBody(projectId: String, chapterId: String) {
        val file = chapterBodyFile(projectId, chapterId)
        if (file.exists()) file.delete()
    }

    fun deleteProjectData(projectId: String) {
        val dir = File(projectsDir, projectId)
        if (dir.exists()) dir.deleteRecursively()
    }

    fun backupOriginalBytes(projectId: String, fileName: String, bytes: ByteArray): String {
        val safeName = fileName.replace(Regex("""[^\w.\-\u4e00-\u9fa5]"""), "_")
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.CHINA).format(Date())
        val outDir = File(backupsDir, projectId).apply { mkdirs() }
        val outFile = File(outDir, "${stamp}_$safeName")
        outFile.writeBytes(bytes)
        return outFile.absolutePath
    }

    fun listBackups(): List<File> {
        return backupsDir.walkTopDown()
            .filter { it.isFile }
            .sortedByDescending { it.lastModified() }
            .toList()
    }

    fun createExportTextFile(fileName: String, content: String): File {
        val safeName = fileName.replace(Regex("""[^\w.\-\u4e00-\u9fa5]"""), "_")
        val file = File(exportsDir, safeName)
        writeAtomic(file, content)
        return file
    }

    fun loadRules(): List<ChapterRule> {
        val saved = readJson<List<ChapterRule>>(rulesFile, emptyList())
        return saved.ifEmpty { ChapterParser.defaultRules }
    }

    fun saveRules(rules: List<ChapterRule>) {
        writeAtomic(rulesFile, json.encodeToString(rules))
    }

    fun loadSettings(): AppSettings = readJson(settingsFile, AppSettings())

    fun saveSettings(settings: AppSettings) {
        writeAtomic(settingsFile, json.encodeToString(settings))
    }

    fun loadHistory(): List<HistoryRecord> = readJson(historyFile, emptyList())

    fun saveHistory(history: List<HistoryRecord>) {
        writeAtomic(historyFile, json.encodeToString(history.take(300)))
    }

    fun loadLogs(): List<LogEntry> = readJson(logsFile, emptyList())

    fun saveLogs(logs: List<LogEntry>) {
        writeAtomic(logsFile, json.encodeToString(logs.takeLast(1000)))
    }

    fun loadTaskState(): UploadTaskState = readJson(taskStateFile, UploadTaskState())

    fun saveTaskState(state: UploadTaskState) {
        writeAtomic(taskStateFile, json.encodeToString(state))
    }

    private fun projectDir(projectId: String): File =
        File(projectsDir, projectId).apply { mkdirs() }

    private fun chapterBodyFile(projectId: String, chapterId: String): File {
        val bodiesDir = File(projectDir(projectId), "bodies").apply { mkdirs() }
        return File(bodiesDir, "$chapterId.txt")
    }

    private inline fun <reified T> readJson(file: File, default: T): T {
        if (!file.exists()) return default
        return runCatching {
            val content = file.readText(Charsets.UTF_8)
            if (content.isBlank()) default else json.decodeFromString<T>(content)
        }.getOrDefault(default)
    }

    private fun writeAtomic(target: File, content: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }
}

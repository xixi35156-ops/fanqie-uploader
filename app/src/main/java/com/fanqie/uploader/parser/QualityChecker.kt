package com.fanqie.uploader.parser

import com.fanqie.uploader.data.model.ChapterItem
import com.fanqie.uploader.data.model.QualityIssue
import com.fanqie.uploader.data.model.QualityIssueType
import com.fanqie.uploader.util.EncodingDetector

object QualityChecker {

    data class Report(
        val chaptersWithIssues: List<ChapterItem>,
        val globalIssues: List<QualityIssue>
    )

    fun analyze(
        chapters: List<ChapterItem>,
        bodyProvider: (String) -> String,
        shortThreshold: Int = 500,
        longThreshold: Int = 15000
    ): Report {
        val globalIssues = mutableListOf<QualityIssue>()
        val contentHashOwners = mutableMapOf<String, MutableList<ChapterItem>>()
        val titleOwners = mutableMapOf<String, MutableList<ChapterItem>>()

        val numberedList = chapters.mapNotNull { ch ->
            ch.chapterNumber?.let { num -> num to ch }
        }.sortedBy { it.first }

        // Detect missing chapter numbers in sequence
        val uniqueNumbers = numberedList.map { it.first }.distinct().sorted()
        val missingRanges = mutableListOf<String>()
        for (i in 0 until uniqueNumbers.size - 1) {
            val cur = uniqueNumbers[i]
            val next = uniqueNumbers[i + 1]
            if (next - cur > 1) {
                val gap = if (next - cur == 2) "${cur + 1}" else "${cur + 1}~${next - 1}"
                missingRanges.add(gap)
            }
        }
        if (missingRanges.isNotEmpty()) {
            val sample = missingRanges.take(8).joinToString("、")
            val suffix = if (missingRanges.size > 8) " 等" else ""
            globalIssues.add(
                QualityIssue(
                    type = QualityIssueType.MISSING_NUMBER,
                    message = "检测到疑似缺失章节编号：第 $sample 章$suffix"
                )
            )
        }

        // Group duplicate hashes & titles
        for (chapter in chapters) {
            if (chapter.contentHash.isNotBlank() && chapter.wordCount > 0) {
                contentHashOwners.getOrPut(chapter.contentHash) { mutableListOf() }.add(chapter)
            }
            val normTitle = chapter.title.trim().lowercase()
            if (normTitle.isNotBlank()) {
                titleOwners.getOrPut(normTitle) { mutableListOf() }.add(chapter)
            }
        }

        val duplicateNumbers = numberedList
            .groupBy { it.first }
            .filter { it.value.size > 1 }
            .keys

        if (duplicateNumbers.isNotEmpty()) {
            val sample = duplicateNumbers.sorted().take(8).joinToString("、")
            globalIssues.add(
                QualityIssue(
                    type = QualityIssueType.DUPLICATE_CHAPTER,
                    message = "存在重复的章节编号：第 $sample 章"
                )
            )
        }

        val updatedChapters = chapters.map { chapter ->
            val issues = mutableListOf<QualityIssue>()
            val body = bodyProvider(chapter.id)

            if (body.isBlank() || chapter.wordCount == 0) {
                issues.add(
                    QualityIssue(
                        type = QualityIssueType.EMPTY_CONTENT,
                        message = "正文为空，上传前请检查或跳过",
                        chapterId = chapter.id
                    )
                )
            } else {
                if (chapter.wordCount < shortThreshold) {
                    issues.add(
                        QualityIssue(
                            type = QualityIssueType.SHORT_CONTENT,
                            message = "字数偏少（${chapter.wordCount} 字，阈值 $shortThreshold）",
                            chapterId = chapter.id
                        )
                    )
                }
                if (chapter.wordCount > longThreshold) {
                    issues.add(
                        QualityIssue(
                            type = QualityIssueType.LONG_CONTENT,
                            message = "字数较多（${chapter.wordCount} 字，建议核对是否漏分章）",
                            chapterId = chapter.id
                        )
                    )
                }
                val garbled = EncodingDetector.computeGarbledRatio(body)
                if (garbled >= 0.01) {
                    val pct = "%.1f%%".format(garbled * 100.0)
                    issues.add(
                        QualityIssue(
                            type = QualityIssueType.GARBLED_TEXT,
                            message = "疑似存在乱码字符（异常比例约 $pct）",
                            chapterId = chapter.id
                        )
                    )
                }
            }

            val sameHash = contentHashOwners[chapter.contentHash].orEmpty()
            if (sameHash.size > 1) {
                issues.add(
                    QualityIssue(
                        type = QualityIssueType.DUPLICATE_CHAPTER,
                        message = "与另外 ${sameHash.size - 1} 章正文完全相同",
                        chapterId = chapter.id
                    )
                )
            }

            if (chapter.chapterNumber != null && chapter.chapterNumber in duplicateNumbers) {
                issues.add(
                    QualityIssue(
                        type = QualityIssueType.DUPLICATE_CHAPTER,
                        message = "章节编号「第${chapter.chapterNumber}章」重复出现",
                        chapterId = chapter.id
                    )
                )
            }

            val sameTitle = titleOwners[chapter.title.trim().lowercase()].orEmpty()
            if (sameTitle.size > 1) {
                issues.add(
                    QualityIssue(
                        type = QualityIssueType.DUPLICATE_TITLE,
                        message = "章节标题重复（共 ${sameTitle.size} 次）",
                        chapterId = chapter.id
                    )
                )
            }

            chapter.copy(issues = issues)
        }

        val severeCount = updatedChapters.count { ch -> ch.issues.any { it.type.isSevere } }
        if (severeCount > 0) {
            globalIssues.add(
                QualityIssue(
                    type = QualityIssueType.EMPTY_CONTENT,
                    message = "共有 $severeCount 个章节存在严重问题（空章/重复/疑似乱码），请先核查"
                )
            )
        }

        return Report(
            chaptersWithIssues = updatedChapters,
            globalIssues = globalIssues
        )
    }
}

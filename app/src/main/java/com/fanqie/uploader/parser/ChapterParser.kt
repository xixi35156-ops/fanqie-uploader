package com.fanqie.uploader.parser

import com.fanqie.uploader.data.model.ChapterItem
import com.fanqie.uploader.data.model.ChapterRule
import com.fanqie.uploader.util.ChineseNumberParser
import com.fanqie.uploader.util.HashUtils
import java.util.UUID

data class ParsedChapter(
    val orderIndex: Int,
    val volumeTitle: String,
    val chapterNumber: Int?,
    val rawHeader: String,
    val title: String,
    val body: String
)

object ChapterParser {

    val defaultRules: List<ChapterRule> = listOf(
        ChapterRule(
            id = "builtin_volume",
            name = "分卷标题（第X卷/部/篇）",
            pattern = """^\s*(?:#{1,3}\s*)?(?:第([0-9零〇一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟]+)[卷部篇集])\s*(.*)$""",
            enabled = true,
            isBuiltIn = true
        ),
        ChapterRule(
            id = "builtin_standard",
            name = "标准章回（第一章/第1章/第001章）",
            pattern = """^\s*(?:#{1,4}\s*)?(?:第([0-9零〇一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟]+)[章节回])\s*[:：\-—·、.\s]*\s*(.*)$""",
            enabled = true,
            isBuiltIn = true
        ),
        ChapterRule(
            id = "builtin_special",
            name = "特殊章节（序章/楔子/引子/尾声/终章/番外/后记）",
            pattern = """^\s*(?:#{1,4}\s*)?(序章|序言|楔子|引子|前言|尾声|终章|大结局|后记|感言|作者的话|番外(?:[0-9一二三四五六七八九十百零〇]+)?)\s*[:：\-—·、.\s]*\s*(.*)$""",
            enabled = true,
            isBuiltIn = true
        ),
        ChapterRule(
            id = "builtin_chapter_en",
            name = "英文编号（Chapter 1 / Ch.01）",
            pattern = """^\s*(?:#{1,4}\s*)?(?:Chapter|Ch\.?)\s*(\d+)\s*[:：\-—·.\s]*\s*(.*)$""",
            enabled = true,
            isBuiltIn = true
        ),
        ChapterRule(
            id = "builtin_markdown_h1",
            name = "Markdown 标题（# 标题 / ## 标题）",
            pattern = """^\s*(#{1,2})\s+(.+?)\s*$""",
            enabled = false,
            isBuiltIn = true
        )
    )

    private val volumeRegex = Regex(
        """^\s*(?:#{1,3}\s*)?(第[0-9零〇一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟]+[卷部篇集])(?:\s*[:：\-—·、.\s]\s*(.*))?$"""
    )

    /**
     * Parses a full novel text into chapters while preserving original paragraphs,
     * punctuation, and line breaks inside every chapter body.
     */
    fun parseText(
        rawText: String,
        rules: List<ChapterRule> = defaultRules,
        fallbackTitle: String = "未命名章节",
        markdownMode: Boolean = false
    ): List<ParsedChapter> {
        val normalized = rawText
            .replace("\r\n", "\n")
            .replace("\r", "\n")

        if (normalized.isBlank()) {
            return emptyList()
        }

        val activeRules = compileRules(rules, markdownMode)
        val lines = normalized.split('\n')

        val chapters = mutableListOf<ParsedChapter>()
        var currentVolume = ""
        var currentHeader = ""
        var currentNumber: Int? = null
        var currentTitle = ""
        val bodyLines = mutableListOf<String>()
        var startedChapter = false

        fun flushChapter() {
            val body = trimOuterBlankLines(bodyLines).joinToString("\n")
            if (startedChapter || body.isNotBlank()) {
                val safeTitle = currentTitle.ifBlank {
                    if (currentHeader.isNotBlank()) currentHeader else fallbackTitle
                }
                chapters.add(
                    ParsedChapter(
                        orderIndex = chapters.size,
                        volumeTitle = currentVolume,
                        chapterNumber = currentNumber,
                        rawHeader = currentHeader,
                        title = safeTitle.trim(),
                        body = body
                    )
                )
            }
            bodyLines.clear()
        }

        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) {
                if (startedChapter || bodyLines.isNotEmpty()) {
                    bodyLines.add(line)
                }
                continue
            }

            // Avoid misclassifying very long narrative lines as headers.
            val canBeHeader = trimmed.length <= 80 && !looksLikeDialogueOrSentence(trimmed)

            if (canBeHeader) {
                val volMatch = volumeRegex.find(trimmed)
                if (volMatch != null && activeRules.any { it.rule.id == "builtin_volume" }) {
                    if (startedChapter) {
                        flushChapter()
                        startedChapter = false
                        currentHeader = ""
                        currentNumber = null
                        currentTitle = ""
                    } else if (bodyLines.any { it.isNotBlank() }) {
                        // Preface text before first volume
                        currentTitle = "简介与前言"
                        flushChapter()
                        currentTitle = ""
                    }
                    val volPrefix = volMatch.groupValues.getOrNull(1)?.trim().orEmpty()
                    val volRest = volMatch.groupValues.getOrNull(2)?.trim().orEmpty()
                    currentVolume = if (volRest.isNotEmpty()) "$volPrefix $volRest" else volPrefix
                    continue
                }

                val matchInfo = matchChapterHeader(trimmed, activeRules)
                if (matchInfo != null) {
                    if (startedChapter) {
                        flushChapter()
                    } else if (bodyLines.any { it.isNotBlank() }) {
                        currentHeader = ""
                        currentNumber = null
                        currentTitle = "前言/简介"
                        flushChapter()
                    }
                    startedChapter = true
                    currentHeader = trimmed.replace(Regex("""^#{1,4}\s*"""), "").trim()
                    currentNumber = matchInfo.number
                    currentTitle = matchInfo.title.ifBlank { currentHeader }
                    continue
                }
            }

            bodyLines.add(line)
        }

        flushChapter()

        // If no header matched at all, return whole file as a single chapter
        if (chapters.isEmpty() && normalized.isNotBlank()) {
            return listOf(
                ParsedChapter(
                    orderIndex = 0,
                    volumeTitle = "",
                    chapterNumber = extractNumberFromFilename(fallbackTitle),
                    rawHeader = fallbackTitle,
                    title = cleanFilenameTitle(fallbackTitle),
                    body = trimOuterBlankLines(lines).joinToString("\n")
                )
            )
        }

        return chapters
    }

    /**
     * Parses a single file that represents one chapter (used in multi-file import).
     */
    fun parseSingleChapterFile(
        fileName: String,
        rawText: String,
        rules: List<ChapterRule> = defaultRules,
        orderIndex: Int = 0
    ): ParsedChapter {
        val normalized = rawText.replace("\r\n", "\n").replace("\r", "\n")
        val lines = normalized.split('\n')
        val isMarkdown = fileName.endsWith(".md", ignoreCase = true) ||
            fileName.endsWith(".markdown", ignoreCase = true)

        val activeRules = compileRules(rules, isMarkdown)
        val firstNonEmptyIdx = lines.indexOfFirst { it.isNotBlank() }
        if (firstNonEmptyIdx >= 0) {
            val firstLine = lines[firstNonEmptyIdx].trim()
            if (firstLine.length <= 80) {
                val match = matchChapterHeader(firstLine, activeRules)
                if (match != null) {
                    val rest = trimOuterBlankLines(lines.subList(firstNonEmptyIdx + 1, lines.size))
                        .joinToString("\n")
                    return ParsedChapter(
                        orderIndex = orderIndex,
                        volumeTitle = "",
                        chapterNumber = match.number ?: extractNumberFromFilename(fileName),
                        rawHeader = firstLine.replace(Regex("""^#{1,4}\s*"""), "").trim(),
                        title = match.title.ifBlank { cleanFilenameTitle(fileName) },
                        body = rest
                    )
                }
            }
        }

        val parsedFromName = matchChapterHeader(cleanFilenameTitle(fileName), activeRules)
        return ParsedChapter(
            orderIndex = orderIndex,
            volumeTitle = "",
            chapterNumber = parsedFromName?.number ?: extractNumberFromFilename(fileName),
            rawHeader = cleanFilenameTitle(fileName),
            title = parsedFromName?.title?.ifBlank { cleanFilenameTitle(fileName) }
                ?: cleanFilenameTitle(fileName),
            body = trimOuterBlankLines(lines).joinToString("\n")
        )
    }

    fun toChapterItem(
        projectId: String,
        parsed: ParsedChapter,
        orderIndex: Int = parsed.orderIndex
    ): ChapterItem {
        val normHash = HashUtils.sha256(HashUtils.normalizeForHash(parsed.body))
        val words = HashUtils.countNovelWords(parsed.body)
        return ChapterItem(
            id = UUID.randomUUID().toString(),
            projectId = projectId,
            orderIndex = orderIndex,
            volumeTitle = parsed.volumeTitle,
            chapterNumber = parsed.chapterNumber,
            rawHeader = parsed.rawHeader,
            title = parsed.title,
            wordCount = words,
            charCount = parsed.body.length,
            contentHash = normHash,
            selected = true
        )
    }

    fun extractNumberFromFilename(fileName: String): Int? {
        val base = cleanFilenameTitle(fileName)
        val chMatch = Regex("""第([0-9零〇一二两三四五六七八九十百千万]+)[章节回]""").find(base)
        if (chMatch != null) {
            return ChineseNumberParser.parseToInt(chMatch.groupValues[1])
        }
        val numMatch = Regex("""^(\d{1,5})(?:[\s_\-.]|$)""").find(base)
        return numMatch?.groupValues?.get(1)?.toIntOrNull()
    }

    fun cleanFilenameTitle(fileName: String): String {
        return fileName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .substringBeforeLast('.')
            .trim()
    }

    private data class CompiledRule(
        val rule: ChapterRule,
        val regex: Regex
    )

    private data class HeaderMatch(
        val number: Int?,
        val title: String
    )

    private fun compileRules(rules: List<ChapterRule>, markdownMode: Boolean): List<CompiledRule> {
        return rules
            .filter { it.enabled || (markdownMode && it.id == "builtin_markdown_h1") }
            .mapNotNull { rule ->
                runCatching {
                    CompiledRule(
                        rule = rule,
                        regex = Regex(rule.pattern, setOf(RegexOption.IGNORE_CASE))
                    )
                }.getOrNull()
            }
    }

    private fun matchChapterHeader(line: String, activeRules: List<CompiledRule>): HeaderMatch? {
        for (compiled in activeRules) {
            if (compiled.rule.id == "builtin_volume") continue
            val match = compiled.regex.find(line) ?: continue
            return when (compiled.rule.id) {
                "builtin_standard", "builtin_chapter_en" -> {
                    val numStr = match.groupValues.getOrNull(1)?.trim()
                    val rest = match.groupValues.getOrNull(2)?.trim().orEmpty()
                    val number = ChineseNumberParser.parseToInt(numStr)
                    HeaderMatch(
                        number = number,
                        title = rest.ifBlank { line.replace(Regex("""^#{1,4}\s*"""), "").trim() }
                    )
                }
                "builtin_special" -> {
                    val prefix = match.groupValues.getOrNull(1)?.trim().orEmpty()
                    val rest = match.groupValues.getOrNull(2)?.trim().orEmpty()
                    val fullTitle = if (rest.isNotEmpty()) "$prefix $rest" else prefix
                    HeaderMatch(number = null, title = fullTitle)
                }
                "builtin_markdown_h1" -> {
                    val heading = match.groupValues.getOrNull(2)?.trim().orEmpty()
                    val numMatch = Regex("""第([0-9零〇一二两三四五六七八九十百千万]+)[章节回]\s*[:：\-—·、.\s]*(.*)""").find(heading)
                    if (numMatch != null) {
                        HeaderMatch(
                            number = ChineseNumberParser.parseToInt(numMatch.groupValues[1]),
                            title = numMatch.groupValues[2].trim().ifBlank { heading }
                        )
                    } else {
                        HeaderMatch(number = null, title = heading)
                    }
                }
                else -> {
                    // Custom rule: try group 1 as number or title, group 2 as title
                    val g1 = match.groupValues.getOrNull(1)?.trim().orEmpty()
                    val g2 = match.groupValues.getOrNull(2)?.trim().orEmpty()
                    val parsedNum = ChineseNumberParser.parseToInt(g1)
                    if (parsedNum != null && g2.isNotEmpty()) {
                        HeaderMatch(number = parsedNum, title = g2)
                    } else if (g2.isNotEmpty()) {
                        HeaderMatch(number = null, title = g2)
                    } else if (g1.isNotEmpty()) {
                        HeaderMatch(number = parsedNum, title = g1)
                    } else {
                        HeaderMatch(number = null, title = line)
                    }
                }
            }
        }
        return null
    }

    private fun looksLikeDialogueOrSentence(trimmed: String): Boolean {
        if (trimmed.startsWith("“") || trimmed.startsWith("\"") || trimmed.startsWith("「")) {
            return true
        }
        // Ends with sentence-ending punctuation typical of body prose rather than headings
        val last = trimmed.last()
        return last == '。' || last == '，' || last == '；'
    }

    private fun trimOuterBlankLines(lines: List<String>): List<String> {
        val start = lines.indexOfFirst { it.isNotBlank() }
        if (start < 0) return emptyList()
        val end = lines.indexOfLast { it.isNotBlank() }
        return lines.subList(start, end + 1)
    }
}

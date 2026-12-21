package com.fanqie.uploader

import com.fanqie.uploader.data.model.ChapterRule
import com.fanqie.uploader.parser.ChapterParser
import com.fanqie.uploader.parser.QualityChecker
import com.fanqie.uploader.util.ChineseNumberParser
import com.fanqie.uploader.util.EncodingDetector
import com.fanqie.uploader.util.HashUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class ChapterParserTest {

    @Test
    fun testChineseNumberParsing() {
        assertEquals(1, ChineseNumberParser.parseToInt("一"))
        assertEquals(10, ChineseNumberParser.parseToInt("十"))
        assertEquals(12, ChineseNumberParser.parseToInt("十二"))
        assertEquals(105, ChineseNumberParser.parseToInt("一百零五"))
        assertEquals(1024, ChineseNumberParser.parseToInt("一千零二十四"))
        assertEquals(203, ChineseNumberParser.parseToInt("203"))
        assertEquals(7, ChineseNumberParser.parseToInt("007"))
    }

    @Test
    fun testStandardAndSpecialChaptersAndVolumes() {
        val novel = """
            第一卷 初入云州

            序章 旧信
            清晨的雾气笼罩着老城，石板路上静悄悄的。

            第一章 黎明钟声
            第一段正文内容，保留标点符号：“你好！”
            第二段继续描写细节。

            第002章 遗忘的档案室
            这里是第二章的内容。

            番外一 雾夜独白
            番外内容。

            终章 归途
            故事落幕。
        """.trimIndent()

        val chapters = ChapterParser.parseText(novel)
        assertEquals(5, chapters.size)
        assertEquals("序章 旧信", chapters[0].title)
        assertEquals("第一卷 初入云州", chapters[0].volumeTitle)

        assertEquals(1, chapters[1].chapterNumber)
        assertEquals("黎明钟声", chapters[1].title)
        assertTrue(chapters[1].body.contains("“你好！”"))
        assertTrue(chapters[1].body.contains("\n"))

        assertEquals(2, chapters[2].chapterNumber)
        assertEquals("遗忘的档案室", chapters[2].title)

        assertEquals("番外一 雾夜独白", chapters[3].title)
        assertEquals("终章 归途", chapters[4].title)
    }

    @Test
    fun testCustomRuleParsing() {
        val customRule = ChapterRule(
            id = "custom_bracket",
            name = "方括号编号",
            pattern = """^\s*\[(\d+)\]\s*(.*)$""",
            enabled = true,
            isBuiltIn = false
        )
        val text = """
            [01] 开端
            正文一。

            [02] 转折
            正文二。
        """.trimIndent()
        val parsed = ChapterParser.parseText(text, rules = ChapterParser.defaultRules + customRule)
        assertEquals(2, parsed.size)
        assertEquals(1, parsed[0].chapterNumber)
        assertEquals("开端", parsed[0].title)
        assertEquals(2, parsed[1].chapterNumber)
        assertEquals("转折", parsed[1].title)
    }

    @Test
    fun testEncodingDetectorUtf8AndGbk() {
        val sample = "第一章 编码测试\n这是一段包含中文标点“你好，世界！”的测试正文。"
        val utf8Bytes = sample.toByteArray(Charsets.UTF_8)
        val utf8Res = EncodingDetector.decodeBytes(utf8Bytes)
        assertEquals("UTF-8", utf8Res.encodingName)
        assertEquals(sample, utf8Res.text)

        val gbkCharset = Charset.forName("GBK")
        val gbkBytes = sample.toByteArray(gbkCharset)
        val gbkRes = EncodingDetector.decodeBytes(gbkBytes)
        assertTrue(gbkRes.encodingName.startsWith("GB"))
        assertEquals(sample, gbkRes.text)
    }

    @Test
    fun testQualityCheckerDetectsIssues() {
        val text = """
            第1章 正常章节
            ${"这是一段足够长的正文内容。".repeat(60)}

            第3章 重复内容
            完全相同的测试段落内容。

            第3章 重复内容
            完全相同的测试段落内容。

            第4章 空章节
        """.trimIndent()

        val parsed = ChapterParser.parseText(text)
        val bodyMap = mutableMapOf<String, String>()
        val items = parsed.mapIndexed { idx, p ->
            val item = ChapterParser.toChapterItem("proj1", p, idx)
            bodyMap[item.id] = p.body
            item
        }
        val report = QualityChecker.analyze(
            chapters = items,
            bodyProvider = { bodyMap[it].orEmpty() },
            shortThreshold = 50,
            longThreshold = 15000
        )

        assertTrue(report.globalIssues.any { it.message.contains("缺失") })
        assertTrue(report.globalIssues.any { it.message.contains("重复") })
        assertTrue(report.chaptersWithIssues.last().issues.any { it.type.name == "EMPTY_CONTENT" })
        assertFalse(report.chaptersWithIssues[0].issues.any { it.type.name == "EMPTY_CONTENT" })
    }

    @Test
    fun testDisplayTitleNoDuplicatePrefix() {
        val parsed = ChapterParser.parseText("第005章 风起\n正文内容").first()
        val item = ChapterParser.toChapterItem("p1", parsed, 0)
        assertEquals("风起", item.displayTitle(includeNumber = false))
        assertEquals("第5章 风起", item.displayTitle(includeNumber = true))
        assertNotNull(HashUtils.sha256("test"))
    }
}

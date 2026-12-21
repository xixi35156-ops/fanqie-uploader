package com.fanqie.uploader.util

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.io.StringReader
import java.util.zip.ZipInputStream

object DocxParser {
    fun extractText(inputStream: InputStream): String {
        var documentXml: String? = null
        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && entry.name.equals("word/document.xml", ignoreCase = true)) {
                    documentXml = zis.readBytes().toString(Charsets.UTF_8)
                    break
                }
                entry = zis.nextEntry
            }
        }
        val xml = documentXml ?: throw IllegalArgumentException("不是有效的 DOCX 文件（缺少 word/document.xml）")
        return parseDocumentXml(xml)
    }

    internal fun parseDocumentXml(xml: String): String {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = false
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))

        val sb = StringBuilder()
        var inText = false
        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val name = localName(parser.name)
                    when (name) {
                        "t" -> inText = true
                        "tab" -> sb.append('\t')
                        "br", "cr" -> sb.append('\n')
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText) {
                        sb.append(parser.text)
                    }
                }
                XmlPullParser.END_TAG -> {
                    val name = localName(parser.name)
                    when (name) {
                        "t" -> inText = false
                        "p" -> sb.append('\n')
                    }
                }
            }
            eventType = parser.next()
        }
        return sb.toString()
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .trimEnd('\n')
    }

    private fun localName(raw: String?): String {
        if (raw.isNullOrEmpty()) return ""
        val idx = raw.indexOf(':')
        return if (idx >= 0 && idx + 1 < raw.length) raw.substring(idx + 1) else raw
    }
}

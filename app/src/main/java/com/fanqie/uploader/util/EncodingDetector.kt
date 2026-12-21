package com.fanqie.uploader.util

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

object EncodingDetector {
    data class DecodeResult(
        val text: String,
        val encodingName: String,
        val garbledRatio: Double
    )

    fun decodeBytes(bytes: ByteArray, preferredEncoding: String? = null): DecodeResult {
        if (bytes.isEmpty()) return DecodeResult("", "UTF-8", 0.0)

        // BOM check
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            val text = String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            return DecodeResult(text, "UTF-8 BOM", computeGarbledRatio(text))
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            val text = String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            return DecodeResult(text, "UTF-16LE", computeGarbledRatio(text))
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            val text = String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            return DecodeResult(text, "UTF-16BE", computeGarbledRatio(text))
        }

        if (!preferredEncoding.isNullOrBlank() && preferredEncoding != "AUTO") {
            return runCatching {
                val cs = Charset.forName(preferredEncoding)
                val text = String(bytes, cs)
                DecodeResult(text, cs.name(), computeGarbledRatio(text))
            }.getOrElse {
                decodeAuto(bytes)
            }
        }

        return decodeAuto(bytes)
    }

    private fun decodeAuto(bytes: ByteArray): DecodeResult {
        // 1. Try strict UTF-8
        tryStrictDecode(bytes, Charsets.UTF_8)?.let { text ->
            return DecodeResult(text, "UTF-8", computeGarbledRatio(text))
        }

        // 2. Try GB18030 (superset of GBK & GB2312)
        val candidates = listOf("GB18030", "GBK", "Big5")
        var best: DecodeResult? = null
        for (name in candidates) {
            runCatching {
                val cs = Charset.forName(name)
                val strict = tryStrictDecode(bytes, cs)
                val text = strict ?: String(bytes, cs)
                val ratio = computeGarbledRatio(text)
                val score = if (strict != null) ratio else ratio + 0.05
                val candidate = DecodeResult(text, name, ratio)
                if (best == null || score < best!!.garbledRatio) {
                    best = candidate
                }
            }
        }

        return best ?: DecodeResult(String(bytes, Charsets.UTF_8), "UTF-8", computeGarbledRatio(String(bytes, Charsets.UTF_8)))
    }

    private fun tryStrictDecode(bytes: ByteArray, charset: Charset): String? {
        return try {
            val decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }

    fun computeGarbledRatio(text: String): Double {
        if (text.isEmpty()) return 0.0
        val sample = if (text.length > 20000) text.substring(0, 20000) else text
        var bad = 0
        var meaningful = 0
        for (ch in sample) {
            if (ch.isWhitespace()) continue
            meaningful++
            if (ch == '\uFFFD' || ch == '\u0000' || (ch.code < 0x20 && ch != '\n' && ch != '\r' && ch != '\t')) {
                bad++
            } else if (ch in '\uE000'..'\uF8FF') {
                bad++
            }
        }
        return if (meaningful == 0) 0.0 else bad.toDouble() / meaningful.toDouble()
    }
}

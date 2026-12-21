package com.fanqie.uploader.util

import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object HashUtils {
    fun sha256(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(text.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun normalizeForHash(text: String): String {
        return text
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace(Regex("[ \t\u3000]+"), "")
            .trim()
    }

    fun countNovelWords(text: String): Int {
        if (text.isBlank()) return 0
        var count = 0
        var inAsciiWord = false
        for (ch in text) {
            when {
                ch.code in 0x4E00..0x9FFF || ch.code in 0x3400..0x4DBF -> {
                    count++
                    inAsciiWord = false
                }
                ch.isLetterOrDigit() -> {
                    if (!inAsciiWord) {
                        count++
                        inAsciiWord = true
                    }
                }
                else -> {
                    inAsciiWord = false
                }
            }
        }
        return count
    }

    fun formatTimestamp(ms: Long): String {
        if (ms <= 0L) return "-"
        val fmt = SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA)
        return fmt.format(Date(ms))
    }

    fun formatFullDate(ms: Long): String {
        if (ms <= 0L) return "-"
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
        return fmt.format(Date(ms))
    }

    fun formatDuration(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return when {
            hours > 0 -> "${hours}小时${minutes}分"
            minutes > 0 -> "${minutes}分${seconds}秒"
            else -> "${seconds}秒"
        }
    }
}

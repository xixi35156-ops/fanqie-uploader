package com.fanqie.uploader.util

object ChineseNumberParser {
    private val digitMap = mapOf(
        '零' to 0, '〇' to 0, '一' to 1, '壹' to 1,
        '二' to 2, '两' to 2, '贰' to 2, '三' to 3, '叁' to 3,
        '四' to 4, '肆' to 4, '五' to 5, '伍' to 5,
        '六' to 6, '陆' to 6, '七' to 7, '柒' to 7,
        '八' to 8, '捌' to 8, '九' to 9, '玖' to 9
    )

    private val unitMap = mapOf(
        '十' to 10, '拾' to 10,
        '百' to 100, '佰' to 100,
        '千' to 1000, '仟' to 1000,
        '万' to 10000
    )

    fun parseToInt(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val text = raw.trim()
        text.toIntOrNull()?.let { return it }

        var total = 0
        var section = 0
        var current = 0

        for (ch in text) {
            when {
                digitMap.containsKey(ch) -> {
                    current = digitMap[ch]!!
                }
                ch == '万' -> {
                    section = if (section == 0 && current == 0) 1 else section + current
                    total += section * 10000
                    section = 0
                    current = 0
                }
                unitMap.containsKey(ch) -> {
                    val unit = unitMap[ch]!!
                    if (current == 0) {
                        current = 1
                    }
                    section += current * unit
                    current = 0
                }
                else -> return null
            }
        }
        val result = total + section + current
        return if (result > 0 || text == "零" || text == "〇") result else null
    }
}

package com.aaaa0ggmc.campusledger.importers

/**
 * RFC 4180 分隔符文本：引号内的分隔符与换行属于字段，"" 表示一个字面量引号。
 * 支付宝回单是逗号 CSV，微信文本版是制表符，所以分隔符按样本自动判断。
 */
object CsvParser {
    fun detectDelimiter(text: String): Char {
        val sample = text.lineSequence().take(40).joinToString("\n")
        var comma = 0
        var tab = 0
        var inQuotes = false
        for (ch in sample) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                !inQuotes && ch == ',' -> comma += 1
                !inQuotes && ch == '\t' -> tab += 1
            }
        }
        return if (tab > comma) '\t' else ','
    }

    fun parse(text: String, delimiter: Char = detectDelimiter(text), skipEmptyLines: Boolean = false): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var started = false
        var i = 0
        fun pushField() {
            row.add(field.toString())
            field.setLength(0)
        }
        fun pushRow() {
            pushField()
            if (!skipEmptyLines || row.any { it.trim().isNotEmpty() }) rows.add(row.toList())
            row.clear()
            started = false
        }
        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"')
                        i += 1
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
                i += 1
                continue
            }
            when {
                ch == '"' && field.isEmpty() -> {
                    inQuotes = true
                    started = true
                }
                ch == delimiter -> {
                    pushField()
                    started = true
                }
                ch == '\r' -> {
                    if (i + 1 < text.length && text[i + 1] == '\n') i += 1
                    pushRow()
                }
                ch == '\n' -> pushRow()
                else -> {
                    field.append(ch)
                    started = true
                }
            }
            i += 1
        }
        if (field.isNotEmpty() || row.isNotEmpty() || started) pushRow()
        return rows
    }

    /** 去掉首尾空白与 BOM，全角空格归一成普通空格。 */
    fun cleanCell(value: String?): String {
        if (value == null) return ""
        return value.replace("\uFEFF", "").replace('\u00A0', ' ').replace('\u3000', ' ').trim()
    }

    fun cell(row: List<String>, index: Int?): String? = if (index == null) null else row.getOrNull(index)
}

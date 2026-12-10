package com.aaaa0ggmc.campusledger.importers

import com.aaaa0ggmc.campusledger.core.EntryKind
import com.aaaa0ggmc.campusledger.core.EntrySource
import com.aaaa0ggmc.campusledger.core.ImportedEntry
import com.aaaa0ggmc.campusledger.core.Money
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.ZoneOffset

/** 账单字段归一化、方向、时间、去重键。规则与旧 JS importers/common.js + store.buildDedupeKey 对齐。 */
internal object BillFields {
    private val blanks = setOf("", "/", "-", "--", "—", "无", "null", "NULL", "N/A")
    private val dateTimeRe = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})[ T](\d{1,2}):(\d{1,2})(?::(\d{1,2}))?$""")

    /** 账单时间按 UTC+08:00 挂钟时间转 epochMillis（微信账单页脚写明 UTC+08:00）。 */
    val billOffset: ZoneOffset = ZoneOffset.ofHours(8)

    fun isBlankToken(text: String): Boolean = text.trim() in blanks

    fun blank(value: String?): String? {
        if (value == null) return null
        val text = CsvParser.cleanCell(value)
        return if (text in blanks) null else text
    }

    /**
     * 收/支 → 内部方向。支付宝写「不计收支」，微信写「中性交易」。
     * 不计收支 / 中性交易返回 null，调用方跳过（ImportedEntry 没有中性种类）。
     */
    fun mapKind(value: String?): EntryKind? {
        val text = CsvParser.cleanCell(value)
        if (text.isEmpty()) return null
        if (text.contains("不计") || text.contains("中性") || text.contains("其他") || text.contains("其它")) return null
        if (text.contains("收入") || text.startsWith("+")) return EntryKind.INCOME
        if (text.contains("支出") || text.startsWith("-")) return EntryKind.EXPENSE
        return null
    }

    /** 归一成 epochMillis；无法识别返回 null。斜杠日期先换成连字符。 */
    fun parseEpochMillis(raw: String): Long? {
        val text = CsvParser.cleanCell(raw).replace('/', '-')
        val match = dateTimeRe.matchEntire(text) ?: return null
        val year = match.groupValues[1].toInt()
        val month = match.groupValues[2].toInt()
        val day = match.groupValues[3].toInt()
        val hour = match.groupValues[4].toInt()
        val minute = match.groupValues[5].toInt()
        val second = match.groupValues[6].ifEmpty { "0" }.toInt()
        if (month !in 1..12 || hour > 23 || minute > 59 || second > 59) return null
        val date = runCatching { java.time.LocalDate.of(year, month, day) }.getOrNull() ?: return null
        return LocalDateTime.of(date, java.time.LocalTime.of(hour, minute, second))
            .toInstant(billOffset)
            .toEpochMilli()
    }

    /** 去重键展示用的本地挂钟字符串，与旧 occurred_at 字面量一致。 */
    fun formatStamp(epochMillis: Long): String {
        val dt = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(epochMillis), billOffset)
        fun pad(n: Int) = n.toString().padStart(2, '0')
        return "${dt.year.toString().padStart(4, '0')}-${pad(dt.monthValue)}-${pad(dt.dayOfMonth)} " +
            "${pad(dt.hour)}:${pad(dt.minute)}:${pad(dt.second)}"
    }

    /**
     * 有官方单号用单号，否则按 时间+金额+对方（及旧指纹里的其余字段）做 SHA-256 前 32 hex。
     * 前缀沿用旧键：`alipay:order:` / `wechat:hash:`，保证同一份账单重复导入键稳定且与旧库一致。
     */
    fun dedupKey(
        sourceId: String,
        orderNo: String?,
        epochMillis: Long,
        direction: String,
        amountMinor: Long,
        currency: String,
        counterparty: String?,
        item: String?,
        method: String?,
    ): String {
        val order = blank(orderNo)
        if (order != null) return "$sourceId:order:$order"
        val material = listOf(
            sourceId,
            formatStamp(epochMillis),
            direction,
            amountMinor.toString(),
            currency,
            blank(counterparty) ?: "",
            blank(item) ?: "",
            blank(method) ?: "",
        ).joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256").digest(material.toByteArray(StandardCharsets.UTF_8))
        return "$sourceId:hash:" + digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun directionName(kind: EntryKind): String = when (kind) {
        EntryKind.INCOME -> "income"
        EntryKind.EXPENSE -> "expense"
        EntryKind.TRANSFER -> "neutral"
    }

    fun toImported(
        source: EntrySource,
        sourceId: String,
        kind: EntryKind,
        amount: Money,
        merchant: String,
        note: String,
        epochMillis: Long,
        categoryHint: String?,
        orderNo: String?,
        item: String?,
        method: String?,
    ): ImportedEntry = ImportedEntry(
        kind = kind,
        amount = amount,
        merchant = merchant,
        note = note,
        epochMillis = epochMillis,
        categoryHint = categoryHint,
        dedupKey = dedupKey(
            sourceId = sourceId,
            orderNo = orderNo,
            epochMillis = epochMillis,
            direction = directionName(kind),
            amountMinor = amount.minor,
            currency = amount.currency,
            counterparty = merchant,
            item = item,
            method = method,
        ),
        source = source,
    )

    /** UTF-8（含 BOM）优先，非法则 GBK。对应旧 decodeBuffer 的常用路径。 */
    fun decodeText(buffer: ByteArray): String {
        if (buffer.size >= 3 &&
            buffer[0] == 0xEF.toByte() && buffer[1] == 0xBB.toByte() && buffer[2] == 0xBF.toByte()
        ) {
            return String(buffer, 3, buffer.size - 3, StandardCharsets.UTF_8)
        }
        val utf8 = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val utf8Text = runCatching { utf8.decode(java.nio.ByteBuffer.wrap(buffer)).toString() }.getOrNull()
        if (utf8Text != null) return utf8Text
        val gbk = Charset.forName("GBK").newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return runCatching { gbk.decode(java.nio.ByteBuffer.wrap(buffer)).toString() }
            .getOrElse { String(buffer, Charset.forName("GBK")) }
    }
}

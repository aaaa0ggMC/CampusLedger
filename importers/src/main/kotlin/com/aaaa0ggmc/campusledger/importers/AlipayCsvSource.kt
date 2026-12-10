package com.aaaa0ggmc.campusledger.importers

import com.aaaa0ggmc.campusledger.core.EntrySource
import com.aaaa0ggmc.campusledger.core.ImportSource
import com.aaaa0ggmc.campusledger.core.ImportedEntry
import com.aaaa0ggmc.campusledger.core.Money

/**
 * 支付宝电子客户回单 CSV。前面二十来行是导出信息，表头按列名而不是位置取，
 * 避免支付宝调整列顺序时静默串列。编码自动识别 UTF-8 / GBK。
 * 「不计收支」跳过（没有对应的 EntryKind）。
 */
class AlipayCsvSource : ImportSource {
    override val id: String = "alipay"
    override val source: EntrySource = EntrySource.ALIPAY

    override suspend fun load(input: ByteArray?): Result<List<ImportedEntry>> = runCatching {
        if (input == null) error("支付宝导入需要 CSV 字节")
        parse(BillFields.decodeText(input)).getOrThrow()
    }

    fun parse(text: String): Result<List<ImportedEntry>> = runCatching {
        val rows = CsvParser.parse(text, skipEmptyLines = true)
        val headerIndex = rows.indexOfFirst { row ->
            row.any { CsvParser.cleanCell(it) == "交易时间" } &&
                row.any { Regex("""收\s*/\s*支""").containsMatchIn(CsvParser.cleanCell(it)) }
        }
        if (headerIndex < 0) error("在文件里找不到「交易时间 / 收/支」表头，可能不是支付宝回单")
        val mapping = columnMap(rows[headerIndex])
        if (mapping.amount == null || mapping.direction == null || mapping.occurredAt == null) {
            error("表头缺少必要列（交易时间 / 收/支 / 金额）")
        }
        val entries = mutableListOf<ImportedEntry>()
        for (row in rows.drop(headerIndex + 1)) {
            val occurred = CsvParser.cleanCell(CsvParser.cell(row, mapping.occurredAt))
            if (!timeShape.containsMatchIn(occurred)) continue
            val kind = BillFields.mapKind(CsvParser.cell(row, mapping.direction)) ?: continue
            val minor = MoneyParse.amountMinor(CsvParser.cell(row, mapping.amount)) ?: continue
            val epoch = BillFields.parseEpochMillis(occurred) ?: continue
            val merchant = BillFields.blank(CsvParser.cell(row, mapping.counterparty)) ?: ""
            val item = BillFields.blank(CsvParser.cell(row, mapping.item))
            val noteRaw = BillFields.blank(CsvParser.cell(row, mapping.note))
            val note = listOfNotNull(item, noteRaw).joinToString(" ").ifEmpty { item ?: noteRaw ?: "" }
            val method = BillFields.blank(CsvParser.cell(row, mapping.method))
            val orderNo = BillFields.blank(CsvParser.cell(row, mapping.orderNo))
            val category = BillFields.blank(CsvParser.cell(row, mapping.category))
            entries.add(
                BillFields.toImported(
                    source = source,
                    sourceId = id,
                    kind = kind,
                    amount = Money(minor, MoneyParse.DEFAULT_CURRENCY),
                    merchant = merchant,
                    note = note,
                    epochMillis = epoch,
                    categoryHint = category,
                    orderNo = orderNo,
                    item = item,
                    method = method,
                ),
            )
        }
        entries
    }

    private class Cols(
        val occurredAt: Int?,
        val category: Int?,
        val counterparty: Int?,
        val item: Int?,
        val direction: Int?,
        val amount: Int?,
        val method: Int?,
        val orderNo: Int?,
        val note: Int?,
    )

    private fun columnMap(header: List<String>): Cols {
        val index = linkedMapOf<String, Int>()
        header.forEachIndexed { position, name ->
            val key = CsvParser.cleanCell(name)
            if (key.isNotEmpty() && key !in index) index[key] = position
        }
        fun find(aliases: List<String>) = aliases.firstNotNullOfOrNull { index[it] }
        return Cols(
            occurredAt = find(listOf("交易时间", "交易创建时间")),
            category = find(listOf("交易分类", "交易类型")),
            counterparty = find(listOf("交易对方", "对方", "交易对象")),
            item = find(listOf("商品说明", "商品名称")),
            direction = find(listOf("收/支", "收支")),
            amount = find(listOf("金额", "金额（元）", "金额(元)")),
            method = find(listOf("收/付款方式", "付款方式")),
            orderNo = find(listOf("交易订单号", "交易单号")),
            note = find(listOf("备注")),
        )
    }

    private companion object {
        val timeShape = Regex("""^\d{4}-\d{1,2}-\d{1,2}[ T]\d{1,2}:\d{1,2}""")
    }
}

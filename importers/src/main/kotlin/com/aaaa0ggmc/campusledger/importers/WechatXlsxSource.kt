package com.aaaa0ggmc.campusledger.importers

import com.aaaa0ggmc.campusledger.core.EntrySource
import com.aaaa0ggmc.campusledger.core.ImportSource
import com.aaaa0ggmc.campusledger.core.ImportedEntry
import com.aaaa0ggmc.campusledger.core.Money

/**
 * 微信支付账单 xlsx：前言行 + 分隔线 + 表头 + 明细。
 * 有的版本把整行塞进一个单元格、内部用 Tab 分隔，两条路径都认。
 * 纯数字时间按 Excel 日期序列号换算。「中性交易」跳过。
 */
class WechatXlsxSource : ImportSource {
    override val id: String = "wechat"
    override val source: EntrySource = EntrySource.WECHAT

    override suspend fun load(input: ByteArray?): Result<List<ImportedEntry>> = runCatching {
        if (input == null) error("微信导入需要 xlsx 字节")
        val rows = if (Xlsx.isXlsx(input)) {
            val book = Xlsx.read(input)
            book.sheets.firstOrNull()?.rows ?: error("xlsx 里没有可读的工作表")
        } else {
            CsvParser.parse(BillFields.decodeText(input), skipEmptyLines = true)
        }
        parseRows(rows).getOrThrow()
    }

    fun parseRows(rawRows: List<List<String>>): Result<List<ImportedEntry>> = runCatching {
        val rows = rawRows.map(::splitLooseRow)
        val headerIndex = rows.indexOfFirst { row ->
            row.any { it == "交易时间" } && row.any { Regex("""^收\s*/\s*支$""").matches(it) }
        }
        if (headerIndex < 0) error("在工作表里找不到「交易时间 / 收/支」表头，可能不是微信账单 xlsx")
        val mapping = columnMap(rows[headerIndex])
        if (mapping.amount == null || mapping.direction == null || mapping.occurredAt == null) {
            error("表头缺少必要列（交易时间 / 收/支 / 金额）")
        }
        val entries = mutableListOf<ImportedEntry>()
        for (row in rows.drop(headerIndex + 1)) {
            val rawTime = CsvParser.cleanCell(CsvParser.cell(row, mapping.occurredAt))
            if (rawTime.isEmpty()) continue
            val occurred = if (excelSerial.matches(rawTime)) Xlsx.excelSerialToDateTime(rawTime) ?: rawTime else rawTime
            val normalized = occurred.replace('/', '-')
            if (!timeShape.containsMatchIn(normalized)) continue
            val kind = BillFields.mapKind(CsvParser.cell(row, mapping.direction)) ?: continue
            val minor = MoneyParse.amountMinor(CsvParser.cell(row, mapping.amount)) ?: continue
            val epoch = BillFields.parseEpochMillis(normalized) ?: continue
            val merchant = BillFields.blank(CsvParser.cell(row, mapping.counterparty)) ?: ""
            val item = BillFields.blank(CsvParser.cell(row, mapping.item))
            val noteRaw = BillFields.blank(CsvParser.cell(row, mapping.note))
            val note = listOfNotNull(item, noteRaw).distinct().joinToString(" ").ifEmpty { "" }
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

    private fun splitLooseRow(row: List<String>): List<String> {
        val filled = row.filter { CsvParser.cleanCell(it).isNotEmpty() }
        if (filled.size == 1 && filled[0].contains('\t')) {
            return filled[0].split('\t').map { CsvParser.cleanCell(it) }
        }
        return row.map { CsvParser.cleanCell(it) }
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
            occurredAt = find(listOf("交易时间", "时间")),
            category = find(listOf("交易类型", "交易分类")),
            counterparty = find(listOf("交易对方", "对方")),
            item = find(listOf("商品", "商品说明")),
            direction = find(listOf("收/支", "收支")),
            amount = find(listOf("金额(元)", "金额（元）", "金额")),
            method = find(listOf("支付方式", "收/付款方式")),
            orderNo = find(listOf("交易单号", "交易订单号")),
            note = find(listOf("备注")),
        )
    }

    private companion object {
        val timeShape = Regex("""^\d{4}-\d{1,2}-\d{1,2}[ T]\d{1,2}:\d{1,2}""")
        val excelSerial = Regex("""^\d+(\.\d+)?$""")
    }
}

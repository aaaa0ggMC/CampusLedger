package com.aaaa0ggmc.campusledger.importers

import com.aaaa0ggmc.campusledger.core.EntryKind
import com.aaaa0ggmc.campusledger.core.EntrySource
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.nio.charset.Charset

class ImportersTest {
    private fun resource(name: String): ByteArray =
        checkNotNull(javaClass.classLoader.getResourceAsStream(name)) { "缺少测试资源 $name" }.use { it.readBytes() }

    @Test fun moneyYuanSymbolToMinorWithoutFloat() {
        check(MoneyParse.parse("¥12.50")!!.minor == 1250L)
        check(MoneyParse.parse("¥12.50")!!.currency == "CNY")
        check(MoneyParse.parse("￥17.70")!!.minor == 1770L)
        check(MoneyParse.amountMinor("￥1,234.56") == 123456L)
        check(MoneyParse.parse("０.０１")!!.minor == 1L)
        check(MoneyParse.minorFromDecimal("1.005") == 101L)
        check(MoneyParse.amountMinor("50.00") == 5000L)
        check(MoneyParse.amountMinor("/") == 0L)
        check(MoneyParse.amountMinor("五十元") == null)
        check(MoneyParse.detectCurrency("¥12.50") == "CNY")
        check(MoneyParse.detectCurrency("$12.50") == "USD")
    }

    @Test fun csvQuotedCommaAndNewline() {
        val rows = CsvParser.parse("a,\"b,c\",\"line1\nline2\",\"say \"\"hi\"\"\"\n")
        check(rows[0] == listOf("a", "b,c", "line1\nline2", "say \"hi\""))
        check(CsvParser.detectDelimiter("a\tb\na\tb") == '\t')
    }

    @Test fun gbkAndUtf8AlipaySkipNeutralAndStableDedup() = runBlocking<Unit> {
        val utf8 = AlipayCsvSource().load(resource("alipay-utf8.csv")).getOrThrow()
        val gbk = AlipayCsvSource().load(resource("alipay-gbk.csv")).getOrThrow()
        check(utf8.size == 4) { "5 笔里 1 笔不计收支应跳过，实际 ${utf8.size}" }
        check(utf8.map { it.dedupKey } == gbk.map { it.dedupKey })
        check(utf8.map { it.merchant } == gbk.map { it.merchant })

        val first = utf8[0]
        check(first.kind == EntryKind.EXPENSE)
        check(first.source == EntrySource.ALIPAY)
        check(first.amount.minor == 5000L)
        check(first.amount.currency == "CNY")
        check(first.merchant == "杭州深度求索")
        check(first.categoryHint == "商业服务")
        check(first.dedupKey == "alipay:order:2026091623001400000000000001")
        check(first.note.contains("DeepSeek"))
        check(utf8[3].kind == EntryKind.INCOME)
        check(utf8[3].amount.minor == 20000L)
        check(utf8.none { it.merchant == "支付宝" && it.amount.minor == 100000L })

        val again = AlipayCsvSource().load(resource("alipay-utf8.csv")).getOrThrow()
        check(utf8.map { it.dedupKey } == again.map { it.dedupKey })
    }

    @Test fun wechatXlsxSharedStringsAndDedup() = runBlocking<Unit> {
        val entries = WechatXlsxSource().load(resource("wechat.xlsx")).getOrThrow()
        check(entries.size == 4) { "5 笔里 1 笔中性交易应跳过，实际 ${entries.size}" }
        val first = entries[0]
        check(first.source == EntrySource.WECHAT)
        check(first.kind == EntryKind.EXPENSE)
        check(first.amount.minor == 1770L)
        check(first.amount.currency == "CNY")
        check(first.merchant == "7ELEVEN北京")
        check(first.categoryHint == "商户消费")
        check(first.note.contains("7-ELEVEn"))
        check(first.dedupKey == "wechat:order:4200003141202609140000000005")
        check(entries[1].kind == EntryKind.INCOME)
        check(entries[1].merchant == "王五")
        check(entries[1].note.contains("还款"))
        check(entries.none { it.amount.minor == 50000L && it.categoryHint == "零钱提现" })

        val again = WechatXlsxSource().load(resource("wechat.xlsx")).getOrThrow()
        check(entries.map { it.dedupKey } == again.map { it.dedupKey })
    }

    @Test fun hashDedupUsesTimeAmountCounterpartyAndIsStable() {
        val a = BillFields.dedupKey("alipay", null, 1_757_995_200_000L, "expense", 1250L, "CNY", "食堂", "午饭", "余额")
        val b = BillFields.dedupKey("alipay", null, 1_757_995_200_000L, "expense", 1250L, "CNY", "食堂", "午饭", "余额")
        val otherParty = BillFields.dedupKey("alipay", null, 1_757_995_200_000L, "expense", 1250L, "CNY", "超市", "午饭", "余额")
        val otherAmount = BillFields.dedupKey("alipay", null, 1_757_995_200_000L, "expense", 1300L, "CNY", "食堂", "午饭", "余额")
        check(a == b)
        check(a.startsWith("alipay:hash:"))
        check(a.removePrefix("alipay:hash:").length == 32)
        check(a != otherParty)
        check(a != otherAmount)
        check(BillFields.dedupKey("alipay", "20260916001", 0L, "expense", 1L, "CNY", "x", null, null) == "alipay:order:20260916001")
        check(
            BillFields.dedupKey("alipay", "/", 0L, "expense", 1L, "CNY", "x", null, null).let {
                BillFields.dedupKey("alipay", "20260916001", 0L, "expense", 1L, "CNY", "ignored", null, null)
            } == "alipay:order:20260916001",
        )
    }

    @Test fun xlsxEntitiesSharedStringsAndExcelSerial() {
        val shared = Xlsx.parseSharedStrings("<sst><si><t>甲</t></si><si><r><t>乙</t></r><r><t>丙</t></r></si></sst>")
        check(shared == listOf("甲", "乙丙"))
        val rows = Xlsx.parseSheetRows(
            """<sheetData><row r="1"><c r="A1" t="s"><v>0</v></c><c r="C1"><v>17.7</v></c><c r="D1" t="inlineStr"><is><t>王五 &amp; &lt;朋友&gt;</t></is></c></row></sheetData>""",
            shared,
        )
        check(rows[0][0] == "甲")
        check(rows[0][1] == "")
        check(rows[0][2] == "17.7")
        check(rows[0][3] == "王五 & <朋友>")
        check(Xlsx.excelSerialToDateTime("45000") == "2023-03-15 00:00:00")
        check(Xlsx.excelSerialToDateTime("45000.5") == "2023-03-15 12:00:00")
        check(Xlsx.excelSerialToDateTime("x") == null)
        var failed = false
        try {
            Xlsx.read("不是 zip".toByteArray())
        } catch (_: XlsxError) {
            failed = true
        }
        check(failed) { "非 zip 应抛 XlsxError" }
    }

    @Test fun wechatLooseRowAndSerialTime() = runBlocking<Unit> {
        val header = "交易时间\t交易类型\t交易对方\t商品\t收/支\t金额(元)\t支付方式\t当前状态\t交易单号\t商户单号\t备注"
        val line = "2026-09-02 08:00:00\t商户消费\t包子铺\t包子\t支出\t¥5.00\t零钱\t支付成功\t111\t222\t/"
        val loose = WechatXlsxSource().parseRows(
            listOf(listOf("微信支付账单明细"), listOf(header), listOf(line)),
        ).getOrThrow()
        check(loose.size == 1)
        check(loose[0].merchant == "包子铺")
        check(loose[0].amount.minor == 500L)
        check(loose[0].dedupKey == "wechat:order:111")

        val serial = WechatXlsxSource().parseRows(
            listOf(
                listOf("交易时间", "交易类型", "交易对方", "商品", "收/支", "金额(元)", "支付方式", "当前状态", "交易单号", "商户单号", "备注"),
                listOf("45000", "商户消费", "某店", "商品", "支出", "¥9.90", "零钱", "支付成功", "999", "888", "/"),
            ),
        ).getOrThrow()
        check(serial[0].amount.minor == 990L)
        check(serial[0].merchant == "某店")
        check(serial[0].epochMillis == BillFields.parseEpochMillis("2023-03-15 00:00:00"))
    }

    @Test fun gbkRoundTripOfFixtureBytes() {
        val gbk = resource("alipay-gbk.csv")
        val text = BillFields.decodeText(gbk)
        check(text.contains("支付宝"))
        check(text.contains("杭州深度求索"))
        val reencoded = text.toByteArray(Charset.forName("GBK"))
        check(text == BillFields.decodeText(reencoded))
    }
}


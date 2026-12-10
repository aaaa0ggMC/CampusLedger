package com.aaaa0ggmc.campusledger.importers.hust

import com.aaaa0ggmc.campusledger.core.EntryKind
import com.aaaa0ggmc.campusledger.core.EntrySource
import com.aaaa0ggmc.campusledger.core.ImportedEntry
import com.aaaa0ggmc.campusledger.core.Money
import java.net.URLEncoder
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class HustTransaction(
    val account: String,
    val tranName: String,
    val mercAcc: String,
    val mercName: String,
    val signTranAmtMinor: Long,
    val occTime: String,
    val remark: String,
)

data class HustTransactionPage(
    val records: List<HustTransaction>,
    val total: Int,
    val nextPage: Int?,
)

/**
 * HUST 一卡通流水拉取客户端（纯 JVM，无外部 JSON 依赖，零 Android 依赖）。
 */
class HustEcardClient(private val cas: HustCasClient) {
    private val session get() = cas.session
    var cachedAccount: String? = null

    fun fetchAccount(): String {
        cachedAccount?.let { return it }
        val resp = requestWithAutoRenew("${HustCasClient.ECARD_BASE}/QueryController/Queryurl.html")
        val match = Regex("""id\s*=\s*["']account["'][^>]*value\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(resp.bodyText)
            ?: error("未能从 Queryurl.html 解析出一卡通账号")
        return match.groupValues[1].also { cachedAccount = it }
    }

    /** 拉取最近 [monthCount] 个月的所有一卡通流水（含当月），转换为统一的 ImportedEntry。 */
    fun fetchRecentMonths(
        monthCount: Int = 3,
        accountOverride: String? = null,
        zone: ZoneId = ZoneId.of("Asia/Shanghai"),
    ): Result<List<ImportedEntry>> = runCatching {
        val acc = accountOverride?.takeIf { it.isNotBlank() } ?: fetchAccount()
        val today = LocalDate.now(zone)
        val out = ArrayList<ImportedEntry>()
        val seenKeys = HashSet<String>()

        for (i in 0 until monthCount.coerceIn(1, 36)) {
            val d = today.minusMonths(i.toLong()).withDayOfMonth(1)
            val dateStatus = "%04d-%02d-01".format(d.year, d.monthValue)
            var page = 1
            var guard = 0
            while (guard++ < 50) {
                val url = transactionUrl(acc, page, dateStatus)
                val resp = requestWithAutoRenew(
                    url,
                    headers = mapOf(
                        "Referer" to "${HustCasClient.ECARD_BASE}/QueryController/Queryurl.html",
                        "X-Requested-With" to "XMLHttpRequest",
                    ),
                )
                val parsed = parseTransactionPage(resp.bodyText)
                for (tx in parsed.records) {
                    val entry = toImportedEntry(tx, zone) ?: continue
                    if (seenKeys.add(entry.dedupKey)) out += entry
                }
                val next = parsed.nextPage ?: break
                if (next <= page) break
                page = next
            }
        }
        out.sortedByDescending { it.epochMillis }
    }

    private fun requestWithAutoRenew(url: String, headers: Map<String, String> = emptyMap()): HttpReply {
        var resp = session.get(url, headers = headers)
        if (!HustCasClient.isCasLoginRedirect(resp)) return resp
        cas.tryRenewEcard() ?: error("SESSION_EXPIRED: HUST 登录态已过期，请重新登录")
        resp = session.get(url, headers = headers)
        if (HustCasClient.isCasLoginRedirect(resp)) {
            error("SESSION_EXPIRED: 自动续期后仍需重新登录")
        }
        return resp
    }

    companion object {
        private val OCC_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")

        fun transactionUrl(account: String, page: Int, dateStatus: String): String {
            val now = System.currentTimeMillis()
            val q = listOf(
                "jsoncallback" to "jQuery_$now",
                "account" to account,
                "curpage" to page.toString(),
                "dateStatus" to dateStatus,
                "typeStatus" to "1",
                "_" to now.toString(),
            ).joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }
            return "${HustCasClient.ECARD_BASE}/QueryController/select.html?$q"
        }

        internal fun unwrapJsonp(body: String): String {
            val text = body.trim()
            val start = text.indexOf('(')
            val end = text.lastIndexOf(')')
            return if (start >= 0 && end > start && !text.startsWith("{")) {
                text.substring(start + 1, end)
            } else {
                text
            }
        }

        /** 纯手写轻量解析 ecard 的 JSONP 响应，避免 :importers 引入第三方 JSON 依赖。 */
        fun parseTransactionPage(body: String): HustTransactionPage {
            val json = unwrapJsonp(body)
            val retcode = jsonString(json, "retcode")
            if (retcode != "0") {
                val errmsg = jsonString(json, "errmsg") ?: retcode ?: "未知错误"
                // 无记录时部分接口返回非 0 但提示无数据，视为空页
                if ("无" in errmsg || "空" in errmsg || "没有" in errmsg) {
                    return HustTransactionPage(emptyList(), 0, null)
                }
                error("查询一卡通流水失败: $errmsg")
            }
            val totalCount = jsonString(json, "rowcount")?.toIntOrNull() ?: 0
            val nextRaw = jsonString(json, "nextpage")?.toIntOrNull()
            val nextPage = if (nextRaw != null && nextRaw > 0) nextRaw else null

            val records = extractTotalObjects(json).mapNotNull { obj ->
                val signAmt = jsonString(obj, "sign_tranamt")?.toLongOrNull()
                    ?: jsonString(obj, "tranamt")?.toLongOrNull()?.let { -kotlin.math.abs(it) }
                    ?: return@mapNotNull null
                HustTransaction(
                    account = jsonString(obj, "account").orEmpty(),
                    tranName = jsonString(obj, "tranname").orEmpty(),
                    mercAcc = jsonString(obj, "mercacc").orEmpty(),
                    mercName = jsonString(obj, "mercname").orEmpty(),
                    signTranAmtMinor = signAmt,
                    occTime = jsonString(obj, "occtime").orEmpty(),
                    remark = jsonString(obj, "remark").orEmpty(),
                )
            }
            return HustTransactionPage(records, totalCount, nextPage)
        }

        fun toImportedEntry(tx: HustTransaction, zone: ZoneId = ZoneId.of("Asia/Shanghai")): ImportedEntry? {
            if (tx.signTranAmtMinor == 0L) return null
            val kind = if (tx.signTranAmtMinor < 0L) EntryKind.EXPENSE else EntryKind.INCOME
            val minor = kotlin.math.abs(tx.signTranAmtMinor)
            val epochMillis = parseOccTime(tx.occTime, zone) ?: return null
            val dedupRaw = "hust|${tx.account}|${tx.occTime}|${tx.signTranAmtMinor}|${tx.mercAcc}|${tx.mercName}|${tx.tranName}"
            val dedupKey = "hust:" + sha256Hex(dedupRaw).take(32)
            return ImportedEntry(
                kind = kind,
                amount = Money(minor, "CNY"),
                merchant = tx.mercName.ifBlank { tx.tranName.ifBlank { "校园卡" } },
                note = listOf(tx.tranName, tx.remark).filter { it.isNotBlank() }.distinct().joinToString(" · "),
                epochMillis = epochMillis,
                categoryHint = guessCategoryHint(tx.mercName, tx.tranName),
                dedupKey = dedupKey,
                source = EntrySource.HUST,
            )
        }

        internal fun parseOccTime(occTime: String, zone: ZoneId): Long? {
            val digits = occTime.filter { it.isDigit() }
            if (digits.length < 14) return null
            return runCatching {
                LocalDateTime.parse(digits.take(14), OCC_FMT).atZone(zone).toInstant().toEpochMilli()
            }.getOrNull()
        }

        private fun guessCategoryHint(merc: String, tran: String): String {
            val text = "$merc $tran"
            return when {
                listOf("食堂", "餐厅", "餐饮", "饭", "面", "包子", "咖啡", "奶茶", "水机", "开水", "烘焙", "超市").any { it in text } -> "餐饮"
                listOf("校车", "班车", "公交", "电瓶车").any { it in text } -> "交通"
                listOf("宿舍", "电费", "水费", "淋浴", "浴室", "洗衣").any { it in text } -> "住宿"
                listOf("打印", "图书", "教材", "文印").any { it in text } -> "学习"
                listOf("医院", "校医院", "药房").any { it in text } -> "医疗"
                listOf("充值", "转账", "补助", "补贴").any { it in text } -> "生活费"
                else -> tran.ifBlank { "校园卡" }
            }
        }

        private fun jsonString(obj: String, key: String): String? {
            val re = Regex(""""${Regex.escape(key)}"\s*:\s*(?:"((?:\\.|[^"\\])*)"|(-?\d+(?:\.\d+)?))""")
            val m = re.find(obj) ?: return null
            val strVal = m.groupValues[1]
            val numVal = m.groupValues[2]
            return if (m.groups[1] != null) unescapeJson(strVal) else numVal
        }

        private fun unescapeJson(s: String): String {
            if ('\\' !in s) return s
            val sb = StringBuilder(s.length)
            var i = 0
            while (i < s.length) {
                val ch = s[i]
                if (ch == '\\' && i + 1 < s.length) {
                    when (val nxt = s[++i]) {
                        '"', '\\', '/' -> sb.append(nxt)
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> if (i + 4 < s.length) {
                            val code = s.substring(i + 1, i + 5).toIntOrNull(16)
                            if (code != null) { sb.append(code.toChar()); i += 4 }
                        }
                        else -> sb.append(nxt)
                    }
                } else {
                    sb.append(ch)
                }
                i++
            }
            return sb.toString()
        }

        private fun extractTotalObjects(json: String): List<String> {
            val keyIdx = Regex(""""total"\s*:\s*\[""").find(json)?.range?.last ?: return emptyList()
            val out = ArrayList<String>()
            var i = keyIdx + 1
            var depth = 0
            var inStr = false
            var escaped = false
            var objStart = -1
            while (i < json.length) {
                val ch = json[i]
                if (inStr) {
                    if (escaped) escaped = false
                    else if (ch == '\\') escaped = true
                    else if (ch == '"') inStr = false
                } else {
                    when (ch) {
                        '"' -> inStr = true
                        '{' -> {
                            if (depth == 0) objStart = i
                            depth++
                        }
                        '}' -> {
                            depth--
                            if (depth == 0 && objStart >= 0) {
                                out += json.substring(objStart, i + 1)
                                objStart = -1
                            }
                        }
                        ']' -> if (depth == 0) break
                    }
                }
                i++
            }
            return out
        }

        private fun sha256Hex(s: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest(s.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
    }
}

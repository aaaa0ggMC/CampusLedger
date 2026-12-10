package com.aaaa0ggmc.campusledger.ui

import com.aaaa0ggmc.campusledger.core.Money
import java.math.BigDecimal

fun currencyDigits(cur: String) = if (cur == "JPY" || cur == "KRW") 0 else 2
fun symbol(cur: String) = when (cur) { "CNY" -> "¥"; "USD" -> "$"; "EUR" -> "€"; "JPY" -> "JP¥"; "HKD" -> "HK$"; else -> cur + " " }
fun fmtMinor(minor: Long, cur: String): String =
    BigDecimal.valueOf(minor, currencyDigits(cur)).toPlainString()
fun fmt(m: Money) = symbol(m.currency) + fmtMinor(m.minor, m.currency)
/** 日历格里的紧凑金额：不带小数。 */
fun fmtShort(minor: Long, cur: String): String {
    val v = minor / Math.pow(10.0, currencyDigits(cur).toDouble())
    return if (v >= 1000) "%.1fk".format(v / 1000) else "%.0f".format(v)
}
/** 字符串 → 最小单位，禁用浮点；非法返回 0。 */
fun parseMinor(s: String, cur: String): Long =
    runCatching { BigDecimal(s.ifEmpty { "0" }).movePointRight(currencyDigits(cur)).toLong() }.getOrDefault(0L)

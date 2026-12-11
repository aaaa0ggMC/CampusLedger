package com.aaaa0ggmc.campusledger.ui

import com.aaaa0ggmc.campusledger.core.Money
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

fun currencyDigits(cur: String) = if (cur.uppercase() == "JPY" || cur.uppercase() == "KRW") 0 else 2

fun symbol(cur: String) = when (cur.uppercase()) {
    "CNY" -> "¥"
    "USD" -> "$"
    "EUR" -> "€"
    "JPY" -> "JP¥"
    "HKD" -> "HK$"
    "GBP" -> "£"
    "KRW" -> "₩"
    "SGD" -> "S$"
    else -> "${cur.uppercase()} "
}

fun fmtMinor(minor: Long, cur: String): String =
    BigDecimal.valueOf(minor, currencyDigits(cur)).toPlainString()

fun fmt(m: Money) = symbol(m.currency) + fmtMinor(m.minor, m.currency)

/** 日历格里的紧凑金额：不带小数，超大金额自动压缩防溢出。 */
fun fmtShort(minor: Long, cur: String): String {
    val v = BigDecimal.valueOf(minor, currencyDigits(cur)).toDouble()
    return when {
        v >= 1_000_000 -> "%.1fm".format(v / 1_000_000)
        v >= 10_000 -> "%.0fk".format(v / 1000)
        v >= 1000 -> "%.1fk".format(v / 1000)
        else -> "%.0f".format(v)
    }
}

/** 字符串 → 最小单位，禁用浮点；非法返回 0。 */
fun parseMinor(s: String, cur: String): Long =
    runCatching {
        BigDecimal(s.trim().ifEmpty { "0" })
            .movePointRight(currencyDigits(cur))
            .setScale(0, RoundingMode.HALF_UP)
            .toLong()
    }.getOrDefault(0L)

/** 精确折算：原币种最小单位 → 目标币种最小单位。 */
fun convertMinor(minor: Long, fromCur: String, toCur: String, rate: Double): Long {
    if (fromCur.equals(toCur, ignoreCase = true) || rate == 1.0) return minor
    val shift = currencyDigits(toCur) - currencyDigits(fromCur)
    return BigDecimal.valueOf(minor)
        .multiply(BigDecimal.valueOf(rate))
        .movePointRight(shift)
        .setScale(0, RoundingMode.HALF_UP)
        .toLong()
}

private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm")
private val DATE_TIME_FMT = DateTimeFormatter.ofPattern("MM-dd HH:mm")
private val DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd")

fun fmtTime(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(TIME_FMT)

fun fmtDateTime(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(DATE_TIME_FMT)

fun fmtEpochDay(epochDay: Long): String =
    LocalDate.ofEpochDay(epochDay).format(DATE_FMT)

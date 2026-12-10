package com.aaaa0ggmc.campusledger.importers

import com.aaaa0ggmc.campusledger.core.Money

/**
 * 金额文本 → 整数最小单位。禁止用浮点存钱：按十进制字符串截取整数与小数位，
 * 第三位起四舍五入（与旧 ledger-mcp-termux 的 centsFromDecimal 一致）。
 *
 * 「¥12.50」在支付宝/微信账单里表示人民币，不是日元。
 */
object MoneyParse {
    const val DEFAULT_CURRENCY = "CNY"

    private val knownCodes = setOf(
        "CNY", "CNH", "USD", "EUR", "GBP", "HKD", "MOP", "TWD", "JPY", "KRW",
        "AUD", "CAD", "SGD", "NZD", "CHF", "THB", "MYR", "IDR", "PHP", "VND",
        "INR", "PKR", "RUB", "TRY", "AED", "SAR", "ILS", "EGP", "ZAR", "BRL",
        "MXN", "ARS", "CLP", "COP", "PEN", "SEK", "NOK", "DKK", "PLN", "CZK",
        "HUF", "RON", "UAH", "KZT", "NGN", "KES",
    )

    private val codeAliases = mapOf(
        "RMB" to "CNY", "CNH" to "CNH", "US$" to "USD", "HK$" to "HKD",
        "A$" to "AUD", "C$" to "CAD", "S$" to "SGD", "JP¥" to "JPY",
    )

    /** 长串在前：人民币元 / 美元 都含「元」，必须先匹配长串。 */
    private val symbols = listOf(
        "人民币元" to "CNY", "人民币" to "CNY", "美元" to "USD", "欧元" to "EUR", "英镑" to "GBP",
        "港币" to "HKD", "港元" to "HKD", "日元" to "JPY", "日圆" to "JPY", "円" to "JPY",
        "韩元" to "KRW", "卢布" to "RUB", "卢比" to "INR", "澳元" to "AUD", "加元" to "CAD",
        "新加坡元" to "SGD", "元" to "CNY",
        "HK$" to "HKD", "US$" to "USD", "A$" to "AUD", "C$" to "CAD", "S$" to "SGD", "JP¥" to "JPY",
        "¥" to "CNY", "￥" to "CNY", "$" to "USD", "€" to "EUR", "£" to "GBP",
        "₩" to "KRW", "₽" to "RUB", "₹" to "INR", "฿" to "THB", "₺" to "TRY", "₴" to "UAH",
    )

    private val amountShape = Regex("""^[+-]?(?:\d+(?:\.\d*)?|\.\d+)$""")
    private val codeToken = Regex("""\b[A-Za-z]{3}\b""")

    /** 账单金额：符号/代码识别币种，识别不出用 [defaultCurrency]（默认 CNY）。失败返回 null。 */
    fun parse(text: String?, defaultCurrency: String = DEFAULT_CURRENCY): Money? {
        if (text == null) return null
        val currency = detectCurrency(text) ?: defaultCurrency
        val minor = minorOf(text) ?: return null
        return Money(minor, currency)
    }

    /** 只取绝对值分；空/占位返回 0，无法解析返回 null。对应旧 amountFrom。 */
    fun amountMinor(text: String?): Long? {
        if (text == null) return 0L
        val trimmed = text.trim()
        if (BillFields.isBlankToken(trimmed)) return 0L
        return minorOf(text)?.let { kotlin.math.abs(it) }
    }

    fun detectCurrency(text: String?): String? {
        if (text == null) return null
        val half = toHalfWidth(text)
        for (token in codeToken.findAll(half)) {
            val upper = token.value.uppercase()
            codeAliases[upper]?.let { return it }
            if (upper in knownCodes) return upper
        }
        for ((mark, code) in symbols) {
            if (mark in half) return code
        }
        return null
    }

    private fun minorOf(raw: String): Long? {
        val cleaned = stripCurrencyMarks(toHalfWidth(raw.trim())).replace(Regex("""[\s,]"""), "")
        if (!amountShape.matches(cleaned)) return null
        return minorFromDecimal(cleaned)
    }

    /**
     * '1.005' → 101，'12.50' → 1250。不用 Double 乘法，避免 1.005 * 100 变成 100.4999…。
     */
    fun minorFromDecimal(text: String): Long {
        val negative = text.startsWith('-')
        val digits = text.removePrefix("+").removePrefix("-")
        val parts = digits.split('.', limit = 2)
        val integerPart = parts[0].ifEmpty { "0" }
        val fractionPart = parts.getOrElse(1) { "" }
        val fraction = (fractionPart + "00").take(2)
        var minor = integerPart.toLong() * 100 + fraction.toLong()
        if (fractionPart.length > 2 && fractionPart[2].digitToInt() >= 5) minor += 1
        return if (negative) -minor else minor
    }

    private fun stripCurrencyMarks(text: String): String {
        var out = text
        for ((mark, _) in symbols) {
            if (mark in out) out = out.replace(mark, "")
        }
        return codeToken.replace(out) { token ->
            val upper = token.value.uppercase()
            if (codeAliases.containsKey(upper) || upper in knownCodes) "" else token.value
        }
    }

    private fun toHalfWidth(text: String): String = buildString(text.length) {
        for (ch in text) {
            val code = ch.code
            when {
                code == 0x3000 -> append(' ')
                code in 0xFF01..0xFF5E -> append((code - 0xFEE0).toChar())
                else -> append(ch)
            }
        }
    }
}

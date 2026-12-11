package com.aaaa0ggmc.campusledger.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * 动态布局用到的金额格式化边界。
 *
 * 期望值按 [fmtShort] / [fmtMinor] / [parseMinor] / [convertMinor] 的真实舍入写出，
 * 不依赖默认 Locale 的分组符。[fmtShort] 的 k/m 分支只覆盖非负数，负数走 else。
 */
class FmtEdgeCaseTest {
    @Test
    fun fmtShortCompressesCalendarCellAmounts() {
        assertEquals("0", fmtShort(0L, "CNY"))
        assertEquals("10", fmtShort(999L, "CNY"))
        assertEquals("10", fmtShort(1_000L, "CNY"))
        assertEquals("100", fmtShort(10_000L, "CNY"))
        assertEquals("1.0k", fmtShort(100_000L, "CNY"))
        assertEquals("10k", fmtShort(1_000_000L, "CNY"))
        assertEquals("128k", fmtShort(12_845_099L, "CNY"))
        assertEquals("1.5m", fmtShort(150_000_000L, "CNY"))

        assertEquals("0", fmtShort(0L, "JPY"))
        assertEquals("999", fmtShort(999L, "JPY"))
        assertEquals("1.0k", fmtShort(1_000L, "JPY"))
        assertEquals("10k", fmtShort(10_000L, "JPY"))
        assertEquals("1.5m", fmtShort(1_500_000L, "JPY"))
        assertEquals("12.8m", fmtShort(12_845_099L, "JPY"))

        assertEquals("0", fmtShort(0L, "KRW"))
        assertEquals("1.0k", fmtShort(1_000L, "KRW"))
        assertEquals("10k", fmtShort(10_000L, "KRW"))
    }

    @Test
    fun fmtShortNegativeFallsThroughBecauseThresholdsAreUnsigned() {
        assertEquals("-1000000", fmtShort(-99_999_999L, "CNY"))
        assertEquals("-99999999", fmtShort(-99_999_999L, "JPY"))
    }

    @Test
    fun fmtMinorUsesCurrencyScaleNotFloat() {
        assertEquals("0.00", fmtMinor(0L, "CNY"))
        assertEquals("9.99", fmtMinor(999L, "CNY"))
        assertEquals("10.00", fmtMinor(1_000L, "CNY"))
        assertEquals("100.00", fmtMinor(10_000L, "CNY"))
        assertEquals("128450.99", fmtMinor(12_845_099L, "CNY"))
        assertEquals("1500000.00", fmtMinor(150_000_000L, "CNY"))
        assertEquals("-999999.99", fmtMinor(-99_999_999L, "CNY"))

        assertEquals("0", fmtMinor(0L, "JPY"))
        assertEquals("999", fmtMinor(999L, "JPY"))
        assertEquals("1000", fmtMinor(1_000L, "JPY"))
        assertEquals("10000", fmtMinor(10_000L, "JPY"))
        assertEquals("12845099", fmtMinor(12_845_099L, "JPY"))
        assertEquals("1500000", fmtMinor(1_500_000L, "JPY"))
        assertEquals("0", fmtMinor(0L, "KRW"))
        assertEquals("10000", fmtMinor(10_000L, "KRW"))
    }

    @Test
    fun kpiFontBucketMatchesHugeAmountLengths() {
        val cnySmall = "¥" + fmtMinor(1_250L, "CNY")
        val cnyHuge = "¥" + fmtMinor(12_845_099L, "CNY")
        val cnyMillion = "¥" + fmtMinor(150_000_000L, "CNY")
        val cnyNegative = "-¥" + fmtMinor(99_999_999L, "CNY")
        val cnyWider = "¥" + fmtMinor(1_000_000_000_000L, "CNY")
        val jpyHuge = "JP¥" + fmtMinor(1_500_000L, "JPY")
        assertEquals(6, cnySmall.length)
        assertEquals(10, cnyHuge.length)
        assertEquals(11, cnyMillion.length)
        assertEquals(11, cnyNegative.length)
        assertEquals(15, cnyWider.length)
        assertEquals(10, jpyHuge.length)
        assertEquals(20, kpiFontSize(cnySmall.length))
        assertEquals(17, kpiFontSize(cnyHuge.length))
        assertEquals(15, kpiFontSize(cnyMillion.length))
        assertEquals(15, kpiFontSize(cnyNegative.length))
        assertEquals(13, kpiFontSize(cnyWider.length))
        assertEquals(17, kpiFontSize(jpyHuge.length))
    }

    @Test
    fun parseMinorRejectsGarbageAndRoundsJpy() {
        assertEquals(0L, parseMinor("", "CNY"))
        assertEquals(0L, parseMinor("   ", "CNY"))
        assertEquals(0L, parseMinor("abc", "CNY"))
        assertEquals(0L, parseMinor("12.34.56", "CNY"))
        assertEquals(0L, parseMinor("1,234.56", "CNY"))
        assertEquals(0L, parseMinor("¥128450.99", "CNY"))
        assertEquals(0L, parseMinor("++1", "JPY"))

        assertEquals(1_250L, parseMinor("  12.50  ", "CNY"))
        assertEquals(12_845_099L, parseMinor("128450.99", "CNY"))
        assertEquals(101L, parseMinor("1.005", "CNY"))
        assertEquals(1L, parseMinor("0.005", "CNY"))
        assertEquals(123_456_789_000L, parseMinor("1234567890", "CNY"))
        assertEquals(123_456_789_099L, parseMinor("1234567890.99", "CNY"))
        assertEquals(9_999_999_999_00L, parseMinor("9999999999", "CNY"))

        assertEquals(2L, parseMinor("1.5", "JPY"))
        assertEquals(1L, parseMinor("1.4", "JPY"))
        assertEquals(1L, parseMinor("0.5", "JPY"))
        assertEquals(-2L, parseMinor("-1.5", "JPY"))
        assertEquals(128_451L, parseMinor("128450.99", "JPY"))
        assertEquals(1_234_567_890L, parseMinor("1234567890", "JPY"))
        // HALF_UP：.49 不足 0.5，留在原整数；.50 才进位。
        assertEquals(1_234_567_890L, parseMinor("1234567890.49", "JPY"))
        assertEquals(1_234_567_891L, parseMinor("1234567890.50", "JPY"))
        assertEquals(1_234_567_891L, parseMinor("1234567890.99", "JPY"))
        assertEquals(0L, parseMinor("", "JPY"))
        assertEquals(0L, parseMinor("not-a-number", "JPY"))
    }

    @Test
    fun parseMinorOverflowStaysInsideLongRange() {
        val huge = "99999999999999999999"
        val cny = parseMinor(huge, "CNY")
        val jpy = parseMinor(huge, "JPY")
        assertEquals(overflowMinor(huge, 2), cny)
        assertEquals(overflowMinor(huge, 0), jpy)
        assertEquals(1_864_712_049_423_024_028L, cny)
        assertEquals(7_766_279_631_452_241_919L, jpy)
    }

    @Test
    fun convertMinorShiftsScaleBetweenCnyAndJpy() {
        assertEquals(7_275_000L, convertMinor(1_500_000L, "JPY", "CNY", 0.0485))
        assertEquals(5L, convertMinor(1L, "JPY", "CNY", 0.0485))
        assertEquals(2_000L, convertMinor(10_000L, "CNY", "JPY", 20.0))
        assertEquals(20L, convertMinor(100L, "CNY", "JPY", 20.0))
        assertEquals(0L, convertMinor(1L, "CNY", "JPY", 20.0))
        val inverse = BigDecimal.ONE.divide(BigDecimal("0.0485"), 16, RoundingMode.HALF_UP).toDouble()
        assertEquals(2_062L, convertMinor(10_000L, "CNY", "JPY", inverse))
    }

    @Test
    fun convertMinorKeepsUsdToCnyPrecision() {
        assertEquals(9_280L, convertMinor(1_280L, "USD", "CNY", 7.25))
        assertEquals(7L, convertMinor(1L, "USD", "CNY", 7.25))
        assertEquals(22L, convertMinor(3L, "USD", "CNY", 7.25))
        assertEquals(928_363L, convertMinor(128_050L, "USD", "CNY", 7.25))
        assertEquals(12_845_099L, convertMinor(12_845_099L, "CNY", "CNY", 7.25))
        assertEquals(100L, convertMinor(100L, "USD", "CNY", 1.0))
        assertEquals(100L, convertMinor(100L, "usd", "USD", 9.9))
    }

    private fun kpiFontSize(length: Int): Int = when {
        length <= 8 -> 20
        length <= 10 -> 17
        length <= 12 -> 15
        else -> 13
    }

    private fun overflowMinor(text: String, scale: Int): Long =
        BigDecimal(text).movePointRight(scale).setScale(0, RoundingMode.HALF_UP).toLong()
}

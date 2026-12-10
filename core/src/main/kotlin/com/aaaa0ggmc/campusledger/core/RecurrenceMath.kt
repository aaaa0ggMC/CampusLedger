package com.aaaa0ggmc.campusledger.core

import java.time.LocalDate

/**
 * 订阅周期的纯日期计算。月末锚定：起始日为 31（或当月最后一天）时，
 * 推进到没有这一天的月份会回落到该月最后一天，之后的月份再恢复到锚定日。
 */
object RecurrenceMath {
    fun advance(fromEpochDay: Long, period: Period, everyN: Int, anchorDayOfMonth: Int? = null): Long {
        require(everyN > 0) { "everyN must be positive" }
        val from = LocalDate.ofEpochDay(fromEpochDay)
        val next = when (period) {
            Period.WEEKLY -> from.plusWeeks(everyN.toLong())
            Period.MONTHLY -> plusMonthsAnchored(from, everyN, anchorDayOfMonth ?: from.dayOfMonth)
            Period.QUARTERLY -> plusMonthsAnchored(from, everyN * 3, anchorDayOfMonth ?: from.dayOfMonth)
            Period.YEARLY -> plusYearsAnchored(from, everyN, anchorDayOfMonth ?: from.dayOfMonth)
        }
        return next.toEpochDay()
    }

    /** 从 nextDue 起，生成所有 <= today 的到期日，并给出推进后的下一次到期日。 */
    fun dueDates(
        nextDueEpochDay: Long,
        todayEpochDay: Long,
        period: Period,
        everyN: Int,
        anchorDayOfMonth: Int? = null,
    ): Pair<List<Long>, Long> {
        val dates = ArrayList<Long>()
        var cursor = nextDueEpochDay
        val anchor = anchorDayOfMonth ?: LocalDate.ofEpochDay(nextDueEpochDay).dayOfMonth
        var guard = 0
        while (cursor <= todayEpochDay) {
            dates += cursor
            val next = advance(cursor, period, everyN, anchor)
            if (next <= cursor) break
            cursor = next
            if (++guard > 10_000) break
        }
        return dates to cursor
    }

    fun dedupKey(subscriptionId: Long, epochDay: Long): String = "sub:$subscriptionId:$epochDay"

    private fun plusMonthsAnchored(from: LocalDate, months: Int, anchorDay: Int): LocalDate {
        val shifted = from.withDayOfMonth(1).plusMonths(months.toLong())
        val day = anchorDay.coerceIn(1, shifted.lengthOfMonth())
        return shifted.withDayOfMonth(day)
    }

    private fun plusYearsAnchored(from: LocalDate, years: Int, anchorDay: Int): LocalDate {
        val shifted = from.withDayOfMonth(1).plusYears(years.toLong())
        val day = if (from.monthValue == 2 && anchorDay >= 29) {
            anchorDay.coerceAtMost(shifted.lengthOfMonth())
        } else {
            anchorDay.coerceIn(1, shifted.lengthOfMonth())
        }
        return shifted.withDayOfMonth(day)
    }
}

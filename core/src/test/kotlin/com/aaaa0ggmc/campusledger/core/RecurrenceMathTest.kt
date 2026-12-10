package com.aaaa0ggmc.campusledger.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecurrenceMathTest {
    private fun day(iso: String) = LocalDate.parse(iso).toEpochDay()

    @Test
    fun monthly31FallsBackThenRecovers() {
        val jan31 = day("2024-01-31")
        val feb = RecurrenceMath.advance(jan31, Period.MONTHLY, 1, anchorDayOfMonth = 31)
        assertEquals(day("2024-02-29"), feb)
        val mar = RecurrenceMath.advance(feb, Period.MONTHLY, 1, anchorDayOfMonth = 31)
        assertEquals(day("2024-03-31"), mar)
        val apr = RecurrenceMath.advance(mar, Period.MONTHLY, 1, anchorDayOfMonth = 31)
        assertEquals(day("2024-04-30"), apr)
        val may = RecurrenceMath.advance(apr, Period.MONTHLY, 1, anchorDayOfMonth = 31)
        assertEquals(day("2024-05-31"), may)
    }

    @Test
    fun nonLeapFebruaryFallsBackTo28() {
        val jan31 = day("2023-01-31")
        assertEquals(day("2023-02-28"), RecurrenceMath.advance(jan31, Period.MONTHLY, 1, 31))
    }

    @Test
    fun weeklyAndYearly() {
        assertEquals(day("2024-02-08"), RecurrenceMath.advance(day("2024-01-25"), Period.WEEKLY, 2))
        assertEquals(day("2025-02-28"), RecurrenceMath.advance(day("2024-02-29"), Period.YEARLY, 1, 29))
        assertEquals(day("2028-02-29"), RecurrenceMath.advance(day("2027-02-28"), Period.YEARLY, 1, 29))
    }

    @Test
    fun quarterlyUsesMonthAnchor() {
        val start = day("2024-01-31")
        assertEquals(day("2024-04-30"), RecurrenceMath.advance(start, Period.QUARTERLY, 1, 31))
        assertEquals(day("2024-10-31"), RecurrenceMath.advance(day("2024-07-31"), Period.QUARTERLY, 1, 31))
    }

    @Test
    fun dueDatesCatchesUpAndIsStable() {
        val (dates, next) = RecurrenceMath.dueDates(day("2024-01-31"), day("2024-05-01"), Period.MONTHLY, 1, 31)
        assertEquals(
            listOf(day("2024-01-31"), day("2024-02-29"), day("2024-03-31"), day("2024-04-30")),
            dates,
        )
        assertEquals(day("2024-05-31"), next)
        val (none, same) = RecurrenceMath.dueDates(next, day("2024-05-01"), Period.MONTHLY, 1, 31)
        assertTrue(none.isEmpty())
        assertEquals(next, same)
    }

    @Test
    fun dedupKeyFormat() {
        assertEquals("sub:7:19000", RecurrenceMath.dedupKey(7, 19000))
    }
}

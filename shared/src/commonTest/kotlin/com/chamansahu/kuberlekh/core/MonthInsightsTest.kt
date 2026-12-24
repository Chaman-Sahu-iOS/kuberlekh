package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.insights.CalendarMath
import com.chamansahu.kuberlekh.core.insights.LocalDate
import com.chamansahu.kuberlekh.core.insights.MonthInsights
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MonthInsightsTest {
    private val ist = 330
    private fun at(y: Int, m: Int, d: Int, h: Int = 12) = CalendarMath.startOf(LocalDate(y, m, d), ist) + h * 3_600_000L
    private var n = 0
    private fun sbi(payee: String, rupees: Int, time: Long) = TestData.sms("AD-SBIUPI",
        "Dear UPI user A/C X1234 debited by $rupees.0 on date 21Nov26 trf to $payee Refno 8${(100_000_000_000L + ++n)} If not u? call 1800000000. -SBI", time)

    @Test fun currentMonthVsSameDaysLastMonth() {
        val e = ExpenseEngine()
        e.ingest(sbi("SWIGGY", 300, at(2026, 12, 2)))
        e.ingest(sbi("ZEPTO", 200, at(2026, 12, 10)))
        e.addManual(Money(5_000), "Auto", PaymentMode.CASH, at(2026, 12, 12), "transport.cab")
        e.ingest(sbi("SWIGGY", 100, at(2026, 11, 5)))   // counted: before 15 Nov
        e.ingest(sbi("SWIGGY", 900, at(2026, 11, 20)))  // not counted: after the same day
        e.ingest(sbi("SHAREMARKET", 5000, at(2026, 12, 3))) // investment, not spending

        val r = MonthInsights.report(e.transactions(), 2026, 12, at(2026, 12, 15, 20), ist)
        assertTrue(r.isCurrentMonth)
        assertEquals(Money(55_000), r.total)
        assertEquals(Money(10_000), r.previousTotal)
        assertEquals(3, r.spendCount)
        assertEquals("food", r.groups.first().group)
        assertEquals(Money(10_000), r.groups.first().previous)
        assertEquals(6, r.trend.size)
        assertEquals(Money(100_000), r.trend[4].total) // November, whole month
        assertEquals("Swiggy", r.topMerchants.first().name)
        assertEquals(setOf("UPI", "Cash"), r.byMode.map { it.label }.toSet())
        assertEquals(Money(55_000 / 15), r.perDay)
    }

    @Test fun pastMonthComparesWholeMonths() {
        val e = ExpenseEngine()
        e.ingest(sbi("SWIGGY", 100, at(2026, 10, 30)))
        e.ingest(sbi("SWIGGY", 900, at(2026, 11, 20)))
        val r = MonthInsights.report(e.transactions(), 2026, 11, at(2026, 12, 15), ist)
        assertEquals(Money(90_000), r.total)
        assertEquals(Money(10_000), r.previousTotal)
        assertEquals(Money(90_000 / 30), r.perDay)
    }

    @Test fun ignoredAndRefundsHandled() {
        val e = ExpenseEngine()
        val t = (e.ingest(sbi("SWIGGY", 300, at(2026, 12, 2))) as IngestResult.Created).transaction
        e.ingest(sbi("ZEPTO", 200, at(2026, 12, 3)))
        e.ignore(t.id)
        val r = MonthInsights.report(e.transactions(), 2026, 12, at(2026, 12, 15), ist)
        assertEquals(Money(20_000), r.total)
    }

    @Test fun dayByDayPaceAndBiggestSpends() {
        val e = ExpenseEngine()
        e.ingest(sbi("SWIGGY", 300, at(2026, 12, 2)))
        e.ingest(sbi("ZEPTO", 200, at(2026, 12, 2, 23)))   // same local day, late evening
        e.addManual(Money(5_000), "Auto", PaymentMode.CASH, at(2026, 12, 12), "transport.cab")
        e.ingest(sbi("SHAREMARKET", 5000, at(2026, 12, 3))) // investment: not a day's spend
        e.ingest(sbi("SWIGGY", 900, at(2026, 11, 20)))
        val r = MonthInsights.report(e.transactions(), 2026, 12, at(2026, 12, 15, 20), ist)
        assertEquals(15, r.daily.size)                     // up to today only
        assertEquals(31, r.daysInMonth)
        assertEquals(Money(50_000), r.daily[1].total)      // 2 Dec
        assertEquals(2, r.daily[1].transactionIds.size)
        assertEquals(Money.ZERO, r.daily[2].total)         // 3 Dec: investment not counted
        assertEquals(r.total, r.daily.fold(Money.ZERO) { a, d -> a + d.total })
        assertEquals(30, r.previousDaily.size)             // whole November
        assertEquals(Money(90_000), r.previousDaily[19])
        assertEquals(3, r.biggestSpendIds.size)
        assertEquals(r.daily[1].transactionIds.first(), r.biggestSpendIds.first()) // ₹300 Swiggy
    }
}

package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.demo.DemoData
import com.chamansahu.kuberlekh.core.insights.CalendarMath
import com.chamansahu.kuberlekh.core.insights.Insights
import com.chamansahu.kuberlekh.core.insights.LocalDate
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.TxnStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class InsightsTest {
    private val ist = 330

    @Test fun civilDateRoundTrip() {
        for (d in listOf(LocalDate(1970, 1, 1), LocalDate(2024, 2, 29), LocalDate(2026, 12, 31), LocalDate(2000, 3, 1))) {
            assertEquals(d, CalendarMath.civilFromDays(CalendarMath.daysFromCivil(d.year, d.month, d.day)))
        }
    }

    @Test fun istMidnightBoundary() {
        // 2026-11-30 18:29:59 UTC is 23:59:59 IST on 30 Nov; one second later is 1 Dec IST.
        val start = CalendarMath.startOf(LocalDate(2026, 12, 1), ist)
        assertEquals(LocalDate(2026, 11, 30), CalendarMath.localDate(start - 1_000, ist))
        assertEquals(LocalDate(2026, 12, 1), CalendarMath.localDate(start, ist))
    }

    @Test fun monthArithmetic() {
        assertEquals(LocalDate(2026, 12, 1), CalendarMath.addMonths(LocalDate(2027, 1, 1), -1))
        assertEquals(29, CalendarMath.daysInMonth(2028, 2))
        assertEquals(31, CalendarMath.daysInMonth(2026, 12))
    }

    @Test fun homeSummaryTotalsAndComparison() {
        val now = CalendarMath.startOf(LocalDate(2026, 12, 15), ist) + 20 * 3_600_000L
        val e = ExpenseEngine()
        e.addManual(Money.rupees(500), "Swiggy", PaymentMode.UPI, now - 3_600_000)            // this month
        e.addManual(Money.rupees(300), "Ola", PaymentMode.CASH, now - 10 * 86_400_000L)      // 5 Dec
        e.addManual(Money.rupees(1_000), "Amazon", PaymentMode.UPI, now - 20 * 86_400_000L)  // 25 Nov: after day 15, excluded from comparison
        e.addManual(Money.rupees(200), "Zepto", PaymentMode.UPI, now - 30 * 86_400_000L)     // 15 Nov: included
        val s = Insights.home(e.transactions(), now, ist)
        assertEquals("December 2026", s.monthLabel)
        assertEquals(Money.rupees(800), s.total)
        assertEquals(Money.rupees(200), s.previousMonthToDate)
        assertEquals(15, s.dailyTotals.size)
        assertEquals(Money.rupees(500), s.dailyTotals[14])
        assertEquals(Money.rupees(300), s.dailyTotals[4])
        assertEquals("Food", s.topGroups.first().name)
    }

    @Test fun ignoredSpendsDoNotCount() {
        val now = CalendarMath.startOf(LocalDate(2026, 12, 15), ist) + 20 * 3_600_000L
        val e = ExpenseEngine()
        val t = e.addManual(Money.rupees(999), "Swiggy", PaymentMode.UPI, now - 1_000)
        e.ignore(t.id)
        assertEquals(Money.ZERO, Insights.home(e.transactions(), now, ist).total)
    }

    @Test fun demoDataProducesAReviewQueueAndHistory() {
        val now = CalendarMath.startOf(LocalDate(2026, 12, 15), ist) + 21 * 3_600_000L
        val e = ExpenseEngine()
        DemoData.seed(e, now, ist)
        val s = Insights.home(e.transactions(), now, ist)
        assertTrue(s.total.paise > 0)
        assertTrue(s.previousMonthToDate.paise > 0)
        assertTrue(s.toReviewCount >= 2, "review count ${s.toReviewCount}")
        val swiggy = assertNotNull(e.transactions().firstOrNull { it.merchant == "Swiggy · Meghana Foods" })
        assertEquals(2, swiggy.sourceEventIds.size)
    }

    @Test fun reviewActions() {
        val e = ExpenseEngine()
        val r = e.ingest(TestData.sms("VM-SOMEBK", TestData.GENERIC)) as IngestResult.Created
        val confirmed = assertNotNull(e.confirm(r.transaction.id, "bills.telecom"))
        assertEquals(TxnStatus.CONFIRMED, confirmed.status)
        assertTrue(e.toReview().isEmpty())
    }

    @Test fun mergeDuplicateFoldsIntoOriginal() {
        val e = ExpenseEngine()
        e.ingest(TestData.notif("com.google.android.apps.nbu.paisa.user", TestData.GPAY_NOTIF))
        val dup = e.ingest(TestData.notif("com.google.android.apps.nbu.paisa.user", TestData.GPAY_NOTIF, TestData.T0 + 60_000)) as IngestResult.Created
        val merged = assertNotNull(e.mergeDuplicate(dup.transaction.id))
        assertEquals(2, merged.sourceEventIds.size)
        assertEquals(1, e.transactions().count { it.status != TxnStatus.IGNORED })
    }
}

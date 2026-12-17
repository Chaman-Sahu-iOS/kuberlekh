package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.insights.CalendarMath
import com.chamansahu.kuberlekh.core.insights.LocalDate
import com.chamansahu.kuberlekh.core.insights.Search
import com.chamansahu.kuberlekh.core.insights.TransactionFilter
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import kotlin.test.Test
import kotlin.test.assertEquals

class SearchTest {
    private val ist = 330
    private fun at(y: Int, m: Int, d: Int) = CalendarMath.startOf(LocalDate(y, m, d), ist) + 12 * 3_600_000L
    private var n = 0
    private fun sbi(payee: String, rupees: Int, time: Long) = TestData.sms("AD-SBIUPI",
        "Dear UPI user A/C X1234 debited by $rupees.0 on date 21Nov26 trf to $payee Refno 9${(100_000_000_000L + ++n)} If not u? call 1800000000. -SBI", time)

    private fun engine() = ExpenseEngine().also { e ->
        e.ingest(sbi("SWIGGY", 300, at(2026, 12, 2)))
        e.ingest(sbi("ZEPTO", 240, at(2026, 12, 5)))
        e.ingest(sbi("SWIGGY", 150, at(2026, 11, 20)))
        e.addManual(Money(6_000), "Sabzi", PaymentMode.CASH, at(2026, 12, 6), "groceries.daily", note = "Weekly vegetables")
    }

    @Test fun byWordsAmountsAndNotes() {
        val e = engine()
        assertEquals(2, Search.run(e.transactions(), TransactionFilter(text = "swiggy"), ist).transactions.size)
        assertEquals(1, Search.run(e.transactions(), TransactionFilter(text = "240"), ist).transactions.size)
        assertEquals(1, Search.run(e.transactions(), TransactionFilter(text = "vegetables"), ist).transactions.size)
        assertEquals(2, Search.run(e.transactions(), TransactionFilter(text = "groceries"), ist).transactions.size)
    }

    @Test fun byMonthGroupAndMode() {
        val e = engine()
        val dec = Search.run(e.transactions(), TransactionFilter(yearMonth = 2026 to 12), ist)
        assertEquals(3, dec.transactions.size)
        assertEquals(Money(60_000), dec.spendTotal)
        assertEquals(1, Search.run(e.transactions(), TransactionFilter(modeLabel = "Cash"), ist).transactions.size)
        assertEquals(2, Search.run(e.transactions(), TransactionFilter(group = "food"), ist).transactions.size)
        assertEquals(1, Search.run(e.transactions(), TransactionFilter(text = "swiggy", yearMonth = 2026 to 11), ist).transactions.size)
    }

    @Test fun notSpendsAreFoundOnlyWhenAsked() {
        val e = engine()
        val zepto = e.transactions().first { it.merchant == "Zepto" }
        e.ignore(zepto.id)
        assertEquals(0, Search.run(e.transactions(), TransactionFilter(text = "zepto"), ist).transactions.size)
        val hidden = Search.run(e.transactions(), TransactionFilter(onlyNotSpends = true), ist)
        assertEquals(listOf(zepto.id), hidden.transactions.map { it.id })
    }
}

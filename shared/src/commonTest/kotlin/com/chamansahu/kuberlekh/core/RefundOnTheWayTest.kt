package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.insights.Insights
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.RawEvent
import com.chamansahu.kuberlekh.core.model.SourceType
import com.chamansahu.kuberlekh.core.model.TxnKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** "Refund initiated" messages: shown as on the way, counted only when the bank credit arrives. */
class RefundOnTheWayTest {
    private val day = 86_400_000L
    private val t0 = TestData.T0
    private fun zomatoRefund(at: Long = t0) = RawEvent("z1", SourceType.SMS, "AX-ZOMATO-S",
        "Refund of Rs. 595.79 for your Zomato order from ROMA Ita lian Deli has been initiated and will be credited by Dec 25, 2026. -ZOMATO", at)
    private fun bankCredit(at: Long) = RawEvent("b1", SourceType.SMS, "AD-HDFCBK",
        "Credit Alert! Rs.595.79 credited to HDFC Bank A/c XX1111 on 24-12-26 from VPA razorpay.refund@icici (UPI 400000000112)", at)

    @Test fun announcedRefundIsShownLinkedToTheOrderButNotCounted() {
        val e = ExpenseEngine()
        val order = e.addManual(Money(59_579), "Zomato", PaymentMode.UPI, t0 - day)
        e.ingest(zomatoRefund())
        val way = e.refundsOnTheWay(t0 + 1).single()
        assertEquals(Money(59_579), way.amount)
        assertEquals("Zomato", way.shop)
        assertEquals("ROMA Ita lian Deli", way.detail)
        assertEquals(order.id, way.forTransactionId)
        assertEquals(59_579L, e.transactions().sumOf { Insights.spendEffect(it).paise }) // still counted as spent
    }

    @Test fun whenTheMoneyArrivesItBecomesTheRefundAndLeavesTheList() {
        val e = ExpenseEngine()
        e.addManual(Money(59_579), "Zomato", PaymentMode.UPI, t0 - day)
        e.ingest(zomatoRefund())
        e.ingest(bankCredit(t0 + 2 * day))
        assertTrue(e.refundsOnTheWay(t0 + 2 * day).isEmpty())
        val refund = e.transactions().first { it.kind == TxnKind.REFUND }
        assertEquals("Zomato · ROMA Ita lian Deli", refund.merchant)
        assertEquals(0L, e.transactions().sumOf { Insights.spendEffect(it).paise }) // order cancelled out
    }

    @Test fun dismissedOrExpiredRefundsLeaveTheList() {
        val e = ExpenseEngine()
        e.ingest(zomatoRefund())
        assertEquals(1, e.refundsOnTheWay(t0 + day).size)
        assertTrue(e.refundsOnTheWay(t0 + 11 * day).isEmpty()) // waited 10 days, no credit
        e.dismissRefundOnTheWay("z1")
        assertTrue(e.refundsOnTheWay(t0 + day).isEmpty())
    }

    @Test fun sameMessageReadLiveAndFromImportShowsOnce() {
        val e = ExpenseEngine()
        e.addManual(Money(59_579), "Zomato", PaymentMode.UPI, t0 - day)
        // Older app version read it live without the restaurant: simulate with a shorter text.
        e.ingest(RawEvent("sms-live-1", SourceType.SMS, "AX-ZOMATO-S",
            "Refund of Rs. 595.79 for your Zomato order has been initiated. -ZOMATO", t0))
        e.ingest(zomatoRefund(t0 + 5_000).copy(id = "sms-77")) // same SMS from "Import SMS"
        e.ingest(zomatoRefund(t0 + 6_000).copy(id = "sms-78")) // and again
        val way = e.refundsOnTheWay(t0 + day).single()
        assertEquals("ROMA Ita lian Deli", way.detail)
        e.ingest(bankCredit(t0 + 2 * day))
        assertTrue(e.refundsOnTheWay(t0 + 2 * day).isEmpty()) // no copy left behind
        assertEquals("Zomato · ROMA Ita lian Deli", e.transactions().first { it.kind == TxnKind.REFUND }.merchant)
    }

    @Test fun twoRealRefundsOfDifferentAmountsBothShow() {
        val e = ExpenseEngine()
        e.ingest(zomatoRefund())
        e.ingest(RawEvent("z2", SourceType.SMS, "AX-ZOMATO-S",
            "Refund of Rs. 120.00 for your Zomato order from Chai Point has been initiated. -ZOMATO", t0 + 1000))
        assertEquals(2, e.refundsOnTheWay(t0 + day).size)
    }
}

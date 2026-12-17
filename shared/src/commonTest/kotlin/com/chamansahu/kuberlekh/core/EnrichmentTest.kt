package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.model.Direction
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.TxnKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Merchant messages name bank transactions; they never double-count. Invented data only. */
class EnrichmentTest {
    private val H = 3_600_000L
    private val sbiUpi = TestData.SBI_UPI // Rs 240 to UDUPI CAFE
    private val swiggyPaid = "Payment Confirmed! Your Swiggy Order #100000000000001 of Rs. 240.0 was successfully paid on 21/11/2026 at 09:14 PM. Txn ID: 500000000001. Enjoy your order!"
    private val hdfcUpiCredit = "Credit Alert! Rs.27.00 credited to HDFC Bank A/c XX1111 on 23-11-26 from VPA zepto.payments@ybl (UPI 400000000009)"
    private val zeptoRefundInitiated = "Dear user, refund of Rs 27.00 for your Zepto order ABCDEF12345 has been initiated. It should reflect in your account within 5-7 business days!"
    private val zeptoRefundProcessed = "Dear user, Refund of Rs 27.00 has been processed for your Zepto order ABCDEF12345. Refund Ref. num. 500000000002. You can check details on Refunds page in the app."
    private val indanePaid = "Dear Customer, This is confirmation receipt for your online payment of Rs 853, against Order no. 2-000000000001 for consumer no. 1000000001. INDANE"

    @Test fun merchantMessageAfterBankAlertNamesIt() {
        val e = ExpenseEngine()
        e.ingest(TestData.sms("AD-SBIUPI", sbiUpi))
        val r = assertIs<IngestResult.Enriched>(e.ingest(TestData.sms("VM-SWIGGY", swiggyPaid, at = TestData.T0 + 60_000)))
        assertEquals("Swiggy · UDUPI CAFE", r.transaction.merchant)
        assertEquals(1, e.transactions().size)
        assertEquals(Money(24_000), e.spendBetween(0, Long.MAX_VALUE))
    }

    @Test fun merchantMessageBeforeBankAlertWaits() {
        val e = ExpenseEngine()
        assertIs<IngestResult.Held>(e.ingest(TestData.sms("VM-SWIGGY", swiggyPaid, at = TestData.T0 - 60_000)))
        assertEquals(0, e.transactions().size)
        val created = assertIs<IngestResult.Created>(e.ingest(TestData.sms("AD-SBIUPI", sbiUpi)))
        assertEquals("Swiggy · UDUPI CAFE", created.transaction.merchant)
        assertTrue(created.transaction.enriched)
    }

    @Test fun refundNoticeTurnsUpiCreditIntoRefund() {
        val e = ExpenseEngine()
        e.ingest(TestData.sms("JD-HDFCBK", hdfcUpiCredit, at = TestData.T0 + 48 * H))
        val r = assertIs<IngestResult.Enriched>(e.ingest(TestData.sms("JM-ZEPTON", zeptoRefundInitiated)))
        assertEquals(TxnKind.REFUND, r.transaction.kind)
        assertEquals(Direction.CREDIT, r.transaction.direction)
        assertEquals("Zepto", r.transaction.merchant)
        // The "processed" message that follows adds nothing new.
        val again = assertIs<IngestResult.Enriched>(e.ingest(TestData.sms("JM-ZEPTON", zeptoRefundProcessed, at = TestData.T0 + 49 * H)))
        assertEquals(r.transaction.id, again.transaction.id)
        assertEquals(1, e.transactions().size)
    }

    @Test fun merchantPaymentWithoutBankAlertBecomesDraftForReview() {
        val e = ExpenseEngine()
        assertIs<IngestResult.Held>(e.ingest(TestData.sms("AX-INDANE", indanePaid)))
        assertEquals(0, e.transactions().size)
        // Seven hours later, still no bank alert: the next event releases it.
        e.ingest(TestData.sms("AD-SBIUPI", sbiUpi, at = TestData.T0 + 7 * H))
        val draft = e.transactions().single { it.merchant == "Indane Gas" }
        assertEquals(Money(85_300), draft.amount)
        assertEquals(TxnKind.SPEND, draft.kind)
        assertTrue(draft.needsReview)
    }

    @Test fun refundWithoutBankCreditIsNotInvented() {
        val e = ExpenseEngine()
        assertIs<IngestResult.Held>(e.ingest(TestData.sms("JM-ZEPTON", zeptoRefundInitiated)))
        e.ingest(TestData.sms("AD-SBIUPI", sbiUpi, at = TestData.T0 + 11 * 24 * H))
        assertTrue(e.transactions().none { it.kind == TxnKind.REFUND })
        assertEquals(1, e.transactions().size)
    }

    @Test fun differentAmountIsNotEnriched() {
        val e = ExpenseEngine()
        e.ingest(TestData.sms("AD-SBIUPI", sbiUpi))
        assertIs<IngestResult.Held>(e.ingest(TestData.sms("VM-SWIGGY", swiggyPaid.replace("240.0", "241.0"), at = TestData.T0 + 60_000)))
        assertEquals("UDUPI CAFE", e.transactions().single().merchant)
    }
}

class PendingSurvivesRestartTest {
    @Test fun waitingMerchantMessageIsKeptAcrossRestart() {
        val txns = InMemoryTransactionStore()
        val pending = com.chamansahu.kuberlekh.core.match.InMemoryPendingAlertStore()
        fun engine() = ExpenseEngine(store = txns, enricher = com.chamansahu.kuberlekh.core.match.Enricher(pending = pending))
        val swiggyPaid = "Payment Confirmed! Your Swiggy Order #100000000000001 of Rs. 240.0 was successfully paid on 21/11/2026 at 09:14 PM. Txn ID: 500000000001. Enjoy your order!"
        assertIs<IngestResult.Held>(engine().ingest(TestData.sms("VM-SWIGGY", swiggyPaid, at = TestData.T0 - 60_000)))
        // App restarted: a new engine over the same stores.
        val created = assertIs<IngestResult.Created>(engine().ingest(TestData.sms("AD-SBIUPI", TestData.SBI_UPI)))
        assertEquals("Swiggy · UDUPI CAFE", created.transaction.merchant)
        assertTrue(pending.all().isEmpty())
    }
}

package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.model.Direction
import com.chamansahu.kuberlekh.core.model.RawEvent
import com.chamansahu.kuberlekh.core.model.SourceType
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.core.review.reviewReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Payment-app notifications as seen on a real phone (Dec 2026): only money received gets one. */
class NotificationTemplatesTest {
    private fun ntf(pkg: String, text: String, n: Int = 1) =
        RawEvent("ntf-$n", SourceType.NOTIFICATION, pkg, text, TestData.T0 + n * 60_000L)

    @Test fun phonePeMoneyReceivedIsIncomeNotASpend() {
        val e = ExpenseEngine()
        val t = (e.ingest(ntf("com.phonepe.app", "Ravi Kumar: Ravi Kumar · sent ₹100 to you.")) as IngestResult.Created).transaction
        assertEquals(Direction.CREDIT, t.direction)
        assertEquals(TxnKind.INCOME, t.kind)
        assertEquals(10_000L, t.amount.paise)
        assertEquals("Ravi Kumar", t.merchant)
    }

    @Test fun somethingPaidToYouIsNeverReadAsYourPayment() {
        val e = ExpenseEngine()
        val r = e.ingest(ntf("com.google.android.apps.nbu.paisa.user", "Ravi Kumar paid ₹60 to you"))
        assertTrue(r !is IngestResult.Created || r.transaction.direction == Direction.CREDIT)
    }

    @Test fun appAdsWithAmountsAreIgnored() {
        val e = ExpenseEngine()
        listOf(
            "com.phonepe.app" to "Salary still a few days away? · Clear your dues with a loan of up to ₹5,00,000. Apply now.",
            "com.google.android.apps.nbu.paisa.user" to "Enjoy flat ₹50 cashback · Complete 3 merchant payments of ₹100 or more",
            "com.dreamplug.androidapp" to "new credit card statement available · total due: ₹4,097.84, to be paid by January 05, 2027.",
            "com.phonepe.app" to "Say hi or send ₹1 to your newly saved contact in a blink.",
        ).forEachIndexed { i, (pkg, text) -> e.ingest(ntf(pkg, text, i + 2)) }
        assertTrue(e.transactions().isEmpty())
    }

    @Test fun moneyReceivedShowsAsAReviewCardTheUserCanKeepOrDelete() {
        val e = ExpenseEngine()
        val t = (e.ingest(ntf("com.phonepe.app", "Ravi Kumar: Ravi Kumar · sent ₹100 to you.")) as IngestResult.Created).transaction
        val card = e.recentToReview(TestData.T0 + 3_600_000L).single()
        assertEquals(com.chamansahu.kuberlekh.core.review.ReviewReason.MONEY_RECEIVED, card.reviewReason())
        e.confirm(t.id) // Keep
        assertTrue(e.toReview().isEmpty())
        val t2 = (e.ingest(ntf("com.phonepe.app", "Asha: Asha · sent ₹50 to you.", 5)) as IngestResult.Created).transaction
        e.delete(t2.id) // Delete
        assertTrue(e.toReview().isEmpty())
        assertEquals(1, e.transactions().size)
    }

    @Test fun notificationAndBankSmsForTheSameCreditBecomeOneEntryWithTheName() {
        val e = ExpenseEngine()
        val sms = RawEvent("sms-c1", SourceType.SMS, "AD-HDFCBK",
            "Credit Alert! Rs.100.00 credited to HDFC Bank A/c XX1111 on 23-11-26 from VPA ravi.k99@ybl (UPI 400000000009)", TestData.T0)
        e.ingest(sms)
        e.ingest(ntf("com.phonepe.app", "Ravi Kumar: Ravi Kumar · sent ₹100 to you.", 2))
        val all = e.transactions()
        assertEquals(1, all.size)
        assertEquals(Direction.CREDIT, all[0].direction)
        assertTrue(all[0].merchant!!.contains("Ravi Kumar"))
    }

    @Test fun oldMisreadToYouSpendBecomesAMoneyReceivedCard() {
        val store = InMemoryTransactionStore()
        fun txn(id: String, dir: Direction, kind: TxnKind, merchant: String?, src: SourceType) = com.chamansahu.kuberlekh.core.model.Transaction(
            id = id, amount = com.chamansahu.kuberlekh.core.model.Money(10_000), myShare = com.chamansahu.kuberlekh.core.model.Money(10_000),
            direction = dir, kind = kind, mode = com.chamansahu.kuberlekh.core.model.PaymentMode.UPI,
            accountLast4 = null, merchant = merchant, categoryId = null, occurredAtMillis = TestData.T0,
            status = com.chamansahu.kuberlekh.core.model.TxnStatus.DRAFT, sourceEventIds = listOf("ev-$id"),
            sourceTypes = setOf(src), reference = null, confidence = 0.9,
        )
        store.upsert(txn("bank", Direction.CREDIT, TxnKind.INCOME, "ravi.k99@ybl", SourceType.SMS))
        store.upsert(txn("bad", Direction.DEBIT, TxnKind.SPEND, "you", SourceType.NOTIFICATION))
        val e = ExpenseEngine(store = store)
        e.addManual(com.chamansahu.kuberlekh.core.model.Money(500), "you", com.chamansahu.kuberlekh.core.model.PaymentMode.CASH, TestData.T0)
        e.refreshDrafts()
        val fixed = e.transactions().first { it.id == "bad" }
        assertEquals(Direction.CREDIT, fixed.direction)
        assertEquals(TxnKind.INCOME, fixed.kind)
        assertEquals("bank", fixed.possibleDuplicateOf) // offers Merge with the bank SMS credit
        assertTrue(fixed.needsReview)
        assertEquals(Direction.DEBIT, e.transactions().first { it.merchant == "you" }.direction) // hand-added stays
        e.mergeDuplicate("bad")
        assertEquals(1, e.transactions().count { it.direction == Direction.CREDIT && it.status != com.chamansahu.kuberlekh.core.model.TxnStatus.IGNORED })
    }
}

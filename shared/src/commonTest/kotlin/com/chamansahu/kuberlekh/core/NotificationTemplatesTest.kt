package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.model.Direction
import com.chamansahu.kuberlekh.core.model.RawEvent
import com.chamansahu.kuberlekh.core.model.SourceType
import com.chamansahu.kuberlekh.core.model.TxnKind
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
}

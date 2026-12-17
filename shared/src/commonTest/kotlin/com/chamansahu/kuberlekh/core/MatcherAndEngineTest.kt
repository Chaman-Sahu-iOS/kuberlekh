package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.categorize.Categories
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.TxnStatus
import com.chamansahu.kuberlekh.core.parse.DropReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MatcherAndEngineTest {
    private var id = 0
    private fun engine() = ExpenseEngine(ids = IdGenerator { "t${++id}" })

    @Test fun smsAndAppNotificationBecomeOneSpend() {
        val e = engine()
        assertIs<IngestResult.Created>(e.ingest(TestData.sms("VM-HDFCBK", TestData.HDFC_CC)))
        val merged = assertIs<IngestResult.Merged>(e.ingest(TestData.notif("in.swiggy.android", TestData.SWIGGY_NOTIF, TestData.T0 + 2_000)))
        assertEquals(1, e.transactions().size)
        assertEquals("Swiggy · Meghana Foods", merged.transaction.merchant)
        assertEquals("4521", merged.transaction.accountLast4)
        assertEquals(Categories.FOOD_DELIVERY, merged.transaction.categoryId)
        assertEquals(2, merged.transaction.sourceEventIds.size)
    }

    @Test fun sameReferenceMergesEvenIfMinutesApart() {
        val e = engine()
        e.ingest(TestData.sms("AD-HDFCBK-S", TestData.HDFC_UPI))
        assertIs<IngestResult.Merged>(e.ingest(TestData.sms("AD-HDFCBK-S", TestData.HDFC_UPI, TestData.T0 + 5 * 60_000)))
        assertEquals(1, e.transactions().size)
    }

    @Test fun twoSmsSameAmountDifferentCardsStaySeparate() {
        val e = engine()
        e.ingest(TestData.sms("VM-HDFCBK", TestData.HDFC_CC))
        e.ingest(TestData.sms("VM-HDFCBK", TestData.HDFC_CC.replace("4521", "9999"), TestData.T0 + 30_000))
        assertEquals(2, e.transactions().size)
        assertTrue(e.transactions().none { it.possibleDuplicateOf != null })
    }

    @Test fun twoNotificationsSameAmountAreFlaggedNotMerged() {
        val e = engine()
        e.ingest(TestData.notif("com.google.android.apps.nbu.paisa.user", TestData.GPAY_NOTIF))
        val r = assertIs<IngestResult.Created>(e.ingest(TestData.notif("com.google.android.apps.nbu.paisa.user", TestData.GPAY_NOTIF, TestData.T0 + 60_000)))
        assertNotNull(r.transaction.possibleDuplicateOf)
        assertTrue(r.transaction.needsReview)
    }

    @Test fun outsideTimeWindowIsNewSpend() {
        val e = engine()
        e.ingest(TestData.notif("in.swiggy.android", TestData.SWIGGY_NOTIF))
        assertIs<IngestResult.Created>(e.ingest(TestData.sms("VM-HDFCBK", TestData.HDFC_CC, TestData.T0 + 60 * 60_000)))
        assertEquals(2, e.transactions().size)
    }

    @Test fun otpNeverStored() {
        val e = engine()
        val r = assertIs<IngestResult.Dropped>(e.ingest(TestData.sms("VM-HDFCBK", TestData.OTP)))
        assertEquals(DropReason.OTP, r.reason)
        assertTrue(e.transactions().isEmpty())
    }

    @Test fun unknownFormatIsKeptForReviewNotGuessed() {
        val e = engine()
        assertIs<IngestResult.Unparsed>(e.ingest(TestData.sms("VM-NEWBNK", "Your account was debited for a purchase. Details in app.")))
        assertTrue(e.transactions().isEmpty())
    }

    @Test fun manualCashIsConfirmedAndCategorised() {
        val e = engine()
        val t = e.addManual(Money.rupees(150), "Ola auto", PaymentMode.CASH, TestData.T0)
        assertEquals(TxnStatus.CONFIRMED, t.status)
        assertEquals(Categories.TRANSPORT_CAB, t.categoryId)
    }

    @Test fun refundReducesSpend() {
        val e = engine()
        e.ingest(TestData.sms("JD-ICICIT", TestData.ICICI_CC))           // 1,299 spend
        e.ingest(TestData.sms("VM-HDFCBK", TestData.HDFC_CC))            // 486 spend
        e.ingest(TestData.sms("VM-HDFCBK", TestData.HDFC_REFUND, TestData.T0 + 86_400_000)) // 1,299 refund
        assertEquals(Money(48_600), e.spendBetween(TestData.T0 - 1, TestData.T0 + 2 * 86_400_000))
    }

    @Test fun lowConfidenceGoesToReview() {
        val e = engine()
        val r = assertIs<IngestResult.Created>(e.ingest(TestData.sms("VM-SOMEBK", TestData.GENERIC)))
        assertTrue(r.transaction.needsReview)
        assertEquals(1, e.toReview().size)
    }
}

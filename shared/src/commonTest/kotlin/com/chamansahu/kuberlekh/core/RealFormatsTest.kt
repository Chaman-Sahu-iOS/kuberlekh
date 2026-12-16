package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.model.Direction
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.core.parse.AlertParser
import com.chamansahu.kuberlekh.core.parse.DropReason
import com.chamansahu.kuberlekh.core.templates.BundledTemplates
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull

/** Formats seen in the family's real (masked) SMS, rewritten here with invented numbers. */
class RealFormatsTest {
    private val parser = AlertParser(BundledTemplates.load())

    @Test fun centralBankUpiDebit() {
        val a = assertNotNull(parser.parse(TestData.sms("AD-CENTBK-T", "A/c XX1111 debited by Rs. 231.00 via UPI with Ref No. 400000000001 Total Bal  Rs. 1000.00 Clr Bal  Rs. 1000.00. -CBoI")))
        assertEquals("centbk.upi.debit", a.templateId)
        assertEquals(Money(23_100), a.amount)
        assertEquals("400000000001", a.reference)
    }

    @Test fun centralBankPlainDebitGoesToReview() {
        val e = ExpenseEngine()
        val r = assertIs<IngestResult.Created>(e.ingest(TestData.sms("AX-CENTBK", "A/c 3XXXXX1111 debited by Rs. 603 Total Bal: Rs.  4,233.97 CR Clr Bal: Rs. 4,233.97 CR. -CBoI")))
        assertEquals(TxnKind.SPEND, r.transaction.kind)
        assertEquals("1111", r.transaction.accountLast4)
        assertEquals(true, r.transaction.needsReview)
    }

    @Test fun sbiCardSpendWithUpiRef() {
        val a = assertNotNull(parser.parse(TestData.sms("VA-SBICRD-S", "Rs.932.00 spent on your SBI Credit Card ending with 2222 at FLIPKARTPAYMENTS on 10-10-26 via UPI (Ref No. 400000000002). Trxn. not done by you?")))
        assertEquals("FLIPKARTPAYMENTS", a.counterparty)
        assertEquals("400000000002", a.reference)
        assertEquals(PaymentMode.CREDIT_CARD, a.mode)
    }

    @Test fun sbiCardReversalIsRefund() {
        val a = assertNotNull(parser.parse(TestData.sms("AD-SBICRD-S", "Rs.44.00 has been credited to your credit card ending with 2222 as reversal of UPI trxn. dated 10-12-26 at SHOPNAME (UPI Ref No. 400000000004) - SBI Card")))
        assertEquals(TxnKind.REFUND, a.kind)
        assertEquals(Direction.CREDIT, a.direction)
    }

    @Test fun pluxeeMealCard() {
        val a = assertNotNull(parser.parse(TestData.sms("JM-PLUXEE-S", "Rs. 367.00 spent from Pluxee  Meal Card wallet, card no.xx3333 on 15-12-2026 19:15:27 at SWIGGY INST . Avl bal Rs.1234.56. Not you call 18000000000")))
        assertEquals("SWIGGY INST", a.counterparty)
        assertEquals(PaymentMode.WALLET, a.mode)
    }

    @Test fun hdfcSecondSenderIdAndMultilineUpi() {
        val a = assertNotNull(parser.parse(TestData.sms("VM-HDFCBN", "Sent Rs.500.00\nFrom HDFC Bank A/C *6666\nTo ASHA STORES\nOn 30/10/26\nRef 400000000003\nNot You?")))
        assertEquals("ASHA STORES", a.counterparty)
        assertEquals("6666", a.accountLast4)
    }

    @Test fun cardBillPaymentIsNotSpendAndNeedsNoCategory() {
        val e = ExpenseEngine()
        val r = assertIs<IngestResult.Created>(e.ingest(TestData.sms("AX-ICICIT", "Payment of Rs 1,116.56 has been received on your ICICI Bank Credit Card XX5555 through Bharat Bill Payment System on 26-OCT-26.")))
        assertEquals(TxnKind.CARD_BILL_PAYMENT, r.transaction.kind)
        assertFalse(r.transaction.needsReview)
        assertEquals(Money.ZERO, e.spendBetween(0, Long.MAX_VALUE))
    }

    @Test fun moneyRequestsAndRemindersAreDroppedAsInformational() {
        val e = ExpenseEngine()
        listOf(
            "JM-PHONPE" to "MYJIO has requested money from you on PhonePe.Rs.197 will be debited from your account on approving the request",
            "AX-ICICIT" to "ICICI Bank Credit Card XX5555 Statement is sent to you. Total of Rs 1,116.56 or minimum of Rs 100.00 is due by 05-NOV-26.",
            "VM-HDFCBN" to "AutoPay Reminder! Your Credit Card 2124 bill Amt: Rs.1394 Will be deducted from HDFC Bank A/c 1602 On 05/JUL/2026. Ignore if paid.",
        ).forEach { (sender, text) ->
            val r = assertIs<IngestResult.Dropped>(e.ingest(TestData.sms(sender, text)))
            assertEquals(DropReason.INFORMATIONAL, r.reason)
        }
        assertEquals(0, e.transactions().size)
    }
}

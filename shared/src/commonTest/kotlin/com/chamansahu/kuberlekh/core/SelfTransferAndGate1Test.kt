package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.classify.SelfTransferDetector
import com.chamansahu.kuberlekh.core.model.Direction
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.core.parse.AlertParser
import com.chamansahu.kuberlekh.core.parse.DropReason
import com.chamansahu.kuberlekh.core.templates.BundledTemplates
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Self-transfers and the formats added to pass Gate 1. Invented names and numbers only. */
class SelfTransferAndGate1Test {
    private val parser = AlertParser(BundledTemplates.load())

    @Test fun paymentToOwnNameIsTransfer() {
        val e = ExpenseEngine(selfTransfer = SelfTransferDetector(listOf("Ravi Kumar")))
        val t = assertIs<IngestResult.Created>(e.ingest(TestData.sms("VM-HDFCBK", TestData.HDFC_UPI))).transaction
        assertEquals(TxnKind.TRANSFER, t.kind)
        assertFalse(t.needsReview)
        assertEquals(Money(0), e.spendBetween(0, Long.MAX_VALUE))
    }

    @Test fun paymentToSomeoneElseStaysSpend() {
        val e = ExpenseEngine(selfTransfer = SelfTransferDetector(listOf("Asha Verma")))
        val t = assertIs<IngestResult.Created>(e.ingest(TestData.sms("VM-HDFCBK", TestData.HDFC_UPI))).transaction
        assertEquals(TxnKind.SPEND, t.kind)
    }

    @Test fun ownerNameMatching() {
        val d = SelfTransferDetector(listOf("Asha Kumari Verma"))
        assertTrue(d.matchesOwnerName("ASHA KUMARI VERMA"))
        assertTrue(d.matchesOwnerName("Mrs Asha Kumari Verma"))
        assertTrue(d.matchesOwnerName("ASHA K VERMA"))
        assertFalse(d.matchesOwnerName("ASHA VERMA STORES PVT"))
        assertFalse(d.matchesOwnerName("ASHA"))
        assertFalse(SelfTransferDetector().matchesOwnerName("ASHA KUMARI VERMA"))
    }

    @Test fun settingNamesLaterReMarksDraftsButNotConfirmed() {
        val e = ExpenseEngine()
        val draft = assertIs<IngestResult.Created>(e.ingest(TestData.sms("VM-HDFCBK", TestData.HDFC_UPI))).transaction
        val confirmed = assertIs<IngestResult.Created>(e.ingest(TestData.sms("VM-HDFCBK",
            TestData.HDFC_UPI.replace("Rs.60.00", "Rs.75.00").replace("432198765432", "432198765433"), at = TestData.T0 + 3_600_000))).transaction
        e.confirm(confirmed.id, "food")
        assertEquals(1, e.setOwnerNames(listOf("  ravi   kumar ")))
        assertEquals(TxnKind.TRANSFER, e.transactions().single { it.id == draft.id }.kind)
        assertEquals(TxnKind.SPEND, e.transactions().single { it.id == confirmed.id }.kind)
        // New alerts use the names too.
        val next = assertIs<IngestResult.Created>(e.ingest(TestData.sms("VM-HDFCBK",
            TestData.HDFC_UPI.replace("Rs.60.00", "Rs.90.00").replace("432198765432", "432198765434"), at = TestData.T0 + 7_200_000))).transaction
        assertEquals(TxnKind.TRANSFER, next.kind)
    }

    @Test fun cleanNamesTrimsAndDropsDuplicates() {
        assertEquals(
            listOf("Asha Kumari Verma", "Ravi"),
            SelfTransferDetector.cleanNames(listOf(" Asha  Kumari Verma ", "ASHA KUMARI VERMA", "Ravi", "x", "  ")),
        )
    }

    @Test fun transferToOwnKnownAccountIsTransfer() {
        val e = ExpenseEngine()
        // An SBI alert tells us account 1234 is ours.
        e.ingest(TestData.sms("AD-SBIUPI", TestData.SBI_UPI))
        val t = assertIs<IngestResult.Created>(e.ingest(TestData.sms(
            "AD-PAYTMB", "Rs.633.91 sent to State Bank Of I - 1234 from your a/c. UPI Ref: 811111111111. Queries? Visit http://example.test :PPBL.",
            at = TestData.T0 + 3_600_000,
        ))).transaction
        assertEquals(TxnKind.TRANSFER, t.kind)
    }

    @Test fun unknownAccountStaysSpend() {
        val e = ExpenseEngine()
        val t = assertIs<IngestResult.Created>(e.ingest(TestData.sms(
            "AD-PAYTMB", "Rs.633.91 sent to State Bank Of I - 9876 from your a/c. UPI Ref: 811111111112. Queries? Visit http://example.test :PPBL.",
        ))).transaction
        assertEquals(TxnKind.SPEND, t.kind)
    }

    @Test fun hdfcCardRefund() {
        val a = assertNotNull(parser.parse(TestData.sms("VD-HDFCBK-S",
            "Alert! Rs. 231 refunded by PYU*MYNTRA DESIGNS PRI Bangalore IND on 29/NOV/2026 & adjusted against HDFC Bank Credit Card 4521 View updated balance here:https://example.test")))
        assertEquals("hdfc.cc.refund.v2", a.templateId)
        assertEquals(TxnKind.REFUND, a.kind)
        assertEquals(Direction.CREDIT, a.direction)
        assertEquals("4521", a.accountLast4)
        assertEquals(Money(23_100), a.amount)
    }

    @Test fun iciciAccountDebitOldFormat() {
        val a = assertNotNull(parser.parse(TestData.sms("VD-ICICIB",
            "ICICI Bank Acc XX123 debited Rs. 98.00 on 02-Oct-23 InfoBIL*IMB*51334.Avl Bal Rs. 1,000.00.To dispute call 1800000000 or SMS BLOCK 123 to 1800000000")))
        assertEquals("icici.acct.debit.v2", a.templateId)
        assertEquals("BIL*IMB*51334", a.counterparty)
        assertEquals(Money(9_800), a.amount)
    }

    @Test fun sbiCardSpendWithoutWith() {
        val a = assertNotNull(parser.parse(TestData.sms("VM-SBICRD-S",
            "Rs.2,345.40 spent on your SBI Credit Card ending 4321 at ASSPL on 18/10/26. Trxn. not done by you? Report at https://example.test")))
        assertEquals("sbicard.spend.v2", a.templateId)
        assertEquals("ASSPL", a.counterparty)
        assertEquals(Money(234_540), a.amount)
    }

    @Test fun payzappLoadAcrossLines() {
        val a = assertNotNull(parser.parse(TestData.sms("VM-PAYZAP",
            "Hey!\nCredited to PayZapp Prepaid Wallet\nAmount: Rs. 171.75\nDate&time: 11-05-2023 11:59:11\nPayZapp Prepaid Wallet balance: Rs. 171.75")))
        assertEquals("payzapp.wallet.load", a.templateId)
        assertEquals(TxnKind.TRANSFER, a.kind)
    }

    @Test fun rewardPointsAndFailedPaymentsAreNotTransactions() {
        val e = ExpenseEngine()
        assertIs<IngestResult.Dropped>(e.ingest(TestData.sms("JM-HDFCBK-S",
            "Reward Points Credited: 538 To HDFC Bank Credit Card 4521 On 03/DEC/2026 Towards EARNED 5% CASHBACK_SELECT MERCHANTS")))
        val r2 = assertIs<IngestResult.Dropped>(e.ingest(TestData.sms("VW-IPAYTM",
            "Payment of Rs. 566.00 at EXAMPLE STORE has failed. In case your money is debited, it will be automatically credited into your bank account within 7 days.")))
        assertEquals(DropReason.INFORMATIONAL, r2.reason)
    }
}

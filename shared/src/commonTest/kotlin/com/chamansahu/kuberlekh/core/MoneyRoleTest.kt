package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.insights.Insights
import com.chamansahu.kuberlekh.core.insights.MoneyRole
import com.chamansahu.kuberlekh.core.insights.amountSign
import com.chamansahu.kuberlekh.core.insights.moneyRole
import com.chamansahu.kuberlekh.core.insights.moneyTag
import com.chamansahu.kuberlekh.core.model.Direction
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.SourceType
import com.chamansahu.kuberlekh.core.model.Transaction
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.core.model.TxnStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What lists show for each kind; must agree with what Home/Insights count. */
class MoneyRoleTest {
    private fun t(dir: Direction, kind: TxnKind, status: TxnStatus = TxnStatus.CONFIRMED) = Transaction(
        id = "x", amount = Money(10_000), myShare = Money(10_000), direction = dir, kind = kind, mode = PaymentMode.UPI,
        accountLast4 = null, merchant = "SANJEET KUMAR", categoryId = null, occurredAtMillis = 0, status = status,
        sourceEventIds = emptyList(), sourceTypes = setOf(SourceType.SMS), reference = null, confidence = 0.95,
    )

    @Test fun moneyFromAFriendIsGreenPlusNeverASpend() {
        val r = t(Direction.CREDIT, TxnKind.INCOME)
        assertEquals(MoneyRole.RECEIVED, r.moneyRole())
        assertEquals("+", r.amountSign())
        assertEquals("Received", r.moneyTag())
        assertEquals(0L, Insights.spendEffect(r).paise)
    }

    @Test fun cardBillsTransfersAndNotASpendAreMarkedNotCounted() {
        listOf(
            t(Direction.DEBIT, TxnKind.CARD_BILL_PAYMENT) to "Card bill · not counted",
            t(Direction.DEBIT, TxnKind.TRANSFER) to "Transfer · not counted",
            t(Direction.CREDIT, TxnKind.TRANSFER) to "Transfer in · not counted",
            t(Direction.DEBIT, TxnKind.SPEND, TxnStatus.IGNORED) to "Not a spend",
        ).forEach { (txn, tag) ->
            assertEquals(MoneyRole.NOT_COUNTED, txn.moneyRole())
            assertEquals(tag, txn.moneyTag())
            assertEquals(0L, Insights.spendEffect(txn).paise)
        }
    }

    @Test fun spendsAndRefundsCount() {
        val s = t(Direction.DEBIT, TxnKind.SPEND)
        assertEquals(MoneyRole.SPEND, s.moneyRole()); assertNull(s.moneyTag()); assertEquals("", s.amountSign())
        val r = t(Direction.CREDIT, TxnKind.REFUND)
        assertEquals(MoneyRole.REFUND, r.moneyRole()); assertEquals("+", r.amountSign())
        assertEquals(-10_000L, Insights.spendEffect(r).paise)
    }
}

/** Fewer cards by learning from the user, never by guessing. */
class KeepReceivedTest {
    private fun credit(from: String, rupees: Int, n: Int) = TestData.sms("AD-HDFCBK",
        "Credit Alert! Rs.$rupees.00 credited to HDFC Bank A/c XX1111 on 23-11-26 from VPA $from (UPI 40000000000$n)", TestData.T0 + n * 3_600_000L)

    @Test fun keepingMoneyFromSomeoneOnceKeepsTheirLaterPaymentsWithoutACard() {
        val e = ExpenseEngine()
        val a = (e.ingest(credit("sanjeet.k@ybl", 500, 1)) as IngestResult.Created).transaction
        val b = (e.ingest(credit("sanjeet.k@ybl", 300, 2)) as IngestResult.Created).transaction
        e.ingest(credit("asha.r@okaxis", 200, 3))
        assertEquals(3, e.toReview().size) // nothing learned yet: every one asks
        assertEquals(1, e.keepReceived(a.id)) // b is kept too
        assertEquals(listOf("asha.r@okaxis"), e.toReview().map { it.merchant?.lowercase() })
        val later = (e.ingest(credit("sanjeet.k@ybl", 100, 4)) as IngestResult.Created).transaction
        assertEquals(TxnStatus.CONFIRMED, later.status)
        assertEquals(TxnStatus.CONFIRMED, e.transactions().first { it.id == b.id }.status)
    }
}

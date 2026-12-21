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
import kotlin.test.assertTrue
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

/** The user corrects the type on the detail screen; the payee's next one follows. */
class ChangeKindTest {
    private val refundSms = TestData.sms("VM-HDFCBK", "Rs.1,299.00 credited to HDFC Bank Card 4521 towards refund from AMAZON on 26-11-26")

    @Test fun notARefundStopsReducingSpendingAndIsRemembered() {
        val e = ExpenseEngine()
        val r = (e.ingest(refundSms) as IngestResult.Created).transaction
        assertEquals(TxnKind.REFUND, r.kind)
        assertEquals(true, e.changeKind(r.id, TxnKind.INCOME))
        val now = e.transactions().single()
        assertEquals(TxnKind.INCOME, now.kind)
        assertEquals(0L, com.chamansahu.kuberlekh.core.insights.Insights.spendEffect(now).paise)
        val next = (e.ingest(TestData.sms("VM-HDFCBK", "Rs.200.00 credited to HDFC Bank Card 4521 towards refund from AMAZON on 28-11-26", TestData.T0 + 86_400_000L)) as IngestResult.Created).transaction
        assertEquals(TxnKind.INCOME, next.kind)
    }

    @Test fun changesThatMakeNoSenseAreRefused() {
        val e = ExpenseEngine()
        val r = (e.ingest(refundSms) as IngestResult.Created).transaction
        assertEquals(false, e.changeKind(r.id, TxnKind.SPEND))
        assertEquals(TxnKind.REFUND, e.transactions().single().kind)
    }
}

/** What reduces spending: only money back from shops. Money from people never does. */
class WhatReducesSpendingTest {
    private fun upiIn(from: String, rupees: Int, n: Int) = TestData.sms("AD-HDFCBK",
        "Credit Alert! Rs.$rupees.00 credited to HDFC Bank A/c XX1111 on 23-11-26 from VPA $from (UPI 40000000000$n)", TestData.T0 + n * 60_000L)

    @Test fun friendPayingBackDoesNotShrinkSpending() {
        val e = ExpenseEngine()
        e.addManual(com.chamansahu.kuberlekh.core.model.Money(300_000), "Dinner", com.chamansahu.kuberlekh.core.model.PaymentMode.UPI, TestData.T0)
        val back = (e.ingest(upiIn("sanjeet.k@ybl", 2500, 1)) as IngestResult.Created).transaction
        assertEquals(TxnKind.INCOME, back.kind)
        val spent = e.transactions().fold(0L) { acc, t -> acc + Insights.spendEffect(t).paise }
        assertEquals(300_000L, spent) // ₹3,000 spent stays ₹3,000, not ₹500
    }

    @Test fun moneyBackFromAShopIsARefundAndReducesSpending() {
        val e = ExpenseEngine()
        val back = (e.ingest(upiIn("zepto.payments@ybl", 27, 2)) as IngestResult.Created).transaction
        assertEquals(TxnKind.REFUND, back.kind)
        assertEquals(-2_700L, Insights.spendEffect(back).paise)
    }

    @Test fun moneyFromAnInvestmentAppIsATransferNotCounted() {
        val e = ExpenseEngine()
        val back = (e.ingest(upiIn("groww.redeem@icici", 5000, 3)) as IngestResult.Created).transaction
        assertEquals(TxnKind.TRANSFER, back.kind)
        assertEquals(0L, Insights.spendEffect(back).paise)
    }
}

/** Every credit can have a category ("Money in"), learned from the user, never guessed. */
class MoneyInCategoryTest {
    private fun upiIn(from: String, rupees: Int, n: Int) = TestData.sms("AD-HDFCBK",
        "Credit Alert! Rs.$rupees.00 credited to HDFC Bank A/c XX1111 on 23-11-26 from VPA $from (UPI 40000000000$n)", TestData.T0 + n * 60_000L)

    @Test fun moneyFromAPersonWaitsForTheUserThenIsLearned() {
        val e = ExpenseEngine()
        val a = (e.ingest(upiIn("sanjeet.k@ybl", 2500, 1)) as IngestResult.Created).transaction
        assertNull(a.categoryId) // not guessed
        val b = (e.ingest(upiIn("sanjeet.k@ybl", 300, 2)) as IngestResult.Created).transaction
        e.keepReceived(a.id, com.chamansahu.kuberlekh.core.categorize.Categories.IN_PEOPLE)
        assertEquals(com.chamansahu.kuberlekh.core.categorize.Categories.IN_PEOPLE, e.transactions().first { it.id == b.id }.categoryId)
        val c = (e.ingest(upiIn("sanjeet.k@ybl", 100, 3)) as IngestResult.Created).transaction
        assertEquals(com.chamansahu.kuberlekh.core.categorize.Categories.IN_PEOPLE, c.categoryId)
        assertEquals(TxnStatus.CONFIRMED, c.status) // kept + categorised: no card
    }

    @Test fun moneyInCategoriesNeverShowInSpendPickersOrSpendTotals() {
        assertTrue(com.chamansahu.kuberlekh.core.categorize.CategoryCatalog.all.none { it.group == com.chamansahu.kuberlekh.core.categorize.CategoryCatalog.INCOME_GROUP })
        assertTrue(com.chamansahu.kuberlekh.core.categorize.CategoryCatalog.moneyIn.isNotEmpty())
        val e = ExpenseEngine()
        e.addManual(Money(300_000), "Dinner", PaymentMode.UPI, TestData.T0)
        val a = (e.ingest(upiIn("sanjeet.k@ybl", 2500, 1)) as IngestResult.Created).transaction
        e.keepReceived(a.id, com.chamansahu.kuberlekh.core.categorize.Categories.IN_PEOPLE)
        val d = com.chamansahu.kuberlekh.core.insights.CalendarMath.localDate(TestData.T0, 330)
        val r = com.chamansahu.kuberlekh.core.insights.MonthInsights.report(e.transactions(), d.year, d.month, TestData.T0 + 3_600_000L, 330)
        assertEquals(300_000L, r.total.paise)
        assertEquals(250_000L, r.moneyInTotal.paise)
        assertEquals("From friends & family", r.moneyIn.single().name)
    }
}

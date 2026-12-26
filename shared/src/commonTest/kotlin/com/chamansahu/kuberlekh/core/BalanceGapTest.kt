package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.match.BalanceGaps
import com.chamansahu.kuberlekh.core.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Spends with no SMS, found from the balance in the messages that still come. */
class BalanceGapTest {
    private val t0 = TestData.T0
    private val hour = 3_600_000L
    private var n = 0
    private fun txn(amountRs: Int, balanceRs: Int?, at: Long, dir: Direction = Direction.DEBIT, acct: String = "1234") = Transaction(
        id = "t" + (++n), amount = Money(amountRs * 100L), myShare = Money(amountRs * 100L), direction = dir,
        kind = if (dir == Direction.DEBIT) TxnKind.SPEND else TxnKind.INCOME, mode = PaymentMode.UPI, accountLast4 = acct,
        merchant = "Shop $n", categoryId = null, occurredAtMillis = at, status = TxnStatus.CONFIRMED,
        sourceEventIds = listOf("e$n"), sourceTypes = setOf(SourceType.SMS), reference = null, confidence = 1.0,
        institution = "Central Bank of India", balance = balanceRs?.let { Money(it * 100L) },
    )

    /** 25 clean steps: every balance explained by the spend before it. */
    private fun cleanTrail(start: Int = 50_000): MutableList<Transaction> {
        var bal = start; val out = ArrayList<Transaction>()
        for (i in 0 until 26) { val amt = 600 + i; bal -= amt; out += txn(amt, bal, t0 + i * hour) }
        return out
    }

    @Test fun aSpendWithNoSmsShowsAsAGap() {
        val list = cleanTrail()
        val last = list.last().balance!!.paise / 100
        // ₹340 paid by UPI with no SMS, then a ₹900 spend whose SMS carries the balance
        list += txn(900, (last - 340 - 900).toInt(), t0 + 40 * hour)
        val gaps = BalanceGaps.find(list)
        assertEquals(1, gaps.size)
        assertEquals(Money(34_000), gaps.single().amount)
        assertEquals("1234", gaps.single().accountLast4)
    }

    @Test fun smallSpendsWithoutBalanceStillCountAsRecorded() {
        val list = cleanTrail()
        val last = (list.last().balance!!.paise / 100).toInt()
        list += txn(120, null, t0 + 30 * hour)                 // recorded (e.g. typed by hand), no balance
        list += txn(900, last - 120 - 900, t0 + 40 * hour)
        assertTrue(BalanceGaps.find(list).isEmpty())
    }

    @Test fun aBankWhoseBalanceIsStaleNeverShowsGaps() {
        // the "balance" stays the same after spends (seen on real meal-card and card-limit SMS)
        val list = (0 until 30).map { txn(200 + it, 5_000, t0 + it * hour) }
        assertTrue(BalanceGaps.find(list).isEmpty())
    }

    @Test fun addingOrIgnoringAGapClearsIt() {
        val store = InMemoryTransactionStore()
        val list = cleanTrail(); val last = (list.last().balance!!.paise / 100).toInt()
        list += txn(900, last - 340 - 900, t0 + 40 * hour)
        list.forEach(store::upsert)
        val e = ExpenseEngine(store = store)
        val gap = e.balanceGaps().single()
        val added = e.addGapAsSpend(gap.id)!!
        assertEquals(GAP_NAME, added.merchant)
        assertEquals(Money(34_000), added.amount)
        assertTrue(e.balanceGaps().isEmpty())                // closed by the new entry
        e.delete(added.id)
        assertEquals(1, e.balanceGaps().size)                 // back once the entry is gone
        e.dismissGap(e.balanceGaps().single().id)
        assertTrue(e.balanceGaps().isEmpty())
    }
}

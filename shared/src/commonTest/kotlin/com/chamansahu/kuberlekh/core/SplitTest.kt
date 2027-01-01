package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.backup.BackupJson
import com.chamansahu.kuberlekh.core.insights.MoneyRole
import com.chamansahu.kuberlekh.core.insights.moneyRole
import com.chamansahu.kuberlekh.core.insights.moneyTag
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.core.split.SplitMath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Split with friends, offline: shares, your share in totals, settle-up, suggestions, backup. */
class SplitTest {
    private val H = 3_600_000L
    private val now = TestData.T0 + 48 * H

    private fun dinner(e: ExpenseEngine, rupees: Long = 1200) =
        e.addManual(Money.rupees(rupees), "Truffles", PaymentMode.UPI, TestData.T0, categoryId = "food.restaurants")

    private fun creditFrom(vpa: String, rupees: Int, n: Int) = TestData.sms("VM-HDFCBK",
        "Credit Alert! Rs.$rupees.00 credited to HDFC Bank A/c XX1111 on 23-11-26 from VPA $vpa (UPI 40000000010$n)", TestData.T0 + n * H)

    @Test fun equalSharesKeepOddPaiseWithYou() {
        assertEquals(listOf(Money(3333), Money(3333)), SplitMath.equalShares(Money(10000), 2))
        assertEquals(emptyList<Money>(), SplitMath.equalShares(Money(10000), 0))
    }

    @Test fun namesAreCheckedAndPeopleWithHistoryStay() {
        val e = ExpenseEngine()
        val rahul = e.addPerson("  Rahul   K ", now)!!
        assertEquals("Rahul K", rahul.name)
        assertNull(e.addPerson("rahul k", now))
        assertNotNull(e.personNameProblem(""))
        val t = dinner(e)
        assertNull(e.splitTransaction(t.id, mapOf(rahul.id to Money.rupees(400)), now))
        assertFalse(e.removePerson(rahul.id))
        val priya = e.addPerson("Priya", now)!!
        assertTrue(e.removePerson(priya.id))
    }

    @Test fun splitCountsOnlyYourShare() {
        val e = ExpenseEngine()
        val a = e.addPerson("Rahul", now)!!
        val b = e.addPerson("Priya", now)!!
        val t = dinner(e)
        assertNull(e.splitTransaction(t.id, mapOf(a.id to Money.rupees(400), b.id to Money.rupees(400)), now))
        val split = e.transactions().single()
        assertEquals(Money.rupees(400), split.myShare)
        assertEquals(SPLIT_MARK, split.splitId)
        assertEquals("Your share of ₹1,200", split.moneyTag())
        assertEquals(Money.rupees(400), e.spendBetween(0, Long.MAX_VALUE))
        assertEquals(Money.rupees(400), e.person(a.id)!!.balance)

        // Changing the split replaces it; removing it gives the whole spend back to you.
        assertNull(e.splitTransaction(t.id, mapOf(a.id to Money.rupees(600)), now))
        assertEquals(Money.rupees(600), e.transactions().single().myShare)
        assertEquals(Money.ZERO, e.person(b.id)!!.balance)
        assertNull(e.splitTransaction(t.id, emptyMap(), now))
        assertEquals(Money.rupees(1200), e.transactions().single().myShare)
        assertNull(e.transactions().single().splitId)
        assertEquals(Money.ZERO, e.person(a.id)!!.balance)
    }

    @Test fun badSplitsAreRefused() {
        val e = ExpenseEngine()
        val a = e.addPerson("Rahul", now)!!
        val t = dinner(e, 100)
        assertNotNull(e.splitTransaction(t.id, mapOf(a.id to Money.rupees(101)), now))
        assertNotNull(e.splitTransaction(t.id, mapOf(a.id to Money.ZERO), now))
        assertNotNull(e.splitTransaction(t.id, mapOf("nobody" to Money.rupees(10)), now))
        val got = e.addManualReceived(Money.rupees(50), "Dad", PaymentMode.CASH, TestData.T0)
        assertNotNull(e.splitTransaction(got.id, mapOf(a.id to Money.rupees(10)), now))
        assertEquals(Money.rupees(100), e.transactions().first { it.id == t.id }.myShare)
    }

    @Test fun paidForMeAddsSpendAndWhatYouOwe() {
        val e = ExpenseEngine()
        val a = e.addPerson("Rahul", now)!!
        val t = e.addPaidForMe(a.id, Money.rupees(300), "Lunch", TestData.T0, now)!!
        assertEquals(Money.rupees(300), e.spendBetween(0, Long.MAX_VALUE))
        assertEquals(Money.rupees(-300), e.person(a.id)!!.balance)
        assertFalse(e.canSplit(t))
        // Fixing the amount fixes what you owe.
        e.edit(t.id, ExpenseEngine.Edit(amount = Money.rupees(350)))
        assertEquals(Money.rupees(-350), e.person(a.id)!!.balance)
    }

    @Test fun settleByHandAndUndo() {
        val e = ExpenseEngine()
        val a = e.addPerson("Rahul", now)!!
        e.splitTransaction(dinner(e).id, mapOf(a.id to Money.rupees(600)), now)
        val s = e.settle(a.id, Money.rupees(200), theyPaid = true, nowMillis = now)!!
        assertEquals(Money.rupees(400), e.person(a.id)!!.balance)
        e.undoSettle(s, now)
        assertEquals(Money.rupees(600), e.person(a.id)!!.balance)
        // Never more than is owed, and never the wrong way round.
        assertNull(e.settle(a.id, Money.rupees(601), theyPaid = true, nowMillis = now))
        assertNull(e.settle(a.id, Money.rupees(100), theyPaid = false, nowMillis = now))
        assertEquals("Rahul owes you only ₹600.", e.settleProblem(a.id, Money.rupees(601), theyPaid = true))
    }

    @Test fun matchingPaymentIsSuggestedAndSettlingStopsItCountingAsMoneyIn() {
        val e = ExpenseEngine()
        val a = e.addPerson("Rahul", now)!!
        e.splitTransaction(dinner(e).id, mapOf(a.id to Money.rupees(400)), now)
        val other = e.ingest(creditFrom("someone@ybl", 999, 1)) as IngestResult.Created
        val back = (e.ingest(creditFrom("rahul.k@ybl", 400, 2)) as IngestResult.Created).transaction
        assertEquals(MoneyRole.RECEIVED, back.moneyRole())

        val s = e.settleSuggestions(now).single()
        assertEquals(back.id, s.payment.id)
        assertTrue(s.theyPaid)
        assertEquals(listOf(a.id), s.people.map { it.person.id })

        val settled = e.settle(a.id, back.amount, theyPaid = true, nowMillis = now, paymentId = back.id)!!
        val paid = e.transactions().first { it.id == back.id }
        assertEquals(TxnKind.TRANSFER, paid.kind)
        assertEquals(SETTLE_MARK, paid.splitId)
        assertEquals("Settle-up · not counted", paid.moneyTag())
        assertFalse(paid.needsReview)
        assertEquals(Money.ZERO, e.person(a.id)!!.balance)
        assertTrue(e.settleSuggestions(now).isEmpty())
        assertTrue(e.transactions().any { it.id == other.transaction.id })

        // Undo puts the payment back exactly as it was.
        e.undoSettle(settled, now)
        assertEquals(back, e.transactions().first { it.id == back.id })
        // "No" is remembered.
        e.dismissSettleSuggestion(back.id)
        assertTrue(e.settleSuggestions(now).isEmpty())
    }

    @Test fun deletingASplitSpendRemovesItsSharesAndUndoBringsThemBack() {
        val e = ExpenseEngine()
        val a = e.addPerson("Rahul", now)!!
        val t = dinner(e)
        e.splitTransaction(t.id, mapOf(a.id to Money.rupees(400)), now)
        val gone = e.delete(t.id)!!
        assertEquals(Money.ZERO, e.person(a.id)!!.balance)
        e.undoDelete(gone)
        assertEquals(Money.rupees(400), e.person(a.id)!!.balance)
        assertEquals(Money.rupees(800), e.transactions().single().myShare)
    }

    @Test fun shareTextShowsRowsSinceLastSettledAndTotal() {
        val e = ExpenseEngine()
        val a = e.addPerson("Rahul", now)!!
        e.splitTransaction(dinner(e).id, mapOf(a.id to Money.rupees(400)), now)
        e.settle(a.id, Money.rupees(400), theyPaid = true, nowMillis = now, atMillis = TestData.T0 + H)
        val cab = e.addManual(Money.rupees(500), "Uber", PaymentMode.UPI, TestData.T0 + 2 * H)
        e.splitTransaction(cab.id, mapOf(a.id to Money.rupees(250)), now)
        val text = e.shareText(a.id) { "d" }!!
        assertTrue(text.startsWith("Hi Rahul"))
        assertTrue("Uber: your share ₹250" in text)
        assertFalse("Truffles" in text)
        assertTrue(text.contains("Total: you owe me ₹250"))
    }

    @Test fun backupKeepsPeopleAndHisaab() {
        val e = ExpenseEngine()
        val a = e.addPerson("Rahul", now)!!
        e.splitTransaction(dinner(e).id, mapOf(a.id to Money.rupees(400)), now)
        e.settle(a.id, Money.rupees(100), theyPaid = true, nowMillis = now)
        val json = BackupJson.encode(e.backupData(emptyList(), now))
        val restored = ExpenseEngine()
        restored.restoreBackup(BackupJson.decode(json))
        assertEquals(Money.rupees(300), restored.person(a.id)!!.balance)
        assertEquals(Money.rupees(800), restored.transactions().single().myShare)

        restored.deleteAllData()
        assertTrue(restored.people().isEmpty())
    }

    @Test fun payerNameMakesSettleUpQuestionsMoreAccurate() {
        assertTrue(SplitMath.nameMatches("Rahul", "VPA rahul.k@ybl"))
        assertTrue(SplitMath.nameMatches("Rahul Kumar", "RAHUL K SHARMA"))
        assertTrue(SplitMath.nameMatches("Priya", "PRIYANKA S")) // 4+ letters, one starts with the other
        assertFalse(SplitMath.nameMatches("Raj", "RAJESH STORES")) // too short to guess
        assertFalse(SplitMath.nameMatches("Rahul", "VPA zepto.payments@ybl"))
        assertFalse(SplitMath.nameMatches("Amit Kumar", "SUNIL KUMAR")) // common surname words don't count

        val e = ExpenseEngine()
        val rahul = e.addPerson("Rahul", now)!!
        val priya = e.addPerson("Priya", now)!!
        e.splitTransaction(dinner(e).id, mapOf(rahul.id to Money.rupees(400), priya.id to Money.rupees(400)), now)
        // Rahul pays back part of it: no amount match, but his name is on the payment.
        e.ingest(creditFrom("rahul.k@ybl", 250, 1))
        val q = e.settleSuggestions(now).single()
        assertTrue(q.nameMatched)
        assertEquals(listOf(rahul.id), q.people.map { it.person.id })
        // ₹400 from an unknown payer: both owe ₹400, so both are asked about (amount only).
        e.ingest(creditFrom("someone.else@ybl", 400, 2))
        val amountOnly = e.settleSuggestions(now).first { !it.nameMatched }
        assertEquals(setOf(rahul.id, priya.id), amountOnly.people.map { it.person.id }.toSet())
        // The screen says why.
        val ui = com.chamansahu.kuberlekh.core.app.UiCore(e, 330)
        val qs = ui.split.people(now).questions
        assertTrue(qs.any { it.hint == "The name on the payment matches Rahul." && it.title.contains("from") })
    }
}

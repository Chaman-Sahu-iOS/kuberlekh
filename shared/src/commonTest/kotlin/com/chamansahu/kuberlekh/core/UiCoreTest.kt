package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.app.ReviewKind
import com.chamansahu.kuberlekh.core.app.Tone
import com.chamansahu.kuberlekh.core.app.UiCore
import com.chamansahu.kuberlekh.core.app.UiFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The display layer the iPhone screens use: same words and numbers as Android. */
class UiCoreTest {
    private val ist = 330
    private val h = 3_600_000L

    private fun sbi(payee: String, rupees: Int, n: Int) =
        TestData.sms("AD-SBIUPI", "Dear UPI user A/C X1234 debited by $rupees.0 on date 21Nov26 trf to $payee Refno 7321000000$n If not u? call 1800000000. -SBI", TestData.T0 + n * h)

    @Test fun datesAndNamesMatchAndroid() {
        // 2025-11-20 23:42 IST was a Thursday.
        val at = 1_763_734_323_000L
        assertEquals("Thu, 20 Nov", UiFormat.day(at - 20 * h, ist))
        assertEquals("Fri, 21 Nov", UiFormat.day(at + 4 * h, ist))
        assertEquals("Swiggy · Meghana Foods", UiFormat.prettyMerchant("SWIGGY · Meghana Foods"))
        assertEquals("ravi@okaxis", UiFormat.prettyMerchant("ravi@okaxis"))
        assertEquals("Unknown payee", UiFormat.prettyMerchant(null))
        assertEquals("00:00", UiFormat.time(0L - ist * 60_000L, ist))
    }

    @Test fun newPayeeIsReviewedAndLearnedWithNotice() {
        val e = ExpenseEngine()
        val ui = UiCore(e, ist)
        e.ingest(sbi("SAGAR STORES", 60, 1))
        val now = TestData.T0 + 2 * h
        val a = ui.activity(now)
        assertEquals(1, a.reviewCount)
        val card = a.cards.single()
        assertEquals(ReviewKind.CATEGORY, card.kind)
        assertTrue(card.reason.startsWith("First time paying Sagar Stores"))
        assertEquals(6, card.quick.size)
        ui.confirmWithCategory(card.txn.id, "groceries.daily")
        val n = assertNotNull(ui.takeNotice())
        assertTrue(n.text.startsWith("Saved. Future Sagar Stores spends"))
        assertEquals(false, n.canUndo)
        assertNull(ui.takeNotice())
        assertEquals(0, ui.activity(now).reviewCount)
        // Next payment to the same shop goes straight in.
        e.ingest(sbi("SAGAR STORES", 80, 2))
        assertEquals(0, ui.activity(now + h).reviewCount)
    }

    @Test fun deleteAndIgnoreCanBeUndone() {
        val e = ExpenseEngine()
        val ui = UiCore(e, ist)
        e.ingest(sbi("SAGAR STORES", 60, 1))
        val id = e.transactions().single().id
        ui.delete(id)
        assertTrue(assertNotNull(ui.takeNotice()).canUndo)
        assertEquals(0, ui.count())
        ui.undo()
        assertEquals(1, ui.count())
        ui.ignore(id)
        assertTrue(assertNotNull(ui.takeNotice()).canUndo)
        assertEquals(Tone.MUTED, ui.row(e.transactions().single()).tone)
        ui.undo()
        assertEquals(1, ui.activity(TestData.T0 + 2 * h).reviewCount) // back in To review, as it was
    }

    @Test fun addScreenSavesSpendAndReceived() {
        val e = ExpenseEngine()
        val ui = UiCore(e, ist)
        val q = ui.parseQuickEntry("200 sabzi cash")
        assertEquals("200", q.amountText)
        assertEquals("CASH", q.mode)
        ui.addEntry(ui.keypadPaise(q.amountText), q.note, q.mode, q.categoryId ?: "", false, TestData.T0)
        ui.addEntry(50_000, "Papa", "CASH", "", true, TestData.T0 + h)
        val rows = e.transactions().map(ui::row)
        assertEquals(listOf("+₹500", "₹200"), rows.map { it.amount })
        assertEquals(listOf(Tone.IN, Tone.SPEND), rows.map { it.tone })
        assertEquals("Saved as money received. It isn't counted as spending.", ui.takeNotice()?.text)
        assertEquals(0L, ui.keypadPaise("."))
        assertEquals("12.5", ui.keypadPress("12", ".").let { ui.keypadPress(it, "5") })
    }

    @Test fun searchAndDetail() {
        val e = ExpenseEngine()
        val ui = UiCore(e, ist)
        e.ingest(sbi("SAGAR STORES", 60, 1))
        e.ingest(sbi("UDUPI CAFE", 240, 2))
        val s = ui.search("sagar", "", "", "", false)
        assertEquals("1 result · ₹60 spent", s.title)
        val d = assertNotNull(ui.detail(s.rows.single().id, TestData.T0))
        assertEquals("Sagar Stores", d.name)
        assertEquals("To review", d.status)
        assertEquals("notSpend", d.secondaryAction)
        assertEquals(false, d.manual)
        ui.saveEdit(d.id, "Sagar", "groceries.daily", "lunch", "", 0, true)
        val after = assertNotNull(ui.detail(d.id, TestData.T0))
        assertEquals("Sagar", after.title)
        assertEquals("lunch", after.note)
        assertEquals("Confirmed", after.status)
        assertEquals(12, ui.monthOptions(TestData.T0).size)
        assertEquals("2025-11", ui.monthOptions(TestData.T0).first().key)
    }

    @Test fun homeShowsTotalsAndBackupNudgeRule() {
        val e = ExpenseEngine()
        val ui = UiCore(e, ist)
        repeat(20) { e.ingest(sbi("SHOP$it", 10, it + 1)) }
        val now = TestData.T0 + 30 * h
        val home = ui.home(now, 0L)
        assertNotNull(home.backupNudge)
        assertNull(ui.home(now, now - h).backupNudge)
        assertTrue(home.bars.isNotEmpty())
        assertEquals(20, home.toReviewCount)
    }

    @Test fun insightsForTheMonth() {
        val e = ExpenseEngine()
        val ui = UiCore(e, ist)
        e.ingest(sbi("SAGAR STORES", 60, 1))
        e.ingest(sbi("UDUPI CAFE", 240, 2))
        ui.addEntry(50_000, "Papa", "CASH", "", true, TestData.T0 + 3 * h)
        val now = TestData.T0 + 5 * h
        val (y, m) = ui.currentMonthKey(now).split("-").map { it.toInt() }
        val i = ui.insights(y, m, now)
        assertEquals("₹300", i.total)
        assertEquals("Spent so far", i.spentLabel)
        assertEquals(false, i.canGoNext)
        assertEquals(6, i.trend.size)
        assertTrue(i.trend.last().selected)
        assertEquals(2, i.payees.size)
        assertEquals("Udupi Cafe", i.payees.first().name)
        assertEquals(1, i.payees.first().rows.size)
        assertEquals("+₹500", i.moneyInTotal)
        assertTrue(i.groups.sumOf { it.share } in 0.99..1.01)
        assertEquals(i.days.size, i.paceNow.size)
        assertTrue(ui.insights(y, m - 1, now).canGoNext)
    }
}

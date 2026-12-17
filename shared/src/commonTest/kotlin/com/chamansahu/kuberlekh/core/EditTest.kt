package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.categorize.Categories
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.TxnStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The transaction detail screen: rename, category, note, amount/date for own entries, delete. */
class EditTest {
    private val H = 3_600_000L
    private fun sbiTo(payee: String, rupees: Int, n: Int) =
        TestData.sms("AD-SBIUPI", "Dear UPI user A/C X1234 debited by $rupees.0 on date 21Nov26 trf to $payee Refno 7321000000$n If not u? call 1800000000. -SBI", TestData.T0 + n * H)

    @Test fun renameAppliesToPastAndFuturePayments() {
        val e = ExpenseEngine()
        val a = (e.ingest(sbiTo("B121 SECTOR 5", 60, 1)) as IngestResult.Created).transaction
        e.ingest(sbiTo("B121 SECTOR 5", 62, 2))
        assertEquals(1, e.edit(a.id, ExpenseEngine.Edit(merchant = "Milk vendor")))
        assertTrue(e.transactions().all { it.merchant == "Milk vendor" })
        val later = (e.ingest(sbiTo("B121 SECTOR 5", 58, 3)) as IngestResult.Created).transaction
        assertEquals("Milk vendor", later.merchant)
    }

    @Test fun categoryAfterRenameStillMatchesTheBankName() {
        val e = ExpenseEngine()
        val a = (e.ingest(sbiTo("B121 SECTOR 5", 60, 1)) as IngestResult.Created).transaction
        e.edit(a.id, ExpenseEngine.Edit(merchant = "Milk vendor"))
        e.edit(a.id, ExpenseEngine.Edit(categoryId = Categories.GROCERIES_DAILY))
        val later = (e.ingest(sbiTo("B121 SECTOR 5", 58, 2)) as IngestResult.Created).transaction
        assertEquals(Categories.GROCERIES_DAILY, later.categoryId)
        assertFalse(later.needsReview)
    }

    @Test fun renameOnlyThisOne() {
        val e = ExpenseEngine()
        val a = (e.ingest(sbiTo("RAVI KUMAR", 60, 1)) as IngestResult.Created).transaction
        val b = (e.ingest(sbiTo("RAVI KUMAR", 80, 2)) as IngestResult.Created).transaction
        assertEquals(0, e.edit(a.id, ExpenseEngine.Edit(merchant = "Ravi (rent share)", rememberName = false)))
        assertEquals("RAVI KUMAR", e.transactions().single { it.id == b.id }.merchant)
    }

    @Test fun noteAndConfirm() {
        val e = ExpenseEngine()
        val a = (e.ingest(sbiTo("SAGAR STORES", 60, 1)) as IngestResult.Created).transaction
        e.edit(a.id, ExpenseEngine.Edit(note = "  Diwali sweets "))
        val t = e.transactions().single()
        assertEquals("Diwali sweets", t.note)
        assertEquals(TxnStatus.CONFIRMED, t.status)
        e.edit(a.id, ExpenseEngine.Edit(note = ""))
        assertNull(e.transactions().single().note)
    }

    @Test fun amountAndDateOnlyForOwnEntries() {
        val e = ExpenseEngine()
        val bank = (e.ingest(sbiTo("SAGAR STORES", 60, 1)) as IngestResult.Created).transaction
        e.edit(bank.id, ExpenseEngine.Edit(amount = Money(1)))
        assertEquals(Money(6_000), e.transactions().single { it.id == bank.id }.amount)

        val cash = e.addManual(Money(15_000), "Auto", PaymentMode.CASH, TestData.T0)
        e.edit(cash.id, ExpenseEngine.Edit(amount = Money(12_000), occurredAtMillis = TestData.T0 - 24 * H))
        val c = e.transactions().single { it.id == cash.id }
        assertEquals(Money(12_000), c.amount)
        assertEquals(Money(12_000), c.myShare)
        assertEquals(TestData.T0 - 24 * H, c.occurredAtMillis)
    }

    @Test fun deleteOnlyOwnEntries() {
        val e = ExpenseEngine()
        val bank = (e.ingest(sbiTo("SAGAR STORES", 60, 1)) as IngestResult.Created).transaction
        val cash = e.addManual(Money(15_000), "Auto", PaymentMode.CASH, TestData.T0)
        assertFalse(e.deleteManual(bank.id))
        assertTrue(e.deleteManual(cash.id))
        assertEquals(listOf(bank.id), e.transactions().map { it.id })
    }

    @Test fun notASpendCanBeUndone() {
        val e = ExpenseEngine()
        val a = (e.ingest(sbiTo("SAGAR STORES", 60, 1)) as IngestResult.Created).transaction
        e.ignore(a.id)
        assertEquals(TxnStatus.IGNORED, e.transactions().single().status)
        e.restore(a.id)
        assertEquals(TxnStatus.CONFIRMED, e.transactions().single().status)
    }

    @Test fun undoPutsAReviewItemBackInReview() {
        val e = ExpenseEngine()
        val a = (e.ingest(sbiTo("SAGAR STORES", 60, 1)) as IngestResult.Created).transaction
        assertTrue(a.needsReview)
        e.ignore(a.id)
        assertTrue(e.toReview().isEmpty())
        e.restore(a.id, a.status)
        assertEquals(listOf(a.id), e.toReview().map { it.id })
    }
}

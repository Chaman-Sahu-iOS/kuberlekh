package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.backup.BackupJson
import com.chamansahu.kuberlekh.core.categorize.Categories
import com.chamansahu.kuberlekh.core.categorize.CategoryCatalog
import com.chamansahu.kuberlekh.core.categorize.InMemoryCategoryRuleStore
import com.chamansahu.kuberlekh.core.model.Direction
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.SourceType
import com.chamansahu.kuberlekh.core.model.Transaction
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.core.model.TxnStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** End-to-end cases across features (learning, backup, categories, self-transfer, old data). */
class ScenarioTest {
    private fun upiIn(from: String, rupees: Int, n: Int) = TestData.sms("AD-HDFCBK",
        "Credit Alert! Rs.$rupees.00 credited to HDFC Bank A/c XX1111 on 23-11-26 from VPA $from (UPI 40000000000$n)", TestData.T0 + n * 60_000L)

    @Test fun everythingLearnedSurvivesBackupAndRestore() {
        val e = ExpenseEngine()
        val a = (e.ingest(upiIn("sanjeet.k@ybl", 500, 1)) as IngestResult.Created).transaction
        e.keepReceived(a.id, Categories.IN_PEOPLE)
        val json = BackupJson.encode(e.backupData(emptyList(), TestData.T0))

        val fresh = ExpenseEngine(rules = InMemoryCategoryRuleStore())
        fresh.restoreBackup(BackupJson.decode(json))
        val next = (fresh.ingest(upiIn("sanjeet.k@ybl", 200, 2)) as IngestResult.Created).transaction
        assertEquals(TxnStatus.CONFIRMED, next.status)
        assertEquals(Categories.IN_PEOPLE, next.categoryId)
    }

    @Test fun editingAMoneyInCategoryOnTheDetailScreenIsLearnedForThatPayer() {
        val e = ExpenseEngine()
        val a = (e.ingest(upiIn("acme.payroll@hdfc", 50_000, 1)) as IngestResult.Created).transaction
        e.edit(a.id, ExpenseEngine.Edit(categoryId = Categories.IN_SALARY))
        val next = (e.ingest(upiIn("acme.payroll@hdfc", 50_000, 2)) as IngestResult.Created).transaction
        assertEquals(Categories.IN_SALARY, next.categoryId)
        // Paying the same name is still a spend with its own category rules.
        assertTrue(CategoryCatalog.all.none { it.id == Categories.IN_SALARY })
    }

    @Test fun deletingAnOwnMoneyInCategoryClearsItEverywhere() {
        val e = ExpenseEngine()
        val rent = assertNotNull(e.addCategory("Rent from tenant", CategoryCatalog.INCOME_GROUP))
        assertTrue(CategoryCatalog.moneyIn.any { it.id == rent.id })
        assertTrue(CategoryCatalog.all.none { it.id == rent.id })
        val a = (e.ingest(upiIn("tenant.r@ybl", 15_000, 1)) as IngestResult.Created).transaction
        e.keepReceived(a.id, rent.id)
        assertEquals(1, e.deleteCategory(rent.id))
        assertNull(e.transactions().single().categoryId)
        assertNull((e.ingest(upiIn("tenant.r@ybl", 15_000, 2)) as IngestResult.Created).transaction.categoryId)
    }

    @Test fun moneyFromYourOwnAccountIsATransferWithItsCategoryAndNoCard() {
        val e = ExpenseEngine()
        e.setOwnerNames(listOf("Chaman Lal Sahu"))
        val sms = TestData.sms("AD-CENTBK-T",
            "A/c XX1234 credited by Rs.5000.00 on 23112026 via UPI from CHAMAN LAL SAHU via Ref No. 400000000077. -CBoI")
        val t = (e.ingest(sms) as IngestResult.Created).transaction
        assertEquals(TxnKind.TRANSFER, t.kind)
        assertEquals(Categories.IN_OWN, t.categoryId)
        assertTrue(!t.needsReview)
    }

    @Test fun oldConfirmedCreditsLoseSpendCategoriesAtStart() {
        val store = InMemoryTransactionStore()
        store.upsert(Transaction(
            id = "old", amount = Money(2_700), myShare = Money(2_700), direction = Direction.CREDIT, kind = TxnKind.INCOME,
            mode = PaymentMode.UPI, accountLast4 = null, merchant = "RAVI KUMAR", categoryId = Categories.FOOD_DELIVERY,
            occurredAtMillis = TestData.T0, status = TxnStatus.CONFIRMED, sourceEventIds = listOf("x"),
            sourceTypes = setOf(SourceType.SMS), reference = null, confidence = 0.9,
        ))
        val e = ExpenseEngine(store = store)
        e.refreshDrafts()
        assertNull(e.transactions().single().categoryId)
        val d = com.chamansahu.kuberlekh.core.insights.CalendarMath.localDate(TestData.T0, 330)
        val r = com.chamansahu.kuberlekh.core.insights.MonthInsights.report(e.transactions(), d.year, d.month, TestData.T0 + 1, 330)
        assertEquals("Not sorted yet", r.moneyIn.single().name)
    }

    @Test fun deletedMoneyReceivedStaysDeletedOnReimport() {
        val e = ExpenseEngine()
        val sms = upiIn("sanjeet.k@ybl", 500, 1).copy(id = "sms-same")
        val a = (e.ingest(sms) as IngestResult.Created).transaction
        e.delete(a.id)
        assertTrue(e.ingest(sms) is IngestResult.Dropped) // "Import last 6 months" reads the same SMS again
        assertTrue(e.toReview().isEmpty())
    }

    @Test fun spendAndMoneyInCategoriesNeverMix() {
        val e = ExpenseEngine()
        val a = (e.ingest(upiIn("ravi.k@ybl", 500, 1)) as IngestResult.Created).transaction
        e.edit(a.id, ExpenseEngine.Edit(categoryId = Categories.FOOD_DELIVERY)) // stale spend pick on money in
        assertNull(e.transactions().single().categoryId)
        assertNull((e.ingest(upiIn("ravi.k@ybl", 100, 2)) as IngestResult.Created).transaction.categoryId) // nothing learned
        val cash = e.addManual(Money(5_000), "Tea", PaymentMode.CASH, TestData.T0)
        e.edit(cash.id, ExpenseEngine.Edit(categoryId = Categories.IN_SALARY))
        assertNull(e.transactions().first { it.id == cash.id }.categoryId)
    }
}

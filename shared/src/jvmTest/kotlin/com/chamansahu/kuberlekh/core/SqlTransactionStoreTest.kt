package com.chamansahu.kuberlekh.core

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.SourceType
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.core.storage.SqlCategoryRuleStore
import com.chamansahu.kuberlekh.core.storage.SqlPendingAlertStore
import com.chamansahu.kuberlekh.core.match.Enricher
import com.chamansahu.kuberlekh.core.storage.SqlTransactionStore
import com.chamansahu.kuberlekh.core.storage.SqlSplitStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Storage round-trips on real SQLite (plain, in memory). Encryption is the driver's job and is tested on device. */
class SqlTransactionStoreTest {
    private fun newDriver() = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { SqlTransactionStore.createSchema(it) }

    @Test fun everyFieldSurvivesAReload() {
        val driver = newDriver()
        val engine = ExpenseEngine(store = SqlTransactionStore(driver))
        engine.ingest(TestData.sms("VM-HDFCBK", TestData.HDFC_CC))
        engine.ingest(TestData.notif("in.swiggy.android", TestData.SWIGGY_NOTIF, TestData.T0 + 60_000))
        engine.addManual(Money(15_000), "Auto", PaymentMode.CASH, TestData.T0, "transport.cab")
        val before = engine.transactions()

        val reopened = ExpenseEngine(store = SqlTransactionStore(driver)).transactions()
        assertEquals(before.toSet(), reopened.toSet())
        val swiggy = reopened.single { it.mode == PaymentMode.CREDIT_CARD }
        assertEquals(setOf(SourceType.SMS, SourceType.NOTIFICATION), swiggy.sourceTypes)
        assertEquals(2, swiggy.sourceEventIds.size)
    }

    @Test fun updatesAndDeleteAll() {
        val driver = newDriver()
        val engine = ExpenseEngine(store = SqlTransactionStore(driver))
        val t = (engine.ingest(TestData.sms("VM-HDFCBK", TestData.HDFC_UPI)) as IngestResult.Created).transaction
        engine.confirm(t.id, "food.eating_out")
        engine.setOwnerNames(emptyList())
        val again = ExpenseEngine(store = SqlTransactionStore(driver)).transactions().single()
        assertEquals("food.eating_out", again.categoryId)
        assertEquals(TxnKind.SPEND, again.kind)

        engine.deleteAllData()
        assertTrue(ExpenseEngine(store = SqlTransactionStore(driver)).transactions().isEmpty())
    }

    @Test fun learnedRulesSurviveAReload() {
        val driver = newDriver()
        val engine = ExpenseEngine(store = SqlTransactionStore(driver), rules = SqlCategoryRuleStore(driver) { 0L })
        val t = (engine.ingest(TestData.sms("AD-SBIUPI", TestData.SBI_UPI)) as IngestResult.Created).transaction
        engine.confirmAndLearn(t.id, "food.eating_out")

        val reopened = ExpenseEngine(store = SqlTransactionStore(driver), rules = SqlCategoryRuleStore(driver) { 0L })
        val next = (reopened.ingest(TestData.sms("AD-SBIUPI", TestData.SBI_UPI.replace("240.0", "99.0").replace("432112345678", "432112345679"),
            TestData.T0 + 7_200_000)) as IngestResult.Created).transaction
        assertEquals("food.eating_out", next.categoryId)
    }

    @Test fun waitingMerchantMessagesSurviveAReload() {
        val driver = newDriver()
        fun engine() = ExpenseEngine(store = SqlTransactionStore(driver), enricher = Enricher(pending = SqlPendingAlertStore(driver)))
        val swiggyPaid = "Payment Confirmed! Your Swiggy Order #100000000000001 of Rs. 240.0 was successfully paid on 21/11/2026 at 09:14 PM. Txn ID: 500000000001. Enjoy your order!"
        assertTrue(engine().ingest(TestData.sms("VM-SWIGGY", swiggyPaid, at = TestData.T0 - 60_000)) is IngestResult.Held)
        val t = (engine().ingest(TestData.sms("AD-SBIUPI", TestData.SBI_UPI)) as IngestResult.Created).transaction
        assertEquals("Swiggy · UDUPI CAFE", t.merchant)
        assertTrue(SqlPendingAlertStore(driver).all().isEmpty())
    }

    @Test fun splitHisaabSurvivesAReload() {
        val driver = newDriver()
        fun engine() = ExpenseEngine(store = SqlTransactionStore(driver), splits = SqlSplitStore(driver))
        val e = engine()
        val rahul = e.addPerson("Rahul", TestData.T0)!!
        val t = e.addManual(Money.rupees(1200), "Truffles", PaymentMode.UPI, TestData.T0)
        e.splitTransaction(t.id, mapOf(rahul.id to Money.rupees(400)), TestData.T0)
        e.settle(rahul.id, Money.rupees(100), theyPaid = true, nowMillis = TestData.T0)
        e.dismissSettleSuggestion("some-payment")
        val again = engine()
        assertEquals(Money.rupees(300), again.person(rahul.id)!!.balance)
        assertEquals(Money.rupees(800), again.transactions().single().myShare)
        assertEquals(3, SqlSplitStore(driver).dues().size + SqlSplitStore(driver).dismissed().size)
        // Sync fields (schema v10) and this phone's id survive too.
        val store = SqlSplitStore(driver)
        val device = store.deviceId()
        store.putPerson(store.people().single().copy(pairKey = "ab".repeat(32), peerDevice = "friend-phone", syncedAtMillis = 5L))
        val reread = SqlSplitStore(driver)
        assertEquals(device, reread.deviceId())
        assertEquals("friend-phone", reread.people().single().peerDevice)
        assertEquals("ab".repeat(32), reread.people().single().pairKey)
        again.deleteAllData()
        assertTrue(SqlSplitStore(driver).people().isEmpty())
        assertEquals(device, SqlSplitStore(driver).deviceId())
    }

    @Test fun categoryColourSurvivesAReload() {
        val driver = newDriver()
        val e = ExpenseEngine(store = SqlTransactionStore(driver), rules = SqlCategoryRuleStore(driver) { 0L })
        val pets = e.addCategory("Pet care", "home", "#B0478F")!!
        val reread = SqlCategoryRuleStore(driver) { 0L }.customCategories().single { it.id == pets.id }
        assertEquals("#B0478F", reread.color)
    }
}

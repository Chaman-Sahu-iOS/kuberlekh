package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.backup.BackupJson
import com.chamansahu.kuberlekh.core.parse.DropReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Deleting any transaction, including bank-reported ones, and keeping it deleted. */
class DeleteTest {
    private val H = 3_600_000L
    private fun sbiTo(payee: String, rupees: Int, n: Int, id: String = "sms-$n") =
        TestData.sms("AD-SBIUPI", "Dear UPI user A/C X1234 debited by $rupees.0 on date 21Nov26 trf to $payee Refno 7321000000$n If not u? call 1800000000. -SBI", TestData.T0 + n * H)
            .copy(id = id)

    @Test fun bankSpendCanBeDeletedAndStaysDeletedOnReimport() {
        val e = ExpenseEngine()
        val t = (e.ingest(sbiTo("SAGAR STORES", 60, 1)) as IngestResult.Created).transaction
        assertEquals(t.id, e.delete(t.id)?.id)
        assertTrue(e.transactions().isEmpty())
        // "Import last 6 months" reads the same SMS again.
        val again = e.ingest(sbiTo("SAGAR STORES", 60, 1))
        assertEquals(DropReason.DELETED_BY_USER, assertIs<IngestResult.Dropped>(again).reason)
        assertTrue(e.transactions().isEmpty())
        // A different, new payment still comes in.
        assertIs<IngestResult.Created>(e.ingest(sbiTo("SAGAR STORES", 60, 2)))
    }

    @Test fun undoBringsItBackAndReimportWorksAgain() {
        val e = ExpenseEngine()
        val t = (e.ingest(sbiTo("SAGAR STORES", 60, 1)) as IngestResult.Created).transaction
        val gone = e.delete(t.id)!!
        e.undoDelete(gone)
        assertEquals(listOf(t), e.transactions())
        assertIs<IngestResult.Merged>(e.ingest(sbiTo("SAGAR STORES", 60, 1)))
        assertEquals(1, e.transactions().size)
    }

    @Test fun deletingTheOriginalClearsThePossibleDuplicateMark() {
        val e = ExpenseEngine()
        val first = (e.ingest(sbiTo("SAGAR STORES", 60, 1)) as IngestResult.Created).transaction
        val dup = e.transactions().first()
        // Make a second entry that points at the first, as the matcher does for likely duplicates.
        val twin = e.addManual(com.chamansahu.kuberlekh.core.model.Money(6000), "Sagar", com.chamansahu.kuberlekh.core.model.PaymentMode.CASH, TestData.T0)
        val store = InMemoryTransactionStore()
        val e2 = ExpenseEngine(store = store)
        store.upsert(dup); store.upsert(twin.copy(possibleDuplicateOf = first.id))
        e2.delete(first.id)
        assertNull(e2.transactions().single().possibleDuplicateOf)
    }

    @Test fun deleteAllDataForgetsDeletionsAndBackupKeepsThem() {
        val e = ExpenseEngine()
        val t = (e.ingest(sbiTo("SAGAR STORES", 60, 1)) as IngestResult.Created).transaction
        e.delete(t.id)
        val json = BackupJson.encode(e.backupData(emptyList(), TestData.T0))

        val restored = ExpenseEngine()
        restored.restoreBackup(BackupJson.decode(json))
        assertIs<IngestResult.Dropped>(restored.ingest(sbiTo("SAGAR STORES", 60, 1)))

        e.deleteAllData()
        assertIs<IngestResult.Created>(e.ingest(sbiTo("SAGAR STORES", 60, 1)))
    }
}

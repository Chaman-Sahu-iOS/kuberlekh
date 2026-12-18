package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.backup.BackupCrypto
import com.chamansahu.kuberlekh.core.backup.BackupException
import com.chamansahu.kuberlekh.core.backup.BackupFile
import com.chamansahu.kuberlekh.core.backup.BackupJson
import com.chamansahu.kuberlekh.core.backup.CsvExport
import com.chamansahu.kuberlekh.core.categorize.CategoryCatalog
import com.chamansahu.kuberlekh.core.categorize.InMemoryCategoryRuleStore
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.TxnKind
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Backup file (format, password, restore) and the spreadsheet export. */
class BackupTest {
    private val H = 3_600_000L
    private fun sbiTo(payee: String, rupees: Int, n: Int) =
        TestData.sms("AD-SBIUPI", "Dear UPI user A/C X1234 debited by $rupees.0 on date 21Nov26 trf to $payee Refno 7321000000$n If not u? call 1800000000. -SBI", TestData.T0 + n * H)

    /** Stand-in for platform crypto: not secure, but a wrong key or changed header fails like GCM. */
    private object FakeCrypto : BackupCrypto {
        private val rnd = Random(7)
        override fun randomBytes(n: Int) = rnd.nextBytes(n)
        override fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
            val k = ByteArray(32)
            (password.concatToString().encodeToByteArray() + salt + iterations.toString().encodeToByteArray())
                .forEachIndexed { i, b -> k[i % 32] = (k[i % 32] * 31 + b).toByte() }
            return k
        }
        private fun tag(key: ByteArray, aad: ByteArray, data: ByteArray): ByteArray {
            val t = ByteArray(16)
            (key + aad + data).forEachIndexed { i, b -> t[i % 16] = (t[i % 16] * 17 + b + i).toByte() }
            return t
        }
        private fun xor(key: ByteArray, iv: ByteArray, d: ByteArray) = ByteArray(d.size) { (d[it].toInt() xor key[it % 32].toInt() xor iv[it % 12].toInt()).toByte() }
        override fun seal(key: ByteArray, iv: ByteArray, plaintext: ByteArray, aad: ByteArray) =
            xor(key, iv, plaintext).let { it + tag(key, aad, it) }
        override fun open(key: ByteArray, iv: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray {
            val body = ciphertext.copyOfRange(0, ciphertext.size - 16)
            check(tag(key, aad, body).contentEquals(ciphertext.copyOfRange(ciphertext.size - 16, ciphertext.size)))
            return xor(key, iv, body)
        }
    }

    private fun engineWithData(): ExpenseEngine {
        val e = ExpenseEngine()
        val gym = assertNotNull(e.addCategory("Gym", "personal"))
        val a = (e.ingest(sbiTo("CULT FIT KORAMANGALA", 1500, 1)) as IngestResult.Created).transaction
        e.edit(a.id, ExpenseEngine.Edit(merchant = "Cult gym", categoryId = gym.id, note = "Monthly, \"Dec\""))
        e.addManual(Money(4500), "sabzi", PaymentMode.CASH, TestData.T0 + 2 * H)
        return e
    }

    @Test fun backupRoundTripsEverythingTheUserTaught() {
        val before = engineWithData()
        val json = BackupJson.encode(before.backupData(listOf("Chaman Lal Sahu"), TestData.T0))
        val txnsBefore = before.transactions()

        val after = ExpenseEngine(rules = InMemoryCategoryRuleStore())
        CategoryCatalog.setCustom(emptyList())
        val n = after.restoreBackup(BackupJson.decode(json))
        assertEquals(2, n)
        assertEquals(txnsBefore.toSet(), after.transactions().toSet())
        val gymId = txnsBefore.first { it.merchant == "Cult gym" }.categoryId
        assertEquals("Gym", CategoryCatalog.info(gymId).short)
        // Learned name + category still apply to the next payment.
        val next = (after.ingest(sbiTo("CULT FIT KORAMANGALA", 1500, 3)) as IngestResult.Created).transaction
        assertEquals("Cult gym", next.merchant)
        assertEquals(gymId, next.categoryId)
        assertEquals(listOf("Chaman Lal Sahu"), BackupJson.decode(json).ownerNames)
    }

    @Test fun restoreReplacesWhatWasOnThePhone() {
        val json = BackupJson.encode(engineWithData().backupData(emptyList(), TestData.T0))
        val e = ExpenseEngine()
        e.addManual(Money(999), "old phone entry", PaymentMode.CASH, TestData.T0)
        e.restoreBackup(BackupJson.decode(json))
        assertTrue(e.transactions().none { it.note == "old phone entry" || it.merchant == "old phone entry" })
        assertEquals(2, e.transactions().size)
    }

    @Test fun encryptedFileOpensOnlyWithThePassword() {
        val json = BackupJson.encode(engineWithData().backupData(emptyList(), TestData.T0))
        val file = BackupFile.seal(json, "correct horse".toCharArray(), FakeCrypto, iterations = 100_000)
        assertTrue(BackupFile.looksLikeBackup(file))
        assertFalse(file.decodeToString().contains("Cult gym"))
        assertEquals(json, BackupFile.open(file, "correct horse".toCharArray(), FakeCrypto))
        val wrong = assertFailsWith<BackupException> { BackupFile.open(file, "wrong horse".toCharArray(), FakeCrypto) }
        assertEquals(BackupException.Reason.WRONG_PASSWORD, wrong.reason)
        // Tampering with the header (e.g. lowering iterations) is caught too.
        val tampered = file.copyOf().also { it[20] = (it[20] + 1).toByte() }
        assertFailsWith<BackupException> { BackupFile.open(tampered, "correct horse".toCharArray(), FakeCrypto) }
    }

    @Test fun badFilesAndWeakPasswordsAreRefused() {
        assertEquals(BackupException.Reason.NOT_A_BACKUP,
            assertFailsWith<BackupException> { BackupFile.open("hello,world".encodeToByteArray(), "password1".toCharArray(), FakeCrypto) }.reason)
        assertEquals(BackupException.Reason.WEAK_PASSWORD,
            assertFailsWith<BackupException> { BackupFile.seal("{}", "short".toCharArray(), FakeCrypto) }.reason)
        assertNull(BackupFile.passwordProblem("long enough"))
        assertEquals(BackupException.Reason.NOT_A_BACKUP, assertFailsWith<BackupException> { BackupJson.decode("{\"format\":\"other\"}") }.reason)
        assertEquals(BackupException.Reason.NEWER_VERSION,
            assertFailsWith<BackupException> { BackupJson.decode("{\"format\":\"kuberlekh-backup\",\"version\":99}") }.reason)
        assertEquals(BackupException.Reason.DAMAGED, assertFailsWith<BackupException> { BackupJson.decode("not json") }.reason)
    }

    @Test fun unknownValuesInOneTransactionSkipOnlyThatOne() {
        val json = BackupJson.encode(engineWithData().backupData(emptyList(), TestData.T0)).replaceFirst("\"kind\":\"SPEND\"", "\"kind\":\"TELEPORT\"")
        assertEquals(1, BackupJson.decode(json).transactions.size)
    }

    @Test fun csvHasOneRowPerSpendAndIsSafeForSpreadsheets() {
        val e = engineWithData()
        e.addManual(Money(12050), "=HYPERLINK(\"x\")", PaymentMode.UPI, TestData.T0 + 5 * H)
        val csv = CsvExport.transactions(e.transactions(), 330)
        val lines = csv.trimEnd().split("\r\n")
        assertTrue(lines[0].startsWith("\uFEFFDate,Time,Payee"))
        assertEquals(4, lines.size)
        assertTrue(lines.any { it.contains("Cult gym") && it.contains(",1500.00,Debit,Spend,Gym,Personal,UPI,") && it.contains("\"Monthly, \"\"Dec\"\"\"") })
        assertTrue(csv.contains("'=HYPERLINK"))
        assertFalse(csv.contains(",=HYPERLINK"))
        assertEquals("120.50", CsvExport.rupees(12050))
        assertEquals("-5.00", CsvExport.rupees(-500))
        assertEquals("Card bill", CsvExport.kindLabel(TxnKind.CARD_BILL_PAYMENT))
    }
}

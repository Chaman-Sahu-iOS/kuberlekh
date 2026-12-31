package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.app.ReviewKind
import com.chamansahu.kuberlekh.core.app.Tone
import com.chamansahu.kuberlekh.core.app.UiCore
import com.chamansahu.kuberlekh.core.app.UiFormat
import com.chamansahu.kuberlekh.core.backup.BackupCrypto
import kotlin.random.Random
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
    /** Stand-in for platform crypto: not secure, but a wrong key or changed header fails like GCM. */
    private object UiFakeCrypto : BackupCrypto {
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

    @Test fun backupRoundTripNamesAndCategories() {
        val e = ExpenseEngine()
        val ui = UiCore(e, ist)
        e.ingest(sbi("SAGAR STORES", 60, 1))
        ui.setOwnerNames(listOf(" Chaman Sahu ", "Chaman Sahu"), announce = true)
        assertEquals("Saved.", ui.takeNotice()?.text)
        assertEquals("Use at least 8 characters", ui.backupPasswordProblem("short"))
        val file = ui.sealBackup("good password", listOf("Chaman Sahu"), TestData.T0, UiFakeCrypto)
        val other = UiCore(ExpenseEngine(), ist)
        val wrong = kotlin.runCatching { other.openBackup(file, "bad password", UiFakeCrypto) }.exceptionOrNull()
        assertEquals("Wrong password, or the file was changed.", wrong?.message)
        assertEquals(0, other.count())
        val r = other.openBackup(file, "good password", UiFakeCrypto)
        assertEquals(1, r.count)
        assertEquals(listOf("Chaman Sahu"), r.ownerNames)
        assertNull(other.takeNotice())
        assertTrue(ui.csv().contains("SAGAR STORES") || ui.csv().contains("Sagar"))
        val id = ui.addCategory("Gym", "personal")
        assertEquals(listOf("Gym"), ui.customCategories().map { it.label })
        assertEquals(0, ui.categoryUseCount(id))
        ui.deleteCategory(id)
        assertTrue(ui.customCategories().isEmpty())
        ui.deleteAllData()
        assertEquals(0, ui.count())
    }
    @Test fun bankSmsFromShortcuts() {
        val e = ExpenseEngine()
        val ui = UiCore(e, ist)
        val text = "Dear UPI user A/C X1234 debited by 240.0 on date 21Nov26 trf to UDUPI CAFE Refno 732100000099 If not u? call 1800000000. -SBI"
        assertEquals("added", ui.logBankMessage("ios-1", "AD-SBIUPI", text, TestData.T0))
        // The same SMS again (a second automation fired): the matcher joins it.
        assertEquals("matched", ui.logBankMessage("ios-2", "AD-SBIUPI", text, TestData.T0 + 1000))
        assertEquals(1, ui.count())
        assertEquals("skipped", ui.logBankMessage("ios-3", "AD-HDFCBK", TestData.OTP, TestData.T0))
        assertEquals("skipped", ui.logBankMessage("ios-4", "+919800000000", "Rs 500 lena hai kal", TestData.T0))
        assertEquals(1, ui.count())
    }
    @Test fun statementImportFromIphone() {
        val e = ExpenseEngine()
        val ui = UiCore(e, ist)
        val csv = "\uFEFFDate,Narration,Chq./Ref.No.,Value Dt,Withdrawal Amt.,Deposit Amt.,Closing Balance\n" +
            "24/12/26,UPI-UDUPI CAFE-udupi@okicici-UTIB0000123-412345678901-UPI,412345678901,24/12/26,240.00,,\"9,760.00\"\n" +
            "25/12/26,UPI/DR/412345678902/SHARMA KIRANA/SBIN/sharma@ybl/Payment,412345678902,25/12/26,120.00,,\"9,640.00\"\n"
        val first = ui.importStatementCsv(csv, "1234|SBI")
        assertTrue(first.startsWith("2 lines read · 0 already in the app · 2 added to review"), first)
        val again = ui.importStatementCsv(csv, "1234|SBI")
        assertTrue(again.contains("0 added to review") && again.contains("imported before"), again)
        assertEquals(2, ui.count())
        assertEquals("No header row with a date and amount columns was found.", ui.importStatementRows(listOf(listOf("hello")), ""))
        assertEquals("SBI ··1234", ui.knownAccounts().first().label)
    }

    @Test fun splitScreensAndUndo() {
        val e = ExpenseEngine()
        val ui = UiCore(e, ist)
        val now = TestData.T0 + 48 * h
        val t = (e.ingest(sbi("TRUFFLES", 1200, 1)) as IngestResult.Created).transaction
        val rahul = ui.split.addPerson("Rahul", now)
        val priya = ui.split.addPerson("Priya", now)
        assertEquals("", ui.split.addPerson("rahul", now))
        val ed = ui.split.editor(t.id)!!
        assertEquals(2, ed.shares.size)
        val eq = ui.split.equalShares(ed.totalPaise, 2)
        assertEquals(listOf("400", "400"), eq)
        assertEquals("Your share ₹400", ui.split.yourShareText(ed.totalPaise, eq))
        assertEquals("", ui.split.save(t.id, listOf(rahul, priya), eq, now))
        assertEquals("Split saved. Your share is ₹400.", ui.takeNotice()!!.text)
        assertEquals("Split with Rahul, Priya · your share ₹400", ui.split.info(t.id).summary)
        assertEquals("₹400", ui.row(e.transactions().single()).amount)

        val people = ui.split.people(now)
        assertEquals("₹800", people.owedToYou)
        assertEquals("owes you", people.people.first().status)
        val d = ui.split.person(rahul)!!
        assertEquals("400", d.settleAmountText)
        assertEquals("Truffles · their share", d.rows.single().title)

        assertEquals("", ui.split.settle(rahul, "400", theyPaid = true, nowMillis = now))
        val n = ui.takeNotice()!!
        assertEquals("Rahul paid you back ₹400.", n.text)
        assertTrue(n.canUndo)
        assertEquals("settled up", ui.split.person(rahul)!!.person.status)
        assertEquals("Rahul paid you back · cash", ui.split.person(rahul)!!.rows.first().title)
        // A second tap on Settle saves nothing.
        assertEquals("Rahul doesn't owe you anything now.", ui.split.settle(rahul, "400", theyPaid = true, nowMillis = now))
        assertEquals(2, ui.split.person(rahul)!!.rows.size)
        ui.undo()
        assertEquals("owes you", ui.split.person(rahul)!!.person.status)
    }
}

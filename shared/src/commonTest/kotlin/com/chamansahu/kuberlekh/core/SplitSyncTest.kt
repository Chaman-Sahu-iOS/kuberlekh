package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.backup.BackupCrypto
import com.chamansahu.kuberlekh.core.backup.BackupJson
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.split.InMemorySplitStore
import com.chamansahu.kuberlekh.core.split.SplitSync
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Two phones syncing their split hisaab with a pairing code and an encrypted file (no internet). */
class SplitSyncTest {
    private val H = 3_600_000L
    private val now = TestData.T0 + 48 * H

    /** Stand-in for platform crypto (same as BackupTest): a wrong key or changed header fails like GCM. */
    private object FakeCrypto : BackupCrypto {
        private val rnd = Random(11)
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
        override fun seal(key: ByteArray, iv: ByteArray, plaintext: ByteArray, aad: ByteArray) = xor(key, iv, plaintext).let { it + tag(key, aad, it) }
        override fun open(key: ByteArray, iv: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray {
            val body = ciphertext.copyOfRange(0, ciphertext.size - 16)
            check(tag(key, aad, body).contentEquals(ciphertext.copyOfRange(ciphertext.size - 16, ciphertext.size)))
            return xor(key, iv, body)
        }
    }

    private class Phone(device: String, friend: String, nowMillis: Long) {
        val e = ExpenseEngine(splits = InMemorySplitStore(device))
        val friendId = e.addPerson(friend, nowMillis)!!.id
        fun balance() = e.person(friendId)!!.balance
    }

    /** Chaman's phone (friend "Rahul") and Rahul's phone (friend "Chaman"), paired. */
    private fun paired(): Pair<Phone, Phone> {
        val chaman = Phone("device-chaman", "Rahul", now)
        val rahul = Phone("device-rahul", "Chaman", now)
        val code = chaman.e.newPairCode(FakeCrypto)
        assertNull(chaman.e.enterPairCode(chaman.friendId, code, FakeCrypto)) // "Done, Rahul scanned it"
        assertNull(rahul.e.enterPairCode(rahul.friendId, code.lowercase().replace("-", " "), FakeCrypto))
        return chaman to rahul
    }

    private fun send(from: Phone, to: Phone) = to.e.importSplitFile(from.e.exportSplitFile(from.friendId, FakeCrypto, now)!!, FakeCrypto, now)

    @Test fun codesAreReadableAndForgiving() {
        val code = SplitSync.newCode(FakeCrypto)
        assertTrue(Regex("^[0-9A-HJKMNP-TV-Z]{4}(-[0-9A-HJKMNP-TV-Z]{4}){4}$").matches(code))
        assertEquals(SplitSync.normalizeCode(code), SplitSync.normalizeCode(code.lowercase().replace('0', 'o')))
        assertNull(SplitSync.normalizeCode("1234"))
        // The QR code reads back to the same code; other QR codes (links, UPI) are refused.
        assertEquals(SplitSync.normalizeCode(code), SplitSync.normalizeCode(SplitSync.qrText(code)))
        assertTrue(SplitSync.qrText(code).startsWith("KUBERLEKH-PAIR:"))
        assertNull(SplitSync.normalizeCode("upi://pay?pa=someone@ybl&am=100"))
        assertNull(SplitSync.normalizeCode("https://example.com/ABCDEFGHJKMNPQRSTVWX"))
    }

    @Test fun aSplitReachesTheFriendAsTheirSpendAndDebt() {
        val (chaman, rahul) = paired()
        val dinner = chaman.e.addManual(Money.rupees(1200), "Truffles", PaymentMode.UPI, TestData.T0)
        chaman.e.splitTransaction(dinner.id, mapOf(chaman.friendId to Money.rupees(400)), now)

        val r = send(chaman, rahul)
        assertNull(r.problem)
        assertEquals("Chaman", r.personName)
        assertEquals(1, r.added)
        assertEquals(1, r.spendsAdded)
        assertEquals(Money.rupees(-400), rahul.balance())
        val spend = rahul.e.transactions().single()
        assertEquals("Truffles", spend.merchant)
        assertEquals(Money.rupees(400), spend.myShare)
        assertEquals(Money.rupees(400), rahul.e.spendBetween(0, Long.MAX_VALUE))

        // The same file again changes nothing.
        val again = send(chaman, rahul)
        assertEquals(0, again.added)
        assertEquals(1, rahul.e.transactions().size)

        // Chaman removes the split: Rahul's row and the spend it added go too.
        chaman.e.splitTransaction(dinner.id, emptyMap(), now)
        assertEquals(1, send(chaman, rahul).removed)
        assertEquals(Money.ZERO, rahul.balance())
        assertTrue(rahul.e.transactions().isEmpty())
    }

    @Test fun theSamePaybackWrittenOnBothPhonesCountsOnce() {
        val (chaman, rahul) = paired()
        val dinner = chaman.e.addManual(Money.rupees(1200), "Truffles", PaymentMode.UPI, TestData.T0)
        chaman.e.splitTransaction(dinner.id, mapOf(chaman.friendId to Money.rupees(400)), now)
        send(chaman, rahul)
        // Rahul hands over cash; both write it down.
        assertNotNull(rahul.e.settle(rahul.friendId, Money.rupees(400), theyPaid = false, nowMillis = now))
        assertNotNull(chaman.e.settle(chaman.friendId, Money.rupees(400), theyPaid = true, nowMillis = now))

        assertEquals(1, send(rahul, chaman).matched)
        assertEquals(1, send(chaman, rahul).matched)
        assertEquals(Money.ZERO, chaman.balance())
        assertEquals(Money.ZERO, rahul.balance())
        // A friend's row can't be removed on this phone.
        val theirs = chaman.e.duesOf(chaman.friendId).filter { it.origin != null }
        assertTrue(theirs.none { chaman.e.removeDue(it.id, now) })
    }

    @Test fun paidForMeOnOnePhoneIsAShareOnTheOther() {
        val (chaman, rahul) = paired()
        rahul.e.addPaidForMe(rahul.friendId, Money.rupees(300), "Lunch", TestData.T0, now)
        assertEquals(1, send(rahul, chaman).added)
        assertEquals(Money.rupees(300), chaman.balance())
        assertTrue(chaman.e.transactions().isEmpty()) // Chaman paid at the counter: that spend comes from his bank
    }

    @Test fun wrongFilesAreRefusedWithoutChanges() {
        val (chaman, rahul) = paired()
        chaman.e.addPaidForMe(chaman.friendId, Money.rupees(100), "Chai", TestData.T0, now)
        val file = chaman.e.exportSplitFile(chaman.friendId, FakeCrypto, now)!!
        assertNotNull(chaman.e.importSplitFile(file, FakeCrypto, now).problem) // own file
        val stranger = Phone("device-priya", "Chaman", now)
        assertNotNull(stranger.e.importSplitFile(file, FakeCrypto, now).problem) // not paired
        assertNotNull(rahul.e.importSplitFile("hello".encodeToByteArray(), FakeCrypto, now).problem)
        val changed = file.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        assertNotNull(rahul.e.importSplitFile(changed, FakeCrypto, now).problem)
        assertEquals(Money.ZERO, rahul.balance())
        assertNull(Phone("x", "y", now).e.exportSplitFile("nobody", FakeCrypto, now))
    }

    @Test fun backupKeepsPairingAndThisPhonesId() {
        val (chaman, rahul) = paired()
        val json = BackupJson.encode(rahul.e.backupData(emptyList(), now))
        val newPhone = ExpenseEngine(splits = InMemorySplitStore("other"))
        newPhone.restoreBackup(BackupJson.decode(json))
        assertEquals("device-rahul", newPhone.splitDeviceId())
        chaman.e.addPaidForMe(chaman.friendId, Money.rupees(50), "Chai", TestData.T0, now)
        val r = newPhone.importSplitFile(chaman.e.exportSplitFile(chaman.friendId, FakeCrypto, now)!!, FakeCrypto, now)
        assertNull(r.problem)
        assertEquals(1, r.added)
    }

    @Test fun screensShowPairingAndWhoseRowsTheyAre() {
        val (chaman, rahul) = paired()
        val ui = com.chamansahu.kuberlekh.core.app.UiCore(rahul.e, 330)
        val before = ui.split.person(rahul.friendId)!!
        assertTrue(before.waiting)
        assertTrue(!before.paired)
        chaman.e.addPaidForMe(chaman.friendId, Money.rupees(80), "Chai", TestData.T0, now)
        val file = chaman.e.exportSplitFile(chaman.friendId, FakeCrypto, now)!!
        assertEquals("", ui.split.importFile(file, FakeCrypto, now))
        assertEquals("Paired with Chaman's phone. Update from Chaman: 1 new entry. Send yours back so their phone is paired too.", ui.takeNotice()!!.text)
        val d = ui.split.person(rahul.friendId)!!
        assertTrue(d.paired && !d.waiting)
        val row = d.rows.single()
        assertEquals("Chai · their share", row.title)
        assertTrue(row.day.endsWith("from Chaman's phone"))
        assertTrue(d.syncText.startsWith("Paired with Chaman's phone · last update"))
        // The next update is a normal one.
        ui.split.importFile(file, FakeCrypto, now)
        assertEquals("Update from Chaman: nothing new.", ui.takeNotice()!!.text)
        assertTrue(ui.split.exportFileName(now).endsWith(".klsplit"))
    }

    @Test fun showingACodeAndClosingItPairsNothing() {
        val chaman = Phone("device-chaman", "Rahul", now)
        val ui = com.chamansahu.kuberlekh.core.app.UiCore(chaman.e, 330)
        val code = ui.split.newPairCode(FakeCrypto)
        assertTrue(ui.split.pairQrText(code).isNotEmpty())
        val d = ui.split.person(chaman.friendId)!!
        assertTrue(!d.paired && !d.waiting) // nothing kept until "Done, Rahul scanned it"
        assertNull(chaman.e.exportSplitFile(chaman.friendId, FakeCrypto, now))
        // A pairing that never finished can be cancelled.
        ui.split.enterPairCode(chaman.friendId, code, FakeCrypto)
        assertTrue(ui.split.person(chaman.friendId)!!.waiting)
        ui.split.unpair(chaman.friendId)
        assertTrue(!ui.split.person(chaman.friendId)!!.waiting)
    }
}

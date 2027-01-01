package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.log.Feature
import com.chamansahu.kuberlekh.core.log.LogBook
import com.chamansahu.kuberlekh.core.log.LogLevel
import com.chamansahu.kuberlekh.core.log.LogReport
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** On-device analytics and logs: counts, capture health, filters, and no personal data. */
class LogBookTest {
    private var clock = TestData.T0
    private fun book() = LogBook({ clock })

    @Test fun engineEventsAreCountedWithoutPersonalData() {
        val log = book()
        val e = ExpenseEngine().also { it.log = log }
        e.ingest(TestData.sms("AD-SBIUPI", TestData.SBI_UPI))
        e.ingest(TestData.sms("VM-HDFCBK-S", TestData.OTP))
        e.ingest(TestData.sms("AD-HDFCBK", "Your A/c XX9876 is debited with INR 1,234.00 via QWERTY channel on 21/11/26. Avl bal INR 5,000.00"))
        e.addManual(Money(4500), "sabzi from Ramesh", PaymentMode.CASH, TestData.T0)
        val text = log.lines().joinToString("\n")
        assertFalse(text.contains("UDUPI", ignoreCase = true), text)
        assertFalse(text.contains("Ramesh"), text)
        assertFalse(text.contains("240"), text)
        assertFalse(text.contains("X1234") || text.contains("9876") || text.contains("1,234"), text)
        val usage = LogReport.usage(log, 0)
        assertEquals("Capture", usage.first().label)
        assertTrue(usage.any { g -> g.feature == Feature.ADD && g.lines.any { it.label == "Spend added" } })
        val health = LogReport.health(log, 0)
        assertEquals("HDFCBK", health.first().sender) // unrecognised first; VM-HDFCBK-S and AD-HDFCBK are one sender
        assertTrue(health.first().warning.contains("not recognised"))
        assertEquals("Bank SMS", health.first().source)
    }

    @Test fun filtersAndPersistence() {
        val log = book()
        log.info(Feature.BACKUP, "saved")
        clock += 3_600_000
        log.error(Feature.DATA, "open_failed", "cause=SQLiteException")
        log.warn(Feature.BACKUP, "auto_paused")
        assertEquals(1, LogReport.rows(log, listOf(Feature.DATA), emptyList(), 0, "", 330).size)
        assertEquals(2, LogReport.rows(log, emptyList(), listOf("WARN", "ERROR"), 0, "", 330).size)
        assertEquals(1, LogReport.rows(log, emptyList(), emptyList(), 0, "sqlite", 330).size)
        assertEquals(2, LogReport.rows(log, emptyList(), emptyList(), TestData.T0 + 1, "", 330).size)
        val again = book().also { it.load(log.lines()) }
        assertEquals(log.all(), again.all())
        assertEquals("phone number", LogBook.senderKey("+91 98450 12345"))
        assertEquals("hdfcbank.net", LogBook.senderKey("alerts@hdfcbank.net"))
        assertEquals(LogLevel.ERROR, again.all()[1].level)
    }

    @Test fun capIsKept() {
        val log = LogBook({ clock }, max = 10)
        var compacted = 0
        log.onCompact = { compacted++ }
        repeat(25) { log.info(Feature.APP, "start") }
        assertTrue(log.all().size in 10..12)
        assertTrue(compacted > 0)
    }

    @Test fun keptForThreeMonthsAndBusyActionsCountedOnce() {
        val day = 86_400_000L
        val log = book()
        var compacted = 0
        log.onCompact = { compacted++ }
        log.info(Feature.APP, "start")
        clock += 30 * day
        log.info(Feature.APP, "start")
        clock += 62 * day // first event is now 92 days old
        log.info(Feature.APP, "start")
        assertEquals(2, log.all().size)
        assertTrue(compacted >= 1)
        // Loading an old file drops what's past 3 months too.
        val old = listOf(LogBook.encode(com.chamansahu.kuberlekh.core.log.LogEvent(clock - 100 * day, LogLevel.INFO, Feature.APP, "start")))
        log.load(old + log.lines())
        assertEquals(2, log.all().size)
        // Search typed many times in a minute: counted once.
        repeat(5) { log.once(Feature.SCREEN, "search_used"); clock += 1000 }
        assertEquals(1, log.all().count { it.name == "search_used" })
        clock += 60_000
        log.once(Feature.SCREEN, "search_used")
        assertEquals(2, log.all().count { it.name == "search_used" })
    }

    @Test fun reportHasUsageHealthAndLogButNoPersonalData() {
        val log = book()
        val e = ExpenseEngine().also { it.log = log }
        e.ingest(TestData.sms("AD-SBIUPI", TestData.SBI_UPI))
        e.addManual(Money(4500), "sabzi from Ramesh", PaymentMode.CASH, TestData.T0)
        val r = LogReport.report(log, 330, clock, "0.1.1 (2) Android", "Android 15")
        assertTrue(r.startsWith("KuberLekh report"))
        assertTrue("App: 0.1.1 (2) Android" in r)
        assertTrue("== Usage" in r && "== Capture health" in r && "SBIUPI" in r)
        assertFalse("Ramesh" in r || "UDUPI" in r.uppercase() || "240" in r)
    }
}

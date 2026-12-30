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
}

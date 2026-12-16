package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.model.Direction
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.core.parse.AlertParser
import com.chamansahu.kuberlekh.core.parse.TemplateFormatException
import com.chamansahu.kuberlekh.core.parse.TemplateLoader
import com.chamansahu.kuberlekh.core.templates.BundledTemplates
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ParserTest {
    private val parser = AlertParser(BundledTemplates.load())

    @Test fun hdfcCardSpend() {
        val a = assertNotNull(parser.parse(TestData.sms("VM-HDFCBK", TestData.HDFC_CC)))
        assertEquals("hdfc.cc.spend", a.templateId)
        assertEquals(Money(48_600), a.amount)
        assertEquals("4521", a.accountLast4)
        assertEquals("SWIGGY", a.counterparty)
        assertEquals(PaymentMode.CREDIT_CARD, a.mode)
        assertEquals(Direction.DEBIT, a.direction)
    }

    @Test fun hdfcUpiWithReference() {
        val a = assertNotNull(parser.parse(TestData.sms("AD-HDFCBK-S", TestData.HDFC_UPI)))
        assertEquals("432198765432", a.reference)
        assertEquals("RAVI KUMAR", a.counterparty)
        assertEquals(PaymentMode.UPI, a.mode)
    }

    @Test fun iciciReadsAvailableLimit() {
        val a = assertNotNull(parser.parse(TestData.sms("JD-ICICIT", TestData.ICICI_CC)))
        assertEquals(Money(129_900), a.amount)
        assertEquals("8810", a.accountLast4)
        assertEquals(Money(14_231_000), a.balance)
    }

    @Test fun sbiGroupsInDifferentOrder() {
        val a = assertNotNull(parser.parse(TestData.sms("BZ-SBIUPI", TestData.SBI_UPI)))
        assertEquals(Money(24_000), a.amount)
        assertEquals("1234", a.accountLast4)
        assertEquals("UDUPI CAFE", a.counterparty)
    }

    @Test fun refundIsCredit() {
        val a = assertNotNull(parser.parse(TestData.sms("VM-HDFCBK", TestData.HDFC_REFUND)))
        assertEquals(Direction.CREDIT, a.direction)
        assertEquals(TxnKind.REFUND, a.kind)
    }

    @Test fun genericFallbackHasLowConfidence() {
        val a = assertNotNull(parser.parse(TestData.sms("VM-SOMEBK", TestData.GENERIC)))
        assertEquals("generic.debit", a.templateId)
        assertEquals(0.6, a.confidence)
    }

    @Test fun senderMustMatchTemplate() {
        // HDFC format from a non-HDFC header must not use the HDFC template.
        val a = parser.parse(TestData.sms("VM-FAKEBK", TestData.HDFC_CC))
        assertNull(a?.takeIf { it.templateId == "hdfc.cc.spend" })
    }

    @Test fun notificationTemplates() {
        val g = assertNotNull(parser.parse(TestData.notif("com.google.android.apps.nbu.paisa.user", TestData.GPAY_NOTIF)))
        assertEquals("Ravi Kumar", g.counterparty)
        val s = assertNotNull(parser.parse(TestData.notif("in.swiggy.android", TestData.SWIGGY_NOTIF)))
        assertEquals("Meghana Foods", s.counterparty)
        assertEquals(Money(48_600), s.amount)
    }

    @Test fun loaderRejectsMalformedTemplates() {
        assertFailsWith<TemplateFormatException> { TemplateLoader.parse("""{"templates":[]}""") }
        assertFailsWith<TemplateFormatException> {
            TemplateLoader.parse("""{"version":1,"templates":[{"id":"x","institution":"X","source":"SMS","pattern":"a","direction":"DEBIT","kind":"SPEND","mode":"UPI","groups":{"account":1}}]}""")
        }
    }

    @Test fun bundledTemplateIdsAreUnique() {
        val ids = BundledTemplates.load().map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }
}

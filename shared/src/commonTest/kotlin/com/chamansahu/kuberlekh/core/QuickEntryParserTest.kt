package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.categorize.Categories
import com.chamansahu.kuberlekh.core.entry.QuickEntryParser
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QuickEntryParserTest {
    private fun p(s: String) = QuickEntryParser.parse(s)

    @Test fun digitsNoteAndCash() {
        val e = p("200 sabzi cash")
        assertEquals(Money(20_000), e.amount)
        assertEquals("Sabzi", e.note)
        assertEquals(Categories.GROCERIES_DAILY, e.categoryId)
        assertEquals(PaymentMode.CASH, e.mode)
    }

    @Test fun englishSentenceWithCard() {
        val e = p("Paid ₹1,250.50 for petrol by card")
        assertEquals(Money(125_050), e.amount)
        assertEquals("Petrol", e.note)
        assertEquals(Categories.TRANSPORT_FUEL, e.categoryId)
        assertEquals(PaymentMode.CREDIT_CARD, e.mode)
    }

    @Test fun defaultsToCash() {
        assertEquals(PaymentMode.CASH, p("60 doodh").mode)
        assertEquals(PaymentMode.UPI, p("450 medicine gpay").mode)
    }

    @Test fun amountGluedToCurrency() {
        assertEquals(Money(15_000), p("150rs auto").amount)
        assertEquals(Categories.TRANSPORT_CAB, p("150rs auto").categoryId)
        assertEquals(Money(200_000), p("2k shagun").amount)
        assertEquals(Money(250_000), p("2.5 hazaar maid").amount)
    }

    @Test fun hinglishNumberWords() {
        assertEquals(Money(25_000), p("do sau pachaas chai").amount)
        assertEquals(Money(15_000), p("dedh sau auto ke liye").amount)
        assertEquals(Money(250_000), p("dhai hazaar bijli bill").amount)
        assertEquals(Money(12_000_000), p("ek lakh bees hazaar gold").amount)
    }

    @Test fun englishNumberWords() {
        assertEquals(Money(250_000), p("two thousand five hundred rent").amount)
        assertEquals(Money(4_500), p("forty five tea").amount)
    }

    @Test fun devanagari() {
        val e = p("डेढ़ सौ रुपये ऑटो")
        assertEquals(Money(15_000), e.amount)
        assertEquals(Categories.TRANSPORT_CAB, e.categoryId)
        assertEquals(Money(30_000), p("३०० सब्ज़ी").amount)
        assertEquals(Categories.GROCERIES_DAILY, p("३०० सब्ज़ी").categoryId)
    }

    @Test fun hindiFillerIsDropped() {
        val e = p("maine 80 rupaye chai ke liye diye")
        assertEquals(Money(8_000), e.amount)
        assertEquals("Chai", e.note)
        assertEquals(Categories.FOOD_EATING_OUT, e.categoryId)
    }

    @Test fun merchantNameFallsBackToDictionary() {
        assertEquals(Categories.FOOD_DELIVERY, p("349 swiggy upi").categoryId)
    }

    @Test fun noAmount() {
        val e = p("sabzi")
        assertNull(e.amount)
        assertEquals(Categories.GROCERIES_DAILY, e.categoryId)
    }
}

class AmountKeypadTest {
    private fun type(keys: String) = keys.fold("") { acc, c -> com.chamansahu.kuberlekh.core.entry.AmountKeypad.press(acc, c.toString()) }

    @Test fun typingRules() {
        assertEquals("250", type("0250"))
        assertEquals("12.5", type("12.5."))
        assertEquals("12.55", type("12.555"))
        assertEquals("0.5", type(".5"))
        assertEquals("99999999", type("999999999"))
        assertEquals("1", com.chamansahu.kuberlekh.core.entry.AmountKeypad.press("12", com.chamansahu.kuberlekh.core.entry.AmountKeypad.BACKSPACE))
    }

    @Test fun moneyRoundTrip() {
        val k = com.chamansahu.kuberlekh.core.entry.AmountKeypad
        assertEquals(Money(25_000), k.toMoney("250"))
        assertEquals(Money(1_250), k.toMoney("12.5"))
        assertNull(k.toMoney("0"))
        assertNull(k.toMoney(""))
        assertEquals("250", k.fromMoney(Money(25_000)))
        assertEquals("125.5", k.fromMoney(Money(12_550)))
        assertEquals("125.05", k.fromMoney(Money(12_505)))
    }
}

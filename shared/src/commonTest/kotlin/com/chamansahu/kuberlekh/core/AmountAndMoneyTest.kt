package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.parse.AmountParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AmountAndMoneyTest {
    @Test fun parsesIndianGrouping() = assertEquals(Money(14_231_000), AmountParser.parse("1,42,310.00"))
    @Test fun parsesOneDecimal() = assertEquals(Money(24_000), AmountParser.parse("240.0"))
    @Test fun parsesPrefixes() {
        assertEquals(Money(6_000), AmountParser.parse("Rs.60"))
        assertEquals(Money(48_650), AmountParser.parse("₹486.50"))
        assertEquals(Money(100), AmountParser.parse("INR 1"))
    }
    @Test fun truncatesExtraDecimals() = assertEquals(Money(12_345), AmountParser.parse("123.456"))
    @Test fun rejectsGarbage() {
        assertNull(AmountParser.parse(""))
        assertNull(AmountParser.parse("abc"))
        assertNull(AmountParser.parse("12a"))
    }
    @Test fun formatsWithIndianGrouping() {
        assertEquals("₹1,42,310.50", Money(14_231_050).format())
        assertEquals("₹486", Money(48_600).format())
        assertEquals("₹999", Money(99_900).format())
        assertEquals("₹1,000", Money(100_000).format())
        assertEquals("-₹60", Money(-6_000).format())
    }
}

package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.parse.AlertFilter
import com.chamansahu.kuberlekh.core.parse.BankEmail
import com.chamansahu.kuberlekh.core.parse.FilterResult
import com.chamansahu.kuberlekh.core.model.RawEvent
import com.chamansahu.kuberlekh.core.model.SourceType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BankEmailTest {
    @Test fun onlyBankSendersAreRead() {
        assertEquals("hdfcbank.net", BankEmail.senderDomain("HDFC Bank InstaAlerts"))
        assertEquals("icicibank.com", BankEmail.senderDomain("ICICI Bank"))
        assertEquals("sbi.co.in", BankEmail.senderDomain("State Bank of India"))
        assertEquals("centralbank.co.in", BankEmail.senderDomain("Central Bank of India"))
        assertNull(BankEmail.senderDomain("Ravi Kumar"))
        assertNull(BankEmail.senderDomain("Mom"))
        assertNull(BankEmail.senderDomain("Team standup notes"))
    }

    @Test fun aBankEmailPassesTheFilter() {
        val e = RawEvent("m1", SourceType.EMAIL, BankEmail.eventSender("hdfcbank.net"), "Rs.120.00 has been debited from account **1234 to VPA chai@ybl", TestData.T0)
        assertEquals(FilterResult.Accept, AlertFilter.default().check(e))
    }
}

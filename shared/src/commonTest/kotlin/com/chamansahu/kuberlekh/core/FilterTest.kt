package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.parse.AlertFilter
import com.chamansahu.kuberlekh.core.parse.DropReason
import com.chamansahu.kuberlekh.core.parse.FilterResult
import kotlin.test.Test
import kotlin.test.assertEquals

class FilterTest {
    private val filter = AlertFilter.default()

    @Test fun acceptsBankHeaderWithMoneyVerb() =
        assertEquals(FilterResult.Accept, filter.check(TestData.sms("VM-HDFCBK", TestData.HDFC_CC)))

    @Test fun dropsOtpEvenWithAmount() =
        assertEquals(FilterResult.Drop(DropReason.OTP), filter.check(TestData.sms("VM-HDFCBK", TestData.OTP)))

    @Test fun dropsPromotion() =
        assertEquals(FilterResult.Drop(DropReason.PROMOTIONAL), filter.check(TestData.sms("VM-HDFCBK", TestData.PROMO)))

    @Test fun dropsPersonalChatFromPhoneNumber() =
        assertEquals(FilterResult.Drop(DropReason.UNKNOWN_SENDER), filter.check(TestData.sms("+919812345678", "sent you 500")))

    @Test fun dropsNotificationFromUnlistedApp() =
        assertEquals(FilterResult.Drop(DropReason.UNKNOWN_SENDER), filter.check(TestData.notif("com.whatsapp", "You paid ₹60 to Ravi")))

    @Test fun acceptsListedApp() =
        assertEquals(FilterResult.Accept, filter.check(TestData.notif("com.google.android.apps.nbu.paisa.user", TestData.GPAY_NOTIF)))

    @Test fun dropsEmpty() =
        assertEquals(FilterResult.Drop(DropReason.EMPTY), filter.check(TestData.sms("VM-HDFCBK", "   ")))
}

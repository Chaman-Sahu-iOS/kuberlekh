package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.mode.CaptureCapabilities
import com.chamansahu.kuberlekh.core.mode.CaptureMode
import com.chamansahu.kuberlekh.core.mode.CaptureModeResolver
import com.chamansahu.kuberlekh.core.mode.HomeLeadCard
import com.chamansahu.kuberlekh.core.privacy.Masker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ModeAndPrivacyTest {
    private fun caps(sms: Boolean, notif: Boolean, email: Boolean) = CaptureCapabilities(sms, notif, email)

    @Test fun modesFollowAccess() {
        assertEquals(CaptureMode.FULL_AUTO, CaptureModeResolver.resolve(caps(true, true, true)))
        assertEquals(CaptureMode.FULL_AUTO, CaptureModeResolver.resolve(caps(true, false, true)))
        assertEquals(CaptureMode.SMS_ONLY, CaptureModeResolver.resolve(caps(true, false, false)))
        assertEquals(CaptureMode.NOTIFICATIONS_AND_EMAIL, CaptureModeResolver.resolve(caps(false, true, true)))
        assertEquals(CaptureMode.NOTIFICATIONS_ONLY, CaptureModeResolver.resolve(caps(false, true, false)))
        assertEquals(CaptureMode.EMAIL_ONLY, CaptureModeResolver.resolve(caps(false, false, true)))
        assertEquals(CaptureMode.MANUAL, CaptureModeResolver.resolve(caps(false, false, false)))
    }

    @Test fun manualModeSimplifiesTheApp() {
        val f = CaptureModeResolver.features(caps(false, false, false))
        assertFalse(f.showReviewSection)
        assertFalse(f.showSourceSettings)
        assertTrue(f.offerDailyReminder)
        assertEquals(HomeLeadCard.ADD_TODAYS_SPENDS, f.homeLeadCard)
    }

    @Test fun withoutSmsPromptStatementImport() {
        assertTrue(CaptureModeResolver.features(caps(false, true, true)).promptStatementImport)
        assertFalse(CaptureModeResolver.features(caps(true, true, true)).promptStatementImport)
    }

    @Test fun maskerHidesIdentifiersButKeepsAmounts() {
        val masked = Masker.mask(
            "Sent Rs.60.00 From HDFC Bank A/C *1234 To ravi.k@okicici Ref 432198765432. Avl Bal INR 23,456.78. Call 9812345678"
        )
        assertTrue("Rs.60.00" in masked, masked)
        assertFalse("432198765432" in masked, masked)
        assertFalse("ravi.k" in masked, masked)
        assertTrue("@okicici" in masked, masked)
        assertFalse("23,456.78" in masked, masked)
        assertFalse("9812345678" in masked, masked)
    }

    @Test fun maskerKeepsLargeAmountAfterCurrency() {
        val masked = Masker.mask("INR 150000 debited")
        assertTrue("150000" in masked, masked)
    }

    @Test fun samplesForSharingKeepShapeNotValues() {
        val out = com.chamansahu.kuberlekh.core.privacy.Masker.forSharing("Rs.240.00 paid to Swiggy on 21-11-26, ref 412345678901, call 9876543210")
        assertEquals("Rs.999.99 paid to Swiggy on 99-99-99, ref ############, call **********", out)
    }
}

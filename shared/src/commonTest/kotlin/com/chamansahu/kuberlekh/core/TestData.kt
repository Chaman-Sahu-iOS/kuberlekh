package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.model.RawEvent
import com.chamansahu.kuberlekh.core.model.SourceType

/** Invented messages in common Indian bank/UPI formats. No real data. */
object TestData {
    const val T0 = 1_763_734_323_000L
    private var n = 0
    fun sms(sender: String, text: String, at: Long = T0) = RawEvent("sms${++n}", SourceType.SMS, sender, text, at)
    fun notif(pkg: String, text: String, at: Long = T0) = RawEvent("ntf${++n}", SourceType.NOTIFICATION, pkg, text, at)

    const val HDFC_CC = "Spent Rs.486.00 On HDFC Bank Card 4521 At SWIGGY On 2026-11-21:19:42:03. Not You? Call 18000000000"
    const val HDFC_UPI = "Sent Rs.60.00 From HDFC Bank A/C *1234 To RAVI KUMAR On 21/11/26 Ref 432198765432 Not You? Call 18000000000"
    const val ICICI_CC = "INR 1,299.00 spent using ICICI Bank Card XX8810 on 21-Nov-26 on AMAZON PAY IN. Avl Limit: INR 1,42,310.00. If not you, call 1800000000"
    const val SBI_UPI = "Dear UPI user A/C X1234 debited by 240.0 on date 21Nov26 trf to UDUPI CAFE Refno 432112345678 If not u? call 1800000000. -SBI"
    const val HDFC_REFUND = "Rs.1,299.00 credited to HDFC Bank Card 4521 towards refund from AMAZON on 26-11-26"
    const val GENERIC = "Rs 2,000.00 has been debited from your A/c XX4433 towards NEFT. Not you? Call your bank"
    const val OTP = "123456 is your OTP for txn of Rs.499.00 at AMAZON on HDFC Bank card 4521. Valid for 10 mins. Do not share it"
    const val PROMO = "Congratulations! You are pre-approved for a personal loan of Rs.5,00,000. Apply now. T&C apply"
    const val SWIGGY_NOTIF = "Payment of ₹486 successful. Your order from Meghana Foods is confirmed"
    const val GPAY_NOTIF = "You paid ₹60 to Ravi Kumar"
}

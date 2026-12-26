package com.chamansahu.kuberlekh.core.parse

import com.chamansahu.kuberlekh.core.model.RawEvent
import com.chamansahu.kuberlekh.core.model.SourceType

enum class DropReason { EMPTY, UNKNOWN_SENDER, OTP, PROMOTIONAL, NOT_FINANCIAL, INFORMATIONAL, DELETED_BY_USER }

sealed interface FilterResult {
    data object Accept : FilterResult
    data class Drop(val reason: DropReason) : FilterResult
}

/**
 * First gate for every alert. SECURITY: runs before anything is stored, so OTPs, chats and
 * promotions never reach the database.
 */
class AlertFilter(
    private val allowedNotificationPackages: Set<String>,
    private val allowedEmailDomains: Set<String>,
) {
    // Indian commercial SMS headers look like "VM-HDFCBK" or "AD-ICICIT-S". Phone numbers never match,
    // so personal chats (and most spoofed fraud SMS) are dropped.
    private val smsHeader = Regex("""^[A-Z]{2}-[A-Z0-9]{3,9}(-[A-Z])?$""", RegexOption.IGNORE_CASE)
    private val otp = Regex("""\b(otp|one[\s-]?time\s+pass(word|code)|verification\s+code|passcode)\b""", RegexOption.IGNORE_CASE)
    private val moneyVerb = Regex("""\b(spent|debited|credited|sent|paid|withdrawn|received|refund(ed)?|trf|transferred|purchase|payment of)\b""", RegexOption.IGNORE_CASE)
    private val promo = Regex(
        """\b(pre[\s-]?approved|apply now|offer|win|loan of|limit (increase|enhance)|t&c|click here|upgrade now|exclusive)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val currency = Regex("""(rs\.?|inr|₹)\s?\d""", RegexOption.IGNORE_CASE)

    fun check(event: RawEvent): FilterResult {
        val text = event.text.trim()
        if (text.isEmpty()) return FilterResult.Drop(DropReason.EMPTY)

        val senderOk = when (event.source) {
            SourceType.SMS -> smsHeader.matches(event.sender.trim())
            SourceType.NOTIFICATION -> event.sender in allowedNotificationPackages
            SourceType.EMAIL -> event.sender.substringAfterLast('@').lowercase() in allowedEmailDomains
            SourceType.STATEMENT, SourceType.OCR, SourceType.VOICE, SourceType.MANUAL -> true
        }
        if (!senderOk) return FilterResult.Drop(DropReason.UNKNOWN_SENDER)

        // OTP messages often contain an amount ("OTP for txn of Rs.499") — drop them first, always.
        if (otp.containsMatchIn(text)) return FilterResult.Drop(DropReason.OTP)
        if (!moneyVerb.containsMatchIn(text)) {
            return FilterResult.Drop(if (promo.containsMatchIn(text)) DropReason.PROMOTIONAL else DropReason.NOT_FINANCIAL)
        }
        if (promo.containsMatchIn(text) && !currency.containsMatchIn(text)) return FilterResult.Drop(DropReason.PROMOTIONAL)
        return FilterResult.Accept
    }

    companion object {
        /** Starter allowlist; extend as new apps are verified against real notifications. */
        val DEFAULT_NOTIFICATION_PACKAGES = setOf(
            "com.google.android.apps.nbu.paisa.user", // Google Pay
            "com.phonepe.app",
            "net.one97.paytm",
            "in.org.npci.upiapp", // BHIM
            "com.dreamplug.androidapp", // CRED
            "in.swiggy.android",
            "com.application.zomato",
            "com.zeptoconsumerapp",
            "com.grofers.customerapp", // Blinkit
            "in.amazon.mShop.android.shopping",
            "com.flipkart.android",
        )
        val DEFAULT_EMAIL_DOMAINS = setOf(
            "hdfcbank.net", "icicibank.com", "sbi.co.in", "axisbank.com", "kotak.com", "centralbank.co.in",
            "amazon.in", "flipkart.com", "swiggy.in", "zomato.com",
        )

        fun default() = AlertFilter(DEFAULT_NOTIFICATION_PACKAGES, DEFAULT_EMAIL_DOMAINS)
    }
}

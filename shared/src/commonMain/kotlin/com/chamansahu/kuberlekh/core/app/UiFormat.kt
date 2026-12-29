package com.chamansahu.kuberlekh.core.app

import com.chamansahu.kuberlekh.core.categorize.Categories
import com.chamansahu.kuberlekh.core.insights.CalendarMath
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.SourceType
import com.chamansahu.kuberlekh.core.model.Transaction
import com.chamansahu.kuberlekh.core.model.TxnKind

/**
 * The words and dates the screens show, written once so the iPhone app says exactly what the
 * Android app says. Same rules as Android's ui/Format.kt.
 */
object UiFormat {
    private const val DAY_MS = 86_400_000L
    private val WEEKDAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    /** "SWIGGY · Meghana Foods" → "Swiggy · Meghana Foods". Leaves UPI ids and mixed-case names alone. */
    fun prettyMerchant(raw: String?): String {
        if (raw.isNullOrBlank()) return "Unknown payee"
        return raw.split(" ").joinToString(" ") { w ->
            if (w.length > 1 && w.all { !it.isLetter() || it.isUpperCase() } && '@' !in w) {
                w.lowercase().replaceFirstChar { it.uppercaseChar() }
            } else w
        }
    }

    /** "HDFC Bank · Card ··7123", "SBI · UPI · A/c ··3346", "Added by you · Cash". */
    fun sourceLine(t: Transaction): String {
        val via = t.institution ?: if (SourceType.MANUAL in t.sourceTypes) "Added by you" else null
        return listOfNotNull(via, paidWith(t)).joinToString(" · ")
    }

    /** Transfers between your own accounts are labelled so they don't read as spending. */
    fun paidWith(t: Transaction): String = when {
        t.kind == TxnKind.TRANSFER && t.categoryId == Categories.INVESTMENTS -> "Investment · ${modeLabel(t)}"
        t.kind == TxnKind.TRANSFER -> "Own transfer · ${modeLabel(t)}"
        t.kind == TxnKind.CARD_BILL_PAYMENT -> "Card bill payment · ${modeLabel(t)}"
        else -> modeLabel(t)
    }

    private fun modeLabel(t: Transaction): String = when (t.mode) {
        PaymentMode.CREDIT_CARD -> "Card ··${t.accountLast4 ?: "—"}"
        PaymentMode.DEBIT_CARD -> "Debit ··${t.accountLast4 ?: "—"}"
        PaymentMode.UPI -> if (t.accountLast4 != null) "UPI · A/c ··${t.accountLast4}" else "UPI"
        PaymentMode.NETBANKING -> "Netbanking"
        PaymentMode.WALLET -> "Wallet"
        PaymentMode.CASH -> "Cash"
        PaymentMode.UNKNOWN -> if (t.accountLast4 != null) "A/c ··${t.accountLast4}" else "Payment"
    }

    /** "Tue, 22 Dec" in the phone's time zone. */
    fun day(millis: Long, offsetMinutes: Int): String {
        val days = (millis + offsetMinutes * 60_000L).floorDiv(DAY_MS)
        val d = CalendarMath.civilFromDays(days)
        return "${WEEKDAYS[(days + 3).mod(7).toInt()]}, ${d.day} ${CalendarMath.MONTH_NAMES[d.month - 1].take(3)}"
    }

    /** "13:05" in the phone's time zone. */
    fun time(millis: Long, offsetMinutes: Int): String {
        val minutes = (millis + offsetMinutes * 60_000L).floorDiv(60_000L).mod(24 * 60L).toInt()
        return "${(minutes / 60).toString().padStart(2, '0')}:${(minutes % 60).toString().padStart(2, '0')}"
    }

    /** First letter or digit of a name, for the coloured square. */
    fun letter(name: String): String = name.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "?"
}

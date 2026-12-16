package com.chamansahu.kuberlekh.ui

import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.Transaction
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
private val dayFmt = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)

fun timeOf(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(timeFmt)
fun dayOf(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(dayFmt)

/** "SWIGGY · Meghana Foods" → "Swiggy · Meghana Foods". Leaves UPI ids and mixed-case names alone. */
fun prettyMerchant(raw: String?): String {
    if (raw.isNullOrBlank()) return "Unknown payee"
    return raw.split(" ").joinToString(" ") { w ->
        if (w.length > 1 && w.all { !it.isLetter() || it.isUpperCase() } && '@' !in w) {
            w.lowercase().replaceFirstChar { it.titlecase(Locale.ENGLISH) }
        } else w
    }
}

fun paidWith(t: Transaction): String = when (t.mode) {
    PaymentMode.CREDIT_CARD -> "Card ··${t.accountLast4 ?: "—"}"
    PaymentMode.DEBIT_CARD -> "Debit ··${t.accountLast4 ?: "—"}"
    PaymentMode.UPI -> if (t.accountLast4 != null) "UPI · A/c ··${t.accountLast4}" else "UPI"
    PaymentMode.NETBANKING -> "Netbanking"
    PaymentMode.WALLET -> "Wallet"
    PaymentMode.CASH -> "Cash"
    PaymentMode.UNKNOWN -> if (t.accountLast4 != null) "A/c ··${t.accountLast4}" else "Payment"
}

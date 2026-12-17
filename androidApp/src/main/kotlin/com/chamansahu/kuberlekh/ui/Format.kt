package com.chamansahu.kuberlekh.ui

import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.Transaction
import com.chamansahu.kuberlekh.core.model.TxnKind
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

/** "HDFC Bank · Card ··7123", "SBI · UPI · A/c ··3346", "Added by you · Cash". */
fun sourceLine(t: Transaction): String {
    val via = t.institution ?: if (com.chamansahu.kuberlekh.core.model.SourceType.MANUAL in t.sourceTypes) "Added by you" else null
    return listOfNotNull(via, paidWith(t)).joinToString(" · ")
}

/** Transfers between your own accounts are labelled so they don't read as spending. */
fun paidWith(t: Transaction): String = when {
    t.kind == TxnKind.TRANSFER && t.categoryId == com.chamansahu.kuberlekh.core.categorize.Categories.INVESTMENTS -> "Investment · ${modeLabel(t)}"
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

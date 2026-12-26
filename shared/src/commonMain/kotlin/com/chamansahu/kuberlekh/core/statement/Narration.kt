package com.chamansahu.kuberlekh.core.statement

import com.chamansahu.kuberlekh.core.model.PaymentMode

/**
 * Turns a statement narration into a payee name to show and learn from. Banks write UPI lines like
 * "UPI/DR/412345678901/RAVI KUMAR/SBIN/ravi@okaxis/Payment" or "UPI-SHARMA KIRANA-sharma@ybl-…":
 * the name is the part made of words. When none is clear, the narration itself is shown, trimmed,
 * for the user to rename: nothing is guessed.
 */
object Narration {
    private val NOISE = setOf("UPI", "DR", "CR", "IMPS", "NEFT", "RTGS", "POS", "ECOM", "ATM", "TRF", "TO", "FROM", "BY", "PAYMENT",
        "PAY", "TRANSFER", "MB", "IB", "INB", "NA", "REF", "TXN", "P2A", "P2M", "COLLECT", "REQUEST", "SENT", "RECEIVED", "INR")

    fun payee(narration: String): String {
        val parts = narration.split('/', '-', '|', ':').map { it.trim() }.filter { it.isNotEmpty() }
        val name = parts.firstOrNull { p ->
            p.uppercase() !in NOISE && !p.contains('@') && p.count { it.isLetter() } >= 3 &&
                p.count { it.isDigit() } <= 2 && !Regex("^[A-Z]{4}0?[A-Z0-9]{0,7}$").matches(p) // bank/IFSC codes
        }
        val raw = (name ?: narration).replace(Regex("\\s+"), " ").trim()
        return raw.split(' ').joinToString(" ") { w -> if (w.length > 2 && w == w.uppercase()) w.lowercase().replaceFirstChar { it.uppercase() } else w }
            .take(60).ifEmpty { "Statement entry" }
    }

    fun mode(narration: String): PaymentMode {
        val n = narration.uppercase()
        return when {
            "UPI" in n -> PaymentMode.UPI
            Regex("\\bATM\\b|CASH WDL|\\bNWD\\b").containsMatchIn(n) -> PaymentMode.CASH
            Regex("\\bPOS\\b|ECOM|DEBIT CARD|\\bVPS\\b").containsMatchIn(n) -> PaymentMode.DEBIT_CARD
            Regex("NEFT|IMPS|RTGS|\\bINB\\b|NET ?BANKING").containsMatchIn(n) -> PaymentMode.NETBANKING
            else -> PaymentMode.UNKNOWN
        }
    }
}

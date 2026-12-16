package com.chamansahu.kuberlekh.core.parse

import com.chamansahu.kuberlekh.core.model.Money

object AmountParser {
    private val valid = Regex("""^\d{1,3}(,\d{2,3})*(\.\d+)?$|^\d+(\.\d+)?$""")

    /** Parses "1,42,310.00", "486", "240.0", "Rs.60" style amounts into paise. Returns null if not an amount. */
    fun parse(raw: String): Money? {
        val cleaned = raw.trim()
            .removePrefix("Rs.").removePrefix("Rs").removePrefix("INR").removePrefix("₹")
            .trim()
            .trimEnd('.', ',') // "Rs 675, against" captures "675,"
            .trim()
        if (cleaned.isEmpty() || !valid.matches(cleaned)) return null
        val noCommas = cleaned.replace(",", "")
        val parts = noCommas.split('.')
        val rupees = parts[0].toLongOrNull() ?: return null
        val fraction = if (parts.size > 1) parts[1].take(2).padEnd(2, '0').toLong() else 0L
        if (rupees > 100_000_000_000L) return null // sanity cap: ₹10,000 crore
        return Money(rupees * 100 + fraction)
    }
}

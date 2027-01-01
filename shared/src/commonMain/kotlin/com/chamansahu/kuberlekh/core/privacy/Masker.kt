package com.chamansahu.kuberlekh.core.privacy

/**
 * Masks personal details before any text leaves the device (LLM fallback, bug reports).
 * Keeps the message shape and transaction amounts so a parser can still read it.
 * SECURITY: names written as plain words (e.g. "To RAVI KUMAR") cannot be detected reliably;
 * the LLM fallback is therefore opt-in and only sends messages no template could read.
 */
object Masker {
    private val email = Regex("""([A-Za-z0-9._%+-]+)@([A-Za-z0-9.-]+)""")
    private val balance = Regex("""((?:avl|avbl|available)\.?\s*(?:bal(?:ance)?|limit|lmt|credit limit)[^0-9]{0,12})(\d[\d,]*(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val phone = Regex("""\b(?:\+?91[\s-]?)?[6-9]\d{9}\b""")
    private val longNumber = Regex("""\b\d{5,}\b""")
    private val currencyBefore = Regex("""(rs\.?|inr|₹)\s*$""", RegexOption.IGNORE_CASE)

    fun mask(text: String): String {
        var out = email.replace(text) { m -> "***@" + m.groupValues[2] }
        out = balance.replace(out) { m -> m.groupValues[1] + "***" }
        out = phone.replace(out, "**********")
        out = longNumber.replace(out) { m ->
            val before = out.substring(maxOf(0, m.range.first - 5), m.range.first)
            if (currencyBefore.containsMatchIn(before)) m.value else "#".repeat(m.value.length)
        }
        return out
    }

    /**
     * For samples a tester sends to the developer: [mask], then every remaining digit becomes 9, so amounts,
     * dates and references keep their shape ("Rs.999.99 on 99-Nov-99") but not their values.
     */
    fun forSharing(text: String): String = mask(text).replace(Regex("[0-9]"), "9")
}

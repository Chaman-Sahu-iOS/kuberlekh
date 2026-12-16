package com.chamansahu.kuberlekh.core.entry

import com.chamansahu.kuberlekh.core.model.Money

/** Rules for the amount keypad, kept in shared code so Android and iOS behave the same. */
object AmountKeypad {
    const val BACKSPACE = "⌫"
    private const val MAX_RUPEE_DIGITS = 8 // up to ₹9,99,99,999

    /** Applies one key ("0".."9", ".", [BACKSPACE]) to the text shown on screen. */
    fun press(current: String, key: String): String = when (key) {
        BACKSPACE -> current.dropLast(1)
        "." -> when {
            '.' in current -> current
            current.isEmpty() -> "0."
            else -> "$current."
        }
        else -> {
            if (key.length != 1 || !key[0].isDigit()) current
            else {
                val dot = current.indexOf('.')
                when {
                    dot >= 0 && current.length - dot > 2 -> current // two decimals max
                    dot < 0 && current.length >= MAX_RUPEE_DIGITS -> current
                    current == "0" -> key // no leading zeros
                    else -> current + key
                }
            }
        }
    }

    fun toMoney(text: String): Money? {
        if (text.isEmpty() || text == ".") return null
        val parts = text.split('.')
        val rupees = parts[0].ifEmpty { "0" }.toLongOrNull() ?: return null
        val paise = parts.getOrNull(1)?.take(2)?.padEnd(2, '0')?.toLongOrNull() ?: 0L
        val total = rupees * 100 + paise
        return if (total > 0) Money(total) else null
    }

    /** Back from a Money to keypad text: 25000 paise → "250", 12550 → "125.5". */
    fun fromMoney(m: Money): String {
        val r = m.paise / 100
        val p = m.paise % 100
        return when {
            p == 0L -> "$r"
            p % 10 == 0L -> "$r.${p / 10}"
            else -> "$r.${p.toString().padStart(2, '0')}"
        }
    }
}

package com.chamansahu.kuberlekh.core.classify

import com.chamansahu.kuberlekh.core.model.ParsedAlert
import com.chamansahu.kuberlekh.core.model.TxnKind

/**
 * Spots money moving between the user's own accounts, so it is not counted as spending or income.
 *
 * Two signals, both on-device only:
 * 1. The counterparty is one of the owner's names (as printed by banks, e.g. "CHAMAN L SAHU").
 *    Names come from the user (onboarding / settings); never from a server.
 * 2. The counterparty is an account ("A/c xx3346", "State Bank Of I - 3346") whose last 4 digits
 *    belong to an account we have already seen alerts for.
 */
class SelfTransferDetector(ownerNames: Collection<String> = emptyList()) {
    private val names: List<List<String>> = ownerNames.map(::tokens).filter { it.isNotEmpty() && it.joinToString("").length >= 3 }

    fun isSelfTransfer(alert: ParsedAlert, ownAccounts: Set<String>): Boolean {
        if (alert.kind == TxnKind.CARD_BILL_PAYMENT || alert.kind == TxnKind.REFUND) return false
        val cp = alert.counterparty ?: return false
        return matchesOwnerName(cp) || matchesOwnAccount(cp, ownAccounts - setOfNotNull(alert.accountLast4))
    }

    fun matchesOwnerName(counterparty: String): Boolean {
        val cp = tokens(counterparty)
        if (cp.isEmpty()) return false
        return names.any { name ->
            if (name.size == 1) cp == name
            else cp.containsAll(name) || initialsMatch(name, cp)
        }
    }

    private fun matchesOwnAccount(counterparty: String, ownAccounts: Set<String>): Boolean {
        if (ownAccounts.isEmpty()) return false
        val m = ACCOUNT_REF.find(counterparty) ?: return false
        return m.groupValues[1] in ownAccounts
    }

    /** "CHAMAN L SAHU" matches "CHAMAN LAL SAHU": same first and last word, middle may be an initial. */
    private fun initialsMatch(name: List<String>, cp: List<String>): Boolean {
        if (cp.size != name.size || cp.first() != name.first() || cp.last() != name.last()) return false
        return name.indices.all { i -> cp[i] == name[i] || (cp[i].length == 1 && name[i].startsWith(cp[i])) }
    }

    private companion object {
        val TITLES = setOf("MR", "MRS", "MS", "MISS", "SHRI", "SMT", "DR")
        val ACCOUNT_REF = Regex("""(?:\bA/?C\b|\bACCOUNT\b|\bACCT\b|[xX*]{2,}|\s-\s)\s*[xX*]*(\d{4})\b""", RegexOption.IGNORE_CASE)

        fun tokens(s: String): List<String> =
            s.uppercase().split(Regex("[^A-Z]+")).filter { it.isNotEmpty() && it !in TITLES }
    }
}

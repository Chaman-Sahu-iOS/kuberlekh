package com.chamansahu.kuberlekh.core.match

import com.chamansahu.kuberlekh.core.model.ParsedAlert
import com.chamansahu.kuberlekh.core.model.Transaction
import kotlin.math.abs

sealed interface MatchResult {
    data object NoMatch : MatchResult
    /** Same spend for sure (same reference, or same account + amount + time). Merge silently. */
    data class Sure(val transaction: Transaction) : MatchResult
    /** Probably the same spend (amount + time only, same kind of source). Keep separate, ask "Duplicate?". */
    data class Likely(val transaction: Transaction) : MatchResult
}

/** One spend = one record. Decides whether a new alert reports a spend we already have. */
class DuplicateMatcher(private val windowMillis: Long = 10 * 60 * 1000L) {

    fun findMatch(alert: ParsedAlert, candidates: List<Transaction>): MatchResult {
        val plausible = mutableListOf<Transaction>()
        for (txn in candidates.sortedBy { abs(it.occurredAtMillis - alert.occurredAtMillis) }) {
            if (txn.direction != alert.direction || txn.amount != alert.amount) continue
            if (abs(txn.occurredAtMillis - alert.occurredAtMillis) > windowMillis) continue

            if (alert.reference != null && txn.reference != null) {
                if (alert.reference == txn.reference) return MatchResult.Sure(txn) else continue
            }
            if (alert.accountLast4 != null && txn.accountLast4 != null) {
                if (alert.accountLast4 == txn.accountLast4) return MatchResult.Sure(txn) else continue
            }
            plausible += txn
        }
        if (plausible.isEmpty()) return MatchResult.NoMatch
        val only = plausible.singleOrNull()
        // A bank SMS and an app notification for the same amount within minutes, with no other
        // candidate, is the same spend reported twice: merge. Anything more ambiguous goes to review.
        if (only != null && alert.source !in only.sourceTypes) return MatchResult.Sure(only)
        return MatchResult.Likely(plausible.first())
    }
}

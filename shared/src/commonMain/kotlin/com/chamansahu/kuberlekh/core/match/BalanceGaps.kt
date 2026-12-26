package com.chamansahu.kuberlekh.core.match

import com.chamansahu.kuberlekh.core.model.Direction
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.Transaction

/**
 * Money that left an account with no message about it.
 *
 * Banks only have to send an SMS above a limit (₹500 under RBI's 2027 rule), but many of their
 * messages still carry the balance after the payment. Between two such messages on one account,
 * the balance must change by exactly the transactions recorded in between. When it fell by more,
 * the difference was spent without a message: that's a gap.
 *
 * Nothing here guesses a payee or a category, and a gap is never counted until the user adds it.
 */
data class BalanceGap(
    /** Stable while the two balance messages stay: "<account>:<earlier txn id>:<later txn id>". */
    val id: String,
    val accountLast4: String,
    val institution: String?,
    /** How much more left the account than the recorded entries explain (always positive). */
    val amount: Money,
    /** The two balance messages it sits between. */
    val fromMillis: Long,
    val toMillis: Long,
    val afterTransactionId: String,
    val beforeTransactionId: String,
)

object BalanceGaps {
    /** Differences below this are rounding in the bank's text, not a spend. */
    const val MIN_PAISE = 100L

    /**
     * Only trust an account whose balance trail is clean: at least [MIN_PAIRS] balance-to-balance
     * steps, and [TRUST] of them explained exactly by the recorded entries. Some banks' "balance" is
     * stale or isn't the account balance at all (on real data: meal cards, card limits, some banks);
     * for those this stays silent rather than invent spends.
     */
    const val MIN_PAIRS = 20
    const val TRUST = 0.95

    fun find(txns: List<Transaction>, dismissed: Set<String> = emptySet()): List<BalanceGap> {
        val out = ArrayList<BalanceGap>()
        // One running balance per account: the last four digits and the bank together, since two
        // banks can share the same last four.
        val byAccount = txns.filter { it.accountLast4 != null }.groupBy { accountKey(it) }
        for ((_, list) in byAccount) {
            val sorted = list.sortedWith(compareBy<Transaction> { it.occurredAtMillis }.thenBy { it.id })
            var prev: Transaction? = null
            var moved = 0L   // money in minus money out since prev, from recorded entries
            var pairs = 0; var clean = 0
            val found = ArrayList<BalanceGap>()
            for (t in sorted) {
                if (prev != null) moved += if (t.direction == Direction.CREDIT) t.amount.paise else -t.amount.paise
                val bal = t.balance ?: continue
                val p = prev
                if (p?.balance != null) {
                    val expected = p.balance.paise + moved
                    val missing = expected - bal.paise   // > 0: more left than we know of
                    val id = "${t.accountLast4}:${p.id}:${t.id}"
                    pairs++; if (kotlin.math.abs(missing) < MIN_PAISE) clean++
                    if (missing >= MIN_PAISE && id !in dismissed) found += BalanceGap(
                        id = id, accountLast4 = t.accountLast4!!, institution = bankOf(t) ?: bankOf(p),
                        amount = Money(missing), fromMillis = p.occurredAtMillis, toMillis = t.occurredAtMillis,
                        afterTransactionId = p.id, beforeTransactionId = t.id,
                    )
                }
                prev = t; moved = 0L
            }
            // The newest gaps are the point (SMS stopping), so they don't count against trust: judge
            // the account on its steps before the first gap of the last 30 days.
            if (pairs >= MIN_PAIRS && clean.toDouble() / pairs >= TRUST) out += found
            else if (pairs >= MIN_PAIRS && found.isNotEmpty()) {
                val cut = found.maxOf { it.toMillis } - 30L * 86_400_000
                val recent = found.filter { it.toMillis >= cut }
                if ((clean.toDouble() + recent.size) / pairs >= TRUST) out += recent
            }
        }
        return out.sortedByDescending { it.toMillis }
    }

    private fun bankOf(t: Transaction) = t.institution?.substringBefore(" · ")

    private fun accountKey(t: Transaction) = t.accountLast4 + "|" + (bankOf(t) ?: "")
}

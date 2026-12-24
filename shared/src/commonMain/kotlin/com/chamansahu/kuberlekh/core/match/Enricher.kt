package com.chamansahu.kuberlekh.core.match

import com.chamansahu.kuberlekh.core.model.Direction
import com.chamansahu.kuberlekh.core.model.ParsedAlert
import com.chamansahu.kuberlekh.core.model.Transaction
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.core.model.TxnStatus
import kotlin.math.abs

/**
 * Merchant messages ("Your Swiggy order of Rs 229 was paid", "Zepto refund of Rs 27 processed")
 * repeat a payment the bank already reported. They never create a transaction; they name it.
 *
 * Matching: same amount, same direction, close in time (payments: a few hours; refunds: days,
 * because "refund initiated" can arrive a week before the bank credit). If the bank alert has not
 * arrived yet, the merchant message waits in a small on-device queue until it does.
 *
 * If no bank alert ever comes (paid from an account or wallet that sends no SMS), a merchant *payment*
 * becomes a draft spend for review, so it is not lost. A merchant *refund* without a bank credit is
 * dropped: inventing a refund would hide real spending.
 */
class Enricher(
    private val paymentWindowMillis: Long = 6 * HOUR,
    private val refundWindowMillis: Long = 10 * DAY,
    private val maxPending: Int = 200,
    /** Where waiting merchant messages live. The app passes the database one so they survive restarts. */
    private val pending: PendingAlertStore = InMemoryPendingAlertStore(),
) {
    val pendingCount: Int get() = pending.all().size

    /** Merchant refund messages ("refund initiated") still waiting for the bank credit, oldest first. */
    fun waitingRefunds(): List<ParsedAlert> =
        pending.all().filter { it.direction == Direction.CREDIT }.sortedBy { it.occurredAtMillis }

    /** When a waiting refund stops being waited for (its window ends). */
    fun waitUntil(a: ParsedAlert): Long = a.occurredAtMillis + window(a)

    /** The user says this refund won't come (or came elsewhere): stop waiting for it. */
    fun forget(eventId: String) = pending.remove(eventId)

    fun clear() = pending.clear()

    fun findTarget(a: ParsedAlert, txns: List<Transaction>): Transaction? =
        txns.filter { fits(a, it) && !it.enriched }.minByOrNull { abs(it.occurredAtMillis - a.occurredAtMillis) }

    /** "Refund initiated" then "refund processed": the second message has nothing new to add. */
    fun alreadyApplied(a: ParsedAlert, txns: List<Transaction>): Transaction? {
        val name = a.counterparty ?: return null
        return txns.firstOrNull { it.enriched && fits(a, it) && it.merchant?.contains(name, ignoreCase = true) == true }
    }

    fun hold(a: ParsedAlert) {
        val waiting = pending.all()
        if (waiting.any { it.eventId == a.eventId || (it.amount == a.amount && it.direction == a.direction &&
                it.counterparty == a.counterparty && abs(it.occurredAtMillis - a.occurredAtMillis) <= window(a)) }) return
        pending.add(a)
        val extra = waiting.size + 1 - maxPending
        if (extra > 0) waiting.sortedBy { it.occurredAtMillis }.take(extra).forEach { pending.remove(it.eventId) }
    }

    /** A new bank transaction arrived: is a merchant message already waiting for it? */
    fun takePendingFor(t: Transaction): ParsedAlert? {
        val a = pending.all().filter { fits(it, t) }.minByOrNull { abs(it.occurredAtMillis - t.occurredAtMillis) } ?: return null
        pending.remove(a.eventId)
        return a
    }

    /**
     * Messages whose window has passed by [nowMillis]. Returns the payments to turn into draft spends;
     * expired refunds are simply forgotten.
     */
    fun releaseExpired(nowMillis: Long): List<ParsedAlert> {
        val expired = pending.all().filter { nowMillis - it.occurredAtMillis > window(it) }
        if (expired.isEmpty()) return emptyList()
        expired.forEach { pending.remove(it.eventId) }
        return expired.filter { it.direction == Direction.DEBIT }
    }

    fun apply(t: Transaction, a: ParsedAlert, categorize: (String?) -> String?): Transaction {
        // A shop refund names the shop (Zomato) and the restaurant: show both, "Zomato · ROMA Deli".
        val name = when {
            a.kind == TxnKind.REFUND && a.institution != null && a.counterparty != null &&
                !a.counterparty.contains(a.institution, ignoreCase = true) -> "${a.institution} · ${a.counterparty}"
            else -> a.counterparty ?: a.institution.takeIf { a.kind == TxnKind.REFUND }
        }
        val bank = t.merchant
        val merchant = when {
            name == null -> bank
            bank.isNullOrBlank() || looksLikeCode(bank) -> name
            bank.contains(name, ignoreCase = true) -> bank
            name.contains(bank, ignoreCase = true) -> name // "Zomato" + "Zomato · ROMA Deli": keep the fuller one
            else -> "$name · $bank"
        }
        return t.copy(
            merchant = merchant,
            kind = if (a.kind == TxnKind.REFUND && t.direction == Direction.CREDIT) TxnKind.REFUND else t.kind,
            // A refund takes the shop's spend category (it reduces that category); never a money-in one.
            categoryId = if (a.kind == TxnKind.REFUND && t.direction == Direction.CREDIT)
                categorize(a.institution ?: name) ?: t.categoryId?.takeUnless { it.startsWith("income.") }
            else t.categoryId ?: categorize(name),
            sourceEventIds = (t.sourceEventIds + a.eventId).distinct(),
            enriched = true,
        )
    }

    private fun fits(a: ParsedAlert, t: Transaction): Boolean =
        t.status != TxnStatus.IGNORED &&
            t.amount == a.amount &&
            t.direction == a.direction &&
            t.kind != TxnKind.TRANSFER && t.kind != TxnKind.CARD_BILL_PAYMENT &&
            abs(t.occurredAtMillis - a.occurredAtMillis) <= window(a)

    private fun window(a: ParsedAlert) = if (a.direction == Direction.CREDIT) refundWindowMillis else paymentWindowMillis

    /** Bank text that names no merchant: a UPI id, or a code like "BIL*IMB*51334". */
    private fun looksLikeCode(s: String) = '@' in s || s.count { it == '*' } >= 1 || s.none { it.isLetter() }

    private companion object {
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR
    }
}

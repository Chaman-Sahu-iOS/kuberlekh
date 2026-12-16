package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.match.Enricher
import com.chamansahu.kuberlekh.core.classify.SelfTransferDetector
import com.chamansahu.kuberlekh.core.categorize.Categorizer
import com.chamansahu.kuberlekh.core.match.DuplicateMatcher
import com.chamansahu.kuberlekh.core.match.MatchResult
import com.chamansahu.kuberlekh.core.model.Direction
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.ParsedAlert
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.RawEvent
import com.chamansahu.kuberlekh.core.model.SourceType
import com.chamansahu.kuberlekh.core.model.Transaction
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.core.model.TxnStatus
import com.chamansahu.kuberlekh.core.parse.AlertFilter
import com.chamansahu.kuberlekh.core.parse.AlertParser
import com.chamansahu.kuberlekh.core.parse.DropReason
import com.chamansahu.kuberlekh.core.parse.FilterResult
import com.chamansahu.kuberlekh.core.parse.IgnoreRule
import com.chamansahu.kuberlekh.core.parse.ParserTemplate
import com.chamansahu.kuberlekh.core.templates.BundledTemplates
import kotlin.uuid.Uuid

sealed interface IngestResult {
    data class Dropped(val eventId: String, val reason: DropReason) : IngestResult
    /** Accepted but no template matched. Kept on device for the (opt-in) LLM fallback in Phase 1. */
    data class Unparsed(val event: RawEvent) : IngestResult
    data class Created(val transaction: Transaction) : IngestResult
    data class Merged(val transaction: Transaction) : IngestResult
    /** A merchant message named an existing transaction (merchant, refund). */
    data class Enriched(val transaction: Transaction) : IngestResult
    /** A merchant message whose bank alert has not arrived yet; waits on device, never shown alone. */
    data class Held(val eventId: String) : IngestResult
}

/** Storage boundary. Apps use `storage.SqlTransactionStore` (encrypted on Android); tests use the in-memory one. */
interface TransactionStore {
    fun all(): List<Transaction>
    fun get(id: String): Transaction?
    fun upsert(txn: Transaction)
    /** Deletes everything ("Delete all data" in Settings). */
    fun clear()
}

class InMemoryTransactionStore : TransactionStore {
    private val items = LinkedHashMap<String, Transaction>()
    override fun all() = items.values.toList()
    override fun get(id: String) = items[id]
    override fun upsert(txn: Transaction) { items[txn.id] = txn }
    override fun clear() = items.clear()
}

fun interface IdGenerator { fun next(): String }

/**
 * The shared engine both apps call. Native code only captures raw text and draws screens;
 * every decision about money happens here, identically on Android and iOS.
 */
class ExpenseEngine(
    templates: List<ParserTemplate> = BundledTemplates.load(),
    private val ignoreRules: List<IgnoreRule> = BundledTemplates.ignoreRules(),
    private val filter: AlertFilter = AlertFilter.default(),
    private val matcher: DuplicateMatcher = DuplicateMatcher(),
    private val categorizer: Categorizer = Categorizer(),
    private var selfTransfer: SelfTransferDetector = SelfTransferDetector(),
    private val enricher: Enricher = Enricher(),
    private val store: TransactionStore = InMemoryTransactionStore(),
    private val ids: IdGenerator = IdGenerator { Uuid.random().toString() },
) {
    private val parser = AlertParser(templates)

    fun ingest(event: RawEvent): IngestResult {
        releaseExpiredMerchantPayments(event.receivedAtMillis)
        when (val f = filter.check(event)) {
            is FilterResult.Drop -> return IngestResult.Dropped(event.id, f.reason)
            FilterResult.Accept -> Unit
        }
        // Mentions money but is not a transaction (request, reminder, statement): never stored, never reviewed.
        if (ignoreRules.any { it.matches(event.sender, event.text) }) return IngestResult.Dropped(event.id, DropReason.INFORMATIONAL)
        val parsed = parser.parse(event) ?: return IngestResult.Unparsed(event)
        if (parsed.enrichOnly) return enrich(parsed)
        // Money between the user's own accounts is a transfer, not spending or income.
        val alert = if (parsed.kind != TxnKind.TRANSFER && selfTransfer.isSelfTransfer(parsed, ownAccounts())) {
            parsed.copy(kind = TxnKind.TRANSFER)
        } else parsed

        return when (val match = matcher.findMatch(alert, store.all())) {
            is MatchResult.Sure -> {
                val merged = withPendingDetail(merge(match.transaction, alert))
                store.upsert(merged)
                IngestResult.Merged(merged)
            }
            is MatchResult.Likely -> {
                val txn = withPendingDetail(newTransaction(alert).copy(possibleDuplicateOf = match.transaction.id))
                store.upsert(txn)
                IngestResult.Created(txn)
            }
            MatchResult.NoMatch -> {
                val txn = withPendingDetail(newTransaction(alert))
                store.upsert(txn)
                IngestResult.Created(txn)
            }
        }
    }

    private fun enrich(a: ParsedAlert): IngestResult {
        val all = store.all()
        enricher.alreadyApplied(a, all)?.let { return IngestResult.Enriched(it) }
        val target = enricher.findTarget(a, all) ?: run {
            enricher.hold(a)
            return IngestResult.Held(a.eventId)
        }
        val enriched = enricher.apply(target, a, categorizer::categorize)
        store.upsert(enriched)
        return IngestResult.Enriched(enriched)
    }

    /**
     * Merchant payments that never got a bank alert become draft spends (low confidence, so they go to
     * To review). Called on every ingest; the app also calls it when opened.
     */
    fun releaseExpiredMerchantPayments(nowMillis: Long): List<Transaction> =
        enricher.releaseExpired(nowMillis).map { a ->
            val txn = newTransaction(a.copy(kind = TxnKind.SPEND, confidence = minOf(a.confidence, UNCONFIRMED_MERCHANT_PAYMENT)))
                .copy(enriched = true)
            store.upsert(txn)
            txn
        }

    private fun withPendingDetail(t: Transaction): Transaction {
        if (t.enriched) return t
        val waiting = enricher.takePendingFor(t) ?: return t
        return enricher.apply(t, waiting, categorizer::categorize)
    }

    private fun ownAccounts(): Set<String> = store.all().mapNotNullTo(mutableSetOf()) { it.accountLast4 }

    /**
     * The user's names as banks print them (Settings). Applies to new alerts, and re-marks existing
     * unconfirmed spends/income paid to or from these names as transfers. Returns how many changed.
     * Transactions the user already confirmed are left as they are.
     */
    fun setOwnerNames(names: Collection<String>): Int {
        selfTransfer = SelfTransferDetector(SelfTransferDetector.cleanNames(names))
        val own = ownAccounts()
        var changed = 0
        for (t in store.all()) {
            if (t.status != TxnStatus.DRAFT) continue
            if (selfTransfer.isSelfTransfer(t.kind, t.merchant, t.accountLast4, own)) {
                store.upsert(t.copy(kind = TxnKind.TRANSFER))
                changed++
            }
        }
        return changed
    }

    /** Cash and other manual entries (keypad or voice). The user typed it, so it is confirmed. */
    fun addManual(amount: Money, merchant: String, mode: PaymentMode, occurredAtMillis: Long, categoryId: String? = null): Transaction {
        require(amount.paise > 0) { "amount must be positive" }
        val txn = Transaction(
            id = ids.next(), amount = amount, myShare = amount, direction = Direction.DEBIT,
            kind = TxnKind.SPEND, mode = mode, accountLast4 = null, merchant = merchant.trim(),
            categoryId = categoryId ?: categorizer.categorize(merchant), occurredAtMillis = occurredAtMillis,
            status = TxnStatus.CONFIRMED, sourceEventIds = emptyList(), sourceTypes = setOf(SourceType.MANUAL),
            reference = null, confidence = 1.0,
        )
        store.upsert(txn)
        return txn
    }

    /** Review actions. A confirmed category also feeds the categorizer's rules (Phase 1). */
    fun confirm(id: String, categoryId: String? = null): Transaction? = update(id) {
        it.copy(status = TxnStatus.CONFIRMED, categoryId = categoryId ?: it.categoryId, possibleDuplicateOf = null)
    }

    fun ignore(id: String): Transaction? = update(id) { it.copy(status = TxnStatus.IGNORED) }

    /** "Duplicate?" → Merge: fold this draft into the transaction it duplicates. */
    fun mergeDuplicate(id: String): Transaction? {
        val dup = store.get(id) ?: return null
        val target = dup.possibleDuplicateOf?.let(store::get) ?: return null
        store.upsert(dup.copy(status = TxnStatus.IGNORED, possibleDuplicateOf = null))
        val merged = target.copy(
            sourceEventIds = (target.sourceEventIds + dup.sourceEventIds).distinct(),
            sourceTypes = target.sourceTypes + dup.sourceTypes,
        )
        store.upsert(merged)
        return merged
    }

    private fun update(id: String, change: (Transaction) -> Transaction): Transaction? =
        store.get(id)?.let(change)?.also(store::upsert)

    /** Wipes every transaction on this device. Settings asks the user to confirm first. */
    fun deleteAllData() {
        store.clear()
        enricher.clear()
    }

    fun transactions(): List<Transaction> = store.all().sortedByDescending { it.occurredAtMillis }

    fun toReview(): List<Transaction> = transactions().filter { it.needsReview }

    /** Sum of your share of confirmed + draft spends in [fromMillis, toMillis). Refunds reduce it. */
    fun spendBetween(fromMillis: Long, toMillis: Long): Money =
        store.all()
            .filter { it.status != TxnStatus.IGNORED && it.occurredAtMillis in fromMillis until toMillis }
            .fold(Money.ZERO) { acc, t ->
                when (t.kind) {
                    TxnKind.SPEND -> acc + t.myShare
                    TxnKind.REFUND -> acc - t.myShare
                    else -> acc
                }
            }

    private fun newTransaction(a: ParsedAlert): Transaction {
        val kind = if (a.kind == TxnKind.UNKNOWN && a.direction == Direction.DEBIT) TxnKind.SPEND else a.kind
        return Transaction(
            id = ids.next(), amount = a.amount, myShare = a.amount, direction = a.direction, kind = kind,
            mode = a.mode, accountLast4 = a.accountLast4, merchant = a.counterparty,
            categoryId = categorizer.categorize(a.counterparty), occurredAtMillis = a.occurredAtMillis,
            status = TxnStatus.DRAFT, sourceEventIds = listOf(a.eventId), sourceTypes = setOf(a.source),
            reference = a.reference,
            confidence = if (a.kind == TxnKind.UNKNOWN) minOf(a.confidence, 0.6) else a.confidence,
        )
    }

    /** Combine what each alert knows: bank SMS has the account, app notifications have the merchant name. */
    private fun merge(t: Transaction, a: ParsedAlert): Transaction {
        // Bank SMS gives "SWIGGY"; the app notification adds the restaurant: "SWIGGY · Meghana Foods".
        val detail = a.counterparty
        val merchant = when {
            t.merchant == null -> detail
            detail == null || t.merchant.contains(detail, ignoreCase = true) -> t.merchant
            a.source == SourceType.NOTIFICATION || a.source == SourceType.EMAIL -> "${t.merchant} · $detail"
            else -> t.merchant
        }
        return t.copy(
            accountLast4 = t.accountLast4 ?: a.accountLast4,
            reference = t.reference ?: a.reference,
            mode = if (t.mode == PaymentMode.UNKNOWN) a.mode else t.mode,
            merchant = merchant,
            categoryId = t.categoryId ?: categorizer.categorize(a.counterparty),
            sourceEventIds = (t.sourceEventIds + a.eventId).distinct(),
            sourceTypes = t.sourceTypes + a.source,
            confidence = maxOf(t.confidence, a.confidence),
        )
    }
}

/** A merchant said "paid" but no bank alert came: always ask the user. */
private const val UNCONFIRMED_MERCHANT_PAYMENT = 0.6

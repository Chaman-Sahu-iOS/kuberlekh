package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.categorize.Categories
import com.chamansahu.kuberlekh.core.categorize.CategoryCatalog
import com.chamansahu.kuberlekh.core.categorize.CategoryInfo
import com.chamansahu.kuberlekh.core.categorize.CategoryRuleStore
import com.chamansahu.kuberlekh.core.categorize.InMemoryCategoryRuleStore
import com.chamansahu.kuberlekh.core.categorize.MerchantNames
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
import com.chamansahu.kuberlekh.core.split.Due
import com.chamansahu.kuberlekh.core.split.DueKind
import com.chamansahu.kuberlekh.core.split.InMemorySplitStore
import com.chamansahu.kuberlekh.core.split.Person
import com.chamansahu.kuberlekh.core.split.PersonBalance
import com.chamansahu.kuberlekh.core.split.SplitMath
import com.chamansahu.kuberlekh.core.split.SplitProblem
import com.chamansahu.kuberlekh.core.split.SplitStore
import com.chamansahu.kuberlekh.core.split.SplitSync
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
    fun delete(id: String)
    /** Deletes everything ("Delete all data" in Settings), including [deletedEventIds]. */
    fun clear()
    /** Replaces everything (restore from backup). SQL stores do it in one database transaction. */
    fun replaceAll(txns: List<Transaction>) { clear(); txns.forEach(::upsert) }

    /**
     * Ids of bank/app messages behind transactions the user deleted, so importing SMS again or a
     * repeated alert doesn't bring them back. Ids only: no message text.
     */
    fun deletedEventIds(): Set<String>
    fun addDeletedEvents(ids: Collection<String>)
    fun removeDeletedEvents(ids: Collection<String>)
}

class InMemoryTransactionStore : TransactionStore {
    private val items = LinkedHashMap<String, Transaction>()
    override fun all() = items.values.toList()
    override fun get(id: String) = items[id]
    override fun upsert(txn: Transaction) { items[txn.id] = txn }
    override fun delete(id: String) { items.remove(id) }
    private val deleted = LinkedHashSet<String>()
    override fun clear() { items.clear(); deleted.clear() }
    override fun deletedEventIds(): Set<String> = deleted.toSet()
    override fun addDeletedEvents(ids: Collection<String>) { deleted += ids }
    override fun removeDeletedEvents(ids: Collection<String>) { deleted -= ids.toSet() }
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
    private val rules: CategoryRuleStore = InMemoryCategoryRuleStore(),
    private val splits: SplitStore = InMemorySplitStore(),
) {
    private val parser = AlertParser(templates)

    /** On-device analytics and log (no personal data). Set by the app; null in tests. */
    var log: com.chamansahu.kuberlekh.core.log.LogBook? = null

    init {
        CategoryCatalog.setCustom(rules.customCategories())
    }

    /**
     * Makes a category of the user's own ("Pet care", under Home). Returns it, or null if
     * [CategoryCatalog.nameProblem] objects to the name (empty, too long, already exists).
     */
    fun addCategory(name: String, group: String, color: String? = null): CategoryInfo? {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.SETTINGS, "category_added", if (color != null) "with_color" else "")
        if (CategoryCatalog.nameProblem(name) != null) return null
        val info = CategoryCatalog.customInfo(CategoryCatalog.CUSTOM_PREFIX + ids.next(), CategoryCatalog.cleanName(name), group, color)
        rules.putCustomCategory(info)
        CategoryCatalog.setCustom(rules.customCategories())
        return info
    }

    /** Gives one of the user's categories a colour from [CategoryCatalog.COLORS] (null = the group's colour). */
    fun setCategoryColor(id: String, color: String?): Boolean {
        val c = rules.customCategories().firstOrNull { it.id == id } ?: return false
        val updated = CategoryCatalog.customInfo(c.id, c.short, c.group, color)
        if (color != null && updated.color == null) return false // not one of the colours
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.SETTINGS, "category_color")
        rules.putCustomCategory(updated)
        CategoryCatalog.setCustom(rules.customCategories())
        return true
    }

    /**
     * Deletes one of the user's categories. Its spends become Uncategorised and payees stop being
     * filed under it. Built-in categories can't be deleted. Returns how many transactions changed.
     */
    fun deleteCategory(id: String): Int {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.SETTINGS, "category_deleted")
        if (!CategoryCatalog.isCustom(id)) return 0
        rules.deleteCustomCategory(id)
        CategoryCatalog.setCustom(rules.customCategories())
        var changed = 0
        for (t in store.all()) {
            if (t.categoryId != id) continue
            store.upsert(t.copy(categoryId = null))
            changed++
        }
        return changed
    }

    /** How many transactions are filed under [categoryId] (shown before deleting it). */
    fun countIn(categoryId: String): Int = store.all().count { it.categoryId == categoryId }

    fun ingest(event: RawEvent): IngestResult = ingestMessage(event).also { r ->
        log?.capture(
            source = event.source.name, sender = event.sender,
            result = when (r) {
                is IngestResult.Created -> "added"
                is IngestResult.Merged -> "matched"
                is IngestResult.Enriched -> "enriched"
                is IngestResult.Held -> "held"
                is IngestResult.Unparsed -> "unknown"
                is IngestResult.Dropped -> "skipped"
            },
            reason = (r as? IngestResult.Dropped)?.reason?.name,
        )
    }

    private fun ingestMessage(event: RawEvent): IngestResult {
        releaseExpiredMerchantPayments(event.receivedAtMillis)
        when (val f = filter.check(event)) {
            is FilterResult.Drop -> return IngestResult.Dropped(event.id, f.reason)
            FilterResult.Accept -> Unit
        }
        // Mentions money but is not a transaction (request, reminder, statement): never stored, never reviewed.
        if (ignoreRules.any { it.matches(event.sender, event.text) }) return IngestResult.Dropped(event.id, DropReason.INFORMATIONAL)
        // The user deleted the transaction this message created: don't bring it back on re-import.
        if (event.id in store.deletedEventIds()) return IngestResult.Dropped(event.id, DropReason.DELETED_BY_USER)
        // The same message read again (e.g. "Import last 6 months" twice): never count it twice;
        // just fill in anything an older version didn't save.
        store.all().firstOrNull { event.id in it.sourceEventIds }?.let { existing ->
            val again = parser.parse(event)
            val filled = existing.copy(
                institution = existing.institution ?: again?.institution,
                balance = existing.balance ?: again?.balance,
            )
            if (filled != existing) store.upsert(filled)
            return IngestResult.Merged(filled)
        }
        val parsed = parser.parse(event) ?: return IngestResult.Unparsed(event)
        if (parsed.enrichOnly) return enrich(parsed)
        // Money between the user's own accounts is a transfer, not spending or income.
        val alert = if (parsed.kind != TxnKind.TRANSFER && selfTransfer.isSelfTransfer(parsed, ownAccounts())) {
            parsed.copy(kind = TxnKind.TRANSFER)
        } else parsed

        // The statement already brought this payment in (no SMS at the time): the message joins it.
        statementOnlyTwin(alert)?.let { twin ->
            val merged = merge(twin, alert).copy(occurredAtMillis = alert.occurredAtMillis)
            store.upsert(merged)
            return IngestResult.Merged(merged)
        }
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
        val enriched = enricher.apply(target, a, ::categoryFor)
        store.upsert(enriched)
        return IngestResult.Enriched(enriched)
    }

    /**
     * Refunds a shop has announced ("Refund of Rs. 595.79 for your Zomato order … has been initiated")
     * whose money hasn't reached the bank yet. Shown, never counted: when the bank or card credit
     * arrives it becomes the refund (with the shop's name) and leaves this list. [forTransactionId] is
     * the order it most likely refunds (same shop, same amount, up to 30 days earlier), if found.
     */
    data class RefundOnTheWay(
        val id: String,
        val amount: Money,
        val shop: String?,
        val detail: String?,
        val announcedAtMillis: Long,
        /** After this the app stops waiting (no bank credit came). */
        val waitUntilMillis: Long,
        val forTransactionId: String?,
    )

    fun refundsOnTheWay(nowMillis: Long): List<RefundOnTheWay> =
        enricher.waitingRefunds().filter { enricher.waitUntil(it) >= nowMillis }.map { a ->
            val shopKey = a.institution?.let { MerchantNames.brand(it)?.name ?: it }
            val order = store.all().filter { t ->
                t.direction == Direction.DEBIT && t.kind == TxnKind.SPEND && t.status != TxnStatus.IGNORED &&
                    t.amount == a.amount && t.occurredAtMillis <= a.occurredAtMillis &&
                    a.occurredAtMillis - t.occurredAtMillis <= 30 * DAY_MILLIS
            }.sortedWith(compareByDescending<Transaction> { t ->
                shopKey != null && (t.merchant?.contains(shopKey, ignoreCase = true) == true ||
                    MerchantNames.brand(t.merchant)?.name == shopKey)
            }.thenByDescending { it.occurredAtMillis }).firstOrNull()
            RefundOnTheWay(a.eventId, a.amount, a.institution, enricher.detailOf(a), a.occurredAtMillis, enricher.waitUntil(a), order?.id)
        }

    /**
     * Spends with no message: where an account's balance fell by more than its recorded entries explain
     * (see [BalanceGaps]). Shown for the user to add or ignore; never counted on their own.
     */
    fun balanceGaps(): List<com.chamansahu.kuberlekh.core.match.BalanceGap> =
        com.chamansahu.kuberlekh.core.match.BalanceGaps.find(store.all(), dismissedGaps())

    /** "Not a spend" / "Ignore" on a gap (bank charges the user doesn't want to track, money moved elsewhere). */
    fun dismissGap(id: String) {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.REVIEW, "gap_ignored")
        store.addDeletedEvents(listOf(GAP_PREFIX + id))
    }

    /**
     * "Add as spend": records the gap as one spend on that account, just before the later balance
     * message, so the gap closes. With no name it shows as "Spent with no SMS" and asks for a category.
     */
    fun addGapAsSpend(id: String, name: String? = null, categoryId: String? = null): Transaction? {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.REVIEW, "gap_added")
        val g = balanceGaps().firstOrNull { it.id == id } ?: return null
        val label = name?.trim()?.ifEmpty { null } ?: GAP_NAME
        val key = name?.let(MerchantNames::key)
        val txn = Transaction(
            id = ids.next(), amount = g.amount, myShare = g.amount, direction = Direction.DEBIT, kind = TxnKind.SPEND,
            mode = PaymentMode.UNKNOWN, accountLast4 = g.accountLast4, institution = g.institution,
            merchant = label, merchantKey = key, categoryId = categoryId ?: name?.let(::categoryFor),
            occurredAtMillis = maxOf(g.fromMillis + 1, g.toMillis - 1_000), status = TxnStatus.DRAFT,
            sourceEventIds = emptyList(), sourceTypes = setOf(SourceType.MANUAL), reference = null, confidence = 1.0,
        )
        store.upsert(txn)
        return txn
    }

    private fun dismissedGaps(): Set<String> =
        store.deletedEventIds().filter { it.startsWith(GAP_PREFIX) }.map { it.removePrefix(GAP_PREFIX) }.toSet()

    /** What one statement import did. */
    data class StatementResult(val matched: Int, val added: List<Transaction>, val alreadyImported: Int, val deleted: Int, val replacedGapEntries: Int = 0)

    /**
     * Brings in a bank statement for one account ([accountLast4], [institution]; null when the user isn't
     * sure). Each row that matches an entry the app already has (same direction and amount, within a day,
     * same account where both say) is left alone. Rows with no match were missed (no SMS, under ₹500, or the
     * phone was off): they're added as entries to review, never confirmed on their own. Importing the same
     * statement again adds nothing.
     */
    fun importStatement(rows: List<com.chamansahu.kuberlekh.core.statement.StatementRow>, accountLast4: String?, institution: String?): StatementResult {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.STATEMENT, "import", "rows=${rows.size}")
        val all = store.all()
        val tombstones = store.deletedEventIds()
        val used = HashSet<String>()
        var matched = 0; var again = 0; var deleted = 0
        val added = ArrayList<Transaction>()
        // Each row's id, counting identical rows (two ₹20 chai the same day are two payments).
        val seen = HashMap<String, Int>()
        val ids0 = rows.map { r -> val base = statementEventId(r, accountLast4); val k = (seen[base] ?: 0) + 1; seen[base] = k; if (k == 1) base else "$base#$k" }
        val acctTag = "stmt:${accountLast4 ?: "?"}:"
        // Bigger amounts first: they're the surest matches, and leave the ambiguous small ones for last.
        for (i in rows.indices.sortedByDescending { rows[it].amount.paise }) {
            val r = rows[i]
            val eventId = ids0[i]
            if (eventId in tombstones) { deleted++; continue }
            if (all.any { eventId in it.sourceEventIds } || added.any { eventId in it.sourceEventIds }) { again++; continue }
            // Banks may post a card or NEFT payment a day or two after the SMS: look 3 days either way,
            // and take the closest. An entry already tied to another row of this account's statements is
            // a different payment, so it's never matched twice.
            val hit = all.filter { t ->
                t.id !in used && t.direction == r.direction && t.amount == r.amount &&
                    kotlin.math.abs(t.occurredAtMillis - r.atMillis) <= STATEMENT_WINDOW &&
                    (accountLast4 == null || t.accountLast4 == null || t.accountLast4 == accountLast4) &&
                    t.sourceEventIds.none { it.startsWith(acctTag) || (accountLast4 == null && it.startsWith("stmt:")) }
            }.minByOrNull { kotlin.math.abs(it.occurredAtMillis - r.atMillis) }
            if (hit != null) {
                used += hit.id; matched++
                store.upsert(hit.copy(sourceEventIds = (hit.sourceEventIds + eventId).distinct(), sourceTypes = hit.sourceTypes + SourceType.STATEMENT))
                continue
            }
            val name = com.chamansahu.kuberlekh.core.statement.Narration.payee(r.description)
            val key = MerchantNames.key(name)
            val credit = r.direction == Direction.CREDIT
            val mode = com.chamansahu.kuberlekh.core.statement.Narration.mode(r.description)
            // Same rules as SMS: cash taken out and money between the user's own accounts aren't spending.
            val kind = when {
                mode == PaymentMode.CASH -> TxnKind.TRANSFER
                selfTransfer.isSelfTransfer(if (credit) TxnKind.INCOME else TxnKind.SPEND, name, accountLast4, ownAccounts()) -> TxnKind.TRANSFER
                credit -> TxnKind.INCOME
                else -> TxnKind.SPEND
            }
            val txn = Transaction(
                id = ids.next(), amount = r.amount, myShare = r.amount, direction = r.direction,
                kind = kind, mode = mode,
                accountLast4 = accountLast4, institution = institution, merchant = name, merchantKey = key,
                categoryId = if (kind == TxnKind.TRANSFER) null else if (credit) moneyInRule(key) else categoryFor(name),
                occurredAtMillis = r.atMillis, status = TxnStatus.DRAFT,
                sourceEventIds = listOf(eventId), sourceTypes = setOf(SourceType.STATEMENT),
                reference = r.reference, confidence = 0.9, balance = r.balance,
            )
            store.upsert(txn); added += txn
        }
        val replaced = absorbGapEntries(added)
        return StatementResult(matched, added.sortedByDescending { it.occurredAtMillis }, again, deleted, replaced)
    }

    /**
     * A spend the user added from a balance gap ("Spent with no SMS") is the total of payments the
     * statement now lists one by one. Where the new rows on that account, in the days before it, add up
     * to exactly its amount, it's removed so the money isn't counted twice.
     */
    private fun absorbGapEntries(added: List<Transaction>): Int {
        var removed = 0
        val debits = added.filter { it.direction == Direction.DEBIT }
        for (g in store.all().filter { it.merchant == GAP_NAME && SourceType.MANUAL in it.sourceTypes && it.sourceEventIds.isEmpty() }) {
            val pool = debits.filter { (g.accountLast4 == null || it.accountLast4 == null || it.accountLast4 == g.accountLast4) &&
                it.occurredAtMillis <= g.occurredAtMillis + STATEMENT_WINDOW && it.occurredAtMillis >= g.occurredAtMillis - 10 * DAY_MILLIS }
                .take(24).map { it.amount.paise }
            if (subsetSums(pool, g.amount.paise)) { store.delete(g.id); removed++ }
        }
        return removed
    }

    private fun subsetSums(values: List<Long>, target: Long): Boolean {
        var reach = setOf(0L)
        for (v in values) { reach = reach + reach.map { it + v }.filter { it <= target }; if (target in reach) return true }
        return target in reach
    }

    /** An entry only a statement reported, for the same money as [a] (same day or so). */
    private fun statementOnlyTwin(a: ParsedAlert): Transaction? = store.all().filter { t ->
        SourceType.STATEMENT in t.sourceTypes && t.sourceTypes.all { it == SourceType.STATEMENT } &&
            t.direction == a.direction && t.amount == a.amount &&
            kotlin.math.abs(t.occurredAtMillis - a.occurredAtMillis) <= 36L * 3_600_000 &&
            (a.accountLast4 == null || t.accountLast4 == null || t.accountLast4 == a.accountLast4)
    }.minByOrNull { kotlin.math.abs(it.occurredAtMillis - a.occurredAtMillis) }

    /** Same row, same id: so a second import of the same statement adds nothing. Ids only, no text. */
    private fun statementEventId(r: com.chamansahu.kuberlekh.core.statement.StatementRow, acct: String?): String {
        val d = r.day
        // Normalised so the same statement as CSV or as Excel gives the same id (Excel drops leading
        // zeros and spacing differs).
        val desc = r.description.uppercase().filter { it.isLetterOrDigit() }
        val ref = (r.reference ?: "").filter { it.isLetterOrDigit() }.trimStart('0')
        val h = (desc + "|" + ref + "|" + (r.balance?.paise ?: "")).hashCode().toUInt().toString(16)
        return "stmt:${acct ?: "?"}:${d.year}-${d.month}-${d.day}:${r.direction.name[0]}${r.amount.paise}:$h"
    }

    /** "Not coming" on a refund on the way: stop waiting for it (nothing was counted, so nothing changes). */
    fun dismissRefundOnTheWay(id: String) {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.REVIEW, "refund_not_coming")
        enricher.forget(id)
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
        return enricher.apply(t, waiting, ::categoryFor)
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
    fun addManual(amount: Money, merchant: String, mode: PaymentMode, occurredAtMillis: Long, categoryId: String? = null, note: String? = null): Transaction {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.ADD, "spend", "mode=${mode.name}")
        require(amount.paise > 0) { "amount must be positive" }
        val txn = Transaction(
            id = ids.next(), amount = amount, myShare = amount, direction = Direction.DEBIT,
            kind = TxnKind.SPEND, mode = mode, accountLast4 = null, merchant = merchant.trim(),
            merchantKey = MerchantNames.key(merchant), note = note?.trim()?.ifEmpty { null },
            categoryId = categoryId ?: categoryFor(merchant), occurredAtMillis = occurredAtMillis,
            status = TxnStatus.CONFIRMED, sourceEventIds = emptyList(), sourceTypes = setOf(SourceType.MANUAL),
            reference = null, confidence = 1.0,
        )
        store.upsert(txn)
        return txn
    }

    /**
     * Money the user received by hand (cash from Dad, rent from a tenant, salary in cash). Never part of
     * spending. [from] is who or what it was from; a "Money in" category is learned for that name.
     */
    fun addManualReceived(amount: Money, from: String, mode: PaymentMode, occurredAtMillis: Long, categoryId: String? = null, note: String? = null): Transaction {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.ADD, "received", "mode=${mode.name}")
        require(amount.paise > 0) { "amount must be positive" }
        val key = MerchantNames.key(from)
        val cat = categoryId?.takeIf { CategoryCatalog.isMoneyIn(it) } ?: moneyInRule(key)
        val txn = Transaction(
            id = ids.next(), amount = amount, myShare = amount, direction = Direction.CREDIT,
            kind = TxnKind.INCOME, mode = mode, accountLast4 = null, merchant = from.trim(),
            merchantKey = key, note = note?.trim()?.ifEmpty { null }, categoryId = cat,
            occurredAtMillis = occurredAtMillis, status = TxnStatus.CONFIRMED, sourceEventIds = emptyList(),
            sourceTypes = setOf(SourceType.MANUAL), reference = null, confidence = 1.0,
        )
        store.upsert(txn)
        if (categoryId != null && cat != null && key != null) rules.put(MONEY_IN_PREFIX + key, cat)
        return txn
    }

    /**
     * Review action. When the user picks a category it is remembered for this merchant: future spends
     * get it automatically, and other unconfirmed spends at the same merchant are updated now.
     */
    /**
     * "Keep" on a money-received card. Learns from the user: later money from the same person is kept
     * automatically (no card). Nothing is guessed: a payer is only learned after the user keeps one.
     * Returns how many other waiting cards from that payer were kept too.
     */
    fun keepReceived(id: String, categoryId: String? = null): Int {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.REVIEW, "keep_received", if (categoryId == null) "" else "with_category")
        val cat = categoryId?.takeIf { CategoryCatalog.isMoneyIn(it) }
        val t = update(id) {
            it.copy(status = TxnStatus.CONFIRMED, possibleDuplicateOf = null, categoryId = cat ?: it.categoryId)
        } ?: return 0
        if (cat != null && isMoneyIn(t)) teachMoneyIn(keyOf(t), cat)
        if (t.moneyRoleIsReceived().not()) return 0
        val key = keyOf(t) ?: return 0
        rules.put(KEEP_PREFIX + key, KEEP)
        var others = 0
        for (o in store.all()) {
            if (o.id == t.id || o.status != TxnStatus.DRAFT || o.possibleDuplicateOf != null) continue
            if (!o.moneyRoleIsReceived() || keyOf(o) != key) continue
            store.upsert(o.copy(status = TxnStatus.CONFIRMED))
            others++
        }
        return others
    }

    /**
     * The user corrects what a transaction is: "Not a refund" (refund → money received, so it no longer
     * reduces spending) or "Count as a spend" (a transfer that was really a payment). Remembered for
     * the payee, so their next one follows the user's choice. Returns false if the change doesn't fit.
     */
    fun changeKind(id: String, kind: TxnKind): Boolean {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.EDIT, "change_kind", "to=${kind.name}")
        val t = store.get(id) ?: return false
        if (!kindChangeAllowed(t.direction, t.kind, kind)) return false
        val changed = t.copy(kind = kind, status = TxnStatus.CONFIRMED, possibleDuplicateOf = null)
        // A refund keeps the shop's spend category; money in gets a "Money in" category (or none).
        val cat = if (isMoneyIn(changed)) moneyInRule(keyOf(t)) else categoryFor(t.merchant)
        store.upsert(changed.copy(categoryId = cat))
        keyOf(t)?.let { rules.put(kindRuleKey(t.direction, it), kind.name) }
        return true
    }

    /** Money coming in that isn't a refund: gets "Money in" categories, never spend ones. */
    private fun isMoneyIn(t: Transaction) = t.direction == Direction.CREDIT && t.kind != TxnKind.REFUND

    private fun moneyInRule(key: String?): String? = key?.let { rules.all()[MONEY_IN_PREFIX + it] }

    /**
     * Learns the "Money in" category for a payer ("SANJEET KUMAR" → From friends & family) and applies
     * it to their other unconfirmed credits. Kept apart from spend rules: paying Sanjeet and being
     * paid by him can have different categories.
     */
    private fun teachMoneyIn(key: String?, categoryId: String): Int {
        if (key == null) return 0
        rules.put(MONEY_IN_PREFIX + key, categoryId)
        var changed = 0
        for (o in store.all()) {
            if (o.status != TxnStatus.DRAFT || !isMoneyIn(o) || keyOf(o) != key || o.categoryId == categoryId) continue
            store.upsert(o.copy(categoryId = categoryId))
            changed++
        }
        return changed
    }

    /**
     * Category for new money in. Only what the user taught or what is certain: meal-card loads,
     * investment money back, your own accounts, card bill payments. Anything else waits for the user.
     */
    private fun moneyInCategory(a: ParsedAlert, kind: TxnKind, key: String?, brand: MerchantNames.Brand?): String? =
        moneyInRule(key) ?: when {
            a.templateId.startsWith("pluxee.meal.credit") -> Categories.IN_ALLOWANCE
            kind == TxnKind.TRANSFER && brand?.kind == TxnKind.TRANSFER -> Categories.IN_INVESTMENT
            kind == TxnKind.TRANSFER -> Categories.IN_OWN
            kind == TxnKind.CARD_BILL_PAYMENT -> Categories.IN_CARD
            else -> null
        }

    private fun kindChangeAllowed(dir: Direction, from: TxnKind, to: TxnKind) = when (dir) {
        Direction.CREDIT -> setOf(from, to) == setOf(TxnKind.REFUND, TxnKind.INCOME)
        Direction.DEBIT -> from == TxnKind.TRANSFER && to == TxnKind.SPEND
    }

    private fun kindRuleKey(dir: Direction, key: String) = "kind:${dir.name}:$key"

    /** The kind the user taught for this payee and direction, if any (and still a valid change). */
    private fun learnedKind(dir: Direction, parsed: TxnKind, key: String?): TxnKind {
        val taught = key?.let { rules.all()[kindRuleKey(dir, it)] }?.let { n -> TxnKind.entries.firstOrNull { it.name == n } } ?: return parsed
        return if (kindChangeAllowed(dir, parsed, taught)) taught else parsed
    }

    private fun Transaction.moneyRoleIsReceived() = direction == Direction.CREDIT && kind == TxnKind.INCOME

    private fun isKeptPayer(key: String?) = key != null && rules.all()[KEEP_PREFIX + key] == KEEP

    fun confirm(id: String, categoryId: String? = null): Transaction? {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.REVIEW, "confirm")
        val t = update(id) { it.copy(status = TxnStatus.CONFIRMED, categoryId = categoryId ?: it.categoryId, possibleDuplicateOf = null) }
        if (t != null && categoryId != null) teach(keyOf(t), categoryId)
        return t
    }

    /** Like [confirm] with a category; returns how many other spends at this merchant were updated too. */
    fun confirmAndLearn(id: String, categoryId: String): Int {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.REVIEW, "category_picked")
        val t = update(id) { it.copy(status = TxnStatus.CONFIRMED, categoryId = categoryId, possibleDuplicateOf = null) } ?: return 0
        return teach(keyOf(t), categoryId)
    }

    /** Remembers merchant → category and applies it to unconfirmed spends at that merchant. */
    private fun keyOf(t: Transaction): String? = t.merchantKey ?: MerchantNames.key(t.merchant)

    private fun teach(key: String?, categoryId: String): Int {
        if (key == null) return 0
        rules.put(key, categoryId)
        var changed = 0
        for (t in store.all()) {
            if (t.status != TxnStatus.DRAFT || t.categoryId == categoryId) continue
            if (t.kind != TxnKind.SPEND && t.kind != TxnKind.REFUND) continue
            if (keyOf(t) != key) continue
            store.upsert(t.copy(categoryId = categoryId))
            changed++
        }
        return changed
    }

    /** What the user changed on the transaction detail screen. Null = unchanged. */
    data class Edit(
        val merchant: String? = null,
        val categoryId: String? = null,
        val note: String? = null,
        /** Only for spends the user added (cash, keypad, voice); bank amounts come from the bank. */
        val amount: Money? = null,
        val occurredAtMillis: Long? = null,
        /** Use the new name for every payment to this payee, past and future. */
        val rememberName: Boolean = true,
    )

    /**
     * Saves the user's edits and confirms the transaction. A new category is remembered for the payee
     * (other unconfirmed spends there update too); a new name, if [Edit.rememberName], renames this
     * payee everywhere. Returns how many other transactions changed.
     */
    fun edit(id: String, eIn: Edit): Int {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.EDIT, "save")
        val t = store.get(id) ?: return 0
        // A spend category never goes on money in, and a "Money in" category never on a spend.
        val e = if (eIn.categoryId != null && CategoryCatalog.isMoneyIn(eIn.categoryId) != isMoneyIn(t)) eIn.copy(categoryId = null) else eIn
        val key = keyOf(t)
        val manual = SourceType.MANUAL in t.sourceTypes
        val othersShare = sharesOf(id).sumOf { it.amount.paise }
        val newAmount = e.amount?.takeIf { manual && it.paise > 0 && it.paise >= othersShare }
        val owed = duesFor(id).firstOrNull { it.kind == DueKind.OWE && it.origin == null }
        if (newAmount != null && owed != null && newAmount.paise != -owed.amount.paise) {
            splits.putDue(owed.copy(removedAtMillis = removedMark(t)))
            splits.putDue(owed.copy(id = ids.next(), amount = Money(-newAmount.paise)))
        }
        val newName = e.merchant?.trim()?.takeIf { it.isNotEmpty() }
        val renamed = newName != null && newName != t.merchant
        var others = 0
        store.upsert(t.copy(
            merchant = if (renamed) newName else t.merchant,
            categoryId = e.categoryId ?: t.categoryId,
            note = e.note?.trim()?.takeIf { it.isNotEmpty() } ?: if (e.note != null) null else t.note,
            amount = newAmount ?: t.amount,
            myShare = newAmount?.let { Money(it.paise - othersShare) } ?: t.myShare,
            occurredAtMillis = if (manual && e.occurredAtMillis != null) e.occurredAtMillis else t.occurredAtMillis,
            merchantKey = key,
            status = TxnStatus.CONFIRMED,
            possibleDuplicateOf = null,
        ))
        if (renamed && e.rememberName && key != null) {
            rules.putName(key, newName!!)
            for (o in store.all()) {
                if (o.id == id || keyOf(o) != key || o.merchant == newName) continue
                store.upsert(o.copy(merchant = newName, merchantKey = key))
                others++
            }
        }
        if (e.categoryId != null && e.categoryId != t.categoryId) {
            others += if (isMoneyIn(t)) teachMoneyIn(key, e.categoryId) else teach(key, e.categoryId)
        }
        return others
    }

    /**
     * Deletes any transaction (own entry or bank/app-reported). The messages behind it are remembered
     * by id so "Import last 6 months" or a repeated alert won't create it again. Returns what was
     * deleted, for Undo ([undoDelete]).
     */
    fun delete(id: String): Transaction? {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.EDIT, "delete")
        val t = store.get(id) ?: return null
        store.addDeletedEvents(t.sourceEventIds)
        store.delete(id)
        // Its split rows go with it (kept as removed, so Undo and history stay exact).
        val rows = duesFor(id)
        rows.forEach { splits.putDue(it.copy(removedAtMillis = removedMark(t))) }
        hiddenWithDeleted[id] = rows
        // Anything that pointed at it as a possible duplicate no longer has a twin.
        store.all().filter { it.possibleDuplicateOf == id }.forEach { store.upsert(it.copy(possibleDuplicateOf = null)) }
        return t
    }

    /** Puts a deleted transaction back exactly as it was. */
    fun undoDelete(t: Transaction) {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.EDIT, "undo_delete")
        store.removeDeletedEvents(t.sourceEventIds)
        store.upsert(t)
        hiddenWithDeleted.remove(t.id)?.forEach { splits.putDue(it) }
    }

    /**
     * Brings back something marked "not a spend". Undo passes the status it had before (a To review
     * item goes back to To review); "Count it again" on the detail screen confirms it.
     */
    fun restore(id: String, toStatus: TxnStatus = TxnStatus.CONFIRMED): Transaction? =
        update(id) { it.copy(status = if (toStatus == TxnStatus.IGNORED) TxnStatus.CONFIRMED else toStatus) }

    /**
     * Re-applies brand names, not-spending kinds (investments, card bills) and categories to
     * unconfirmed transactions saved by an older version. Cheap; the app runs it at start.
     */
    fun refreshDrafts(): Int {
        var changed = 0
        for (t in store.all()) {
            // Credits that aren't refunds only take "Money in" categories. Older versions gave some a
            // spend category ("credited from SWIGGY" → Food delivery); clear those, even if confirmed.
            if (t.status != TxnStatus.DRAFT && isMoneyIn(t) && t.categoryId != null && !CategoryCatalog.isMoneyIn(t.categoryId)) {
                store.upsert(t.copy(categoryId = moneyInRule(keyOf(t))))
                changed++
                continue
            }
            if (isMisreadReceivedMoney(t)) {
                store.upsert(asReceivedMoney(t))
                changed++
                continue
            }
            if (t.status != TxnStatus.DRAFT) continue
            var u = t
            val brand = MerchantNames.brand(t.merchant)
            if (brand != null) {
                if (brand.kind != null && t.direction == Direction.DEBIT && t.kind == TxnKind.SPEND) u = u.copy(kind = brand.kind)
                // Unconfirmed money in from a shop = refund; from an investment app = transfer (older saves).
                if (t.direction == Direction.CREDIT && t.kind == TxnKind.INCOME) {
                    if (brand.kind == TxnKind.TRANSFER) u = u.copy(kind = TxnKind.TRANSFER)
                    else if (brand.kind == null && brand.categoryId != null) u = u.copy(kind = TxnKind.REFUND)
                }
                val head = t.merchant!!.substringBefore(" · ")
                if (head != brand.name) u = u.copy(merchant = brand.name + t.merchant.removePrefix(head))
            }
            if (isMoneyIn(u)) {
                // Older saves gave money in a spend category ("credited from SHIVA MEDICAL"): clear it.
                val want = moneyInRule(keyOf(u)) ?: u.categoryId?.takeIf { CategoryCatalog.isMoneyIn(it) }
                if (u.categoryId != want) u = u.copy(categoryId = want)
            } else if (u.categoryId == null) u = u.copy(categoryId = categoryFor(u.merchant))
            if (u != t) {
                store.upsert(u)
                changed++
            }
        }
        return changed
    }

    /**
     * Before 20 Dec 2026 a PhonePe "<name> sent ₹X to you." notification was read as a ₹X payment
     * *to "you"*. Payment apps never notify for money you pay, so it was really money received.
     * At start it becomes a To review "money received" card (the user keeps or deletes it); if the
     * bank SMS for the same credit is already there, it's marked as a possible duplicate (Merge).
     */
    private fun isMisreadReceivedMoney(t: Transaction): Boolean =
        t.sourceTypes == setOf(SourceType.NOTIFICATION) && t.direction == Direction.DEBIT &&
            t.merchant?.trim()?.trimEnd('.')?.equals("you", ignoreCase = true) == true

    private fun asReceivedMoney(t: Transaction): Transaction {
        val twin = store.all().firstOrNull {
            it.id != t.id && it.direction == Direction.CREDIT && it.amount == t.amount &&
                kotlin.math.abs(it.occurredAtMillis - t.occurredAtMillis) <= 10 * 60 * 1000L
        }
        return t.copy(
            direction = Direction.CREDIT, kind = TxnKind.INCOME, merchant = null, merchantKey = null, categoryId = null,
            status = TxnStatus.DRAFT, possibleDuplicateOf = twin?.id,
        )
    }

    /** Your rules first, then known brands, then shop-type words, then the built-in dictionary. */
    private fun categoryFor(merchant: String?): String? {
        if (merchant.isNullOrBlank()) return null
        MerchantNames.key(merchant)?.let { k -> rules.all()[k]?.let { return it } }
        return MerchantNames.brand(merchant)?.categoryId
            ?: MerchantNames.keywordCategory(merchant)
            ?: categorizer.categorize(merchant)
    }

    fun ignore(id: String): Transaction? {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.REVIEW, "not_a_spend")
        return update(id) { it.copy(status = TxnStatus.IGNORED) }
    }

    /** "Duplicate?" → Merge: fold this draft into the transaction it duplicates. */
    fun mergeDuplicate(id: String): Transaction? {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.REVIEW, "merge_duplicate")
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

    // ---------------------------------------------------------------------------------------------
    // Split with friends (offline). Your side of the hisaab; see split/Splits.kt.
    // ---------------------------------------------------------------------------------------------

    /** Everyone in your split list with where you stand, people you have a balance with first. */
    fun people(): List<PersonBalance> {
        val dues = splits.dues().filter { it.active }.groupBy { it.personId }
        return splits.people().map { p ->
            val rows = dues[p.id].orEmpty()
            PersonBalance(p, SplitMath.balance(rows), rows.maxOfOrNull { it.atMillis })
        }.sortedWith(
            compareByDescending<PersonBalance> { it.balance.paise != 0L }
                .thenByDescending { it.lastAtMillis ?: it.person.createdAtMillis }
                .thenBy { it.person.name.lowercase() },
        )
    }

    fun person(id: String): PersonBalance? = people().firstOrNull { it.person.id == id }

    fun personNameProblem(name: String, exceptId: String? = null): String? =
        SplitMath.nameProblem(name, splits.people(), exceptId)

    /** Adds someone to split with. Null if [personNameProblem] objects. */
    fun addPerson(name: String, nowMillis: Long): Person? {
        if (personNameProblem(name) != null) return null
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.SPLIT, "person_added")
        val p = Person(ids.next(), SplitMath.cleanName(name), nowMillis)
        splits.putPerson(p)
        return p
    }

    fun renamePerson(id: String, name: String): Boolean {
        val p = splits.people().firstOrNull { it.id == id } ?: return false
        if (personNameProblem(name, exceptId = id) != null) return false
        splits.putPerson(p.copy(name = SplitMath.cleanName(name)))
        return true
    }

    /** Removes someone with no history. Anyone with entries stays, so no hisaab is ever lost. */
    fun removePerson(id: String): Boolean {
        if (splits.dues().any { it.personId == id && it.active }) return false
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.SPLIT, "person_removed")
        splits.deletePerson(id)
        return true
    }

    /** Active rows with one person, latest first. */
    fun duesOf(personId: String): List<Due> =
        splits.dues().filter { it.personId == personId && it.active }.sortedByDescending { it.atMillis }

    /** Active split rows that belong to one transaction (shares, paid-for-me, or the settle-up it carried). */
    fun duesFor(txnId: String): List<Due> = splits.dues().filter { it.txnId == txnId && it.active }

    /** Who shares this spend with you (empty if it isn't split). */
    fun sharesOf(txnId: String): List<Due> = duesFor(txnId).filter { it.kind == DueKind.SHARE }

    /**
     * `removedAt` for rows hidden by a delete or an edit, which have no clock here. Only "is it removed"
     * is read today; a real time comes with phone-to-phone sync.
     */
    private fun removedMark(t: Transaction): Long = t.occurredAtMillis.coerceAtLeast(1L)

    /** Whether the user can split this transaction: a spend that counts and isn't a settle-up. */
    fun canSplit(t: Transaction): Boolean =
        t.direction == Direction.DEBIT && t.kind == TxnKind.SPEND && t.status != TxnStatus.IGNORED && t.splitId != SETTLE_MARK &&
            duesFor(t.id).none { it.kind == DueKind.OWE }

    /**
     * Splits a spend you paid: [shares] is each person's part (person id → amount). Your share is the
     * rest and is what every total counts from now on. Replaces an earlier split of the same spend;
     * an empty map removes the split. Returns a problem to show, or null when saved.
     */
    fun splitTransaction(txnId: String, shares: Map<String, Money>, nowMillis: Long): SplitProblem? {
        val t = store.get(txnId) ?: return SplitProblem("This entry no longer exists.")
        if (!canSplit(t)) return SplitProblem("Only spends can be split.")
        val known = splits.people().map { it.id }.toSet()
        if (shares.keys.any { it !in known }) return SplitProblem("Someone in this split was removed.")
        if (shares.values.any { it.paise <= 0 }) return SplitProblem("Each share must be more than ₹0.")
        val others = shares.values.sumOf { it.paise }
        if (others > t.amount.paise) return SplitProblem("Shares add up to more than ${t.amount.format()}.")
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.SPLIT, if (shares.isEmpty()) "split_removed" else "split_saved", "people=${shares.size}")
        sharesOf(txnId).forEach { splits.putDue(it.copy(removedAtMillis = nowMillis)) }
        for ((personId, amount) in shares) {
            splits.putDue(Due(
                id = ids.next(), personId = personId, amount = amount, kind = DueKind.SHARE,
                txnId = txnId, note = null, atMillis = t.occurredAtMillis,
            ))
        }
        store.upsert(t.copy(
            myShare = Money(t.amount.paise - others),
            splitId = if (shares.isEmpty()) null else SPLIT_MARK,
            // Splitting is a decision about this spend: it no longer needs a review card for that.
            status = if (t.status == TxnStatus.DRAFT && t.categoryId != null && t.possibleDuplicateOf == null) TxnStatus.CONFIRMED else t.status,
        ))
        return null
    }

    /**
     * Someone paid for you ("Rahul paid ₹300 for lunch"): adds the spend to your expenses and records
     * that you owe them.
     */
    fun addPaidForMe(
        personId: String, amount: Money, merchant: String, occurredAtMillis: Long, nowMillis: Long,
        categoryId: String? = null, note: String? = null,
    ): Transaction? {
        if (splits.people().none { it.id == personId } || amount.paise <= 0) return null
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.SPLIT, "paid_for_me")
        val t = addManual(amount, merchant, PaymentMode.CASH, occurredAtMillis, categoryId, note)
        splits.putDue(Due(
            id = ids.next(), personId = personId, amount = Money(-amount.paise), kind = DueKind.OWE,
            txnId = t.id, note = null, atMillis = occurredAtMillis,
        ))
        return t
    }

    /** What [settle] changed, for Undo ([undoSettle]). */
    data class Settled(val due: Due, val paymentBefore: Transaction?)

    /**
     * Records money paid back. [theyPaid]: they paid you (else you paid them). [paymentId] links the
     * bank payment that carried it; that payment then stops counting as money received or spending
     * (the spend was already counted when it was split or added).
     */
    /**
     * Why this settle-up can't be saved, or null. Nobody can pay back more than is open (that also stops
     * a double tap from saving the same cash payment twice).
     */
    fun settleProblem(personId: String, amount: Money, theyPaid: Boolean): String? {
        val b = person(personId) ?: return "This person was removed."
        val open = if (theyPaid) b.balance.paise else -b.balance.paise
        return when {
            amount.paise <= 0 -> "Enter the amount."
            open <= 0 -> if (theyPaid) "${b.person.name} doesn't owe you anything now." else "You don't owe ${b.person.name} anything now."
            amount.paise > open -> if (theyPaid) "${b.person.name} owes you only ${Money(open).format()}." else "You owe ${b.person.name} only ${Money(open).format()}."
            else -> null
        }
    }

    fun settle(personId: String, amount: Money, theyPaid: Boolean, nowMillis: Long, paymentId: String? = null, atMillis: Long? = null): Settled? {
        val p = splits.people().firstOrNull { it.id == personId } ?: return null
        if (settleProblem(personId, amount, theyPaid) != null) return null
        val payment = paymentId?.let { store.get(it) ?: return null }
        if (payment != null && payment.direction != (if (theyPaid) Direction.CREDIT else Direction.DEBIT)) return null
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.SPLIT, "settled", if (payment == null) "by=hand" else "by=payment")
        val due = Due(
            id = ids.next(), personId = personId, amount = Money(if (theyPaid) -amount.paise else amount.paise),
            kind = DueKind.SETTLE, txnId = payment?.id, note = null,
            atMillis = atMillis ?: payment?.occurredAtMillis ?: nowMillis,
        )
        splits.putDue(due)
        if (payment != null) {
            store.upsert(payment.copy(
                kind = TxnKind.TRANSFER, status = TxnStatus.CONFIRMED, possibleDuplicateOf = null, splitId = SETTLE_MARK,
                note = payment.note ?: if (theyPaid) "Paid back by ${p.name}" else "Paid back to ${p.name}",
            ))
        }
        return Settled(due, payment)
    }

    fun undoSettle(s: Settled, nowMillis: Long) {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.SPLIT, "undo_settle")
        splits.putDue(s.due.copy(removedAtMillis = nowMillis))
        s.paymentBefore?.let(store::upsert)
    }

    /** Removes one row (a mistaken settle-up). Split shares are changed from the spend instead. */
    fun removeDue(dueId: String, nowMillis: Long): Boolean {
        val d = splits.dues().firstOrNull { it.id == dueId && it.active } ?: return false
        if (d.kind != DueKind.SETTLE || d.origin != null) return false // a friend's row changes only on their phone
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.SPLIT, "settle_removed")
        splits.putDue(d.copy(removedAtMillis = nowMillis))
        d.txnId?.let { id -> update(id) { it.copy(splitId = null, kind = if (it.direction == Direction.CREDIT) TxnKind.INCOME else TxnKind.SPEND) } }
        return true
    }

    /** A bank payment that looks like a settle-up with one of [people] (same amount). The user decides. */
    data class SettleSuggestion(
        val payment: Transaction,
        /** True: money in (they paid you). False: money out (you paid them). */
        val theyPaid: Boolean,
        val people: List<PersonBalance>,
        /** The payer's name on the payment matches the person (else only the amount matched). */
        val nameMatched: Boolean = false,
    )

    /**
     * Payments of the last 30 days that look like a settle-up: the payer's name matches someone with an
     * open balance (any amount up to it), or the amount equals what's open or one share. Always a
     * question ("Paid back by Rahul?"), never automatic.
     */
    fun settleSuggestions(nowMillis: Long): List<SettleSuggestion> {
        val balances = people().filter { it.balance.paise != 0L }
        if (balances.isEmpty()) return emptyList()
        val dues = splits.dues().filter { it.active }
        val linked = dues.mapNotNullTo(HashSet()) { it.txnId }
        val dismissed = splits.dismissed()
        val from = nowMillis - REVIEW_WINDOW_DAYS * DAY_MILLIS
        return store.all().asSequence()
            .filter { it.occurredAtMillis >= from && it.status != TxnStatus.IGNORED && it.splitId == null }
            .filter { it.id !in linked && it.id !in dismissed }
            .mapNotNull { t ->
                val theyPaid = when {
                    t.direction == Direction.CREDIT && (t.kind == TxnKind.INCOME || t.kind == TxnKind.UNKNOWN) -> true
                    t.direction == Direction.DEBIT && t.kind == TxnKind.SPEND && SourceType.MANUAL !in t.sourceTypes -> false
                    else -> return@mapNotNull null
                }
                val sameWay = balances.filter { b -> theyPaid == (b.balance.paise > 0) && t.amount.paise <= kotlin.math.abs(b.balance.paise) }
                // The payer's name on the payment matches: ask about that person (any amount up to what's open).
                val byName = sameWay.filter { SplitMath.nameMatches(it.person.name, t.merchant) }
                // Otherwise the same amount as what's open or as one share.
                val byAmount = sameWay.filter { b ->
                    val open = kotlin.math.abs(b.balance.paise)
                    t.amount.paise == open || dues.any { d ->
                        d.personId == b.person.id && d.atMillis <= t.occurredAtMillis && kotlin.math.abs(d.amount.paise) == t.amount.paise &&
                            d.kind == (if (theyPaid) DueKind.SHARE else DueKind.OWE)
                    }
                }
                when {
                    byName.isNotEmpty() -> SettleSuggestion(t, theyPaid, byName, nameMatched = true)
                    byAmount.isNotEmpty() -> SettleSuggestion(t, theyPaid, byAmount)
                    else -> null
                }
            }
            .sortedByDescending { it.payment.occurredAtMillis }
            .toList()
    }

    /** "No" on a settle-up question: not asked again for this payment. */
    fun dismissSettleSuggestion(paymentId: String) {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.SPLIT, "suggestion_dismissed")
        splits.dismiss(paymentId)
    }

    /**
     * A plain-text summary to send the person (WhatsApp, SMS) from the share sheet: rows since you were
     * last even, and the total. No account numbers or bank details. Null if there's nothing to send.
     */
    fun shareText(personId: String, dateLabel: (Long) -> String): String? {
        val p = splits.people().firstOrNull { it.id == personId } ?: return null
        val rows = splits.dues().filter { it.personId == personId && it.active }.sortedBy { it.atMillis }
        if (rows.isEmpty()) return null
        var running = 0L
        var start = 0
        rows.forEachIndexed { i, d -> running += d.amount.paise; if (running == 0L) start = i + 1 }
        val open = rows.drop(start).ifEmpty { rows.takeLast(5) }
        val total = rows.sumOf { it.amount.paise }
        val lines = open.map { d ->
            val what = d.txnId?.let(store::get)?.merchant?.takeIf { it.isNotBlank() }
            val amt = Money(kotlin.math.abs(d.amount.paise)).format()
            val text = when (d.kind) {
                DueKind.SHARE -> "${what ?: "Shared spend"}: your share $amt"
                DueKind.OWE -> "${what ?: "You paid for me"}: you paid $amt for me"
                DueKind.SETTLE -> if (d.amount.paise < 0) "You paid back $amt" else "I paid back $amt"
            }
            "• ${dateLabel(d.atMillis)} · $text"
        }
        val bottom = when {
            total > 0 -> "Total: you owe me ${Money(total).format()}"
            total < 0 -> "Total: I owe you ${Money(-total).format()}"
            else -> "We're settled up 👍"
        }
        return (listOf("Hi ${p.name}, our hisaab:") + lines + listOf("", bottom, "— sent from KuberLekh")).joinToString("\n")
    }

    // ---------------- Sync with a friend's phone, no internet (split/SplitSync.kt) ----------------

    /** This phone's id for split sync. */
    fun splitDeviceId(): String = splits.deviceId()

    /**
     * A new pairing code to show. Nothing is saved: the code only counts once [enterPairCode] keeps it
     * (on this phone when the friend has scanned it, on theirs when they scan or type it).
     */
    fun newPairCode(crypto: com.chamansahu.kuberlekh.core.backup.BackupCrypto): String = SplitSync.newCode(crypto)

    /**
     * Keeps a pairing code for [personId] (the one this phone showed, or the one scanned or typed from the
     * friend's phone). Pairing finishes when the first update from their phone is imported.
     * Returns a problem to show, or null.
     */
    fun enterPairCode(personId: String, typed: String, crypto: com.chamansahu.kuberlekh.core.backup.BackupCrypto): String? {
        val p = splits.people().firstOrNull { it.id == personId } ?: return "This person was removed."
        val key = SplitSync.keyFromCode(typed, crypto) ?: return "That isn't a KuberLekh pairing code. It has 20 letters and numbers."
        splits.putPerson(p.copy(pairKey = key, peerDevice = null, syncedAtMillis = null))
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.SPLIT, "pair_code_kept")
        return null
    }

    /** Stops syncing with this person's phone. Their rows already imported stay. */
    fun unpair(personId: String) {
        val p = splits.people().firstOrNull { it.id == personId } ?: return
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.SPLIT, "unpaired")
        splits.putPerson(p.copy(pairKey = null, peerDevice = null))
    }

    /**
     * The encrypted update file for a paired friend: every row written on this phone for them (removed
     * ones too, so their phone removes them). Labels are payee names only. Null if not paired.
     */
    fun exportSplitFile(personId: String, crypto: com.chamansahu.kuberlekh.core.backup.BackupCrypto, nowMillis: Long): ByteArray? {
        val p = splits.people().firstOrNull { it.id == personId } ?: return null
        val key = p.pairKey ?: return null
        val rows = splits.dues().filter { it.personId == personId && it.origin == null }.map { d ->
            SplitSync.SentRow(
                id = d.id, amount = d.amount, kind = d.kind,
                label = d.txnId?.let(store::get)?.merchant ?: d.note,
                atMillis = d.atMillis, removedAtMillis = d.removedAtMillis,
            )
        }
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.SPLIT, "update_sent", "rows=${rows.size}")
        return SplitSync.seal(SplitSync.Payload(splits.deviceId(), p.peerDevice, nowMillis, rows), key, crypto)
    }

    /** What importing a friend's update did. [problem] is set (and nothing changed) when it couldn't be read. */
    data class SplitImport(
        val problem: String? = null,
        val personId: String? = null,
        val personName: String = "",
        /** New rows from them. */
        val added: Int = 0,
        /** Spends added to your expenses for shares they split with you. */
        val spendsAdded: Int = 0,
        /** Rows you had already written yourself (same payment), kept once. */
        val matched: Int = 0,
        /** Rows they undid or changed. */
        val removed: Int = 0,
        /** The first update from this friend's phone: pairing just finished on this side. */
        val firstUpdate: Boolean = false,
    )

    /** Imports a friend's `.klsplit` update. Safe to repeat: rows are matched by id. */
    fun importSplitFile(bytes: ByteArray, crypto: com.chamansahu.kuberlekh.core.backup.BackupCrypto, nowMillis: Long): SplitImport {
        if (bytes.size > SplitSync.MAX_BYTES) return SplitImport("This file is too large to be a KuberLekh update.")
        val from = SplitSync.sender(bytes) ?: return SplitImport("This isn't a KuberLekh split update.")
        if (from == splits.deviceId()) return SplitImport("This is your own update. Send it to your friend; import theirs here.")
        val candidates = splits.people().filter { it.paired && (it.peerDevice == from || it.peerDevice == null) }
            .sortedByDescending { it.peerDevice == from }
        var person: Person? = null
        var payload: SplitSync.Payload? = null
        for (c in candidates) {
            payload = SplitSync.open(bytes, c.pairKey!!, crypto)
            if (payload != null) { person = c; break }
        }
        if (person == null || payload == null) {
            log?.warn(com.chamansahu.kuberlekh.core.log.Feature.SPLIT, "update_unknown_sender")
            if (candidates.any { it.peerDevice == from }) return SplitImport("This update is damaged or was changed. Ask for a new one.")
            return SplitImport("This update is from a phone you haven't paired with. Open their name → Pair with their phone, then ask for a new update.")
        }
        if (payload.to != null && payload.to != splits.deviceId()) return SplitImport("This update was made for another phone.")

        val all = splits.dues().associateBy { it.id }.toMutableMap()
        val twinned = all.values.mapNotNullTo(HashSet()) { it.twinOf }
        var added = 0; var spends = 0; var matched = 0; var removed = 0
        for (r in payload.rows) {
            val existing = all[r.id]
            if (existing != null) {
                // Only rows that came from this friend can change; an id clash with anything else is ignored.
                if (existing.origin != from || existing.personId != person.id) continue
                if (r.removedAtMillis != null && existing.active) {
                    splits.putDue(existing.copy(removedAtMillis = r.removedAtMillis))
                    if (existing.kind == DueKind.OWE) existing.txnId?.let(store::delete) // the spend this row added
                    removed++
                }
                continue
            }
            val due = Due(
                id = r.id, personId = person.id, amount = Money(-r.amount.paise), kind = SplitSync.mirror(r.kind),
                txnId = null, note = r.label, atMillis = r.atMillis, removedAtMillis = r.removedAtMillis, origin = from,
            )
            if (due.removedAtMillis != null) { splits.putDue(due); all[due.id] = due; continue } // history only
            val twin = SplitSync.twinOf(due, all.values.toList(), twinned)
            if (twin != null) {
                val kept = due.copy(removedAtMillis = nowMillis, twinOf = twin.id)
                splits.putDue(kept); all[kept.id] = kept
                twinned += twin.id
                matched++
                continue
            }
            // They paid and split it with you: your share is your spend, added to your expenses.
            val spend = if (due.kind == DueKind.OWE) {
                spends++
                addManual(
                    Money(-due.amount.paise), r.label?.takeIf { it.isNotBlank() } ?: "Split with ${person.name}",
                    PaymentMode.UNKNOWN, r.atMillis, note = "Split by ${person.name}",
                )
            } else null
            val saved = due.copy(txnId = spend?.id)
            splits.putDue(saved); all[saved.id] = saved
            added++
        }
        val first = person.peerDevice == null
        splits.putPerson(person.copy(peerDevice = from, syncedAtMillis = nowMillis))
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.SPLIT, "update_imported", "added=$added matched=$matched removed=$removed")
        return SplitImport(null, person.id, person.name, added, spends, matched, removed, first)
    }

    /** Due rows hidden by the last [delete] of each transaction, for [undoDelete]. In memory only. */
    private val hiddenWithDeleted = HashMap<String, List<Due>>()

    private fun update(id: String, change: (Transaction) -> Transaction): Transaction? =
        store.get(id)?.let(change)?.also(store::upsert)

    /** Everything to put in a backup file. [ownerNames] come from the platform's secure settings. */
    fun backupData(ownerNames: List<String>, nowMillis: Long) = com.chamansahu.kuberlekh.core.backup.BackupData(
        createdAtMillis = nowMillis,
        transactions = store.all(),
        deletedEventIds = store.deletedEventIds().toList(),
        categoryRules = rules.all().toMap(),
        payeeNames = rules.names().toMap(),
        customCategories = rules.customCategories(),
        ownerNames = ownerNames,
        people = splits.people(),
        dues = splits.dues(),
        dismissedSettles = splits.dismissed().toList(),
        splitDevice = splits.deviceId(),
    )

    /**
     * Replaces everything on this device with the backup (the app asks the user first).
     * Owner names are applied too; the caller also saves them in its secure settings.
     * Returns how many transactions were restored.
     */
    fun restoreBackup(d: com.chamansahu.kuberlekh.core.backup.BackupData): Int {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.BACKUP, "restore", "count=${d.transactions.size}")
        enricher.clear()
        store.replaceAll(d.transactions.distinctBy { it.id })
        store.addDeletedEvents(d.deletedEventIds)
        rules.replaceAll(d.categoryRules, d.payeeNames, d.customCategories)
        splits.replaceAll(d.people, d.dues, d.dismissedSettles)
        d.splitDevice?.let(splits::setDeviceId)
        hiddenWithDeleted.clear()
        CategoryCatalog.setCustom(rules.customCategories())
        setOwnerNames(d.ownerNames)
        return store.all().size
    }

    /** Wipes every transaction on this device. Settings asks the user to confirm first. */
    fun deleteAllData() {
        log?.warn(com.chamansahu.kuberlekh.core.log.Feature.DATA, "delete_all", "count=${store.all().size}")
        store.clear()
        rules.clear() // also the user's own categories
        splits.clear() // people and the split hisaab
        hiddenWithDeleted.clear()
        CategoryCatalog.setCustom(emptyList())
        enricher.clear()
    }

    fun transactions(): List<Transaction> = store.all().sortedByDescending { it.occurredAtMillis }

    fun toReview(): List<Transaction> = transactions().filter { it.needsReview }

    /**
     * What the To review list shows: only the last [windowDays] days. A first import brings months of
     * history; asking about hundreds of old payments helps no one. Older ones are counted separately.
     */
    fun recentToReview(nowMillis: Long, windowDays: Int = REVIEW_WINDOW_DAYS): List<Transaction> {
        val from = nowMillis - windowDays * DAY_MILLIS
        return toReview().filter { it.occurredAtMillis >= from }.sortedByDescending { it.occurredAtMillis } // latest first
    }

    fun olderToReview(nowMillis: Long, windowDays: Int = REVIEW_WINDOW_DAYS): List<Transaction> {
        val from = nowMillis - windowDays * DAY_MILLIS
        return toReview().filter { it.occurredAtMillis < from }
    }

    /** "Leave older ones as they are": marks them reviewed; ones without a category stay Uncategorised. */
    fun acceptOlder(nowMillis: Long, windowDays: Int = REVIEW_WINDOW_DAYS): Int {
        log?.info(com.chamansahu.kuberlekh.core.log.Feature.REVIEW, "accept_older")
        val older = olderToReview(nowMillis, windowDays)
        older.forEach { store.upsert(it.copy(status = TxnStatus.CONFIRMED, possibleDuplicateOf = null)) }
        return older.size
    }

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
        val brand = MerchantNames.brand(a.counterparty)
        val baseKind = if (a.kind == TxnKind.UNKNOWN && a.direction == Direction.DEBIT) TxnKind.SPEND else a.kind
        // "DREAMPLUG TECHN" (CRED) is a card bill, "SHAREMARKET" an investment: not spending.
        val kind0 = if (brand?.kind != null && a.direction == Direction.DEBIT && baseKind == TxnKind.SPEND) brand.kind else baseKind
        val key = MerchantNames.key(a.counterparty)
        val merchant = key?.let { rules.names()[it] } ?: brand?.name ?: a.counterparty
        // Money in from a known shop/app is money back (refund), from an investment app a transfer;
        // from a person it stays "money received" and never reduces spending.
        val kind1 = if (a.direction == Direction.CREDIT && kind0 == TxnKind.INCOME && brand != null) {
            when (brand.kind) {
                TxnKind.TRANSFER -> TxnKind.TRANSFER
                null -> if (brand.categoryId != null) TxnKind.REFUND else kind0
                else -> kind0
            }
        } else kind0
        val kind = learnedKind(a.direction, kind1, key)
        return Transaction(
            id = ids.next(), amount = a.amount, myShare = a.amount, direction = a.direction, kind = kind,
            mode = a.mode, accountLast4 = a.accountLast4, merchant = merchant, institution = a.institution, merchantKey = key,
            categoryId = if (a.direction == Direction.CREDIT && kind != TxnKind.REFUND) moneyInCategory(a, kind, key, brand)
                else categoryFor(a.counterparty),
            occurredAtMillis = a.occurredAtMillis,
            // Money from someone the user already chose to keep: no card.
            status = if (a.direction == Direction.CREDIT && kind == TxnKind.INCOME && isKeptPayer(key)) TxnStatus.CONFIRMED else TxnStatus.DRAFT,
            sourceEventIds = listOf(a.eventId), sourceTypes = setOf(a.source),
            reference = a.reference,
            confidence = if (a.kind == TxnKind.UNKNOWN) minOf(a.confidence, 0.6) else a.confidence,
            balance = a.balance,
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
        val institution = when {
            t.institution == null -> a.institution
            a.institution == null || t.institution.contains(a.institution) -> t.institution
            else -> "${t.institution} · ${a.institution}"
        }
        return t.copy(
            institution = institution,
            accountLast4 = t.accountLast4 ?: a.accountLast4,
            reference = t.reference ?: a.reference,
            balance = t.balance ?: a.balance,
            mode = if (t.mode == PaymentMode.UNKNOWN) a.mode else t.mode,
            merchant = merchant,
            categoryId = t.categoryId ?: if (isMoneyIn(t)) moneyInRule(MerchantNames.key(a.counterparty)) else categoryFor(a.counterparty),
            sourceEventIds = (t.sourceEventIds + a.eventId).distinct(),
            sourceTypes = t.sourceTypes + a.source,
            confidence = maxOf(t.confidence, a.confidence),
        )
    }
}

const val REVIEW_WINDOW_DAYS = 30

/** [Transaction.splitId] of a spend shared with friends. */
const val SPLIT_MARK = "split"
/** [Transaction.splitId] of a payment that settled a split; not spending, not money received. */
const val SETTLE_MARK = "settle"

/** Learned "keep money from this payer" rules live in the rule store under this key prefix. */
private const val KEEP_PREFIX = "in:"
/** Learned "Money in" category per payer. */
private const val MONEY_IN_PREFIX = "cr:"
private const val KEEP = "@keep"
private const val DAY_MILLIS = 86_400_000L
/** How far a statement's date may be from the SMS time of the same payment (posting delays). */
private const val STATEMENT_WINDOW = 3 * DAY_MILLIS
/** Gaps the user ignored are kept with the deleted-message ids, under this prefix (ids only). */
private const val GAP_PREFIX = "gap:"
/** The name of a spend added from a balance gap when the user gives none. */
const val GAP_NAME = "Spent with no SMS"

/** A merchant said "paid" but no bank alert came: always ask the user. */
private const val UNCONFIRMED_MERCHANT_PAYMENT = 0.6

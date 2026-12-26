package com.chamansahu.kuberlekh.core.storage

import app.cash.sqldelight.db.SqlDriver
import com.chamansahu.kuberlekh.core.TransactionStore
import com.chamansahu.kuberlekh.core.db.KuberLekhDb
import com.chamansahu.kuberlekh.core.db.Txn
import com.chamansahu.kuberlekh.core.model.Direction
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.SourceType
import com.chamansahu.kuberlekh.core.model.Transaction
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.core.model.TxnStatus

/**
 * Transactions in the app's database. The driver decides encryption: the Android app passes a
 * SQLCipher driver whose key lives in the Keystore; tests pass an in-memory SQLite driver.
 *
 * The engine reads all transactions often, so rows are loaded once and kept in memory;
 * every change is written through to the database immediately.
 */
class SqlTransactionStore(driver: SqlDriver) : TransactionStore {
    private val queries = KuberLekhDb(driver).txnQueries
    private val deletedQueries = KuberLekhDb(driver).deletedEventQueries
    private val cache = LinkedHashMap<String, Transaction>()
    private val deleted = HashSet<String>()

    init {
        queries.selectAll().executeAsList().forEach { row -> toModel(row)?.let { cache[it.id] = it } }
        deleted += deletedQueries.selectAllDeleted().executeAsList()
    }

    override fun deletedEventIds(): Set<String> = deleted

    override fun addDeletedEvents(ids: Collection<String>) {
        if (ids.isEmpty()) return
        deletedQueries.transaction { ids.forEach { deletedQueries.insertDeleted(it) } }
        deleted += ids
    }

    override fun removeDeletedEvents(ids: Collection<String>) {
        if (ids.isEmpty()) return
        deletedQueries.transaction { ids.forEach { deletedQueries.removeDeleted(it) } }
        deleted -= ids.toSet()
    }

    override fun all(): List<Transaction> = cache.values.toList()
    override fun get(id: String): Transaction? = cache[id]

    override fun upsert(txn: Transaction) {
        queries.upsert(toRow(txn))
        cache[txn.id] = txn
    }

    override fun delete(id: String) {
        queries.deleteById(id)
        cache.remove(id)
    }

    override fun clear() {
        queries.transaction {
            queries.deleteAll()
            deletedQueries.deleteAllDeleted()
        }
        cache.clear()
        deleted.clear()
    }

    override fun replaceAll(txns: List<Transaction>) {
        queries.transaction {
            queries.deleteAll()
            deletedQueries.deleteAllDeleted()
            txns.forEach { queries.upsert(toRow(it)) }
        }
        deleted.clear()
        cache.clear()
        txns.forEach { cache[it.id] = it }
    }

    companion object {
        /** Creates the tables on a fresh database. Call once when opening a new driver. */
        fun createSchema(driver: SqlDriver) {
            KuberLekhDb.Schema.create(driver)
        }

        fun toRow(t: Transaction) = Txn(
            id = t.id,
            amount_paise = t.amount.paise,
            my_share_paise = t.myShare.paise,
            direction = t.direction.name,
            kind = t.kind.name,
            mode = t.mode.name,
            account_last4 = t.accountLast4,
            merchant = t.merchant,
            category_id = t.categoryId,
            occurred_at = t.occurredAtMillis,
            status = t.status.name,
            source_event_ids = t.sourceEventIds.joinToString(SEP),
            source_types = t.sourceTypes.joinToString(SEP) { it.name },
            reference = t.reference,
            confidence = t.confidence,
            possible_duplicate_of = t.possibleDuplicateOf,
            split_id = t.splitId,
            enriched = if (t.enriched) 1L else 0L,
            institution = t.institution,
            note = t.note,
            merchant_key = t.merchantKey,
            balance_paise = t.balance?.paise,
        )

        /** Returns null for a row written by a newer app version with values this version doesn't know. */
        fun toModel(r: Txn): Transaction? = runCatching {
            Transaction(
                id = r.id,
                amount = Money(r.amount_paise),
                myShare = Money(r.my_share_paise),
                direction = Direction.valueOf(r.direction),
                kind = TxnKind.valueOf(r.kind),
                mode = PaymentMode.valueOf(r.mode),
                accountLast4 = r.account_last4,
                merchant = r.merchant,
                categoryId = r.category_id,
                occurredAtMillis = r.occurred_at,
                status = TxnStatus.valueOf(r.status),
                sourceEventIds = r.source_event_ids.split(SEP).filter { it.isNotEmpty() },
                sourceTypes = r.source_types.split(SEP).filter { it.isNotEmpty() }.map { SourceType.valueOf(it) }.toSet(),
                reference = r.reference,
                confidence = r.confidence,
                possibleDuplicateOf = r.possible_duplicate_of,
                splitId = r.split_id,
                enriched = r.enriched != 0L,
                institution = r.institution,
                note = r.note,
                merchantKey = r.merchant_key,
                balance = r.balance_paise?.let(::Money),
            )
        }.getOrNull()

        private const val SEP = ","
    }
}

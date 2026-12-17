package com.chamansahu.kuberlekh.core.storage

import app.cash.sqldelight.db.SqlDriver
import com.chamansahu.kuberlekh.core.db.KuberLekhDb
import com.chamansahu.kuberlekh.core.db.Pending_alert
import com.chamansahu.kuberlekh.core.match.PendingAlertStore
import com.chamansahu.kuberlekh.core.model.Direction
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.ParsedAlert
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.SourceType
import com.chamansahu.kuberlekh.core.model.TxnKind

/** Waiting merchant messages in the app database; cached in memory, written through. */
class SqlPendingAlertStore(driver: SqlDriver) : PendingAlertStore {
    private val queries = KuberLekhDb(driver).pendingAlertQueries
    private val cache = LinkedHashMap<String, ParsedAlert>()

    init {
        queries.selectAllPending().executeAsList().forEach { r -> toModel(r)?.let { cache[it.eventId] = it } }
    }

    override fun all(): List<ParsedAlert> = cache.values.toList()

    override fun add(alert: ParsedAlert) {
        queries.insertPending(toRow(alert))
        cache[alert.eventId] = alert
    }

    override fun remove(eventId: String) {
        queries.deletePending(eventId)
        cache.remove(eventId)
    }

    override fun clear() {
        queries.deleteAllPending()
        cache.clear()
    }

    private fun toRow(a: ParsedAlert) = Pending_alert(
        event_id = a.eventId, source = a.source.name, template_id = a.templateId, amount_paise = a.amount.paise,
        direction = a.direction.name, kind = a.kind.name, mode = a.mode.name, account_last4 = a.accountLast4,
        counterparty = a.counterparty, reference = a.reference, balance_paise = a.balance?.paise,
        occurred_at = a.occurredAtMillis, confidence = a.confidence, enrich_only = if (a.enrichOnly) 1L else 0L,
        institution = a.institution,
    )

    private fun toModel(r: Pending_alert): ParsedAlert? = runCatching {
        ParsedAlert(
            eventId = r.event_id, source = SourceType.valueOf(r.source), templateId = r.template_id,
            amount = Money(r.amount_paise), direction = Direction.valueOf(r.direction), kind = TxnKind.valueOf(r.kind),
            mode = PaymentMode.valueOf(r.mode), accountLast4 = r.account_last4, counterparty = r.counterparty,
            reference = r.reference, balance = r.balance_paise?.let(::Money), occurredAtMillis = r.occurred_at,
            confidence = r.confidence, enrichOnly = r.enrich_only != 0L, institution = r.institution,
        )
    }.getOrNull()
}

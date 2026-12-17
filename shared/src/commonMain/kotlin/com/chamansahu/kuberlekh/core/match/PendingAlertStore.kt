package com.chamansahu.kuberlekh.core.match

import com.chamansahu.kuberlekh.core.model.ParsedAlert

/**
 * Merchant messages waiting for their bank alert (see [Enricher]). Parsed fields only, never the
 * message text. Kept in the encrypted database on Android so a restart doesn't lose them.
 */
interface PendingAlertStore {
    fun all(): List<ParsedAlert>
    fun add(alert: ParsedAlert)
    fun remove(eventId: String)
    fun clear()
}

class InMemoryPendingAlertStore : PendingAlertStore {
    private val items = LinkedHashMap<String, ParsedAlert>()
    override fun all(): List<ParsedAlert> = items.values.toList()
    override fun add(alert: ParsedAlert) { items[alert.eventId] = alert }
    override fun remove(eventId: String) { items.remove(eventId) }
    override fun clear() = items.clear()
}

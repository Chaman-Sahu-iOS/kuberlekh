package com.chamansahu.kuberlekh.core.storage

import app.cash.sqldelight.db.SqlDriver
import com.chamansahu.kuberlekh.core.categorize.CategoryRuleStore
import com.chamansahu.kuberlekh.core.db.KuberLekhDb

/** Learned category rules and payee names in the app database; cached in memory, written through. */
class SqlCategoryRuleStore(driver: SqlDriver, private val clock: () -> Long) : CategoryRuleStore {
    private val queries = KuberLekhDb(driver).categoryRuleQueries
    private val aliasQueries = KuberLekhDb(driver).merchantAliasQueries
    private val cache = LinkedHashMap<String, String>()
    private val aliases = LinkedHashMap<String, String>()

    init {
        queries.selectAllRules().executeAsList().forEach { cache[it.merchant_key] = it.category_id }
        aliasQueries.selectAllAliases().executeAsList().forEach { aliases[it.merchant_key] = it.display_name }
    }

    override fun names(): Map<String, String> = aliases

    override fun putName(merchantKey: String, name: String) {
        aliasQueries.upsertAlias(merchantKey, name, clock())
        aliases[merchantKey] = name
    }

    override fun all(): Map<String, String> = cache

    override fun put(merchantKey: String, categoryId: String) {
        queries.upsertRule(merchantKey, categoryId, clock())
        cache[merchantKey] = categoryId
    }

    override fun clear() {
        queries.deleteAllRules()
        aliasQueries.deleteAllAliases()
        cache.clear()
        aliases.clear()
    }
}

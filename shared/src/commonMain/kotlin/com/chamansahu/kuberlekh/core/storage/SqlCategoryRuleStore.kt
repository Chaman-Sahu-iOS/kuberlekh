package com.chamansahu.kuberlekh.core.storage

import app.cash.sqldelight.db.SqlDriver
import com.chamansahu.kuberlekh.core.categorize.CategoryRuleStore
import com.chamansahu.kuberlekh.core.db.KuberLekhDb

/** Learned category rules in the app database; cached in memory, written through. */
class SqlCategoryRuleStore(driver: SqlDriver, private val clock: () -> Long) : CategoryRuleStore {
    private val queries = KuberLekhDb(driver).categoryRuleQueries
    private val cache = LinkedHashMap<String, String>()

    init {
        queries.selectAllRules().executeAsList().forEach { cache[it.merchant_key] = it.category_id }
    }

    override fun all(): Map<String, String> = cache

    override fun put(merchantKey: String, categoryId: String) {
        queries.upsertRule(merchantKey, categoryId, clock())
        cache[merchantKey] = categoryId
    }

    override fun clear() {
        queries.deleteAllRules()
        cache.clear()
    }
}

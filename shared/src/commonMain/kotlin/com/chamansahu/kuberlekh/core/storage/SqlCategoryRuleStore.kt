package com.chamansahu.kuberlekh.core.storage

import app.cash.sqldelight.db.SqlDriver
import com.chamansahu.kuberlekh.core.categorize.CategoryCatalog
import com.chamansahu.kuberlekh.core.categorize.CategoryInfo
import com.chamansahu.kuberlekh.core.categorize.CategoryRuleStore
import com.chamansahu.kuberlekh.core.db.KuberLekhDb

/** Learned category rules, payee names and the user's own categories in the app database; cached in memory, written through. */
class SqlCategoryRuleStore(driver: SqlDriver, private val clock: () -> Long) : CategoryRuleStore {
    private val queries = KuberLekhDb(driver).categoryRuleQueries
    private val aliasQueries = KuberLekhDb(driver).merchantAliasQueries
    private val customQueries = KuberLekhDb(driver).customCategoryQueries
    private val cache = LinkedHashMap<String, String>()
    private val aliases = LinkedHashMap<String, String>()
    private val custom = LinkedHashMap<String, CategoryInfo>()

    init {
        queries.selectAllRules().executeAsList().forEach { cache[it.merchant_key] = it.category_id }
        aliasQueries.selectAllAliases().executeAsList().forEach { aliases[it.merchant_key] = it.display_name }
        customQueries.selectAllCustom().executeAsList().forEach {
            custom[it.id] = CategoryCatalog.customInfo(it.id, it.name, it.group_id, it.color)
        }
    }

    override fun customCategories(): List<CategoryInfo> = custom.values.toList()

    override fun putCustomCategory(info: CategoryInfo) {
        customQueries.upsertCustom(info.id, info.short, info.group, clock(), info.color)
        custom[info.id] = info
    }

    override fun deleteCustomCategory(id: String) {
        queries.transaction {
            customQueries.deleteCustom(id)
            queries.deleteRulesForCategory(id)
        }
        custom.remove(id)
        cache.entries.removeAll { it.value == id }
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

    override fun replaceAll(rules: Map<String, String>, names: Map<String, String>, custom: List<CategoryInfo>) {
        queries.transaction {
            clear()
            custom.forEach(::putCustomCategory)
            rules.forEach { (k, v) -> put(k, v) }
            names.forEach { (k, v) -> putName(k, v) }
        }
    }

    override fun clear() {
        queries.deleteAllRules()
        aliasQueries.deleteAllAliases()
        customQueries.deleteAllCustom()
        cache.clear()
        aliases.clear()
        custom.clear()
    }
}

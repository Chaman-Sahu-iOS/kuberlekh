package com.chamansahu.kuberlekh.core.categorize

/**
 * Categories the user taught ("UDUPI CAFE is always Eating out"), keyed by [MerchantNames.key].
 * Kept on the device with the transactions (encrypted on Android) and deleted with them.
 */
interface CategoryRuleStore {
    fun all(): Map<String, String>
    fun put(merchantKey: String, categoryId: String)
    /** Names the user gave payees ("B121 SECTOR 5" → "Milk vendor"). */
    fun names(): Map<String, String>
    fun putName(merchantKey: String, name: String)
    /** Categories the user made (see [CategoryCatalog.customInfo]), oldest first. */
    fun customCategories(): List<CategoryInfo>
    fun putCustomCategory(info: CategoryInfo)
    /** Removes the category and every rule that pointed at it. */
    fun deleteCustomCategory(id: String)
    fun clear()
}

class InMemoryCategoryRuleStore : CategoryRuleStore {
    private val rules = LinkedHashMap<String, String>()
    private val aliases = LinkedHashMap<String, String>()
    private val custom = LinkedHashMap<String, CategoryInfo>()
    override fun all(): Map<String, String> = rules
    override fun put(merchantKey: String, categoryId: String) { rules[merchantKey] = categoryId }
    override fun names(): Map<String, String> = aliases
    override fun putName(merchantKey: String, name: String) { aliases[merchantKey] = name }
    override fun customCategories(): List<CategoryInfo> = custom.values.toList()
    override fun putCustomCategory(info: CategoryInfo) { custom[info.id] = info }
    override fun deleteCustomCategory(id: String) {
        custom.remove(id)
        rules.entries.removeAll { it.value == id }
    }
    override fun clear() { rules.clear(); aliases.clear(); custom.clear() }
}

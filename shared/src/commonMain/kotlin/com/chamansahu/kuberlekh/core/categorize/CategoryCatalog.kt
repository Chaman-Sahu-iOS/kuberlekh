package com.chamansahu.kuberlekh.core.categorize

/** Display catalogue. Ids are stable; the top-level group drives colours and the Insights donut. */
data class CategoryInfo(val id: String, val name: String, val group: String)

object CategoryCatalog {
    const val UNCATEGORISED = "uncategorised"

    val all: List<CategoryInfo> = listOf(
        CategoryInfo(Categories.FOOD_DELIVERY, "Food › Delivery", "food"),
        CategoryInfo(Categories.FOOD_EATING_OUT, "Food › Eating out", "food"),
        CategoryInfo(Categories.GROCERIES_QUICK, "Groceries › Quick commerce", "groceries"),
        CategoryInfo(Categories.GROCERIES_DAILY, "Groceries › Daily needs", "groceries"),
        CategoryInfo(Categories.SHOPPING_ONLINE, "Shopping › Online", "shopping"),
        CategoryInfo(Categories.TRANSPORT_CAB, "Transport › Cab and auto", "transport"),
        CategoryInfo(Categories.TRANSPORT_PUBLIC, "Transport › Metro and bus", "transport"),
        CategoryInfo(Categories.TRANSPORT_FUEL, "Transport › Fuel", "transport"),
        CategoryInfo(Categories.ENTERTAINMENT_OTT, "Entertainment › Subscriptions", "entertainment"),
        CategoryInfo(Categories.BILLS_TELECOM, "Bills › Phone and internet", "bills"),
        CategoryInfo(Categories.BILLS_UTILITIES, "Bills › Electricity, gas, water", "bills"),
        CategoryInfo(Categories.HEALTH_MEDICAL, "Health › Medicines and doctor", "health"),
        CategoryInfo(Categories.HOME_SERVICES, "Home › Help and repairs", "home"),
        CategoryInfo(Categories.PERSONAL_CARE, "Personal › Salon and care", "personal"),
        CategoryInfo(Categories.GIFTS_DONATIONS, "Gifts and donations", "gifts"),
        CategoryInfo(Categories.INVESTMENTS, "Money › Investments", "money"),
        CategoryInfo(UNCATEGORISED, "Uncategorised", "other"),
    )

    val groupNames = mapOf(
        "food" to "Food", "groceries" to "Groceries", "shopping" to "Shopping", "transport" to "Transport",
        "entertainment" to "Entertainment", "bills" to "Bills", "health" to "Health", "home" to "Home",
        "personal" to "Personal", "gifts" to "Gifts", "money" to "Money", "other" to "Other",
    )

    private val byId = all.associateBy { it.id }

    fun info(id: String?): CategoryInfo = byId[id ?: UNCATEGORISED] ?: CategoryInfo(id ?: UNCATEGORISED, id ?: "Uncategorised", "other")
    fun groupOf(id: String?): String = info(id).group
}

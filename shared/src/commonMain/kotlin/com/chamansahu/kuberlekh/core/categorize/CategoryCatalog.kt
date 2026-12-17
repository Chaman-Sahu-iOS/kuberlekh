package com.chamansahu.kuberlekh.core.categorize

/**
 * Display catalogue. Ids are stable; the top-level group drives colours and the Insights donut.
 * [name] is the full "Group › Category" label; [short] is what fits on a chip and still makes sense
 * on its own ("Groceries · daily needs", not just "Daily needs").
 */
data class CategoryInfo(val id: String, val name: String, val group: String, val short: String = name.substringAfter("› "))

object CategoryCatalog {
    const val UNCATEGORISED = "uncategorised"

    val all: List<CategoryInfo> = listOf(
        CategoryInfo(Categories.FOOD_DELIVERY, "Food › Delivery", "food", "Food delivery"),
        CategoryInfo(Categories.FOOD_EATING_OUT, "Food › Eating out", "food", "Eating out"),
        CategoryInfo(Categories.GROCERIES_QUICK, "Groceries › Quick commerce", "groceries", "Groceries · Zepto, Blinkit…"),
        CategoryInfo(Categories.GROCERIES_DAILY, "Groceries › Daily needs", "groceries", "Groceries · daily needs"),
        CategoryInfo(Categories.SHOPPING_ONLINE, "Shopping › Online", "shopping", "Online shopping"),
        CategoryInfo(Categories.TRANSPORT_CAB, "Transport › Cab and auto", "transport", "Cab & auto"),
        CategoryInfo(Categories.TRANSPORT_PUBLIC, "Transport › Metro and bus", "transport", "Metro, bus, train"),
        CategoryInfo(Categories.TRANSPORT_FUEL, "Transport › Fuel", "transport", "Fuel"),
        CategoryInfo(Categories.ENTERTAINMENT_OTT, "Entertainment › Subscriptions", "entertainment", "Subscriptions"),
        CategoryInfo(Categories.BILLS_TELECOM, "Bills › Phone and internet", "bills", "Phone & internet"),
        CategoryInfo(Categories.BILLS_UTILITIES, "Bills › Electricity, gas, water", "bills", "Electricity, gas, water"),
        CategoryInfo(Categories.HEALTH_MEDICAL, "Health › Medicines and doctor", "health", "Medicines & doctor"),
        CategoryInfo(Categories.HOME_SERVICES, "Home › Help and repairs", "home", "Home help & repairs"),
        CategoryInfo(Categories.PERSONAL_CARE, "Personal › Salon and care", "personal", "Salon & care"),
        CategoryInfo(Categories.SHOPPING_STORE, "Shopping › In store", "shopping", "Shopping in store"),
        CategoryInfo(Categories.HOME_RENT, "Home › Rent", "home", "Rent"),
        CategoryInfo(Categories.BILLS_INSURANCE, "Bills › Insurance", "bills", "Insurance"),
        CategoryInfo(Categories.EDUCATION, "Education › Fees and courses", "education", "Education"),
        CategoryInfo(Categories.TRAVEL, "Travel › Trips and stays", "travel", "Travel & stays"),
        CategoryInfo(Categories.GIFTS_DONATIONS, "Gifts and donations", "gifts", "Gifts & donations"),
        CategoryInfo(Categories.INVESTMENTS, "Money › Investments", "money", "Investments"),
        CategoryInfo(UNCATEGORISED, "Uncategorised", "other"),
    )

    val groupNames = mapOf(
        "food" to "Food", "groceries" to "Groceries", "shopping" to "Shopping", "transport" to "Transport",
        "entertainment" to "Entertainment", "bills" to "Bills", "health" to "Health", "home" to "Home",
        "personal" to "Personal", "gifts" to "Gifts", "money" to "Money", "education" to "Education",
        "travel" to "Travel", "other" to "Other",
    )

    private val byId = all.associateBy { it.id }

    fun info(id: String?): CategoryInfo = byId[id ?: UNCATEGORISED] ?: CategoryInfo(id ?: UNCATEGORISED, id ?: "Uncategorised", "other")
    fun groupOf(id: String?): String = info(id).group
}

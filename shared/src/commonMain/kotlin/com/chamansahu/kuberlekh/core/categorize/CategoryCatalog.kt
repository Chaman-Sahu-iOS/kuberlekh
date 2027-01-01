package com.chamansahu.kuberlekh.core.categorize

/**
 * Display catalogue. Ids are stable; the top-level group drives colours and the Insights donut.
 * [name] is the full "Group › Category" label; [short] is what fits on a chip and still makes sense
 * on its own ("Groceries · daily needs", not just "Daily needs").
 */
data class CategoryInfo(
    val id: String,
    val name: String,
    val group: String,
    val short: String = name.substringAfter("› "),
    /** A colour the user picked for their own category ("#7A5AD8", one of [CategoryCatalog.COLORS]); null = the group's colour. */
    val color: String? = null,
)

object CategoryCatalog {
    const val UNCATEGORISED = "uncategorised"

    /** Categories that ship with the app. */
    val builtIn: List<CategoryInfo> = listOf(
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
        // Money in: for credits only; never part of spending.
        CategoryInfo(Categories.IN_PEOPLE, "Money in › From friends & family", INCOME_GROUP, "From friends & family"),
        CategoryInfo(Categories.IN_SALARY, "Money in › Salary", INCOME_GROUP, "Salary"),
        CategoryInfo(Categories.IN_ALLOWANCE, "Money in › Meal card & allowances", INCOME_GROUP, "Meal card & allowances"),
        CategoryInfo(Categories.IN_INTEREST, "Money in › Interest & dividends", INCOME_GROUP, "Interest & dividends"),
        CategoryInfo(Categories.IN_CASHBACK, "Money in › Cashback & rewards", INCOME_GROUP, "Cashback & rewards"),
        CategoryInfo(Categories.IN_INVESTMENT, "Money in › Investment returns", INCOME_GROUP, "Investment returns"),
        CategoryInfo(Categories.IN_OWN, "Money in › From your own account", INCOME_GROUP, "From your own account"),
        CategoryInfo(Categories.IN_CARD, "Money in › Card bill paid", INCOME_GROUP, "Card bill paid"),
        CategoryInfo(Categories.IN_OTHER, "Money in › Other", INCOME_GROUP, "Other money in"),
    )

    /** Group of the "money in" categories (credits). Spend pickers never show it. */
    const val INCOME_GROUP = "income"

    val groupNames = mapOf(
        "food" to "Food", "groceries" to "Groceries", "shopping" to "Shopping", "transport" to "Transport",
        "entertainment" to "Entertainment", "bills" to "Bills", "health" to "Health", "home" to "Home",
        "personal" to "Personal", "gifts" to "Gifts", "money" to "Money", "education" to "Education",
        "travel" to "Travel", "other" to "Other", INCOME_GROUP to "Money in",
    )

    const val CUSTOM_PREFIX = "custom."
    const val MAX_NAME_LENGTH = 30
    const val MAX_CUSTOM = 50

    private val builtInById = builtIn.associateBy { it.id }

    /** Categories the user made; set by the engine from its store, replaced as a whole. */
    @kotlin.concurrent.Volatile
    private var custom: List<CategoryInfo> = emptyList()

    /** Spending categories: built-in, then the user's own, with Uncategorised last. */
    val all: List<CategoryInfo>
        get() = builtIn.filter { it.id != UNCATEGORISED && it.group != INCOME_GROUP } +
            custom.filter { it.group != INCOME_GROUP } + builtInById.getValue(UNCATEGORISED)

    /** Categories for money coming in (not refunds): built-in, then the user's own "Money in" ones. */
    val moneyIn: List<CategoryInfo>
        get() = builtIn.filter { it.group == INCOME_GROUP } + custom.filter { it.group == INCOME_GROUP }

    fun isMoneyIn(id: String?): Boolean = id != null && info(id).group == INCOME_GROUP

    val customCategories: List<CategoryInfo> get() = custom

    fun setCustom(list: List<CategoryInfo>) { custom = list.toList() }

    fun isCustom(id: String?): Boolean = id?.startsWith(CUSTOM_PREFIX) == true

    /** Builds a user category; [name] is what the user typed, [group] one of [groupNames], [color] one of [COLORS] or null. */
    fun customInfo(id: String, name: String, group: String, color: String? = null): CategoryInfo {
        val g = if (group in groupNames) group else "other"
        val full = if (g == "other") name else "${groupNames.getValue(g)} › $name"
        return CategoryInfo(id, full, g, name, color?.uppercase()?.takeIf { it in COLORS })
    }

    /** Colours a user can give their own categories (30, shown in one row that scrolls sideways): readable with white text. Add new ones only at the end, so saved choices keep working. */
    val COLORS = listOf(
        "#D9831F", "#17865A", "#7A5AD8", "#2A8BC9", "#C8423A", "#B0478F",
        "#0E9AA7", "#8A6A3B", "#D8578A", "#B8860B", "#4A6FA5", "#6B8E23",
        "#E06A2C", "#A0522D", "#9C6B00", "#5E8C31", "#2E7D32", "#00897B",
        "#00838F", "#0277BD", "#3F51B5", "#5C6BC0", "#673AB7", "#8E24AA",
        "#AD1457", "#D81B60", "#6D4C41", "#546E7A", "#455A64", "#37474F",
    )

    /** The user's colour for this category, or null (then the group's colour is used). */
    fun colorOf(id: String?): String? = if (isCustom(id)) info(id).color else null

    /** Why [name] can't be a new category, or null if it can. Shown to the user as is. */
    fun nameProblem(name: String): String? {
        val n = cleanName(name)
        return when {
            n.isEmpty() -> "Type a name"
            n.length > MAX_NAME_LENGTH -> "Keep it under $MAX_NAME_LENGTH letters"
            custom.size >= MAX_CUSTOM -> "You can have up to $MAX_CUSTOM of your own categories"
            (all + moneyIn).any { it.short.equals(n, ignoreCase = true) || it.name.equals(n, ignoreCase = true) } -> "\"$n\" already exists"
            else -> null
        }
    }

    /** Trims and collapses spaces; drops control characters. */
    fun cleanName(name: String): String =
        name.filter { !it.isISOControl() }.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

    fun info(id: String?): CategoryInfo {
        val key = id ?: UNCATEGORISED
        return builtInById[key] ?: custom.firstOrNull { it.id == key }
            // A category the user deleted reads as Uncategorised.
            ?: if (isCustom(key)) builtInById.getValue(UNCATEGORISED) else CategoryInfo(key, key, "other")
    }
    fun groupOf(id: String?): String = info(id).group
}

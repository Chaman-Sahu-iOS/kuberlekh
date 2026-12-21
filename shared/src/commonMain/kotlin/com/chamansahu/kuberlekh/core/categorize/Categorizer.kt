package com.chamansahu.kuberlekh.core.categorize

/** Category ids are stable keys ("food.delivery"); display names live in the UI layer. */
object Categories {
    const val FOOD_DELIVERY = "food.delivery"
    const val FOOD_EATING_OUT = "food.eating_out"
    const val GROCERIES_QUICK = "groceries.quick_commerce"
    const val SHOPPING_ONLINE = "shopping.online"
    const val TRANSPORT_CAB = "transport.cab"
    const val ENTERTAINMENT_OTT = "entertainment.subscriptions"
    const val BILLS_TELECOM = "bills.telecom"
    const val GROCERIES_DAILY = "groceries.daily"
    const val TRANSPORT_PUBLIC = "transport.metro_bus"
    const val TRANSPORT_FUEL = "transport.fuel"
    const val HEALTH_MEDICAL = "health.medical"
    const val BILLS_UTILITIES = "bills.utilities"
    const val HOME_SERVICES = "home.services"
    const val PERSONAL_CARE = "personal.care"
    const val GIFTS_DONATIONS = "gifts.donations"
    const val INVESTMENTS = "money.investments"
    const val SHOPPING_STORE = "shopping.store"
    const val HOME_RENT = "home.rent"
    const val BILLS_INSURANCE = "bills.insurance"
    const val EDUCATION = "education.fees"
    const val TRAVEL = "travel.trips"

    // Money in (credits that aren't refunds). Never part of spending.
    const val IN_PEOPLE = "income.people"
    const val IN_SALARY = "income.salary"
    const val IN_ALLOWANCE = "income.allowance"
    const val IN_INTEREST = "income.interest"
    const val IN_CASHBACK = "income.cashback"
    const val IN_INVESTMENT = "income.investment"
    const val IN_OWN = "income.own_transfer"
    const val IN_CARD = "income.card_payment"
    const val IN_OTHER = "income.other"
}

data class UserRule(val pattern: Regex, val categoryId: String)

/**
 * Order: your rules first, then the built-in merchant dictionary. Anything left is uncategorised
 * and goes to review (LLM suggestions come in Phase 1).
 */
class Categorizer(private val userRules: List<UserRule> = emptyList()) {
    private val dictionary: List<Pair<Regex, String>> = listOf(
        "swiggy" to Categories.FOOD_DELIVERY,
        "zomato" to Categories.FOOD_DELIVERY,
        "blinkit|grofers" to Categories.GROCERIES_QUICK,
        "zepto" to Categories.GROCERIES_QUICK,
        "instamart" to Categories.GROCERIES_QUICK,
        "bigbasket" to Categories.GROCERIES_QUICK,
        "amazon|flipkart|myntra|ajio|meesho|nykaa" to Categories.SHOPPING_ONLINE,
        "uber|ola|rapido" to Categories.TRANSPORT_CAB,
        "netflix|hotstar|spotify|prime video|youtube" to Categories.ENTERTAINMENT_OTT,
        "airtel|jio|vodafone|\\bvi\\b" to Categories.BILLS_TELECOM,
    ).map { (p, c) -> Regex(p, RegexOption.IGNORE_CASE) to c }

    fun categorize(merchant: String?): String? {
        if (merchant.isNullOrBlank()) return null
        userRules.firstOrNull { it.pattern.containsMatchIn(merchant) }?.let { return it.categoryId }
        return dictionary.firstOrNull { it.first.containsMatchIn(merchant) }?.second
    }
}

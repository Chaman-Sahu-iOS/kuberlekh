package com.chamansahu.kuberlekh.core.categorize

import com.chamansahu.kuberlekh.core.model.TxnKind

/**
 * Banks print legal or gateway names ("BUNDL TECHNOLOGIES", "PYU*FLIPKART", "ETERNAL LIM",
 * "DREAMPLUG TECHN"). This maps them to the brand people know, with its category, and fixes
 * the kind where a "payment" is not spending at all:
 * - investments (Groww, PhonePe Share.Market, BSE/ICCL, MobiKwik Xtra) → TRANSFER
 * - credit card bills paid through CRED / MobiKwik → CARD_BILL_PAYMENT (the card spends are already counted)
 *
 * Also gives the stable key used for categories the user teaches ([key]).
 */
object MerchantNames {

    data class Brand(val name: String, val categoryId: String?, val kind: TxnKind? = null)

    private class Entry(pattern: String, val brand: Brand) {
        val regex = Regex(pattern, RegexOption.IGNORE_CASE)
    }

    private fun b(name: String, category: String?, vararg patterns: String, kind: TxnKind? = null) =
        patterns.map { Entry(it, Brand(name, category, kind)) }

    // Order matters: more specific first (Instamart before Swiggy).
    private val entries: List<Entry> = listOf(
        // Not spending
        b("Groww", Categories.INVESTMENTS, "\\bgroww\\b", kind = TxnKind.TRANSFER),
        b("PhonePe Share.Market", Categories.INVESTMENTS, "share\\.?market", kind = TxnKind.TRANSFER),
        b("Zerodha", Categories.INVESTMENTS, "zerodha", kind = TxnKind.TRANSFER),
        b("MobiKwik Xtra", Categories.INVESTMENTS, "mbk xtra", "mobikwik xtra", kind = TxnKind.TRANSFER),
        b("Stock exchange", Categories.INVESTMENTS, "\\bbse\\b", "\\biccl\\b", "indian clearing", "nse clearing", kind = TxnKind.TRANSFER),
        b("Mutual fund", Categories.INVESTMENTS, "\\bkfin", "\\bcams\\b", "mf utilities", "\\bkuvera\\b", kind = TxnKind.TRANSFER),
        b("Upstox", Categories.INVESTMENTS, "\\bupstox\\b", kind = TxnKind.TRANSFER),
        b("Angel One", Categories.INVESTMENTS, "angel one", kind = TxnKind.TRANSFER),
        b("CRED (card bill)", null, "dreamplug", "^cred\\b", "\\bcred club\\b", kind = TxnKind.CARD_BILL_PAYMENT),
        b("MobiKwik (card bill)", null, "mbk ccbp", kind = TxnKind.CARD_BILL_PAYMENT),
        // Food and groceries
        b("Swiggy Instamart", Categories.GROCERIES_QUICK, "swiggy\\s*inst", "instamart"),
        b("Swiggy", Categories.FOOD_DELIVERY, "swiggy", "bundl tech"),
        b("Zomato", Categories.FOOD_DELIVERY, "zomato", "eternal lim"),
        b("Blinkit", Categories.GROCERIES_QUICK, "blinkit", "grofers"),
        b("Zepto", Categories.GROCERIES_QUICK, "zepto", "kiranakart"),
        b("BigBasket", Categories.GROCERIES_QUICK, "big\\s*basket", "innovative retail"),
        b("EatClub", Categories.FOOD_DELIVERY, "eatclub", "eat club"),
        b("Ownly", Categories.FOOD_DELIVERY, "ctrlx\\s*tech", "\\bownly\\b"),
        b("Country Delight", Categories.GROCERIES_DAILY, "country del"),
        b("More Supermarket", Categories.GROCERIES_DAILY, "^more( bangalore| retail| supermarket|$)"),
        b("Star Bazaar", Categories.GROCERIES_DAILY, "star\\s*bazaar"),
        // Shopping
        b("Flipkart", Categories.SHOPPING_ONLINE, "flipkart"),
        b("Amazon", Categories.SHOPPING_ONLINE, "amazon", "\\bamzn\\b"),
        b("Myntra", Categories.SHOPPING_ONLINE, "myntra"),
        b("Meesho", Categories.SHOPPING_ONLINE, "meesho", "fashnear"),
        b("Ajio", Categories.SHOPPING_ONLINE, "\\bajio\\b"),
        b("Nykaa", Categories.SHOPPING_ONLINE, "nykaa"),
        // Travel
        b("Uber", Categories.TRANSPORT_CAB, "\\buber\\b"),
        b("Ola", Categories.TRANSPORT_CAB, "ani technologies", "\\bola cabs?\\b"),
        b("Rapido", Categories.TRANSPORT_CAB, "rapido", "roppen"),
        b("IRCTC", Categories.TRANSPORT_PUBLIC, "irctc"),
        b("Namma Metro", Categories.TRANSPORT_PUBLIC, "bangalore metro", "bmrcl"),
        // Bills and subscriptions
        b("Jio", Categories.BILLS_TELECOM, "\\bmy\\s*jio\\b", "reliance jio", "jio\\s*recharge"),
        b("Airtel", Categories.BILLS_TELECOM, "airtel"),
        b("Netflix", Categories.ENTERTAINMENT_OTT, "netflix"),
        b("Spotify", Categories.ENTERTAINMENT_OTT, "spotify"),
        b("JioHotstar", Categories.ENTERTAINMENT_OTT, "hotstar"),
        b("Indane Gas", Categories.BILLS_UTILITIES, "indane"),
        // Health
        b("Apollo Pharmacy", Categories.HEALTH_MEDICAL, "apollo\\s*pharma"),
    ).flatten()

    /** Words that mean the same category whatever the shop's name ("SHIVA MEDICAL AN", "N R BAKE AND JUI"). */
    private val keywordCategories: List<Pair<Regex, String>> = listOf(
        "medical|pharma|chemist|clinic|hospital|diagnos" to Categories.HEALTH_MEDICAL,
        "\\bbake|bakery|juice|cafe|restaurant|hotel|dhaba|sweets" to Categories.FOOD_EATING_OUT,
        "supermarket|kirana|provision|general store|vegetable|fruits|dairy|milk" to Categories.GROCERIES_DAILY,
        "petrol|fuel|filling station|\\bhpcl\\b|\\bbpcl\\b|indian oil|\\biocl\\b" to Categories.TRANSPORT_FUEL,
        "salon|parlour|parlor" to Categories.PERSONAL_CARE,
    ).map { (p, c) -> Regex(p, RegexOption.IGNORE_CASE) to c }

    /** The brand behind a bank counterparty, or null if unknown. Looks at the bank's part only ("X · detail" → X). */
    fun brand(raw: String?): Brand? {
        val head = raw?.substringBefore(" · ")?.trim()?.trimStart('.', '*')?.takeIf { it.isNotEmpty() } ?: return null
        val cleaned = head.substringAfter('*') // "PYU*FLIPKART" → "FLIPKART"
        return entries.firstOrNull { it.regex.containsMatchIn(cleaned) || it.regex.containsMatchIn(head) }?.brand
    }

    fun keywordCategory(raw: String?): String? {
        val head = raw?.substringBefore(" · ") ?: return null
        return keywordCategories.firstOrNull { it.first.containsMatchIn(head) }?.second
    }

    /**
     * Stable key for "always use this category for this merchant". Uppercase letters only, company
     * suffixes and gateway prefixes removed: "PYU*Flipkart Internet Pvt Ltd" → "FLIPKART INTERNET".
     * Known brands key on the brand, so every spelling of Swiggy shares one rule.
     */
    fun key(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        brand(raw)?.let { return "BRAND:" + it.name.uppercase() }
        val head = raw.substringBefore(" · ").substringAfter('*')
        val words = head.uppercase().split(Regex("[^A-Z]+")).filter { it.length > 1 && it !in STOP }
        return words.joinToString(" ").takeIf { it.isNotEmpty() }
    }

    private val STOP = setOf("PVT", "PRIVATE", "LTD", "LIMITED", "LLP", "INDIA", "IND", "IN", "WWW", "COM", "THE", "MR", "MRS", "MS", "PRI", "PRIVA")
}

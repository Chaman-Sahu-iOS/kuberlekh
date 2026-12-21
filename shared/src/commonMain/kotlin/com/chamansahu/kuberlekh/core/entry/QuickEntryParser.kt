package com.chamansahu.kuberlekh.core.entry

import com.chamansahu.kuberlekh.core.categorize.Categories
import com.chamansahu.kuberlekh.core.categorize.Categorizer
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode

/** What the user said or typed, turned into fields. Always shown for confirmation; never saved on its own. */
data class QuickEntry(
    val amount: Money?,
    val note: String,
    val categoryId: String?,
    val mode: PaymentMode,
    /** The words say money came in ("received 500 from papa", "5000 mile rent ke"). */
    val received: Boolean = false,
)

/**
 * Parses short spend phrases in English, Hindi or Hinglish, typed or from speech-to-text:
 * "200 sabzi cash", "paid 450 for petrol by card", "do sau chai", "डेढ़ सौ ऑटो", "₹1,250 medicine upi".
 *
 * Runs fully on device. Only the recognised text reaches this parser; no audio is kept.
 */
object QuickEntryParser {

    fun parse(text: String, categorizer: Categorizer = Categorizer()): QuickEntry {
        val tokens = tokenize(text)
        val (amount, amountIdx) = findAmount(tokens)
        val mode = MODE_WORDS.entries.firstOrNull { (w, _) -> w in tokens }?.value ?: PaymentMode.CASH
        val noteTokens = tokens.filterIndexed { i, t ->
            i !in amountIdx && t !in FILLER && t !in CURRENCY && t !in MODE_WORDS
        }
        val note = noteTokens.joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } }
        val category = keywordCategory(noteTokens) ?: categorizer.categorize(note.ifBlank { null })
        val received = tokens.any { it in RECEIVED_WORDS }
        val cleanNote = if (received) noteTokens.filter { it !in RECEIVED_WORDS }.joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } } else note
        return QuickEntry(amount, cleanNote, if (received) null else category, mode, received)
    }

    /** Words that mean money came in. Spend words never appear here, so a spend is never read as received. */
    private val RECEIVED_WORDS = setOf(
        "received", "receive", "got", "credited", "mila", "mile", "mili", "mil", "aaya", "aaye", "aayi",
        "मिला", "मिले", "मिली", "आया", "आए", "आयी",
    )

    // ---- tokens ----

    private fun tokenize(text: String): List<String> {
        val digitsNormalised = text.map { c -> if (c in '०'..'९') '0' + (c - '०') else c }.joinToString("")
        return digitsNormalised.lowercase()
            .replace("₹", " ₹ ")
            .replace(Regex("""(?<=\d),(?=\d)"""), "") // 1,250 → 1250
            .replace(Regex("""(?<=\d)(?=[^\d\s.])|(?<=[^\d\s.])(?=\d)"""), " ") // 200rs → 200 rs
            .split(Regex("""[^\p{L}\p{M}\d.₹]+"""))
            .map { it.trim('.') }
            .filter { it.isNotEmpty() }
    }

    // ---- amount ----

    /** Returns the amount and the token positions it used. Digits win over number words. */
    private fun findAmount(tokens: List<String>): Pair<Money?, Set<Int>> {
        tokens.forEachIndexed { i, t ->
            val v = t.toDoubleOrNull() ?: return@forEachIndexed
            if (v <= 0) return@forEachIndexed
            // "2 hazaar", "1.5 lakh", "5 sau"
            val mult = tokens.getOrNull(i + 1)?.let { MULTIPLIERS[it] }
            val used = if (mult != null) setOf(i, i + 1) else setOf(i)
            return toMoney(v * (mult ?: 1L)) to used
        }
        // Number words: longest run of number tokens.
        var best: Pair<Long, Set<Int>>? = null
        var i = 0
        while (i < tokens.size) {
            if (!isNumberWord(tokens[i])) { i++; continue }
            val start = i
            while (i < tokens.size && (isNumberWord(tokens[i]) || (tokens[i] in CONNECTORS && i + 1 < tokens.size && isNumberWord(tokens[i + 1])))) i++
            val run = (start until i).filter { tokens[it] !in CONNECTORS }
            val value = wordsToNumber(run.map { tokens[it] })
            if (value != null && value > 0 && (best == null || value > best.first)) best = value to (start until i).toSet()
        }
        return best?.let { Money(it.first * 100) to it.second } ?: (null to emptySet())
    }

    private fun toMoney(rupees: Double): Money? {
        if (rupees <= 0 || rupees > 10_00_00_000) return null
        return Money((rupees * 100 + 0.5).toLong())
    }

    private fun isNumberWord(t: String) = t in UNITS || t in MULTIPLIERS || t in FRACTIONS

    /**
     * "do sau pachaas" → 250, "two thousand five hundred" → 2500, "dedh sau" → 150,
     * "dhai hazaar" → 2500, "ek lakh" → 100000.
     */
    private fun wordsToNumber(words: List<String>): Long? {
        var total = 0.0
        var current = 0.0
        var any = false
        for (w in words) {
            when {
                w in UNITS -> { current += UNITS.getValue(w); any = true }
                w in FRACTIONS -> { current += FRACTIONS.getValue(w); any = true }
                w in MULTIPLIERS -> {
                    val m = MULTIPLIERS.getValue(w)
                    val base = if (current == 0.0) 1.0 else current
                    if (m >= 1000) { total += base * m; current = 0.0 } else current = base * m
                    any = true
                }
            }
        }
        if (!any) return null
        val v = total + current
        return if (v > 0) (v + 0.5).toLong() else null
    }

    // ---- category ----

    private fun keywordCategory(words: List<String>): String? {
        for (w in words) KEYWORDS[w]?.let { return it }
        return null
    }

    // ---- vocabularies ----

    private val CURRENCY = setOf("₹", "rs", "rs.", "inr", "rupees", "rupee", "rupaye", "rupay", "rupaiye", "rupiya", "रुपये", "रुपए", "रुपया", "रु")

    private val FILLER = setOf(
        "paid", "pay", "spent", "spend", "for", "on", "at", "to", "the", "a", "an", "of", "by", "via", "using", "with", "in", "and",
        "ke", "ka", "ki", "ko", "liye", "lie", "me", "mein", "mai", "se", "diye", "diya", "kharch", "kharcha", "kharche",
        "ne", "par", "pe", "maine", "mene", "kiya", "kiye", "hua", "hue", "aaj", "today",
        "के", "का", "की", "को", "लिए", "में", "से", "दिए", "दिया", "खर्च", "पर", "आज",
    )

    private val CONNECTORS = setOf("and", "aur", "और")

    private val MODE_WORDS: Map<String, PaymentMode> = mapOf(
        "cash" to PaymentMode.CASH, "nagad" to PaymentMode.CASH, "naqad" to PaymentMode.CASH, "नकद" to PaymentMode.CASH, "कैश" to PaymentMode.CASH,
        "upi" to PaymentMode.UPI, "gpay" to PaymentMode.UPI, "googlepay" to PaymentMode.UPI, "phonepe" to PaymentMode.UPI,
        "paytm" to PaymentMode.UPI, "bhim" to PaymentMode.UPI, "यूपीआई" to PaymentMode.UPI,
        "card" to PaymentMode.CREDIT_CARD, "credit" to PaymentMode.CREDIT_CARD, "कार्ड" to PaymentMode.CREDIT_CARD,
        "debit" to PaymentMode.DEBIT_CARD,
    )

    private val UNITS: Map<String, Int> = buildMap {
        val en = listOf(
            "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
            "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
        )
        en.forEachIndexed { i, w -> put(w, i) }
        putAll(mapOf("twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90))
        // Hindi, romanised (common speech-to-text spellings)
        putAll(mapOf(
            "ek" to 1, "do" to 2, "teen" to 3, "char" to 4, "chaar" to 4, "paanch" to 5, "panch" to 5, "chhe" to 6, "chhah" to 6, "che" to 6,
            "saat" to 7, "aath" to 8, "nau" to 9, "das" to 10, "gyarah" to 11, "barah" to 12, "terah" to 13, "chaudah" to 14, "pandrah" to 15,
            "solah" to 16, "satrah" to 17, "atharah" to 18, "unnis" to 19, "bees" to 20, "pachchees" to 25, "pachis" to 25, "tees" to 30,
            "chalis" to 40, "chaalis" to 40, "pachas" to 50, "pachaas" to 50, "saath" to 60, "sattar" to 70, "assi" to 80, "nabbe" to 90,
        ))
        // Hindi, Devanagari
        putAll(mapOf(
            "एक" to 1, "दो" to 2, "तीन" to 3, "चार" to 4, "पांच" to 5, "पाँच" to 5, "छह" to 6, "छः" to 6, "सात" to 7, "आठ" to 8, "नौ" to 9,
            "दस" to 10, "बीस" to 20, "पच्चीस" to 25, "तीस" to 30, "चालीस" to 40, "पचास" to 50, "साठ" to 60, "सत्तर" to 70, "अस्सी" to 80, "नब्बे" to 90,
        ))
    }

    /** Hindi fractions said before a multiplier: "dedh sau" = 150, "dhai hazaar" = 2500. */
    private val FRACTIONS: Map<String, Double> = mapOf(
        "dedh" to 1.5, "dhai" to 2.5, "adhai" to 2.5, "sava" to 1.25, "डेढ़" to 1.5, "ढाई" to 2.5, "सवा" to 1.25,
    )

    private val MULTIPLIERS: Map<String, Long> = mapOf(
        "hundred" to 100, "sau" to 100, "सौ" to 100,
        "thousand" to 1_000, "k" to 1_000, "hazaar" to 1_000, "hazar" to 1_000, "hajar" to 1_000, "हज़ार" to 1_000, "हजार" to 1_000,
        "lakh" to 1_00_000, "lac" to 1_00_000, "लाख" to 1_00_000,
    )

    /** Everyday cash words (English, Hinglish, Hindi). Merchant names fall through to [Categorizer]. */
    private val KEYWORDS: Map<String, String> = buildMap {
        fun add(category: String, vararg words: String) = words.forEach { w -> this[w] = category }
        add(Categories.GROCERIES_DAILY, "sabzi", "sabji", "subzi", "vegetables", "vegetable", "veggies", "doodh", "milk", "kirana",
            "ration", "fruits", "fruit", "phal", "atta", "chawal", "rice", "dal", "eggs", "anda", "bread", "grocery", "groceries",
            "सब्ज़ी", "सब्जी", "दूध", "राशन", "फल", "किराना")
        add(Categories.FOOD_EATING_OUT, "chai", "tea", "coffee", "nashta", "breakfast", "lunch", "dinner", "khana", "restaurant",
            "hotel", "dhaba", "samosa", "snacks", "panipuri", "golgappe", "chaat", "juice", "चाय", "नाश्ता", "खाना")
        add(Categories.TRANSPORT_CAB, "auto", "rickshaw", "cab", "taxi", "ola", "uber", "rapido", "ऑटो", "रिक्शा", "टैक्सी")
        add(Categories.TRANSPORT_PUBLIC, "bus", "metro", "train", "ticket", "बस", "मेट्रो", "टिकट")
        add(Categories.TRANSPORT_FUEL, "petrol", "diesel", "fuel", "cng", "पेट्रोल", "डीजल")
        add(Categories.HEALTH_MEDICAL, "medicine", "medicines", "dawai", "dawa", "doctor", "chemist", "pharmacy", "hospital", "test",
            "दवाई", "दवा", "डॉक्टर")
        add(Categories.BILLS_UTILITIES, "bijli", "electricity", "cylinder", "gas", "water", "पानी", "बिजली", "सिलेंडर")
        add(Categories.BILLS_TELECOM, "recharge", "mobile", "internet", "wifi", "रिचार्ज")
        add(Categories.HOME_SERVICES, "maid", "bai", "kaamwali", "dhobi", "press", "istri", "plumber", "electrician", "repair",
            "carpenter", "cleaning", "धोबी", "प्रेस")
        add(Categories.PERSONAL_CARE, "haircut", "salon", "parlour", "parlor", "nai", "barber", "शेविंग", "सैलून")
        add(Categories.GIFTS_DONATIONS, "gift", "shagun", "donation", "daan", "mandir", "temple", "prasad", "तोहफा", "शगुन", "दान", "मंदिर")
    }
}

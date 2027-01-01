package com.chamansahu.kuberlekh.core.split

import com.chamansahu.kuberlekh.core.model.Money

/**
 * Split with friends, fully offline. KuberLekh keeps your side of the hisaab: who owes you and whom
 * you owe. Friends don't need the app; you send them a text summary (`ExpenseEngine.shareText`).
 *
 * The ledger is add-only: every row has its own id and is never rewritten, only marked removed. That
 * keeps history safe and lets two phones merge their ledgers later (QR pairing + file) without conflicts.
 */
data class Person(
    val id: String,
    val name: String,
    val createdAtMillis: Long,
    /** Shared key with this friend's phone (hex), set by pairing ([SplitSync]). Secret: encrypted database and backup only. */
    val pairKey: String? = null,
    /** The friend's phone, learned from their first file. */
    val peerDevice: String? = null,
    /** When their last update was imported. */
    val syncedAtMillis: Long? = null,
) {
    val paired: Boolean get() = pairKey != null
}

enum class DueKind {
    /** Their share of a spend you paid. Positive: they owe you. */
    SHARE,
    /** They paid for you. Negative: you owe them. */
    OWE,
    /** Money paid back, by them (negative) or by you (positive). */
    SETTLE,
}

/** One row of the hisaab with a person. [amount] > 0 means they owe you more; < 0 means you owe them more. */
data class Due(
    val id: String,
    val personId: String,
    val amount: Money,
    val kind: DueKind,
    /** The transaction it belongs to: the split spend, the spend they paid for you, or the payment that settled it. */
    val txnId: String?,
    val note: String?,
    val atMillis: Long,
    /** Set when the row was undone or replaced. Kept (not deleted) so history and merging stay correct. */
    val removedAtMillis: Long? = null,
    /** The friend's phone this row came from (an imported row, read-only here); null = written on this phone. */
    val origin: String? = null,
    /** An imported row that records the same thing as this phone's row [twinOf]; kept removed so nothing counts twice. */
    val twinOf: String? = null,
) {
    val active: Boolean get() = removedAtMillis == null
}

/** Storage boundary. Apps use `storage.SqlSplitStore` (in the encrypted database); tests use [InMemorySplitStore]. */
interface SplitStore {
    fun people(): List<Person>
    fun putPerson(p: Person)
    fun deletePerson(id: String)
    fun dues(): List<Due>
    fun putDue(d: Due)
    /** Payments the user said are not a settle-up ("No" on a suggestion). */
    fun dismissed(): Set<String>
    fun dismiss(txnId: String)
    /** This phone's id for split sync, made on first use and kept in backups. */
    fun deviceId(): String
    fun setDeviceId(id: String)
    /** Everything except [deviceId]. */
    fun clear()
    fun replaceAll(people: List<Person>, dues: List<Due>, dismissed: Collection<String>) {
        clear(); people.forEach(::putPerson); dues.forEach(::putDue); dismissed.forEach(::dismiss)
    }
}

class InMemorySplitStore(private var device: String? = null) : SplitStore {
    private val people = LinkedHashMap<String, Person>()
    private val dues = LinkedHashMap<String, Due>()
    private val dismissed = LinkedHashSet<String>()
    override fun people() = people.values.toList()
    override fun putPerson(p: Person) { people[p.id] = p }
    override fun deletePerson(id: String) { people.remove(id) }
    override fun dues() = dues.values.toList()
    override fun putDue(d: Due) { dues[d.id] = d }
    override fun dismissed(): Set<String> = dismissed.toSet()
    override fun dismiss(txnId: String) { dismissed += txnId }
    override fun deviceId(): String = device ?: kotlin.uuid.Uuid.random().toString().also { device = it }
    override fun setDeviceId(id: String) { device = id }
    override fun clear() { people.clear(); dues.clear(); dismissed.clear() }
}

/** A person and where you stand with them. */
data class PersonBalance(
    val person: Person,
    /** > 0: they owe you. < 0: you owe them. */
    val balance: Money,
    val lastAtMillis: Long?,
)

/** Pure split maths; no storage. */
object SplitMath {
    const val MAX_NAME_LENGTH = 40
    const val MAX_PEOPLE = 300

    fun cleanName(name: String): String = name.trim().replace(Regex("\\s+"), " ")

    /** Why [name] can't be used for a new person, or null if it can. */
    fun nameProblem(name: String, existing: List<Person>, exceptId: String? = null): String? {
        val n = cleanName(name)
        return when {
            n.isEmpty() -> "Enter a name."
            n.length > MAX_NAME_LENGTH -> "Keep the name under $MAX_NAME_LENGTH letters."
            existing.any { it.id != exceptId && it.name.equals(n, ignoreCase = true) } -> "$n is already in your list."
            exceptId == null && existing.size >= MAX_PEOPLE -> "You have too many people. Remove someone first."
            else -> null
        }
    }

    /**
     * Splits [total] equally between you and [others] people. Returns each other person's share; the
     * odd paise stay with you (you paid). ₹100 between 3 → others ₹33.33 each, you ₹33.34.
     */
    fun equalShares(total: Money, others: Int): List<Money> {
        if (others <= 0) return emptyList()
        val each = total.paise / (others + 1)
        return List(others) { Money(each) }
    }

    fun balance(dues: List<Due>): Money = Money(dues.filter { it.active }.sumOf { it.amount.paise })

    private val notNames = setOf("upi", "vpa", "imps", "neft", "rtgs", "transfer", "from", "bank", "paytm", "ybl", "okaxis",
        "oksbi", "okicici", "okhdfcbank", "ibl", "axl", "apl", "mr", "mrs", "ms", "shri", "smt", "kumar", "kumari", "devi")

    /**
     * Whether the payer the bank named ("RAHUL K SHARMA", "VPA rahul.k@ybl") looks like this person
     * ("Rahul"). Words of 3+ letters are compared; a word matches if one starts with the other and the
     * shorter has 4+ letters, or both are equal. Used only to rank settle-up questions, never to settle.
     */
    fun nameMatches(personName: String, payer: String?): Boolean {
        if (payer.isNullOrBlank()) return false
        fun words(t: String) = t.lowercase().split(Regex("[^a-z]+")).filter { it.length >= 3 && it !in notNames }
        val mine = words(personName)
        val theirs = words(payer.substringBefore('@').replace('.', ' ').replace('_', ' ') + " " + payer)
        return mine.any { a ->
            theirs.any { b -> a == b || (minOf(a.length, b.length) >= 4 && (a.startsWith(b) || b.startsWith(a))) }
        }
    }
}

/** Why a split can't be saved; [message] is shown as is. */
class SplitProblem(val message: String)

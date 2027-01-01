package com.chamansahu.kuberlekh.core.app

import com.chamansahu.kuberlekh.core.ExpenseEngine
import com.chamansahu.kuberlekh.core.backup.BackupCrypto
import com.chamansahu.kuberlekh.core.entry.AmountKeypad
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.split.DueKind
import com.chamansahu.kuberlekh.core.split.PersonBalance
import com.chamansahu.kuberlekh.core.split.SplitMath

/** One person in the Split tab. */
data class UiPerson(
    val id: String,
    val name: String,
    val letter: String,
    /** "₹400" (always positive; [status] says which way). "" when settled. */
    val amount: String,
    /** "owes you", "you owe", "settled up". */
    val status: String,
    /** [Tone.IN] they owe you, [Tone.SPEND] you owe them, [Tone.MUTED] settled. */
    val tone: String,
    /** "Last: Tue, 22 Dec" or "". */
    val last: String,
)

/** "₹400 came in on 23 Dec. Paid back by Rahul?" — a payment that matches what someone owes. */
data class UiSettleQuestion(
    val paymentId: String,
    val title: String,
    val amount: String,
    val amountPaise: Long,
    /** Money in (they paid you) or money out (you paid them). */
    val theyPaid: Boolean,
    /** Who it could be: option per matching person ("Paid back by Rahul"). */
    val people: List<UiOption>,
    /** Why it's asked: "The name on the payment matches Rahul." / "Same amount as Rahul's share." */
    val hint: String = "",
)

data class UiPeople(
    /** "₹1,250" in total others owe you. */
    val owedToYou: String,
    /** "₹300" in total you owe. */
    val youOwe: String,
    val people: List<UiPerson>,
    val questions: List<UiSettleQuestion>,
    val isEmpty: Boolean,
)

/** One row of the hisaab with a person. */
data class UiDueRow(
    val id: String,
    val day: String,
    /** "Truffles · their share", "Paid back", "Lunch · they paid for you". */
    val title: String,
    /** "+₹400" (they owe you more) or "−₹300". */
    val amount: String,
    val tone: String,
    /** Opens this transaction ("" when there is none, e.g. cash settle-up). */
    val transactionId: String,
    /** Only a settle-up row can be removed from here; shares change from their spend. */
    val canRemove: Boolean,
)

data class UiPersonDetail(
    val person: UiPerson,
    val rows: List<UiDueRow>,
    /** Keypad text for "Settle up", the open amount ("400"), or "" when settled. */
    val settleAmountText: String,
    /** True: they owe you, so settling means they paid you. */
    val theyOwe: Boolean,
    val canRemovePerson: Boolean,
    /** Paired with this friend's phone: their first update has been imported here. */
    val paired: Boolean,
    /** A pairing code is kept but no update from their phone yet. */
    val waiting: Boolean,
    /** One line about sync with this friend's phone, for the person page. */
    val syncText: String,
)

/** One line in the split editor. */
data class UiSplitShare(
    val personId: String,
    val name: String,
    val selected: Boolean,
    /** Keypad text of their share ("400", "333.33"); "" when not selected. */
    val amountText: String,
)

data class UiSplitEditor(
    val transactionId: String,
    val title: String,
    val total: String,
    val totalPaise: Long,
    val shares: List<UiSplitShare>,
    val isSplit: Boolean,
)

/** The split part of the transaction page. */
data class UiSplitInfo(
    /** Whether "Split this spend" is offered. */
    val canSplit: Boolean,
    /** "Split with Rahul, Priya · your share ₹400", or "Rahul paid · you owe ₹300", or null. */
    val summary: String?,
)

/**
 * Split with friends for the screens, both apps. Calls the engine; NOT thread-safe, like [UiCore].
 * Messages and Undo go through [ui] so they show in the same notice bar.
 */
class UiSplit internal constructor(private val engine: ExpenseEngine, private val ui: UiCore) {
    private var lastSettled: ExpenseEngine.Settled? = null

    internal val canUndo: Boolean get() = lastSettled != null

    internal fun undo(): Boolean {
        val s = lastSettled ?: return false
        engine.undoSettle(s, s.due.atMillis.coerceAtLeast(1L))
        lastSettled = null
        return true
    }

    internal fun clearUndo() { lastSettled = null }

    private fun person(b: PersonBalance): UiPerson {
        val p = b.balance.paise
        return UiPerson(
            id = b.person.id,
            name = b.person.name,
            letter = UiFormat.letter(b.person.name),
            amount = if (p == 0L) "" else Money(kotlin.math.abs(p)).format(),
            status = when { p > 0 -> "owes you"; p < 0 -> "you owe"; else -> "settled up" },
            tone = when { p > 0 -> Tone.IN; p < 0 -> Tone.SPEND; else -> Tone.MUTED },
            last = b.lastAtMillis?.let { "Last: " + UiFormat.day(it, ui.offsetMinutes) } ?: "",
        )
    }

    // ---------------- reading ----------------

    fun people(nowMillis: Long): UiPeople {
        val all = engine.people()
        val owed = all.sumOf { it.balance.paise.coerceAtLeast(0L) }
        val owe = all.sumOf { (-it.balance.paise).coerceAtLeast(0L) }
        val questions = engine.settleSuggestions(nowMillis).map { s ->
            val day = UiFormat.day(s.payment.occurredAtMillis, ui.offsetMinutes)
            val payer = s.payment.merchant?.takeIf { it.isNotBlank() }?.let(UiFormat::prettyMerchant)
            val names = s.people.joinToString(" or ") { it.person.name }
            UiSettleQuestion(
                paymentId = s.payment.id,
                title = if (s.theyPaid) "${s.payment.amount.format()} came in on $day" + (payer?.let { " from $it" } ?: "")
                else "${s.payment.amount.format()} paid on $day" + (payer?.let { " to $it" } ?: ""),
                amount = s.payment.amount.format(),
                amountPaise = s.payment.amount.paise,
                theyPaid = s.theyPaid,
                people = s.people.map { UiOption(it.person.id, (if (s.theyPaid) "Paid back by " else "Paid back to ") + it.person.name) },
                hint = if (s.nameMatched) "The name on the payment matches $names." else "Same amount as what's open with $names.",
            )
        }
        return UiPeople(Money(owed).format(), Money(owe).format(), all.map(::person), questions, all.isEmpty())
    }

    /** How many settle-up questions wait (badge on the Split tab). */
    fun questionCount(nowMillis: Long): Int = engine.settleSuggestions(nowMillis).size

    fun person(id: String): UiPersonDetail? {
        val b = engine.person(id) ?: return null
        val byId = engine.transactions().associateBy { it.id }
        val name = b.person.name
        val rows = engine.duesOf(id).map { d ->
            val what = (d.txnId?.let { byId[it] }?.merchant ?: d.note)?.let(UiFormat::prettyMerchant)
            val sign = if (d.amount.paise > 0) "+" else "−"
            val day = UiFormat.day(d.atMillis, ui.offsetMinutes)
            UiDueRow(
                id = d.id,
                day = if (d.origin != null) "$day · from $name's phone" else day,
                title = when (d.kind) {
                    DueKind.SHARE -> "${what ?: "Shared spend"} · their share"
                    DueKind.OWE -> "${what ?: "Spend"} · they paid for you"
                    DueKind.SETTLE -> {
                        val how = if (d.txnId == null) "cash" else "UPI / bank"
                        if (d.amount.paise < 0) "$name paid you back · $how" else "You paid $name back · $how"
                    }
                },
                amount = sign + Money(kotlin.math.abs(d.amount.paise)).format(),
                tone = if (d.amount.paise > 0) Tone.IN else Tone.SPEND,
                transactionId = d.txnId?.takeIf { it in byId } ?: "",
                canRemove = d.kind == DueKind.SETTLE && d.origin == null,
            )
        }
        return UiPersonDetail(
            person = person(b),
            rows = rows,
            settleAmountText = if (b.balance.paise == 0L) "" else AmountKeypad.fromMoney(Money(kotlin.math.abs(b.balance.paise))),
            theyOwe = b.balance.paise > 0,
            canRemovePerson = rows.isEmpty(),
            paired = b.person.paired && b.person.peerDevice != null,
            waiting = b.person.paired && b.person.peerDevice == null,
            syncText = when {
                !b.person.paired -> "If $name has KuberLekh too, pair once and keep your hisaab the same on both phones. No internet needed."
                b.person.peerDevice == null -> "Almost paired. Send $name your update, and import theirs: pairing finishes when their first update arrives."
                else -> "Paired with $name's phone" + (b.person.syncedAtMillis?.let { " · last update ${UiFormat.day(it, ui.offsetMinutes)}" } ?: "")
            },
        )
    }

    fun info(transactionId: String): UiSplitInfo {
        val t = engine.transactions().firstOrNull { it.id == transactionId } ?: return UiSplitInfo(false, null)
        val names = engine.people().associate { it.person.id to it.person.name }
        val rows = engine.duesFor(transactionId)
        val shares = rows.filter { it.kind == DueKind.SHARE }
        val paidBy = rows.firstOrNull { it.kind == DueKind.OWE }
        val summary = when {
            shares.isNotEmpty() -> "Split with ${shares.mapNotNull { names[it.personId] }.joinToString(", ")} · your share ${t.myShare.format()}"
            paidBy != null -> "${names[paidBy.personId] ?: "Someone"} paid · you owe ${Money(-paidBy.amount.paise).format()}"
            else -> null
        }
        return UiSplitInfo(engine.canSplit(t), summary)
    }

    fun editor(transactionId: String): UiSplitEditor? {
        val t = engine.transactions().firstOrNull { it.id == transactionId } ?: return null
        if (!engine.canSplit(t)) return null
        val current = engine.sharesOf(transactionId).associateBy { it.personId }
        return UiSplitEditor(
            transactionId = t.id,
            title = UiFormat.prettyMerchant(t.merchant),
            total = t.amount.format(),
            totalPaise = t.amount.paise,
            shares = engine.people().map { b ->
                val d = current[b.person.id]
                UiSplitShare(b.person.id, b.person.name, d != null, d?.let { AmountKeypad.fromMoney(it.amount) } ?: "")
            },
            isSplit = current.isNotEmpty(),
        )
    }

    /** People among [personIds] whose phone is paired (or being paired): offer "Send update" after a change. */
    fun pairedAmong(personIds: List<String>): List<UiOption> =
        engine.people().filter { it.person.id in personIds && it.person.paired }.map { UiOption(it.person.id, it.person.name) }

    /** Equal shares for [others] people (the odd paise stay with you), as keypad text. */
    fun equalShares(totalPaise: Long, others: Int): List<String> =
        SplitMath.equalShares(Money(totalPaise), others).map(AmountKeypad::fromMoney)

    /** "Your share ₹400", or a problem ("Shares add up to more than ₹1,200."). */
    fun yourShareText(totalPaise: Long, amountTexts: List<String>): String {
        val others = amountTexts.sumOf { AmountKeypad.toMoney(it)?.paise ?: 0L }
        val mine = totalPaise - others
        return if (mine < 0) "Shares add up to more than ${Money(totalPaise).format()}." else "Your share ${Money(mine).format()}"
    }

    fun nameProblem(name: String): String = engine.personNameProblem(name) ?: ""

    /** Plain-text summary to send the person from the share sheet ("" if nothing to send). */
    fun shareText(personId: String): String = engine.shareText(personId) { UiFormat.day(it, ui.offsetMinutes) } ?: ""

    // ---------------- changing ----------------

    /** Returns the new person's id, or "" if the name can't be used ([nameProblem]). */
    fun addPerson(name: String, nowMillis: Long): String = engine.addPerson(name, nowMillis)?.id ?: ""

    fun renamePerson(id: String, name: String): Boolean = engine.renamePerson(id, name).also { if (it) ui.say("Renamed.") }

    fun removePerson(id: String): Boolean = engine.removePerson(id).also { if (it) ui.say("Removed.") }

    /**
     * Saves the split from the editor: [personIds] with their [amountTexts] (keypad text). Empty lists
     * remove the split. Returns a problem to show, or "" when saved.
     */
    fun save(transactionId: String, personIds: List<String>, amountTexts: List<String>, nowMillis: Long): String {
        val shares = LinkedHashMap<String, Money>()
        personIds.forEachIndexed { i, id ->
            val m = AmountKeypad.toMoney(amountTexts.getOrElse(i) { "" }) ?: return "Enter each person's share."
            shares[id] = m
        }
        engine.splitTransaction(transactionId, shares, nowMillis)?.let { return it.message }
        val t = engine.transactions().firstOrNull { it.id == transactionId }
        ui.say(if (shares.isEmpty()) "Split removed." else "Split saved. Your share is ${t?.myShare?.format() ?: ""}.")
        return ""
    }

    /** Someone paid for you. Returns false if the amount or person is wrong. */
    fun addPaidForMe(personId: String, amountText: String, what: String, categoryId: String, occurredAtMillis: Long, nowMillis: Long): Boolean {
        val amount = AmountKeypad.toMoney(amountText) ?: return false
        val t = engine.addPaidForMe(personId, amount, what.ifBlank { "Paid for me" }, occurredAtMillis, nowMillis, categoryId.ifBlank { null })
            ?: return false
        ui.say("Added ${t.amount.format()} to your spends. You owe ${engine.person(personId)?.person?.name ?: "them"}.")
        return true
    }

    /**
     * "Settle up" by hand (cash, or a payment not in the app). [theyPaid]: they paid you.
     * Returns "" when saved, else the problem to show (more than is owed, nothing owed, no amount).
     */
    fun settle(personId: String, amountText: String, theyPaid: Boolean, nowMillis: Long): String {
        val amount = AmountKeypad.toMoney(amountText) ?: return "Enter the amount."
        engine.settleProblem(personId, amount, theyPaid)?.let { return it }
        val s = engine.settle(personId, amount, theyPaid, nowMillis) ?: return "Couldn't save. Try again."
        ui.clearUndoForSplit()
        lastSettled = s
        val name = engine.person(personId)?.person?.name ?: ""
        ui.say(if (theyPaid) "$name paid you back ${amount.format()}." else "You paid $name back ${amount.format()}.")
        return ""
    }

    /** "Yes" on a settle-up question: that payment settles with [personId]. */
    fun settleWithPayment(paymentId: String, personId: String, nowMillis: Long): Boolean {
        val q = engine.settleSuggestions(nowMillis).firstOrNull { it.payment.id == paymentId } ?: return false
        val s = engine.settle(personId, q.payment.amount, q.theyPaid, nowMillis, paymentId = paymentId) ?: return false
        ui.clearUndoForSplit()
        lastSettled = s
        ui.say("Settled. This payment no longer counts as ${if (q.theyPaid) "money received" else "spending"}.")
        return true
    }

    fun notASettle(paymentId: String) = engine.dismissSettleSuggestion(paymentId)

    fun removeRow(dueId: String, nowMillis: Long): Boolean = engine.removeDue(dueId, nowMillis).also { if (it) ui.say("Removed.") }

    // ---------------- sync with a friend's phone (no internet) ----------------

    /** A new pairing code to show (nothing is kept until [enterPairCode]). */
    fun newPairCode(crypto: BackupCrypto): String = engine.newPairCode(crypto)

    /** What the pairing QR code holds for [code]. */
    fun pairQrText(code: String): String = com.chamansahu.kuberlekh.core.split.SplitSync.qrText(code)

    /**
     * Keeps a pairing code: the one this phone showed (after the friend scanned it) or one scanned or typed
     * from their phone. "" when kept, else the problem to show.
     */
    fun enterPairCode(personId: String, code: String, crypto: BackupCrypto): String {
        engine.enterPairCode(personId, code, crypto)?.let { return it }
        val name = engine.person(personId)?.person?.name ?: "your friend"
        ui.say("Almost done: send $name your update, and import theirs.")
        return ""
    }

    /** Stops syncing (or cancels a pairing that never finished). Entries already here stay. */
    fun unpair(personId: String) {
        engine.unpair(personId)
        ui.say("Not paired any more. Entries already here stay.")
    }

    /** The encrypted update file to send this friend (empty if not paired). */
    fun exportFile(personId: String, crypto: BackupCrypto, nowMillis: Long): ByteArray =
        engine.exportSplitFile(personId, crypto, nowMillis) ?: ByteArray(0)

    /** Name for the update file; no names or amounts in it. */
    fun exportFileName(nowMillis: Long): String {
        val d = com.chamansahu.kuberlekh.core.insights.CalendarMath.localDate(nowMillis, ui.offsetMinutes)
        return "kuberlekh-update-${d.year}-${d.month.toString().padStart(2, '0')}-${d.day.toString().padStart(2, '0')}.${com.chamansahu.kuberlekh.core.split.SplitSync.FILE_EXTENSION}"
    }

    /** Imports a friend's update file. Shows what changed; returns "" when imported, else the problem. */
    fun importFile(bytes: ByteArray, crypto: BackupCrypto, nowMillis: Long): String {
        val r = engine.importSplitFile(bytes, crypto, nowMillis)
        r.problem?.let { ui.say(it); return it }
        val parts = buildList {
            if (r.added > 0) add(if (r.added == 1) "1 new entry" else "${r.added} new entries")
            if (r.spendsAdded > 0) add(if (r.spendsAdded == 1) "1 spend added to your expenses" else "${r.spendsAdded} spends added to your expenses")
            if (r.removed > 0) add("${r.removed} undone by ${r.personName}")
            if (r.matched > 0) add(if (r.matched == 1) "1 you had already written" else "${r.matched} you had already written")
        }
        val summary = "Update from ${r.personName}: " + (parts.joinToString(", ").ifEmpty { "nothing new" }) + "."
        ui.say(if (r.firstUpdate) "Paired with ${r.personName}'s phone. $summary Send yours back so their phone is paired too." else summary)
        return ""
    }
}

package com.chamansahu.kuberlekh.core.app

import com.chamansahu.kuberlekh.core.ExpenseEngine
import com.chamansahu.kuberlekh.core.IngestResult
import com.chamansahu.kuberlekh.core.model.RawEvent
import com.chamansahu.kuberlekh.core.log.LogLevel
import com.chamansahu.kuberlekh.core.log.LogReport
import com.chamansahu.kuberlekh.core.log.UiHealthLine
import com.chamansahu.kuberlekh.core.log.UiLogRow
import com.chamansahu.kuberlekh.core.log.UiUsageGroup
import com.chamansahu.kuberlekh.core.statement.StatementReader
import com.chamansahu.kuberlekh.core.backup.BackupCrypto
import com.chamansahu.kuberlekh.core.backup.BackupException
import com.chamansahu.kuberlekh.core.backup.BackupFile
import com.chamansahu.kuberlekh.core.backup.BackupJson
import com.chamansahu.kuberlekh.core.backup.CsvExport
import com.chamansahu.kuberlekh.core.classify.SelfTransferDetector
import com.chamansahu.kuberlekh.core.categorize.CategoryCatalog
import com.chamansahu.kuberlekh.core.categorize.CategoryInfo
import com.chamansahu.kuberlekh.core.entry.AmountKeypad
import com.chamansahu.kuberlekh.core.entry.QuickEntryParser
import com.chamansahu.kuberlekh.core.insights.CalendarMath
import com.chamansahu.kuberlekh.core.insights.Insights
import com.chamansahu.kuberlekh.core.insights.MoneyRole
import com.chamansahu.kuberlekh.core.insights.MonthInsights
import com.chamansahu.kuberlekh.core.insights.Search
import com.chamansahu.kuberlekh.core.insights.TransactionFilter
import com.chamansahu.kuberlekh.core.insights.amountSign
import com.chamansahu.kuberlekh.core.insights.moneyRole
import com.chamansahu.kuberlekh.core.insights.moneyTag
import com.chamansahu.kuberlekh.core.model.Direction
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.SourceType
import com.chamansahu.kuberlekh.core.model.Transaction
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.core.model.TxnStatus
import com.chamansahu.kuberlekh.core.review.ReviewReason
import com.chamansahu.kuberlekh.core.review.reviewReason

/**
 * Everything the screens read and do, as display-ready values. The same wording and rules as the
 * Android AppState, so both apps say the same thing for the same entries.
 *
 * NOT thread-safe, like [ExpenseEngine]: call from one serial queue only.
 * [offsetMinutes] is the phone's UTC offset (IST = 330); the app updates it if the zone changes.
 */
class UiCore(private val engine: ExpenseEngine, var offsetMinutes: Int) {

    // ---------------- messages and undo ----------------

    private var notice: String? = null
    private var lastDeleted: Transaction? = null
    private var lastIgnoredId: String? = null
    private var statusBeforeIgnore: TxnStatus? = null

    /** Split with friends: people, shares, settle-up (same notice bar and Undo). */
    val split: UiSplit = UiSplit(engine, this)

    /** A split settle-up is now the action Undo reverts. */
    internal fun clearUndoForSplit() { lastDeleted = null; lastIgnoredId = null; statusBeforeIgnore = null }

    /** The message to show after the last action (once), with Undo when it can be undone. */
    fun takeNotice(): UiNotice? {
        val n = notice ?: return null
        notice = null
        return UiNotice(n, lastDeleted != null || lastIgnoredId != null || split.canUndo)
    }

    /** Clears Undo once the message is gone. */
    fun noticeDismissed() { lastDeleted = null; lastIgnoredId = null; statusBeforeIgnore = null; split.clearUndo() }

    fun undo() {
        if (split.undo()) { noticeDismissed(); return }
        val t = lastDeleted
        if (t != null) engine.undoDelete(t)
        else {
            val id = lastIgnoredId
            val before = statusBeforeIgnore
            if (id != null && before != null) engine.restore(id, before)
        }
        noticeDismissed()
    }

    /** For the platform (e.g. backup finished). */
    fun say(text: String) { notice = text }

    // ---------------- rows ----------------

    fun row(t: Transaction): UiTxn {
        val title = UiFormat.prettyMerchant(t.merchant)
        return UiTxn(
            id = t.id,
            title = title,
            source = UiFormat.sourceLine(t),
            day = UiFormat.day(t.occurredAtMillis, offsetMinutes),
            time = UiFormat.time(t.occurredAtMillis, offsetMinutes),
            amount = t.amountSign() + t.myShare.format(),
            tag = t.moneyTag(),
            tone = toneOf(t),
            group = CategoryCatalog.groupOf(t.categoryId),
            letter = UiFormat.letter(title),
            categoryId = t.categoryId,
            categoryName = if (t.categoryId == null) "No category yet" else CategoryCatalog.info(t.categoryId).name,
            occurredAtMillis = t.occurredAtMillis,
            color = CategoryCatalog.colorOf(t.categoryId) ?: "",
        )
    }

    private fun toneOf(t: Transaction): String = when (t.moneyRole()) {
        MoneyRole.SPEND -> Tone.SPEND
        MoneyRole.REFUND, MoneyRole.RECEIVED -> Tone.IN
        MoneyRole.NOT_COUNTED -> Tone.MUTED
    }

    fun count(): Int = engine.transactions().size

    // ---------------- Home ----------------

    /** [lastBackupMillis] 0 = never backed up. */
    fun home(nowMillis: Long, lastBackupMillis: Long): UiHome {
        val all = engine.transactions()
        val s = Insights.home(all, nowMillis, offsetMinutes)
        val diff = s.savedVsLastMonth
        val less = diff.paise >= 0
        val max = (s.dailyTotals.maxOfOrNull { it.paise } ?: 0L).coerceAtLeast(1L)
        val gaps = engine.balanceGaps()
        val refunds = engine.refundsOnTheWay(nowMillis)
        val backupDue = lastBackupMillis <= 0L || nowMillis - lastBackupMillis > BACKUP_DUE_DAYS * DAY_MS
        return UiHome(
            monthLabel = s.monthLabel,
            total = s.total.format(),
            compareText = (if (less) "${diff.format()} less" else "${Money(-diff.paise).format()} more") + " than last month",
            compareGood = less,
            daysText = "${s.daysElapsed} days",
            bars = s.dailyTotals.map { (it.paise.coerceAtLeast(0L).toDouble() / max).coerceIn(0.04, 1.0) },
            topGroups = s.topGroups.take(3).map { UiGroupTotal(it.group, it.name, it.total.format()) },
            toReviewCount = s.toReviewCount,
            recent = s.recent.map(::row),
            gapsTitle = if (gaps.size == 1) "Spent with no SMS" else "${gaps.size} spends with no SMS",
            gaps = gaps.take(5).map { g ->
                UiGap(
                    id = g.id,
                    account = listOfNotNull(g.institution, "··" + g.accountLast4).joinToString(" "),
                    between = "Between ${UiFormat.day(g.fromMillis, offsetMinutes)} and ${UiFormat.day(g.toMillis, offsetMinutes)}",
                    amount = g.amount.format(),
                )
            },
            refundsTitle = if (refunds.size == 1) "Refund on the way" else "${refunds.size} refunds on the way",
            refunds = refunds.map { r ->
                UiRefund(
                    id = r.id,
                    title = listOfNotNull(r.shop, r.detail).joinToString(" · ").ifBlank { "Refund" },
                    waiting = "Waiting for the credit until ${UiFormat.day(r.waitUntilMillis, offsetMinutes)}",
                    amount = "+" + r.amount.format(),
                    transactionId = r.forTransactionId,
                )
            },
            backupNudge = if (backupDue && all.size >= 20) {
                (if (lastBackupMillis <= 0L) "You haven't saved a backup yet. " else "Last backup was over 30 days ago. ") +
                    "Everything lives only on this phone; a backup lets you restore it on a new one."
            } else null,
            isEmpty = s.recent.isEmpty(),
        )
    }

    fun toReviewCount(nowMillis: Long): Int = engine.recentToReview(nowMillis).size

    // ---------------- Activity and review ----------------

    fun activity(nowMillis: Long): UiActivity {
        val review = engine.recentToReview(nowMillis)
        val frequent = frequentCategories()
        val received = review.filter { it.reviewReason() == ReviewReason.MONEY_RECEIVED }
        val noPayee = review.filter { it.reviewReason() == ReviewReason.NO_PAYEE }
        val receivedGroup = if (received.size > 1) received else emptyList()
        val noPayeeGroup = if (noPayee.size > 1) noPayee else emptyList()
        val single = review.filterNot { it in receivedGroup || it in noPayeeGroup }
        val older = engine.olderToReview(nowMillis).size
        val days = engine.transactions().filter { it.status != TxnStatus.IGNORED }
            .groupBy { UiFormat.day(it.occurredAtMillis, offsetMinutes) }
            .map { (label, list) -> UiDay(label, list.map(::row)) }
        return UiActivity(
            reviewTitle = "To review · ${review.size} (last 30 days)",
            reviewCount = review.size,
            receivedGroup = receivedGroup.map(::row),
            noPayeeGroup = noPayeeGroup.map(::row),
            cards = single.map { card(it, frequent) },
            quick = frequent.take(6).map(::category),
            olderText = if (older > 0) "$older older items (before the last 30 days) were never reviewed" else null,
            days = days,
        )
    }

    private fun card(t: Transaction, frequent: List<String>): UiReviewCard {
        val reason = t.reviewReason()
        return UiReviewCard(
            txn = row(t),
            kind = when (reason) {
                ReviewReason.POSSIBLE_DUPLICATE -> ReviewKind.DUPLICATE
                ReviewReason.MONEY_RECEIVED -> ReviewKind.RECEIVED
                else -> ReviewKind.CATEGORY
            },
            reason = reasonText(reason, t),
            hasCategory = t.categoryId != null,
            quick = (listOfNotNull(t.categoryId) + frequent).distinct().take(6).map(::category),
        )
    }

    private fun reasonText(reason: ReviewReason, t: Transaction): String {
        val name = UiFormat.prettyMerchant(t.merchant)
        return when (reason) {
            ReviewReason.POSSIBLE_DUPLICATE -> "Looks like a spend you already have: same amount, minutes apart."
            ReviewReason.NO_BANK_ALERT -> "$name said you paid, but no bank SMS came. Paid from another account or wallet? " +
                "Pick a category to keep it, or tap Not a spend."
            ReviewReason.NO_PAYEE -> "The bank SMS doesn't say who was paid. What was it for?"
            ReviewReason.NEW_PAYEE -> "First time paying $name. Pick a category once; next time it's automatic."
            ReviewReason.NOT_SURE -> "Not fully sure about this one. Confirm or pick another category."
            ReviewReason.MONEY_RECEIVED ->
                (if (t.merchant.isNullOrBlank()) "Money received." else "Money received from $name.") +
                    " Keep it, or delete it if you don't want to track it. It never counts as spending. Once you keep money from someone, their next payments are kept automatically."
        }
    }

    // ---------------- search ----------------

    /** [yearMonth] "2026-12" or ""; [group] a group key or ""; [modeLabel] "UPI"… or "". */
    fun search(text: String, yearMonth: String, group: String, modeLabel: String, onlyNotSpends: Boolean): UiSearch {
        if (text.isNotBlank() || yearMonth.isNotBlank() || group.isNotBlank() || modeLabel.isNotBlank() || onlyNotSpends) {
            logOnce(com.chamansahu.kuberlekh.core.log.Feature.SCREEN, "search_used")
        }
        val ym = yearMonth.split("-").takeIf { it.size == 2 }?.let { (y, m) ->
            val yy = y.toIntOrNull(); val mm = m.toIntOrNull()
            if (yy != null && mm != null) yy to mm else null
        }
        val f = TransactionFilter(
            text = text.take(40), yearMonth = ym,
            group = group.ifBlank { null }, modeLabel = modeLabel.ifBlank { null }, onlyNotSpends = onlyNotSpends,
        )
        val r = Search.run(engine.transactions(), f, offsetMinutes)
        val n = r.transactions.size
        val title = "$n ${if (n == 1) "result" else "results"}" + if (!onlyNotSpends) " · ${r.spendTotal.format()} spent" else ""
        return UiSearch(title, r.transactions.map(::row))
    }

    /** The last 12 months, newest first, as "2026-12" → "December 2026". */
    fun monthOptions(nowMillis: Long): List<UiOption> {
        val d = CalendarMath.localDate(nowMillis, offsetMinutes)
        return (0 until 12).map { back ->
            val idx = d.year * 12 + (d.month - 1) - back
            val y = idx / 12; val m = idx % 12 + 1
            UiOption("$y-${m.toString().padStart(2, '0')}", "${CalendarMath.MONTH_NAMES[m - 1]} $y")
        }
    }

    fun groupOptions(): List<UiOption> = CategoryCatalog.groupNames.map { UiOption(it.key, it.value) }

    fun modeOptions(): List<UiOption> = MODE_LABELS.map { UiOption(it, it) }

    // ---------------- categories ----------------

    private fun category(id: String): UiCategory = category(CategoryCatalog.info(id))
    private fun category(c: CategoryInfo): UiCategory = UiCategory(c.id, c.short, c.name, c.group, c.color ?: "")

    /** Spend categories for pickers (no "Uncategorised"). */
    fun spendCategories(): List<UiCategory> =
        CategoryCatalog.all.filter { it.id != CategoryCatalog.UNCATEGORISED }.map(::category)

    fun moneyInCategories(): List<UiCategory> = CategoryCatalog.moneyIn.map(::category)

    /** Groups a new spend category can belong to (not "Money in"). */
    fun categoryGroups(): List<UiOption> =
        CategoryCatalog.groupNames.filterKeys { it != CategoryCatalog.INCOME_GROUP }.map { UiOption(it.key, it.value) }

    fun categoryInfo(id: String): UiCategory = category(id)

    /** The categories you use most (confirmed spends), topped up with common ones. */
    private fun frequentCategories(): List<String> {
        val used = engine.transactions()
            .filter { it.status == TxnStatus.CONFIRMED && it.categoryId != null }
            .groupingBy { it.categoryId!! }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        return (used + COMMON).distinct().take(8)
    }

    fun frequent(): List<UiCategory> = frequentCategories().map(::category)

    /** Why a new category name isn't allowed, or "" when it's fine. */
    fun categoryNameProblem(name: String): String = CategoryCatalog.nameProblem(name) ?: ""

    /** Creates a category; returns its id, or "" if the name isn't allowed. */
    fun addCategory(name: String, group: String, color: String = ""): String {
        val info = engine.addCategory(name, group, color.ifBlank { null }) ?: return ""
        notice = "Added \"${info.short}\"."
        return info.id
    }

    /** Colours for the user's own categories ("#D9831F"…). */
    fun categoryColors(): List<String> = CategoryCatalog.COLORS

    /** [color] "" = back to the group's colour. */
    fun setCategoryColor(id: String, color: String) {
        if (engine.setCategoryColor(id, color.ifBlank { null })) notice = "Colour changed."
    }

    // ---------------- review actions ----------------

    fun confirm(id: String) { engine.confirm(id) }

    fun confirmWithCategory(id: String, categoryId: String) {
        val merchant = engine.transactions().firstOrNull { it.id == id }?.merchant
        val others = engine.confirmAndLearn(id, categoryId)
        val name = UiFormat.prettyMerchant(merchant)
        val cat = CategoryCatalog.info(categoryId).short
        notice = when (others) {
            0 -> "Saved. Future $name spends will go to $cat automatically."
            1 -> "Saved. 1 more $name spend set to $cat, and future ones will be too."
            else -> "Saved. $others more $name spends set to $cat, and future ones will be too."
        }
    }

    fun ignore(id: String) {
        statusBeforeIgnore = engine.transactions().firstOrNull { it.id == id }?.status
        engine.ignore(id)
        split.clearUndo()
        lastDeleted = null
        lastIgnoredId = id
        notice = "Marked as not a spend."
    }

    fun restore(id: String) { engine.restore(id) }

    fun mergeDuplicate(id: String) { engine.mergeDuplicate(id) }

    fun delete(id: String) {
        val gone = engine.delete(id) ?: return
        split.clearUndo()
        lastIgnoredId = null
        lastDeleted = gone
        notice = "Deleted."
    }

    /** [categoryId] "" = keep without a category. */
    fun keepReceived(id: String, categoryId: String) {
        val name = engine.transactions().firstOrNull { it.id == id }?.merchant?.let(UiFormat::prettyMerchant)
        val others = engine.keepReceived(id, categoryId.ifBlank { null })
        notice = when {
            name == null -> "Kept."
            others > 0 -> "Kept, plus $others more from $name. Future money from $name is kept automatically."
            else -> "Kept. Future money from $name is kept automatically."
        }
    }

    fun keepAll(ids: List<String>) {
        ids.forEach { engine.keepReceived(it) }
        notice = "Kept ${ids.size}. Future money from these people is kept automatically."
    }

    fun confirmAll(ids: List<String>) {
        ids.forEach { engine.confirm(it) }
        notice = "Marked ${ids.size} as reviewed. They stay Uncategorised; you can change any of them later."
    }

    fun acceptOlder(nowMillis: Long) {
        val n = engine.acceptOlder(nowMillis)
        notice = "Marked $n older items as reviewed. You can still change any of them from Activity."
    }

    fun dismissRefund(id: String) {
        engine.dismissRefundOnTheWay(id)
        notice = "Okay, no longer waiting for that refund."
    }

    fun addGap(id: String) {
        engine.addGapAsSpend(id)
        notice = "Added. Pick a category for it in Review."
    }

    fun ignoreGap(id: String) {
        engine.dismissGap(id)
        notice = "Okay, ignored."
    }

    // ---------------- Add ----------------

    fun keypadPress(current: String, key: String): String = AmountKeypad.press(current, key)

    /** Paise for keypad text, or 0 when it isn't a valid amount yet. */
    fun keypadPaise(text: String): Long = AmountKeypad.toMoney(text)?.paise ?: 0L

    fun parseQuickEntry(text: String): UiQuickEntry {
        val e = QuickEntryParser.parse(text)
        return UiQuickEntry(
            amountText = e.amount?.let(AmountKeypad::fromMoney) ?: "",
            note = e.note,
            categoryId = e.categoryId,
            mode = e.mode.name,
            received = e.received,
        )
    }

    /** A spend or money received typed by the user. [mode] "CASH" | "UPI" | "CREDIT_CARD"; [categoryId] "" = none. */
    fun addEntry(paise: Long, note: String, mode: String, categoryId: String, received: Boolean, occurredAtMillis: Long) {
        if (paise <= 0) return
        val m = PaymentMode.entries.firstOrNull { it.name == mode } ?: PaymentMode.CASH
        val cat = categoryId.ifBlank { null }
        val fallbackName = cat?.let { CategoryCatalog.info(it).short }
        if (received) {
            engine.addManualReceived(Money(paise), note.trim().ifEmpty { fallbackName ?: "Cash received" }, m, occurredAtMillis, cat)
            notice = "Saved as money received. It isn't counted as spending."
        } else {
            engine.addManual(Money(paise), note.trim().ifEmpty { fallbackName ?: "Cash spend" }, m, occurredAtMillis, cat)
        }
    }




    // ---------------- bank SMS from the Shortcuts automation (iPhone) ----------------

    /**
     * One bank SMS handed over by the "Log bank message" action. Goes through exactly the same filter,
     * templates, matching and learning as an SMS on Android; OTPs, chats and promotions are dropped
     * before anything is stored. Returns a short key: "added", "matched", "skipped", "unknown", "held".
     * No message text or amount is returned (it may show in Shortcuts).
     */
    fun logBankMessage(id: String, sender: String, text: String, receivedAtMillis: Long): String =
        when (engine.ingest(RawEvent(id, SourceType.SMS, sender.trim(), text, receivedAtMillis))) {
            is IngestResult.Created -> "added"
            is IngestResult.Merged, is IngestResult.Enriched -> "matched"
            is IngestResult.Dropped -> "skipped"
            is IngestResult.Unparsed -> "unknown"
            is IngestResult.Held -> "held"
        }


    // ---------------- bank statement import ----------------

    /** Accounts seen in your bank SMS (not cards), most used first: key "1234|SBI", label "SBI ··1234". */
    fun knownAccounts(): List<UiOption> =
        engine.transactions().filter { it.accountLast4 != null && it.mode != PaymentMode.CREDIT_CARD }
            .groupBy { it.accountLast4!! to it.institution?.substringBefore(" · ") }
            .entries.sortedByDescending { it.value.size }
            .map { (k, _) -> UiOption(k.first + "|" + (k.second ?: ""), listOfNotNull(k.second, "··" + k.first).joinToString(" ")) }

    /** A CSV statement's text. [account] is a key from [knownAccounts], or "" when not sure. */
    fun importStatementCsv(text: String, account: String): String =
        importStatementRows(StatementReader.csv(text.removePrefix("\uFEFF")).take(MAX_STATEMENT_ROWS), account)

    /**
     * A statement already split into rows of cells (CSV or Excel). Spends already in the app are matched;
     * only missing ones are added, as review cards. Returns the result line to show (same as Android).
     */
    fun importStatementRows(rows: List<List<String>>, account: String): String {
        val p = StatementReader.read(rows.take(MAX_STATEMENT_ROWS), offsetMinutes)
        if (p.rows.isEmpty()) return p.problem ?: "No transactions found in this file."
        val last4 = account.substringBefore("|").ifBlank { null }
        val institution = account.substringAfter("|", "").ifBlank { null }
        val r = engine.importStatement(p.rows, last4, institution)
        engine.log?.info(com.chamansahu.kuberlekh.core.log.Feature.STATEMENT, "result",
            "lines=${p.rows.size} matched=${r.matched} added=${r.added.size} before=${r.alreadyImported}")
        return buildString {
            append("${p.rows.size} lines read · ${r.matched} already in the app · ${r.added.size} added to review")
            if (r.alreadyImported > 0) append(" · ${r.alreadyImported} imported before")
            if (r.deleted > 0) append(" · ${r.deleted} you had deleted")
            if (r.replacedGapEntries > 0) append(" · ${r.replacedGapEntries} \"Spent with no SMS\" replaced by the real payments")
        }
    }


    // ---------------- analytics and logs (on this phone only, no personal data) ----------------

    /** Records an app event (backup saved, lock turned on…). [level] "INFO" | "WARN" | "ERROR". */
    fun logEvent(level: String, feature: String, name: String, detail: String) {
        val l = LogLevel.entries.firstOrNull { it.name == level } ?: LogLevel.INFO
        engine.log?.record(l, feature, name, detail)
    }

    fun analyticsUsage(period: String, nowMillis: Long): List<UiUsageGroup> =
        engine.log?.let { LogReport.usage(it, LogReport.since(period, nowMillis, offsetMinutes)) } ?: emptyList()

    fun analyticsHealth(period: String, nowMillis: Long): List<UiHealthLine> =
        engine.log?.let { LogReport.health(it, LogReport.since(period, nowMillis, offsetMinutes)) } ?: emptyList()

    /** [features] / [levels] empty = all. */
    fun logRows(features: List<String>, levels: List<String>, period: String, text: String, nowMillis: Long): List<UiLogRow> =
        engine.log?.let { LogReport.rows(it, features, levels, LogReport.since(period, nowMillis, offsetMinutes), text, offsetMinutes) } ?: emptyList()

    fun logExport(): String = engine.log?.let { LogReport.export(it, offsetMinutes) } ?: ""

    /** "Send report": usage, capture health and the log, no personal data. [app] "0.1.1 (2) iPhone", [device] "iOS 18.2". */
    fun logReport(nowMillis: Long, app: String, device: String): String =
        engine.log?.let { LogReport.report(it, offsetMinutes, nowMillis, app, device) } ?: ""

    /** Settings → Help & support → Quick help (works offline). */
    fun helpItems(): List<UiHelpItem> = UiHelp.items

    /** Email body for "Ask a question": space to write, then app version and phone model only. */
    fun questionBody(app: String, device: String): String = UiHelp.questionBody(app, device)

    /** Counts a busy action at most once a minute (search typed, month switched). */
    fun logOnce(feature: String, name: String) { engine.log?.once(feature, name) }

    fun clearLog() {
        engine.log?.clear()
        notice = "Log cleared."
    }

    fun periodOptions(): List<UiOption> = LogReport.periods.map { UiOption(it.key, it.label) }
    fun levelOptions(): List<UiOption> = LogReport.levels.map { UiOption(it.key, it.label) }
    fun featureOptions(): List<UiOption> = LogReport.features.map { UiOption(it.key, it.label) }

    // ---------------- Settings ----------------

    /** Names as they'll be saved (trimmed, no duplicates). */
    fun cleanNames(names: List<String>): List<String> = SelfTransferDetector.cleanNames(names)

    /**
     * Names on your bank accounts: payments to or from them are own transfers. Call at start-up with
     * [announce] false, and from Settings with true (says how many drafts became transfers).
     */
    fun setOwnerNames(names: List<String>, announce: Boolean): Int {
        val changed = engine.setOwnerNames(cleanNames(names))
        if (announce) notice = when (changed) {
            0 -> "Saved."
            1 -> "Saved · 1 payment is now a transfer."
            else -> "Saved · $changed payments are now transfers."
        }
        return changed
    }

    fun customCategories(): List<UiCategory> = CategoryCatalog.customCategories.map(::category)

    fun categoryUseCount(id: String): Int = engine.countIn(id)

    fun deleteCategory(id: String) {
        val n = engine.deleteCategory(id)
        notice = if (n > 0) "Category deleted. $n spends are now Uncategorised." else "Category deleted."
    }

    /** Deletes every transaction, learned rule and your own categories. Your names are kept. */
    fun deleteAllData() {
        engine.deleteAllData()
        notice = "All transactions deleted."
    }

    fun addSampleData(nowMillis: Long) {
        com.chamansahu.kuberlekh.core.demo.DemoData.seed(engine, nowMillis, offsetMinutes)
        notice = "Sample data added."
    }

    /** Why a backup password is too weak, or "" when it's fine. */
    fun backupPasswordProblem(password: String): String = BackupFile.passwordProblem(password) ?: ""

    /** The password-locked backup file (.klbackup). Throws [BackupException] with a message to show. */
    fun sealBackup(password: String, ownerNames: List<String>, nowMillis: Long, crypto: BackupCrypto): ByteArray {
        val json = BackupJson.encode(engine.backupData(cleanNames(ownerNames), nowMillis))
        val pw = password.toCharArray()
        try {
            return BackupFile.seal(json, pw, crypto)
        } finally {
            pw.fill(' ')
        }
    }

    /**
     * Replaces everything with the backup. The file is decrypted and read in full before anything on
     * this phone changes. Throws [BackupException] (wrong password, not a backup…) with a message to show.
     */
    fun openBackup(bytes: ByteArray, password: String, crypto: BackupCrypto): UiRestore {
        val pw = password.toCharArray()
        val data = try {
            BackupJson.decode(BackupFile.open(bytes, pw, crypto))
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException(BackupException.Reason.DAMAGED, "This backup file is damaged.")
        } finally {
            pw.fill(' ')
        }
        val names = cleanNames(data.ownerNames)
        val n = engine.restoreBackup(data.copy(ownerNames = names))
        // The screen shows its own "Backup restored" message with the count.
        return UiRestore(n, names)
    }

    /** Everything as a spreadsheet (not locked: Settings warns first). */
    fun csv(): String = CsvExport.transactions(engine.transactions(), offsetMinutes)

    // ---------------- Insights ----------------

    /** (year, month) of today, as "2026-12". */
    fun currentMonthKey(nowMillis: Long): String {
        val d = CalendarMath.localDate(nowMillis, offsetMinutes)
        return "${d.year}-${d.month.toString().padStart(2, '0')}"
    }

    /** Insights for any month ([month] 1–12). Same numbers as Android's Insights screen. */
    fun insights(year: Int, month: Int, nowMillis: Long): UiInsights {
        logOnce(com.chamansahu.kuberlekh.core.log.Feature.SCREEN, "insights_viewed")
        val all = engine.transactions()
        val byId = all.associateBy { it.id }
        fun rows(ids: List<String>) = ids.mapNotNull { byId[it] }.map(::row)
        val r = MonthInsights.report(all, year, month, nowMillis, offsetMinutes)
        val monthShort = r.label.take(3)

        val trendMax = (r.trend.maxOfOrNull { it.total.paise } ?: 1L).coerceAtLeast(1L)
        val trend = r.trend.map {
            UiMonthBar(it.label, shortMoney(it.total), (it.total.paise.coerceAtLeast(0).toDouble() / trendMax).coerceIn(0.03, 1.0),
                it.year, it.month, it.year == r.year && it.month == r.month)
        }

        // Pace: running totals, this month against the month before.
        fun cumulative(list: List<Long>): List<Long> { var a = 0L; return list.map { a += it.coerceAtLeast(0); a } }
        val now = cumulative(r.daily.map { it.total.paise })
        val before = cumulative(r.previousDaily.map { it.paise })
        val day = r.daily.size
        val soFar = Money(now.lastOrNull() ?: 0L)
        val lastSameDay = Money(before.getOrNull(minOf(day, before.size) - 1) ?: 0L)
        val yMax = maxOf(now.maxOrNull() ?: 0L, before.maxOrNull() ?: 0L).coerceAtLeast(1L).toDouble()
        val diff = soFar - lastSameDay
        val paceText = when {
            !r.isCurrentMonth -> "Whole month: ${soFar.format()} vs ${lastSameDay.format()} the month before."
            diff.paise > 0 -> "By day $day you've spent ${diff.format()} more than by the same day last month."
            diff.paise < 0 -> "By day $day you've spent ${Money(-diff.paise).format()} less than by the same day last month."
            else -> "Same as by this day last month."
        }

        val dayMax = (r.daily.maxOfOrNull { it.total.paise } ?: 1L).coerceAtLeast(1L)
        val busiest = r.daily.maxByOrNull { it.total.paise }?.takeIf { it.total.paise > 0 }
        val noSpend = r.daily.count { it.total.paise <= 0 }

        val groupMax = (r.groups.maxOfOrNull { it.total.paise } ?: 1L).coerceAtLeast(1L)
        val groupSum = r.groups.sumOf { it.total.paise }.coerceAtLeast(1L)
        val groups = r.groups.map { g ->
            UiGroupLine(
                group = g.group, name = g.name, total = g.total.format(),
                percent = if (r.total.paise > 0) (g.total.paise * 100 / r.total.paise).toInt() else 0,
                fraction = g.total.paise.toDouble() / groupMax,
                share = g.total.paise.toDouble() / groupSum,
                changeText = changeText(g.change, "last month"),
                changeBad = g.change.paise > 0,
                categories = g.categories.map { c ->
                    UiLine("s:" + (c.categoryId ?: "none"), c.name, "${c.transactionIds.size}", c.total.format(), 0.0, rows(c.transactionIds))
                },
            )
        }

        val biggest = rows(r.biggestSpendIds)
        val biggestShare = r.biggestSpendIds.mapNotNull { byId[it] }.sumOf { it.myShare.paise } * 100 / r.total.paise.coerceAtLeast(1L)

        val payees = r.topMerchants.map { m ->
            UiLine("p:" + m.name, UiFormat.prettyMerchant(m.name), "${m.count} ${if (m.count == 1) "payment" else "payments"}",
                m.total.format(), 0.0, rows(m.transactionIds))
        }
        val modeMax = (r.byMode.maxOfOrNull { it.total.paise } ?: 1L).coerceAtLeast(1L)
        val modes = r.byMode.map { m -> UiLine("h:" + m.label, m.label, "${m.count}", m.total.format(), m.total.paise.toDouble() / modeMax, emptyList()) }
        val inMax = (r.moneyIn.maxOfOrNull { it.total.paise } ?: 1L).coerceAtLeast(1L)
        val moneyIn = r.moneyIn.map { c ->
            UiLine("m:" + (c.categoryId ?: "none"), c.name, "${c.transactionIds.size}", "+" + c.total.format(),
                c.total.paise.toDouble() / inMax, rows(c.transactionIds))
        }

        val today = CalendarMath.localDate(nowMillis, offsetMinutes)
        return UiInsights(
            year = r.year, month = r.month, label = r.label,
            canGoNext = (r.year * 12 + r.month) < (today.year * 12 + today.month),
            spentLabel = if (r.isCurrentMonth) "Spent so far" else "Spent",
            total = r.total.format(),
            changeText = changeText(r.change, r.previousLabel),
            changeGood = r.change.paise <= 0,
            summary = "${r.spendCount} spends · ${r.perDay.format()} a day on average",
            trend = trend,
            showPace = r.daily.isNotEmpty() && r.total.paise > 0,
            paceNow = now.map { it / yMax },
            paceBefore = before.map { it / yMax },
            paceDays = maxOf(r.daysInMonth, before.size).coerceAtLeast(2),
            paceText = paceText,
            paceBad = diff.paise > 0,
            paceProjection = if (r.isCurrentMonth && day >= 7 && day < r.daysInMonth)
                "At this pace, about ${Money(soFar.paise * r.daysInMonth / day).format()} by month end (a rough guide, not a forecast)." else null,
            days = r.daily.map { d ->
                UiDayBar(d.day, d.total.format(), d.total.paise.coerceAtLeast(0).toDouble() / dayMax, d.total.paise > 0, rows(d.transactionIds))
            },
            daysInMonth = r.daysInMonth,
            monthShort = monthShort,
            daySummary = listOfNotNull(
                busiest?.let { "Busiest: ${it.day} $monthShort (${it.total.format()})" },
                if (noSpend > 0) "$noSpend no-spend ${if (noSpend == 1) "day" else "days"}" else null,
            ).joinToString(" · ").ifEmpty { "No spends yet." },
            groups = groups,
            biggest = biggest,
            biggestNote = if (biggest.isNotEmpty() && r.total.paise > 0) "These ${biggest.size} are ${biggestShare.coerceAtMost(100)}% of the month's spending." else null,
            payees = payees,
            modes = modes,
            moneyIn = moneyIn,
            moneyInTotal = "+" + r.moneyInTotal.format(),
        )
    }

    private fun changeText(change: Money, against: String): String = when {
        change.paise == 0L -> "Same as $against"
        change.paise < 0 -> "${Money(-change.paise).format()} less than $against"
        else -> "${change.format()} more than $against"
    }

    /** ₹12.3k style for the small trend labels. */
    private fun shortMoney(m: Money): String {
        val r = m.paise / 100
        return when {
            r >= 100_000 -> "₹" + ((r / 10_000) / 10.0).toString() + "L"
            r >= 1_000 -> "₹" + ((r / 100) / 10.0).toString() + "k"
            else -> "₹$r"
        }
    }

    // ---------------- transaction page ----------------

    fun detail(id: String, nowMillis: Long): UiDetail? {
        val t = engine.transactions().firstOrNull { it.id == id } ?: return null
        val manual = SourceType.MANUAL in t.sourceTypes
        val role = t.moneyRole()
        val moneyIn = t.direction == Direction.CREDIT && t.kind != TxnKind.REFUND
        val title = UiFormat.prettyMerchant(t.merchant)
        val lines = buildList {
            add(UiDetailLine(if (t.direction == Direction.CREDIT) "Received in" else "Paid with", UiFormat.sourceLine(t)))
            add(UiDetailLine("Type", when (t.kind) {
                TxnKind.SPEND -> "Spend"
                TxnKind.REFUND -> "Refund"
                TxnKind.TRANSFER -> "Transfer (not counted as spending)"
                TxnKind.CARD_BILL_PAYMENT -> "Card bill payment (not counted again)"
                TxnKind.INCOME -> "Money received (not counted as spending)"
                TxnKind.UNKNOWN -> "Unknown"
            }))
            if (t.kind == TxnKind.REFUND) add(UiDetailLine("Spending", "Reduces your spending by this amount"))
            add(UiDetailLine("Reported by", t.sourceTypes.joinToString(" + ") {
                when (it) {
                    SourceType.SMS -> "Bank SMS"
                    SourceType.NOTIFICATION -> "App notification"
                    SourceType.MANUAL -> "You"
                    else -> it.name.lowercase().replaceFirstChar { c -> c.uppercaseChar() }
                }
            }))
            t.reference?.let { add(UiDetailLine("Reference", it)) }
        }
        val refund = engine.refundsOnTheWay(nowMillis).firstOrNull { it.forTransactionId == id }
        val (action, label) = when {
            t.status == TxnStatus.IGNORED -> "restore" to "Count it as a spend again"
            t.kind == TxnKind.SPEND -> "notSpend" to "Not a spend"
            t.kind == TxnKind.REFUND -> "notRefund" to "Not a refund"
            t.kind == TxnKind.TRANSFER && t.direction == Direction.DEBIT -> "countAsSpend" to "Count as a spend"
            else -> "" to ""
        }
        return UiDetail(
            id = t.id,
            title = title,
            letter = UiFormat.letter(title),
            dayTime = "${UiFormat.day(t.occurredAtMillis, offsetMinutes)} · ${UiFormat.time(t.occurredAtMillis, offsetMinutes)}",
            amount = t.amountSign() + t.amount.format(),
            tone = toneOf(t),
            status = when {
                t.status == TxnStatus.IGNORED -> "Not a spend"
                t.needsReview -> "To review"
                role == MoneyRole.RECEIVED -> "Kept"
                else -> "Confirmed"
            },
            lines = lines,
            refundNote = refund?.let { r ->
                "Refund of ${r.amount.format()} on the way${r.shop?.let { " from $it" } ?: ""}. It will reduce your spending when it reaches your bank or card (waiting until ${UiFormat.day(r.waitUntilMillis, offsetMinutes)})."
            },
            name = if (t.merchant != null) title else "",
            manual = manual,
            amountText = AmountKeypad.fromMoney(t.amount),
            occurredAtMillis = t.occurredAtMillis,
            categoryId = t.categoryId,
            group = CategoryCatalog.groupOf(t.categoryId),
            note = t.note ?: "",
            showCategory = role == MoneyRole.SPEND || role == MoneyRole.REFUND || t.status == TxnStatus.IGNORED || moneyIn,
            moneyIn = moneyIn,
            categoryHint = when {
                manual -> ""
                moneyIn -> "Future money from this payer will use the same category."
                else -> "Future payments to this payee will use the same category."
            },
            secondaryAction = action,
            secondaryLabel = label,
            deleteMessage = if (manual) "It will be removed from your spends."
            else "It will be removed from your spends and won't come back if you import SMS again. " +
                "If it simply isn't spending (a transfer, a refund to you), \"Not a spend\" keeps it hidden but findable.",
        )
    }

    /**
     * "Save" on the transaction page. [name] "" or unchanged = keep; [amountText] and
     * [occurredAtMillis] only apply to entries you added (pass "" / 0 otherwise).
     */
    fun saveEdit(id: String, name: String, categoryId: String, note: String, amountText: String, occurredAtMillis: Long, rememberName: Boolean) {
        val t = engine.transactions().firstOrNull { it.id == id } ?: return
        val manual = SourceType.MANUAL in t.sourceTypes
        val newName = name.trim().takeIf { it.isNotEmpty() && it != UiFormat.prettyMerchant(t.merchant) }
        val others = engine.edit(id, ExpenseEngine.Edit(
            merchant = newName,
            categoryId = categoryId.ifBlank { null },
            note = note,
            amount = if (manual) AmountKeypad.toMoney(amountText) else null,
            occurredAtMillis = if (manual && occurredAtMillis > 0) occurredAtMillis else null,
            rememberName = rememberName,
        ))
        notice = if (others > 0) "Saved. $others other payments to this payee were updated too." else "Saved."
    }

    /** The second button on the transaction page ([UiDetail.secondaryAction]). */
    fun secondaryAction(id: String, action: String) {
        when (action) {
            "restore" -> engine.restore(id)
            "notSpend" -> ignore(id)
            "notRefund" -> changeKind(id, TxnKind.INCOME)
            "countAsSpend" -> changeKind(id, TxnKind.SPEND)
        }
    }

    private fun changeKind(id: String, kind: TxnKind) {
        if (!engine.changeKind(id, kind)) return
        notice = when (kind) {
            TxnKind.INCOME -> "Now money received: it no longer reduces your spending. Next time from this payee too."
            TxnKind.REFUND -> "Now a refund: it reduces your spending."
            TxnKind.SPEND -> "Now counted as a spend. Next time to this payee too."
            else -> "Saved."
        }
    }

    companion object {
        /** Where "Send report" and feedback go (also in the privacy policy). */
        const val SUPPORT_EMAIL = "chamansahu.dev@gmail.com"
        private const val DAY_MS = 86_400_000L
        private const val BACKUP_DUE_DAYS = 30L
        private const val MAX_STATEMENT_ROWS = 20_000
        private val COMMON = listOf(
            "groceries.daily", "food.eating_out", "groceries.quick_commerce", "food.delivery", "shopping.online", "transport.cab",
        )
        private val MODE_LABELS = listOf("UPI", "Credit card", "Debit card", "Cash", "Wallets & meal cards", "Bank account", "Bank transfer")
    }
}

package com.chamansahu.kuberlekh.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.net.Uri
import com.chamansahu.kuberlekh.EngineHost
import com.chamansahu.kuberlekh.backup.AndroidBackupCrypto
import com.chamansahu.kuberlekh.core.backup.BackupException
import com.chamansahu.kuberlekh.core.backup.BackupFile
import com.chamansahu.kuberlekh.core.backup.BackupJson
import com.chamansahu.kuberlekh.core.backup.CsvExport
import com.chamansahu.kuberlekh.capture.NotificationSamples
import com.chamansahu.kuberlekh.capture.PaymentNotificationListener
import com.chamansahu.kuberlekh.capture.SmsCapture
import com.chamansahu.kuberlekh.core.classify.SelfTransferDetector
import com.chamansahu.kuberlekh.core.demo.DemoData
import com.chamansahu.kuberlekh.core.entry.QuickEntry
import com.chamansahu.kuberlekh.core.entry.QuickEntryParser
import com.chamansahu.kuberlekh.core.insights.HomeSummary
import com.chamansahu.kuberlekh.core.insights.Insights
import com.chamansahu.kuberlekh.core.mode.CaptureCapabilities
import com.chamansahu.kuberlekh.core.mode.CaptureMode
import com.chamansahu.kuberlekh.core.mode.CaptureModeResolver
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.Transaction
import com.chamansahu.kuberlekh.core.log.Feature
import com.chamansahu.kuberlekh.core.log.LogLevel
import com.chamansahu.kuberlekh.core.log.LogReport
import com.chamansahu.kuberlekh.core.log.UiHealthLine
import com.chamansahu.kuberlekh.core.log.UiLogRow
import com.chamansahu.kuberlekh.core.log.UiUsageGroup
import kotlin.concurrent.thread

/**
 * Thin UI holder around the shared engine (via [EngineHost]). Screens read [version] so they
 * recompose after any change, including changes made by the SMS receiver in the background.
 */
class AppState(
    private val context: Context,
    private val host: EngineHost,
    private val offsetMinutes: Int,
    /** Debug builds only: shows "Add sample data" in Settings. */
    val canAddSampleData: Boolean = false,
) {
    var version by mutableIntStateOf(0)
        private set

    /** Set when the daily reminder is tapped ("add"): the app opens the Add screen. */
    var openFromReminder by mutableStateOf<String?>(null)

    // ---- reminders ----
    fun reminderOn(): Boolean = com.chamansahu.kuberlekh.reminder.Reminders.isOn(context)
    fun reminderTime(): Pair<Int, Int> = com.chamansahu.kuberlekh.reminder.Reminders.run { hour(context) to minute(context) }
    fun setReminder(on: Boolean, hour: Int, minute: Int) {
        com.chamansahu.kuberlekh.reminder.Reminders.set(context, on, hour, minute)
        log(Feature.SETTINGS, if (on) "reminder_on" else "reminder_off")
    }
    fun reminderSuggestionDismissed(): Boolean = com.chamansahu.kuberlekh.reminder.Reminders.suggestionDismissed(context)
    // App tour (bubbles on Home + one-time tips). Only "seen" flags are stored.
    fun welcomeSeen(): Boolean = com.chamansahu.kuberlekh.ui.tour.Tour.welcomeSeen(context)
    fun finishWelcome() {
        com.chamansahu.kuberlekh.ui.tour.Tour.setWelcomeSeen(context)
        // The Home tip says the same as the tour: don't show it after.
        com.chamansahu.kuberlekh.ui.tour.Tour.setTipSeen(context, com.chamansahu.kuberlekh.ui.tour.Tour.Tip.HOME.name)
        log(com.chamansahu.kuberlekh.core.log.Feature.APP, "tour_done")
        version++
    }
    fun tipVisible(tip: com.chamansahu.kuberlekh.ui.tour.Tour.Tip): Boolean = !com.chamansahu.kuberlekh.ui.tour.Tour.tipSeen(context, tip.name)
    fun dismissTip(tip: com.chamansahu.kuberlekh.ui.tour.Tour.Tip) { com.chamansahu.kuberlekh.ui.tour.Tour.setTipSeen(context, tip.name); version++ }
    fun replayTour() { com.chamansahu.kuberlekh.ui.tour.Tour.reset(context); version++ }

    /** Saved data couldn't be opened and was kept aside (0 = never): Home explains what to do. */
    fun openFailureAt(): Long = host.settings.openFailureAt()
    fun openFailureCause(): String = host.settings.openFailureCause()
    fun openFailureKept(): Boolean = host.settings.openFailureKept()
    fun dismissOpenFailure() { host.settings.dismissOpenFailure(); version++ }

    fun dismissReminderSuggestion() { com.chamansahu.kuberlekh.reminder.Reminders.dismissSuggestion(context); version++ }
    fun canNotify(): Boolean = com.chamansahu.kuberlekh.reminder.Reminders.canNotify(context)
    fun lastBackupAt(): Long? = com.chamansahu.kuberlekh.reminder.Reminders.lastBackupAt(context)
    fun backupDue(): Boolean = com.chamansahu.kuberlekh.reminder.Reminders.backupDue(context)

    /** Activity's search and filters, kept while a transaction's detail page is open. */
    var activityFilter by mutableStateOf(com.chamansahu.kuberlekh.core.insights.TransactionFilter())

    /** Text for the SMS card in Settings ("Importing… 400", "Imported 1,992 bank alerts"). */
    var smsStatus by mutableStateOf<String?>(null)
        private set

    private val main = Handler(Looper.getMainLooper())
    private val onEngineChanged: () -> Unit = { main.post { version++ } }

    init { host.addListener(onEngineChanged) }

    fun dispose() = host.removeListener(onEngineChanged)

    val appContext: Context get() = context

    fun now(): Long = System.currentTimeMillis()

    /** (year, month) today in the phone's time zone. */
    fun currentYearMonth(): Pair<Int, Int> {
        val d = com.chamansahu.kuberlekh.core.insights.CalendarMath.localDate(now(), offsetMinutes)
        return d.year to d.month
    }

    fun search(f: com.chamansahu.kuberlekh.core.insights.TransactionFilter): com.chamansahu.kuberlekh.core.insights.SearchResult {
        if (f != com.chamansahu.kuberlekh.core.insights.TransactionFilter()) logOnce(Feature.SCREEN, "search_used")
        return host.read { com.chamansahu.kuberlekh.core.insights.Search.run(it.transactions(), f, offsetMinutes) }
    }

    fun monthReport(year: Int, month: Int): com.chamansahu.kuberlekh.core.insights.MonthReport {
        logOnce(Feature.SCREEN, "insights_viewed")
        return host.read { com.chamansahu.kuberlekh.core.insights.MonthInsights.report(it.transactions(), year, month, now(), offsetMinutes) }
    }

    fun home(): HomeSummary = host.read { Insights.home(it.transactions(), now(), offsetMinutes) }
    fun transactions(): List<Transaction> = host.read { it.transactions() }
    /** To review = last 30 days only; older unreviewed ones are summarised separately. */
    fun toReview(): List<Transaction> = host.read { it.recentToReview(now()) }
    /** The categories you use most (confirmed spends), topped up with common ones. Shown first in review. */
    fun frequentCategories(): List<String> {
        val used = host.read { e ->
            e.transactions().filter { it.status == com.chamansahu.kuberlekh.core.model.TxnStatus.CONFIRMED && it.categoryId != null }
                .groupingBy { it.categoryId!! }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        }
        val common = listOf(
            "groceries.daily", "food.eating_out", "groceries.quick_commerce", "food.delivery", "shopping.online", "transport.cab",
        )
        return (used + common).distinct().take(8)
    }

    fun olderToReviewCount(): Int = host.read { it.olderToReview(now()).size }

    /** Marks older unreviewed spends as reviewed (they keep their category, or stay Uncategorised). */
    fun acceptOlder() {
        val n = host.write { it.acceptOlder(now()) }
        notice = "Marked $n older items as reviewed. You can still change any of them from Activity."
    }

    /** Shown at the top of Activity after the user teaches a category. */
    var notice by mutableStateOf<String?>(null)
        private set

    fun clearNotice() {
        notice = null; lastIgnoredId = null; lastDeleted = null
        if (splitCanUndo) { splitCanUndo = false; host.read { uiFor(it).noticeDismissed() } }
    }

    fun confirm(id: String) { host.write { it.confirm(id) } }

    /** Shop refunds announced but not yet credited by the bank: shown, never counted. */
    fun refundsOnTheWay(): List<com.chamansahu.kuberlekh.core.ExpenseEngine.RefundOnTheWay> = host.read { it.refundsOnTheWay(now()) }

    /** "Not coming": stop waiting for this refund. */
    fun dismissRefund(id: String) {
        host.write { it.dismissRefundOnTheWay(id) }
        notice = "Okay, no longer waiting for that refund."
    }

    /** "Not a refund" / "Count as a spend" on the detail screen; remembered for the payee. */
    fun changeKind(id: String, kind: com.chamansahu.kuberlekh.core.model.TxnKind) {
        val ok = host.write { it.changeKind(id, kind) }
        if (!ok) return
        notice = when (kind) {
            com.chamansahu.kuberlekh.core.model.TxnKind.INCOME -> "Now money received: it no longer reduces your spending. Next time from this payee too."
            com.chamansahu.kuberlekh.core.model.TxnKind.REFUND -> "Now a refund: it reduces your spending."
            com.chamansahu.kuberlekh.core.model.TxnKind.SPEND -> "Now counted as a spend. Next time to this payee too."
            else -> "Saved."
        }
    }

    /** "Leave all uncategorised": marks them reviewed; still counted as spending. */
    fun confirmAll(ids: List<String>) {
        host.write { e -> ids.forEach { e.confirm(it) } }
        notice = "Marked ${ids.size} as reviewed. They stay Uncategorised; you can change any of them later."
    }

    /** "Keep all" on the money-received group; learns each payer like Keep does. */
    fun keepAll(ids: List<String>) {
        host.write { e -> ids.forEach { e.keepReceived(it) } }
        notice = "Kept ${ids.size}. Future money from these people is kept automatically."
    }

    /** "Keep" on a money-received card; later money from the same person is kept without a card. */
    fun keepReceived(id: String, categoryId: String? = null) {
        val name = transaction(id)?.merchant?.let { com.chamansahu.kuberlekh.ui.prettyMerchant(it) }
        val others = host.write { it.keepReceived(id, categoryId) }
        notice = when {
            name == null -> "Kept."
            others > 0 -> "Kept, plus $others more from $name. Future money from $name is kept automatically."
            else -> "Kept. Future money from $name is kept automatically."
        }
    }

    fun transaction(id: String): Transaction? = host.read { e -> e.transactions().firstOrNull { it.id == id } }

    /** Detail screen "Save". Null fields are unchanged. */
    fun saveEdit(
        id: String, merchant: String?, categoryId: String?, note: String?,
        amount: Money?, occurredAtMillis: Long?, rememberName: Boolean,
    ) {
        val others = host.write {
            it.edit(id, com.chamansahu.kuberlekh.core.ExpenseEngine.Edit(
                merchant = merchant, categoryId = categoryId, note = note, amount = amount,
                occurredAtMillis = occurredAtMillis, rememberName = rememberName,
            ))
        }
        notice = if (others > 0) "Saved. $others other payments to this payee were updated too." else "Saved."
    }

    /** Deletes any transaction; Undo on the snackbar puts it back. */
    fun delete(id: String) {
        val gone = host.write { it.delete(id) } ?: return
        splitCanUndo = false
        lastIgnoredId = null
        lastDeleted = gone
        notice = "Deleted."
    }

    /** The last deleted transaction, for Undo. */
    var lastDeleted by mutableStateOf<Transaction?>(null)
        private set

    val canUndo: Boolean get() = lastIgnoredId != null || lastDeleted != null || (splitCanUndo && notice == splitUndoNotice)

    fun undo() {
        if (splitCanUndo && notice == splitUndoNotice) {
            host.write { uiFor(it).undo() }
            splitCanUndo = false
            notice = null
            return
        }
        val t = lastDeleted
        if (t != null) {
            host.write { it.undoDelete(t) }
            lastDeleted = null
            notice = null
        } else undoIgnore()
    }
    fun restore(id: String) { host.write { it.restore(id) } }

    // ---- split with friends (offline; display text comes from the shared UiSplit, same as iPhone) ----

    private var splitUi: com.chamansahu.kuberlekh.core.app.UiCore? = null
    private var splitCanUndo by mutableStateOf(false)
    /** The message Undo belongs to; another message means Undo no longer applies to the settle-up. */
    private var splitUndoNotice: String? = null

    /** Under the host lock only. */
    private fun uiFor(e: com.chamansahu.kuberlekh.core.ExpenseEngine): com.chamansahu.kuberlekh.core.app.UiCore =
        splitUi ?: com.chamansahu.kuberlekh.core.app.UiCore(e, offsetMinutes).also { splitUi = it }

    private fun <T> splitRead(block: (com.chamansahu.kuberlekh.core.app.UiSplit) -> T): T = host.read { block(uiFor(it).split) }

    private fun <T> splitWrite(block: (com.chamansahu.kuberlekh.core.app.UiSplit) -> T): T {
        val (result, n) = host.write { e -> val u = uiFor(e); block(u.split) to u.takeNotice() }
        if (n != null) {
            lastDeleted = null; lastIgnoredId = null
            splitCanUndo = n.canUndo
            splitUndoNotice = n.text
            notice = n.text
        }
        return result
    }

    fun people() = splitRead { it.people(now()) }
    fun splitQuestionCount(): Int = splitRead { it.questionCount(now()) }
    fun person(id: String) = splitRead { it.person(id) }
    fun splitInfo(txnId: String) = splitRead { it.info(txnId) }
    fun splitEditor(txnId: String) = splitRead { it.editor(txnId) }
    fun equalShares(totalPaise: Long, others: Int): List<String> = splitRead { it.equalShares(totalPaise, others) }
    fun yourShareText(totalPaise: Long, amounts: List<String>): String = splitRead { it.yourShareText(totalPaise, amounts) }
    fun personNameProblem(name: String): String = splitRead { it.nameProblem(name) }
    fun splitShareText(personId: String): String = splitRead { it.shareText(personId) }

    /** Returns the new person's id, or "" when the name can't be used. */
    fun addPerson(name: String): String = splitWrite { it.addPerson(name, now()) }
    fun renamePerson(id: String, name: String): Boolean = splitWrite { it.renamePerson(id, name) }
    fun removePerson(id: String): Boolean = splitWrite { it.removePerson(id) }
    /** "" when saved, else the problem to show. */
    fun saveSplit(txnId: String, personIds: List<String>, amounts: List<String>): String {
        val before = splitRead { it.editor(txnId)?.shares?.filter { s -> s.selected }?.map { s -> s.personId }.orEmpty() }
        return splitWrite { it.save(txnId, personIds, amounts, now()) }.also { if (it.isEmpty()) offerSend(before + personIds) }
    }
    fun addPaidForMe(personId: String, amount: String, what: String, categoryId: String, occurredAtMillis: Long): Boolean =
        splitWrite { it.addPaidForMe(personId, amount, what, categoryId, occurredAtMillis, now()) }.also { if (it) offerSend(listOf(personId)) }

    /** Paired friends a change just affected: the app offers "Send update" at once (fewer taps). */
    var sendPrompt by mutableStateOf<List<com.chamansahu.kuberlekh.core.app.UiOption>>(emptyList())
        private set
    private fun offerSend(personIds: List<String>) { sendPrompt = splitRead { it.pairedAmong(personIds.distinct()) } }
    fun dismissSendPrompt() { sendPrompt = emptyList() }
    /** "" when saved, else the problem to show. */
    fun settle(personId: String, amount: String, theyPaid: Boolean): String =
        splitWrite { it.settle(personId, amount, theyPaid, now()) }.also { if (it.isEmpty()) offerSend(listOf(personId)) }
    fun settleWithPayment(paymentId: String, personId: String): Boolean =
        splitWrite { it.settleWithPayment(paymentId, personId, now()) }.also { if (it) offerSend(listOf(personId)) }
    fun notASettle(paymentId: String) = splitWrite { it.notASettle(paymentId) }
    fun removeSplitRow(dueId: String): Boolean = splitWrite { it.removeRow(dueId, now()) }

    // Sync with a friend's phone, no internet: pairing code + encrypted update file.

    /** A new pairing code to show; nothing is kept until [enterPairCode]. */
    fun newPairCode(): String = splitRead { it.newPairCode(AndroidBackupCrypto) }
    /** What the pairing QR code holds for [code]. */
    fun pairQrText(code: String): String = splitRead { it.pairQrText(code) }
    /** Keeps a pairing code (shown here and scanned by the friend, or scanned/typed from theirs). "" or the problem. */
    fun enterPairCode(personId: String, code: String): String = splitWrite { it.enterPairCode(personId, code, AndroidBackupCrypto) }
    fun unpair(personId: String) = splitWrite { it.unpair(personId) }

    /**
     * The share sheet for this friend's encrypted update file, or null if not paired. The file is written
     * to cache/split/ (older ones there are removed first) and shared read-only through FileProvider.
     */
    fun splitUpdateIntent(personId: String, personName: String): android.content.Intent? {
        val bytes = host.write { uiFor(it).split.exportFile(personId, AndroidBackupCrypto, now()) }
        if (bytes.isEmpty()) return null
        val dir = java.io.File(context.cacheDir, "split").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = java.io.File(dir, splitRead { it.exportFileName(now()) })
        file.writeBytes(bytes)
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            clipData = android.content.ClipData.newRawUri("", uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return android.content.Intent.createChooser(send, "Send update to $personName")
    }

    /** Imports a friend's update file picked in Files; the snackbar says what changed (or what's wrong). */
    fun importSplitUpdate(uri: Uri) {
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buf = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    buf.write(chunk, 0, n)
                    if (buf.size() > com.chamansahu.kuberlekh.core.split.SplitSync.MAX_BYTES) return@use null
                }
                buf.toByteArray()
            }
        }.getOrNull()
        if (bytes == null) { notice = "Couldn't read that file."; return }
        splitWrite { it.importFile(bytes, AndroidBackupCrypto, now()) }
    }

    /** Id of the last "Not a spend", for Undo. */
    var lastIgnoredId by mutableStateOf<String?>(null)
        private set

    private var statusBeforeIgnore: com.chamansahu.kuberlekh.core.model.TxnStatus? = null

    /** Undo puts it back exactly as it was: a To review card returns to To review. */
    fun undoIgnore() {
        val id = lastIgnoredId
        val before = statusBeforeIgnore
        if (id != null && before != null) host.write { it.restore(id, before) }
        lastIgnoredId = null
        statusBeforeIgnore = null
        notice = null
    }

    /** Confirms with the chosen category and remembers it for this merchant. */
    fun confirmWithCategory(id: String, categoryId: String) {
        val merchant = host.read { e -> e.transactions().firstOrNull { it.id == id }?.merchant }
        val others = host.write { it.confirmAndLearn(id, categoryId) }
        val name = com.chamansahu.kuberlekh.ui.prettyMerchant(merchant)
        val cat = com.chamansahu.kuberlekh.core.categorize.CategoryCatalog.info(categoryId).short
        notice = when (others) {
            0 -> "Saved. Future $name spends will go to $cat automatically."
            1 -> "Saved. 1 more $name spend set to $cat, and future ones will be too."
            else -> "Saved. $others more $name spends set to $cat, and future ones will be too."
        }
    }
    fun ignore(id: String) {
        statusBeforeIgnore = transaction(id)?.status
        host.write { it.ignore(id) }
        splitCanUndo = false
        lastDeleted = null
        lastIgnoredId = id
        notice = "Marked as not a spend."
    }
    fun mergeDuplicate(id: String) { host.write { it.mergeDuplicate(id) } }

    /** A spend typed on the keypad or said aloud. The user has already confirmed the fields. */
    fun addSpend(amount: Money, note: String, mode: PaymentMode, categoryId: String?, occurredAtMillis: Long = now()) {
        host.write { it.addManual(amount, note, mode, occurredAtMillis, categoryId) }
    }

    /** Money received by hand (cash from family, rent, salary in cash); never part of spending. */
    fun addReceived(amount: Money, from: String, mode: PaymentMode, categoryId: String?, occurredAtMillis: Long = now()) {
        host.write { it.addManualReceived(amount, from, mode, occurredAtMillis, categoryId) }
        notice = "Saved as money received. It isn't counted as spending."
    }

    /** Turns spoken or typed text ("200 sabzi cash") into fields for the user to check. */
    fun parseQuickEntry(text: String): QuickEntry = QuickEntryParser.parse(text)

    /** Names on the user's (and family's) bank accounts; payments between them are transfers. */
    fun ownerNames(): List<String> = host.settings.ownerNames()

    /** Saves the names on this device and re-marks matching drafts. Returns how many became transfers. */
    fun saveOwnerNames(names: List<String>): Int {
        val clean = SelfTransferDetector.cleanNames(names)
        host.settings.setOwnerNames(clean)
        log(Feature.SETTINGS, "names_saved", "count=${clean.size}")
        return host.write { it.setOwnerNames(clean) }
    }

    // ---- backup & export ----

    /** "Saving backup…" etc. while a backup job runs; null when idle. */
    var backupBusy by mutableStateOf<String?>(null)
        private set

    private fun backgroundJob(busy: String, step: String = "", job: () -> String) {
        if (backupBusy != null) return
        backupBusy = busy
        thread(name = "kuberlekh-backup") {
            val message = try {
                job()
            } catch (e: BackupException) {
                log(Feature.BACKUP, "failed", "step=$step reason=${e.reason.name}", LogLevel.WARN)
                e.message ?: "Something went wrong."
            } catch (e: Exception) {
                log(Feature.BACKUP, "failed", "step=$step error=${e.javaClass.simpleName}", LogLevel.WARN)
                // No file contents or paths in the message: just what to do next.
                "Couldn't finish. Check the file or storage location and try again."
            }
            main.post { backupBusy = null; notice = message }
        }
    }

    /** Spending as a spreadsheet (not encrypted; Settings warns first). */
    fun exportCsv(uri: Uri) = backgroundJob("Exporting…", "csv") {
        val csv = host.read { CsvExport.transactions(it.transactions(), offsetMinutes) }
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("no stream")
        out.use { it.write(csv.encodeToByteArray()) }
        log(Feature.BACKUP, "csv")
        "Spreadsheet saved."
    }

    /** Password-protected backup of everything (transactions, learned payees, your categories, names). */
    fun saveBackup(uri: Uri, password: CharArray) = backgroundJob("Saving backup…", "save") {
        try {
            val json = host.read { it.backupData(host.settings.ownerNames(), now()) }.let(BackupJson::encode)
            val bytes = BackupFile.seal(json, password, AndroidBackupCrypto)
            val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("no stream")
            out.use { it.write(bytes) }
            com.chamansahu.kuberlekh.reminder.Reminders.markBackedUp(context)
            log(Feature.BACKUP, "saved")
            "Backup saved. Keep the password safe: it can't be recovered."
        } finally {
            password.fill(' ')
        }
    }

    /** Replaces everything on this phone with the backup. Settings asks the user to confirm first. */
    fun restoreBackup(uri: Uri, password: CharArray) = backgroundJob("Restoring…", "restore") {
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                val buf = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    buf.write(chunk, 0, n)
                    if (buf.size() > BackupFile.MAX_BYTES) throw BackupException(BackupException.Reason.TOO_LARGE, "This file is too large to be a KuberLekh backup.")
                }
                buf.toByteArray()
            } ?: error("no stream")
            // Decrypt and parse fully before touching anything on this phone.
            val data = BackupJson.decode(BackupFile.open(bytes, password, AndroidBackupCrypto))
            val names = SelfTransferDetector.cleanNames(data.ownerNames)
            host.settings.setOwnerNames(names)
            val n = host.write { it.restoreBackup(data.copy(ownerNames = names)) }
            "Restored $n transactions."
        } finally {
            password.fill(' ')
        }
    }

    // ---- analytics and logs (on this phone only, no personal data) ----

    /** Off the main thread, so recording an event never waits for a long import holding the engine. */
    private val logExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()

    fun log(feature: String, name: String, detail: String = "", level: LogLevel = LogLevel.INFO) {
        logExecutor.execute { host.log(level, feature, name, detail) }
    }

    fun analyticsUsage(period: String): List<UiUsageGroup> =
        host.readLog { LogReport.usage(it, LogReport.since(period, now(), offsetMinutes)) }

    fun analyticsHealth(period: String): List<UiHealthLine> =
        host.readLog { LogReport.health(it, LogReport.since(period, now(), offsetMinutes)) }

    fun logRows(features: List<String>, levels: List<String>, period: String, text: String): List<UiLogRow> =
        host.readLog { LogReport.rows(it, features, levels, LogReport.since(period, now(), offsetMinutes), text, offsetMinutes) }

    fun logExport(): String = host.readLog { LogReport.export(it, offsetMinutes) }

    /** Counts a busy action at most once a minute (search typed, month switched). */
    fun logOnce(feature: String, name: String) = host.readLog { it.once(feature, name) }

    /** "0.1.1 (2)" and "-qa"/"-debug" suffix included. */
    fun appVersion(): String {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val code = if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
        return "${info.versionName} ($code)"
    }

    private fun deviceLine(): String = "Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"

    /** The report exactly as it will be sent, so the user can read it first. */
    fun reportText(): String = host.readLog { LogReport.report(it, offsetMinutes, now(), "${appVersion()} Android", deviceLine()) }

    /**
     * "Send report": a text file with usage, capture health and the log (no personal data), handed to
     * the app the user picks (email is filled in for Gmail and other mail apps). Nothing is sent by itself.
     */
    fun reportIntent(text: String = reportText()): android.content.Intent {
        val app = "${appVersion()} Android"
        val dir = java.io.File(context.cacheDir, "reports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // only older reports live here
        val file = java.io.File(dir, "kuberlekh-report.txt").apply { writeText(text) }
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_EMAIL, arrayOf(com.chamansahu.kuberlekh.core.app.UiCore.SUPPORT_EMAIL))
            putExtra(android.content.Intent.EXTRA_SUBJECT, "${com.chamansahu.kuberlekh.core.app.UiHelp.REPORT_SUBJECT} · $app")
            putExtra(android.content.Intent.EXTRA_TEXT, "Report from KuberLekh attached (no amounts, names or message text).\nWhat happened: ")
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            clipData = android.content.ClipData.newRawUri("", uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        log(Feature.APP, "report_shared")
        return android.content.Intent.createChooser(send, "Send report")
    }

    /** "Ask a question": opens an email app with the support address; only app version and phone model are filled in. */
    fun questionIntent(): android.content.Intent {
        val body = com.chamansahu.kuberlekh.core.app.UiHelp.questionBody("${appVersion()} Android", deviceLine())
        val mail = android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:")).apply {
            putExtra(android.content.Intent.EXTRA_EMAIL, arrayOf(com.chamansahu.kuberlekh.core.app.UiCore.SUPPORT_EMAIL))
            putExtra(android.content.Intent.EXTRA_SUBJECT, com.chamansahu.kuberlekh.core.app.UiHelp.QUESTION_SUBJECT)
            putExtra(android.content.Intent.EXTRA_TEXT, body)
        }
        log(Feature.APP, "question_opened")
        return mail
    }

    /** Shown when no email app can take the question or report. */
    fun noEmailApp() {
        notice = "No email app found. Write to ${com.chamansahu.kuberlekh.core.app.UiCore.SUPPORT_EMAIL}."
        version++
    }

    fun clearLog() {
        host.readLog { it.clear() }
        notice = "Log cleared."
        version++
    }

    // ---- automatic backup ----

    fun autoBackupOn(): Boolean = com.chamansahu.kuberlekh.backup.AutoBackup.isOn(host)
    fun autoBackupLastAt(): Long = host.settings.autoBackupLastAt()
    fun autoBackupProblem(): String? = host.settings.autoBackupProblem()
    fun autoBackupEveryDays(): Int = host.settings.autoBackupEveryDays()
    fun setAutoBackupEveryDays(days: Int) {
        host.settings.setAutoBackupEveryDays(days)
        log(Feature.SETTINGS, "auto_backup_every", "days=$days")
        version++
    }

    /** Turns on the daily backup to [folder] (a folder the user picked), then backs up right away. */
    fun setUpAutoBackup(folder: Uri, password: CharArray) {
        try {
            context.contentResolver.takePersistableUriPermission(
                folder, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            host.settings.setAutoBackup(folder.toString(), password)
            log(Feature.SETTINGS, "auto_backup_on")
        } finally {
            password.fill(' ')
        }
        backupNow(force = true)
    }

    private fun logAutoBackup(problem: String?) {
        if (problem == null) log(Feature.BACKUP, "auto")
        else log(Feature.BACKUP, "auto_paused", when {
            "fewer" in problem || "far fewer" in problem || "entries but" in problem -> "why=fewer_entries"
            "couldn't be opened" in problem -> "why=data_not_open"
            "folder" in problem -> "why=folder"
            else -> "why=error"
        }, LogLevel.WARN)
    }

    fun turnOffAutoBackup() {
        log(Feature.SETTINGS, "auto_backup_off")
        host.settings.autoBackupFolder()?.let { f ->
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(f), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }
        host.settings.clearAutoBackup()
        version++
    }

    /** "Back up now" in Settings (also right after turning it on). */
    fun backupNow(force: Boolean) = backgroundJob("Backing up…", "auto") {
        val problem = com.chamansahu.kuberlekh.backup.AutoBackup.run(context, host, now(), force)
        host.settings.setAutoBackupProblem(problem)
        logAutoBackup(problem)
        main.post { version++ }
        problem ?: "Backed up to your folder."
    }

    /** Called when the app comes to the front: backs up quietly if a day has passed. */
    fun autoBackupIfDue() {
        if (!com.chamansahu.kuberlekh.backup.AutoBackup.due(host, now())) return
        thread(name = "kuberlekh-auto-backup") {
            val problem = com.chamansahu.kuberlekh.backup.AutoBackup.run(context, host, now(), force = false)
            host.settings.setAutoBackupProblem(problem)
            logAutoBackup(problem)
            main.post { version++ }
        }
    }

    // ---- your own categories ----

    /** Creates a category; returns its id, or null if the name isn't allowed. */
    fun addCategory(name: String, group: String, color: String? = null): String? {
        val info = host.write { it.addCategory(name, group, color) } ?: return null
        notice = "Added \"${info.short}\"."
        return info.id
    }

    /** Your own category's colour (null = its group's colour). */
    fun setCategoryColor(id: String, color: String?) {
        if (host.write { it.setCategoryColor(id, color) }) notice = "Colour changed."
    }

    fun customCategories(): List<com.chamansahu.kuberlekh.core.categorize.CategoryInfo> =
        host.read { com.chamansahu.kuberlekh.core.categorize.CategoryCatalog.customCategories }

    fun countInCategory(id: String): Int = host.read { it.countIn(id) }

    fun deleteCategory(id: String) {
        val n = host.write { it.deleteCategory(id) }
        notice = if (n > 0) "Category deleted. $n spends are now Uncategorised." else "Category deleted."
    }

    fun addSampleData() { host.write { DemoData.seed(it, now(), offsetMinutes) } }

    /** Deletes every transaction, learned rule and your own categories on this phone. Settings (your names) are kept. */
    fun deleteAllData() { host.write { it.deleteAllData() } }

    // ---- capture ----

    fun smsAllowed(): Boolean = SmsCapture.allowed(context)

    fun notificationsAllowed(): Boolean = PaymentNotificationListener.enabled(context)

    fun captureMode(): CaptureMode =
        CaptureModeResolver.resolve(CaptureCapabilities(sms = smsAllowed(), notifications = notificationsAllowed(), email = notificationsAllowed() && bankEmailOn()))

    // Bank alert emails, read from Gmail/Outlook notifications (bank senders only). Off by default.
    fun bankEmailOn(): Boolean = com.chamansahu.kuberlekh.capture.BankEmailAlerts.isOn(context)
    fun setBankEmail(on: Boolean) {
        com.chamansahu.kuberlekh.capture.BankEmailAlerts.set(context, on)
        log(Feature.SETTINGS, "bank_email", if (on) "on" else "off")
        version++
    }

    // Spends with no SMS, found from the balance in the bank messages that still come.
    fun balanceGaps(): List<com.chamansahu.kuberlekh.core.match.BalanceGap> = host.read { it.balanceGaps() }
    fun addGap(id: String) {
        host.write { it.addGapAsSpend(id) }
        notice = "Added. Pick a category for it in Review."
    }
    fun ignoreGap(id: String) {
        host.write { it.dismissGap(id) }
        notice = "Okay, ignored."
    }

    /** Accounts the app has seen, for "which account is this statement for?": bank and last 4 digits. */
    fun knownAccounts(): List<Pair<String, String?>> = host.read { e ->
        e.transactions().filter { it.accountLast4 != null && it.mode != com.chamansahu.kuberlekh.core.model.PaymentMode.CREDIT_CARD }
            .groupBy { it.accountLast4!! to it.institution?.substringBefore(" · ") }
            .entries.sortedByDescending { it.value.size }.map { it.key }
    }

    var statementStatus by mutableStateOf<String?>(null)

    /** Reads a statement file (CSV or .xlsx) and adds what the app missed, on a background thread. */
    fun importStatement(bytes: ByteArray, fileName: String?, account: Pair<String, String?>?) {
        statementStatus = "Reading the statement…"
        thread(name = "statement-import") {
            val msg = runCatching {
                when (val f = com.chamansahu.kuberlekh.statement.StatementFile.rows(bytes, fileName)) {
                    is com.chamansahu.kuberlekh.statement.StatementFile.Result.Unsupported -> f.why
                    is com.chamansahu.kuberlekh.statement.StatementFile.Result.Rows -> {
                        val p = com.chamansahu.kuberlekh.core.statement.StatementReader.read(f.rows, offsetMinutes)
                        if (p.rows.isEmpty()) p.problem ?: "No transactions found in this file."
                        else {
                            val r = host.write { it.importStatement(p.rows, account?.first, account?.second) }
                            buildString {
                                append("${p.rows.size} lines read · ${r.matched} already in the app · ${r.added.size} added to review")
                                if (r.alreadyImported > 0) append(" · ${r.alreadyImported} imported before")
                                if (r.deleted > 0) append(" · ${r.deleted} you had deleted")
                                if (r.replacedGapEntries > 0) append(" · ${r.replacedGapEntries} \"Spent with no SMS\" replaced by the real payments")
                            }
                        }
                    }
                }
            }.getOrElse { "Couldn't read this file." }
            main.post { statementStatus = msg; version++ }
        }
    }

    // Debug-only masked notification samples (for writing templates).
    val canCollectSamples: Boolean get() = NotificationSamples.available(context)
    fun samplesOn(): Boolean = NotificationSamples.isOn(context)
    fun setSamplesOn(on: Boolean) = NotificationSamples.setOn(context, on)
    fun sampleCount(): Int = NotificationSamples.count(context)
    fun clearSamples() = NotificationSamples.clear(context)
    /** True in the QA build for testers (and debug): shows the tester tools. */
    val isQaBuild: Boolean get() = context.resources.getBoolean(com.chamansahu.kuberlekh.R.bool.qa_tools)

    /** Share masked notification samples with the developer (QA/debug builds), email filled in. */
    fun samplesIntent(): android.content.Intent? {
        val text = NotificationSamples.shareText(context).takeIf { it.isNotBlank() } ?: return null
        val dir = java.io.File(context.cacheDir, "reports").apply { mkdirs() }
        val file = java.io.File(dir, "kuberlekh-notification-samples.txt").apply {
            writeText("KuberLekh notification samples (masked: numbers, phones and emails hidden, digits shown as 9)\napp ${appVersion()}\n\n$text\n")
        }
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_EMAIL, arrayOf(com.chamansahu.kuberlekh.core.app.UiCore.SUPPORT_EMAIL))
            putExtra(android.content.Intent.EXTRA_SUBJECT, "KuberLekh notification samples ${appVersion()}")
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            clipData = android.content.ClipData.newRawUri("", uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        log(Feature.APP, "samples_shared", "count=${NotificationSamples.count(context)}")
        return android.content.Intent.createChooser(send, "Send samples")
    }

    /** Reads bank SMS from the inbox on a background thread (first time: last 6 months). */
    fun importSms() {
        if (!smsAllowed()) return
        smsStatus = "Reading bank SMS…"
        thread(name = "sms-import") {
            val r = runCatching {
                SmsCapture.importInbox(context, host) { n -> main.post { smsStatus = "Reading bank SMS… $n" } }
            }
            r.getOrNull()?.let { log(Feature.CAPTURE, "import", "read=${it.read} saved=${it.saved}") }
            main.post {
                smsStatus = r.fold(
                    onSuccess = { if (it.read == 0) "Up to date" else "Read ${it.read} bank messages · ${it.saved} transactions added or updated" },
                    onFailure = { "Couldn't read SMS. Try again." },
                )
            }
        }
    }
}

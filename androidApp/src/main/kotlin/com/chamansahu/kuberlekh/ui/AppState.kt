package com.chamansahu.kuberlekh.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.chamansahu.kuberlekh.EngineHost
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

    fun search(f: com.chamansahu.kuberlekh.core.insights.TransactionFilter): com.chamansahu.kuberlekh.core.insights.SearchResult =
        host.read { com.chamansahu.kuberlekh.core.insights.Search.run(it.transactions(), f, offsetMinutes) }

    fun monthReport(year: Int, month: Int): com.chamansahu.kuberlekh.core.insights.MonthReport =
        host.read { com.chamansahu.kuberlekh.core.insights.MonthInsights.report(it.transactions(), year, month, now(), offsetMinutes) }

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
        notice = "Marked $n older spends as reviewed. You can still change any of them from Activity."
    }

    /** Shown at the top of Activity after the user teaches a category. */
    var notice by mutableStateOf<String?>(null)
        private set

    fun clearNotice() { notice = null; lastIgnoredId = null }

    fun confirm(id: String) { host.write { it.confirm(id) } }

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

    fun deleteManual(id: String) { host.write { it.deleteManual(id) }; notice = "Entry deleted." }
    fun restore(id: String) { host.write { it.restore(id) } }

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
        lastIgnoredId = id
        notice = "Marked as not a spend."
    }
    fun mergeDuplicate(id: String) { host.write { it.mergeDuplicate(id) } }

    /** A spend typed on the keypad or said aloud. The user has already confirmed the fields. */
    fun addSpend(amount: Money, note: String, mode: PaymentMode, categoryId: String?, occurredAtMillis: Long = now()) {
        host.write { it.addManual(amount, note, mode, occurredAtMillis, categoryId) }
    }

    /** Turns spoken or typed text ("200 sabzi cash") into fields for the user to check. */
    fun parseQuickEntry(text: String): QuickEntry = QuickEntryParser.parse(text)

    /** Names on the user's (and family's) bank accounts; payments between them are transfers. */
    fun ownerNames(): List<String> = host.settings.ownerNames()

    /** Saves the names on this device and re-marks matching drafts. Returns how many became transfers. */
    fun saveOwnerNames(names: List<String>): Int {
        val clean = SelfTransferDetector.cleanNames(names)
        host.settings.setOwnerNames(clean)
        return host.write { it.setOwnerNames(clean) }
    }

    // ---- your own categories ----

    /** Creates a category; returns its id, or null if the name isn't allowed. */
    fun addCategory(name: String, group: String): String? {
        val info = host.write { it.addCategory(name, group) } ?: return null
        notice = "Added \"${info.short}\"."
        return info.id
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
        CaptureModeResolver.resolve(CaptureCapabilities(sms = smsAllowed(), notifications = notificationsAllowed(), email = false))

    // Debug-only masked notification samples (for writing templates).
    val canCollectSamples: Boolean get() = NotificationSamples.available(context)
    fun samplesOn(): Boolean = NotificationSamples.isOn(context)
    fun setSamplesOn(on: Boolean) = NotificationSamples.setOn(context, on)
    fun sampleCount(): Int = NotificationSamples.count(context)
    fun clearSamples() = NotificationSamples.clear(context)

    /** Reads bank SMS from the inbox on a background thread (first time: last 6 months). */
    fun importSms() {
        if (!smsAllowed()) return
        smsStatus = "Reading bank SMS…"
        thread(name = "sms-import") {
            val r = runCatching {
                SmsCapture.importInbox(context, host) { n -> main.post { smsStatus = "Reading bank SMS… $n" } }
            }
            main.post {
                smsStatus = r.fold(
                    onSuccess = { if (it.read == 0) "Up to date" else "Read ${it.read} bank messages · ${it.saved} transactions added or updated" },
                    onFailure = { "Couldn't read SMS. Try again." },
                )
            }
        }
    }
}

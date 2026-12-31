package com.chamansahu.kuberlekh.core.ios

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import co.touchlab.sqliter.DatabaseConfiguration
import com.chamansahu.kuberlekh.core.ExpenseEngine
import com.chamansahu.kuberlekh.core.IngestResult
import com.chamansahu.kuberlekh.core.app.UiCore
import com.chamansahu.kuberlekh.core.log.LogBook
import com.chamansahu.kuberlekh.core.db.KuberLekhDb
import com.chamansahu.kuberlekh.core.demo.DemoData
import com.chamansahu.kuberlekh.core.insights.Insights
import com.chamansahu.kuberlekh.core.insights.amountSign
import com.chamansahu.kuberlekh.core.insights.moneyRole
import com.chamansahu.kuberlekh.core.insights.MoneyRole
import com.chamansahu.kuberlekh.core.insights.moneyTag
import com.chamansahu.kuberlekh.core.match.Enricher
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.RawEvent
import com.chamansahu.kuberlekh.core.model.SourceType
import com.chamansahu.kuberlekh.core.storage.SqlCategoryRuleStore
import com.chamansahu.kuberlekh.core.storage.SqlPendingAlertStore
import com.chamansahu.kuberlekh.core.storage.SqlSplitStore
import com.chamansahu.kuberlekh.core.storage.SqlTransactionStore
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970

/** One list row, already formatted, so Swift never touches Kotlin model types. */
data class IosRow(
    val id: String,
    val title: String,
    val subtitle: String,
    val amount: String,
    /** "Received", "Refund", "Card bill · not counted"…; null for a plain spend. */
    val tag: String?,
    /** Money coming in (green "+"). */
    val moneyIn: Boolean,
    /** Not counted in spending (grey). */
    val notCounted: Boolean,
)

/**
 * The iPhone app's door into the shared engine: opens the encrypted database and hands the screens [ui].
 *
 * Opens the app database with SQLCipher using [passphrase] (32 random bytes from the Keychain,
 * hex). [encryption] reports what actually happened: SQLCipher answers `PRAGMA cipher_version`;
 * system SQLite does not, and then the database is NOT encrypted (the app shows this loudly).
 *
 * Call from ONE serial queue: the engine is not thread-safe, exactly as on Android (EngineHost).
 */
class IosCore @Throws(Throwable::class) constructor(
    private val basePath: String,
    private val passphrase: String,
    offsetMinutes: Int,
) {
    /** On-device analytics and log (no personal data). The app loads and saves its lines. */
    val log: LogBook = LogBook({ nowMillis() })

    private var driver: SqlDriver = openDriver()
    private var engine: ExpenseEngine = newEngine(driver)

    /** Everything the screens read and do (shared with the Android wording). Same serial queue as the rest. */
    var ui: UiCore = UiCore(engine, offsetMinutes)
        private set

    /** "SQLCipher 4.x.y" when the file is encrypted, or null when SQLCipher isn't linked. */
    var cipherVersion: String? = readCipherVersion(driver)
        private set

    val encrypted: Boolean get() = cipherVersion != null

    private fun openDriver(): SqlDriver = NativeSqliteDriver(
        schema = KuberLekhDb.Schema,
        name = DB_NAME,
        onConfiguration = { c ->
            c.copy(
                extendedConfig = c.extendedConfig.copy(basePath = basePath),
                encryptionConfig = DatabaseConfiguration.Encryption(key = passphrase),
            )
        },
    )

    private fun newEngine(d: SqlDriver): ExpenseEngine {
        val transactions = SqlTransactionStore(d) // reads every row now: a wrong key fails here
        return ExpenseEngine(
            store = transactions,
            rules = SqlCategoryRuleStore(d) { nowMillis() },
            enricher = Enricher(pending = SqlPendingAlertStore(d)),
            splits = SqlSplitStore(d),
        ).also { it.log = log; it.refreshDrafts() }
    }

    private fun readCipherVersion(d: SqlDriver): String? = runCatching {
        d.executeQuery(null, "PRAGMA cipher_version", { cursor ->
            QueryResult.Value(if (cursor.next().value) cursor.getString(0) else null)
        }, 0).value
    }.getOrNull()?.takeIf { it.isNotBlank() }?.let { "SQLCipher $it" }

    /** Spike check: close the database and open it again with the same key; returns rows found. */
    @Throws(Throwable::class)
    fun reopen(): Int {
        driver.close()
        driver = openDriver()
        engine = newEngine(driver)
        ui = UiCore(engine, ui.offsetMinutes)
        cipherVersion = readCipherVersion(driver)
        return count()
    }

    fun count(): Int = engine.transactions().size

    fun addSample(nowMillis: Long, offsetMinutes: Int) = DemoData.seed(engine, nowMillis, offsetMinutes)

    fun addCash(paise: Long, note: String, received: Boolean, nowMillis: Long) {
        if (paise <= 0) return
        if (received) engine.addManualReceived(Money(paise), note.ifBlank { "Cash received" }, PaymentMode.CASH, nowMillis)
        else engine.addManual(Money(paise), note.ifBlank { "Cash spend" }, PaymentMode.CASH, nowMillis)
    }

    /** What a Shortcuts automation will hand over later (phase 3). Returns a short result for the spike screen. */
    fun logBankMessage(id: String, sender: String, text: String, receivedAtMillis: Long): String =
        when (val r = engine.ingest(RawEvent(id, SourceType.SMS, sender, text, receivedAtMillis))) {
            is IngestResult.Created -> "Added ${r.transaction.amountSign()}${r.transaction.amount.format()}"
            is IngestResult.Merged -> "Matched an existing entry"
            is IngestResult.Dropped -> "Skipped (${r.reason.name.lowercase()})"
            is IngestResult.Unparsed -> "Not a known bank format"
            else -> "Saved for later"
        }

    fun monthSpent(nowMillis: Long, offsetMinutes: Int): String =
        Insights.home(engine.transactions(), nowMillis, offsetMinutes).total.format()

    fun toReviewCount(nowMillis: Long): Int = engine.recentToReview(nowMillis).size

    fun rows(limit: Int): List<IosRow> = engine.transactions().take(limit).map { t ->
        val role = t.moneyRole()
        IosRow(
            id = t.id,
            title = t.merchant?.substringBefore(" · ")?.ifBlank { null } ?: "Unknown payee",
            subtitle = listOfNotNull(t.institution, t.accountLast4?.let { "··$it" }).joinToString(" · ").ifBlank { t.mode.name.lowercase() },
            amount = t.amountSign() + t.myShare.format(),
            tag = t.moneyTag(),
            moneyIn = role == MoneyRole.RECEIVED || role == MoneyRole.REFUND,
            notCounted = role == MoneyRole.NOT_COUNTED,
        )
    }

    /** Wipes everything (spike: start over). */
    fun deleteAll() = engine.deleteAllData()

    fun close() = driver.close()

    companion object {
        const val DB_NAME = "kuberlekh.db"
        fun nowMillis(): Long = (NSDate().timeIntervalSince1970 * 1000).toLong()
    }
}

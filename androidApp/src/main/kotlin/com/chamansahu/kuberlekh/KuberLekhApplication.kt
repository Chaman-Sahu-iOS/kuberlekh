package com.chamansahu.kuberlekh

import android.app.Application
import android.content.Context
import com.chamansahu.kuberlekh.core.ExpenseEngine
import com.chamansahu.kuberlekh.core.match.Enricher
import com.chamansahu.kuberlekh.data.EncryptedDatabase
import com.chamansahu.kuberlekh.data.SecureSettings
import com.chamansahu.kuberlekh.core.log.Feature
import com.chamansahu.kuberlekh.core.log.LogBook
import com.chamansahu.kuberlekh.core.log.LogLevel
import java.io.File
import java.util.concurrent.CopyOnWriteArraySet

/** One engine per process, shared by the screens and the SMS receiver (which can run with no screen open). */
class KuberLekhApplication : Application() {
    lateinit var host: EngineHost
        private set

    override fun onCreate() {
        super.onCreate()
        host = EngineHost(this)
    }
}

/**
 * Owns the engine and serialises access to it: the UI thread, the SMS receiver and the import
 * thread all go through [read] / [write]. Listeners hear about every write (to refresh screens).
 */
class EngineHost(private val context: Context) {
    val settings = SecureSettings(context)
    private val lock = Any()
    private val listeners = CopyOnWriteArraySet<() -> Unit>()

    /**
     * On-device analytics and log (no personal data), saved in app-private storage, one line per event.
     * Only touched under [lock], like the engine.
     */
    val logBook: LogBook = LogBook({ System.currentTimeMillis() }).also { book ->
        val file = File(context.filesDir, "events.log")
        runCatching { if (file.exists()) book.load(file.readLines()) }
        book.onRecord = { e -> runCatching { file.appendText(LogBook.encode(e) + "\n") } }
        book.onCompact = { runCatching { file.writeText(book.lines().joinToString("\n", postfix = "\n")) } }
    }

    private val engine: ExpenseEngine by lazy {
        val db = EncryptedDatabase.openStore(context, settings)
        // What happened while opening the saved data (kept aside or recovered), for the log.
        when (val o = EncryptedDatabase.lastOutcome) {
            "kept_aside" -> logBook.error(Feature.DATA, "open_failed", "cause=${settings.openFailureCause()}")
            "recovered" -> logBook.info(Feature.DATA, "recovered")
            else -> logBook.info(Feature.DATA, "opened", o.takeIf { it.isNotEmpty() && it != "ok" }?.let { "note=$it" } ?: "")
        }
        ExpenseEngine(store = db.transactions, rules = db.rules, enricher = Enricher(pending = db.pending), splits = db.splits).also {
            it.log = logBook
            it.setOwnerNames(settings.ownerNames())
            it.refreshDrafts() // brand names / categories for spends saved by older versions
            it.releaseExpiredMerchantPayments(System.currentTimeMillis())
        }
    }

    fun <T> read(block: (ExpenseEngine) -> T): T = synchronized(lock) { block(engine) }

    fun <T> write(block: (ExpenseEngine) -> T): T {
        val result = synchronized(lock) { block(engine) }
        listeners.forEach { it() }
        return result
    }

    /** Records an app event (backup saved, lock on…). Never pass personal data. */
    fun log(level: LogLevel, feature: String, name: String, detail: String = "") {
        synchronized(lock) { logBook.record(level, feature, name, detail) }
    }

    /** Reads the log under the same lock as the engine. */
    fun <T> readLog(block: (LogBook) -> T): T = synchronized(lock) { block(logBook) }

    fun addListener(l: () -> Unit) { listeners += l }
    fun removeListener(l: () -> Unit) { listeners -= l }
}

val Context.engineHost: EngineHost get() = (applicationContext as KuberLekhApplication).host

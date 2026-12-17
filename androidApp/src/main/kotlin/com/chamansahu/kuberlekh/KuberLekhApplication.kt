package com.chamansahu.kuberlekh

import android.app.Application
import android.content.Context
import com.chamansahu.kuberlekh.core.ExpenseEngine
import com.chamansahu.kuberlekh.core.match.Enricher
import com.chamansahu.kuberlekh.data.EncryptedDatabase
import com.chamansahu.kuberlekh.data.SecureSettings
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

    private val engine: ExpenseEngine by lazy {
        val db = EncryptedDatabase.openStore(context, settings)
        ExpenseEngine(store = db.transactions, rules = db.rules, enricher = Enricher(pending = db.pending)).also {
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

    fun addListener(l: () -> Unit) { listeners += l }
    fun removeListener(l: () -> Unit) { listeners -= l }
}

val Context.engineHost: EngineHost get() = (applicationContext as KuberLekhApplication).host

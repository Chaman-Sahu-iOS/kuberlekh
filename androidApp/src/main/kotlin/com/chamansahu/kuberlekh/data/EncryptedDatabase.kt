package com.chamansahu.kuberlekh.data

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.chamansahu.kuberlekh.core.db.KuberLekhDb
import com.chamansahu.kuberlekh.core.storage.SqlCategoryRuleStore
import com.chamansahu.kuberlekh.core.storage.SqlPendingAlertStore
import com.chamansahu.kuberlekh.core.storage.SqlSplitStore
import com.chamansahu.kuberlekh.core.storage.SqlTransactionStore
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File

/**
 * Opens the app's database, encrypted with SQLCipher (AES-256). The passphrase is random,
 * created on first launch and stored only wrapped by a non-exportable Android Keystore key,
 * so copying the database file off the phone gives nothing readable.
 *
 * SAFETY RULE: this class never deletes the user's data. A database that can't be opened is moved
 * aside together with its key ("kept"), the app starts with an empty one so it still works, and on
 * every later launch it tries the kept file again: if it opens and nothing new was added meanwhile,
 * it is put back automatically. Home tells the user what happened.
 */
object EncryptedDatabase {
    private const val NAME = "kuberlekh.db"
    private const val KEPT_PREFIX = "kuberlekh-unreadable-"
    private val SIDE_FILES = listOf("", "-wal", "-shm", "-journal")

    /** What the last [openStore] did: "ok", "recovered" or "kept_aside" (for the log). */
    var lastOutcome: String = ""
        private set

    /** Everything the engine keeps in the database. */
    class Stores(
        val transactions: SqlTransactionStore,
        val rules: SqlCategoryRuleStore,
        val pending: SqlPendingAlertStore,
        val splits: SqlSplitStore,
    )

    fun openStore(context: Context, settings: SecureSettings): Stores {
        System.loadLibrary("sqlcipher")
        lastOutcome = if (recoverKept(context, settings)) "recovered" else "ok"

        // Try twice: a Keystore or file error right after boot or an update can be temporary.
        val first = runCatching { open(context, settings) }
        first.getOrNull()?.let { return it }
        Thread.sleep(300)
        val second = runCatching { open(context, settings) }
        second.getOrNull()?.let { return it }

        // Can't open it now: keep it aside with its key, start empty, tell the user. Only the error's
        // class name is recorded (no personal data), to find the cause.
        val error = second.exceptionOrNull() ?: first.exceptionOrNull()
        val stamp = System.currentTimeMillis()
        val kept = moveAside(context, NAME, "$KEPT_PREFIX$stamp.db")
        settings.keepDatabaseKey(stamp)
        settings.recordOpenFailure(stamp, error?.javaClass?.simpleName ?: "unknown", kept)
        lastOutcome = "kept_aside"
        return open(context, settings)
    }

    private fun open(context: Context, settings: SecureSettings): Stores {
        val key = settings.databaseKey() ?: error("database key unavailable")
        val driver = AndroidSqliteDriver(
            schema = KuberLekhDb.Schema,
            context = context,
            name = NAME,
            factory = SupportOpenHelperFactory(key),
        )
        // Schema upgrades (v1→2 learned rules … v7→8 SMS balance, v8→9 split with friends) run here automatically.
        val transactions = SqlTransactionStore(driver) // reads all rows now, so a wrong key fails here
        return Stores(transactions, SqlCategoryRuleStore(driver) { System.currentTimeMillis() }, SqlPendingAlertStore(driver), SqlSplitStore(driver))
    }

    /**
     * A database kept aside earlier opens now (the problem was temporary, or an update fixed it), and the
     * current one has no entries: put the kept one back. If entries were added meanwhile, nothing is
     * changed automatically (Home still shows the card), so no new entry is ever lost either.
     */
    private fun recoverKept(context: Context, settings: SecureSettings): Boolean {
        val dir = context.getDatabasePath(NAME).parentFile ?: return false
        val kept = dir.listFiles { f -> f.name.startsWith(KEPT_PREFIX) && f.name.endsWith(".db") }.orEmpty()
            .sortedByDescending { it.lastModified() }
        for (file in kept) {
            val stamp = file.name.removePrefix(KEPT_PREFIX).removeSuffix(".db").toLongOrNull() ?: continue
            val key = settings.keptDatabaseKey(stamp) ?: continue
            runCatching { countRows(context, file.name, key) }.getOrNull() ?: continue
            val currentKey = settings.databaseKey()
            val currentCount = if (!context.getDatabasePath(NAME).exists()) 0
            else currentKey?.let { k -> runCatching { countRows(context, NAME, k) }.getOrNull() }
            if (currentCount != 0) return false // entries added since, or the current file can't be read: leave both alone
            // Swap: the empty current database is kept aside too (never deleted), the old one comes back.
            val now = System.currentTimeMillis()
            if (context.getDatabasePath(NAME).exists()) {
                if (!moveAside(context, NAME, "kuberlekh-empty-$now.db")) return false
            }
            if (!moveAside(context, file.name, NAME)) return false
            settings.restoreKeptDatabaseKey(stamp)
            settings.dismissOpenFailure()
            return true
        }
        return false
    }

    /** Opens [name] with [key] just to count its entries, then closes it. Throws if it can't be read. */
    private fun countRows(context: Context, name: String, key: ByteArray): Int {
        val driver = AndroidSqliteDriver(KuberLekhDb.Schema, context, name, SupportOpenHelperFactory(key))
        try {
            return SqlTransactionStore(driver).all().size
        } finally {
            driver.close()
        }
    }

    /** Renames a database and its side files. Returns whether the main file was moved. */
    private fun moveAside(context: Context, from: String, to: String): Boolean {
        val src = context.getDatabasePath(from)
        val dst = context.getDatabasePath(to)
        var moved = false
        for (suffix in SIDE_FILES) {
            val f = File(src.path + suffix)
            if (f.exists() && f.renameTo(File(dst.path + suffix)) && suffix.isEmpty()) moved = true
        }
        return moved
    }
}

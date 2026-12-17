package com.chamansahu.kuberlekh.data

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.chamansahu.kuberlekh.core.db.KuberLekhDb
import com.chamansahu.kuberlekh.core.storage.SqlCategoryRuleStore
import com.chamansahu.kuberlekh.core.storage.SqlPendingAlertStore
import com.chamansahu.kuberlekh.core.storage.SqlTransactionStore
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

/**
 * Opens the app's database, encrypted with SQLCipher (AES-256). The passphrase is random,
 * created on first launch and stored only wrapped by a non-exportable Android Keystore key,
 * so copying the database file off the phone gives nothing readable.
 */
object EncryptedDatabase {
    private const val NAME = "kuberlekh.db"

    /** Everything the engine keeps in the database. */
    class Stores(val transactions: SqlTransactionStore, val rules: SqlCategoryRuleStore, val pending: SqlPendingAlertStore)

    fun openStore(context: Context, settings: SecureSettings): Stores {
        System.loadLibrary("sqlcipher")
        return runCatching { open(context, settings) }.getOrElse {
            // The key can't open this file (e.g. the Keystore was reset). The data is unrecoverable
            // by design; start a fresh, empty database rather than crash on every launch.
            context.deleteDatabase(NAME)
            settings.resetDatabaseKey()
            open(context, settings)
        }
    }

    private fun open(context: Context, settings: SecureSettings): Stores {
        val key = settings.databaseKey() ?: error("database key unavailable")
        val driver = AndroidSqliteDriver(
            schema = KuberLekhDb.Schema,
            context = context,
            name = NAME,
            factory = SupportOpenHelperFactory(key),
        )
        // Schema upgrades (v1→2 learned rules, v2→3 bank/app name, v3→4 waiting merchant messages,
        // v4→5 notes and payee names, v5→6 your own categories) run here automatically.
        val transactions = SqlTransactionStore(driver) // reads all rows now, so a wrong key fails here
        return Stores(transactions, SqlCategoryRuleStore(driver) { System.currentTimeMillis() }, SqlPendingAlertStore(driver))
    }
}

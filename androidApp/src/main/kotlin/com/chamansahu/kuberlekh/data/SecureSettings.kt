package com.chamansahu.kuberlekh.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Small personal settings (the user's names as banks print them) and the database passphrase.
 *
 * SECURITY: values are encrypted with AES-256-GCM using a key that lives in the Android Keystore
 * (never leaves the device, cannot be exported). Ciphertext sits in app-private SharedPreferences,
 * and backups are disabled in the manifest. Nothing here is logged or uploaded.
 */
class SecureSettings(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun ownerNames(): List<String> =
        decrypt(prefs.getString(KEY_OWNER_NAMES, null))?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()

    fun setOwnerNames(names: List<String>) {
        prefs.edit().putString(KEY_OWNER_NAMES, encrypt(names.joinToString("\n"))).apply()
    }

    /**
     * Passphrase for the SQLCipher database: 32 random bytes, created once, kept wrapped by the
     * Keystore key above. Returns null if a stored key exists but can no longer be unwrapped
     * (Keystore reset); the caller then has to start a fresh database.
     */
    fun databaseKey(): ByteArray? {
        val stored = prefs.getString(KEY_DB, null)
        if (stored != null) return decrypt(stored)?.let { Base64.decode(it, Base64.NO_WRAP) }
        val fresh = ByteArray(32).also { SecureRandom().nextBytes(it) }
        prefs.edit().putString(KEY_DB, encrypt(Base64.encodeToString(fresh, Base64.NO_WRAP))).commit()
        return fresh
    }

    /**
     * Keeps the current (wrapped) database key under a dated name and clears it, so a new empty
     * database gets a new key while the kept file stays openable if the problem was temporary.
     */
    fun keepDatabaseKey(stamp: Long) {
        val old = prefs.getString(KEY_DB, null)
        prefs.edit().apply { if (old != null) putString(keptName(stamp), old) }.remove(KEY_DB).commit()
    }

    /** The key of a database kept aside at [stamp], or null if there is none or it can't be unwrapped. */
    fun keptDatabaseKey(stamp: Long): ByteArray? =
        decrypt(prefs.getString(keptName(stamp), null))?.let { Base64.decode(it, Base64.NO_WRAP) }

    /** The kept database is back in place: its key becomes the current one. */
    fun restoreKeptDatabaseKey(stamp: Long) {
        val kept = prefs.getString(keptName(stamp), null) ?: return
        prefs.edit().putString(KEY_DB, kept).remove(keptName(stamp)).commit()
    }

    private fun keptName(stamp: Long) = "${KEY_DB}_kept_$stamp"

    /** The last time saved data couldn't be opened (0 = never or dismissed), for the Home card. */
    fun openFailureAt(): Long = prefs.getLong(KEY_OPEN_FAIL_AT, 0L)
    fun openFailureCause(): String = prefs.getString(KEY_OPEN_FAIL_CAUSE, "") ?: ""
    fun openFailureKept(): Boolean = prefs.getBoolean(KEY_OPEN_FAIL_KEPT, false)

    fun recordOpenFailure(stamp: Long, cause: String, kept: Boolean) {
        prefs.edit().putLong(KEY_OPEN_FAIL_AT, stamp).putString(KEY_OPEN_FAIL_CAUSE, cause).putBoolean(KEY_OPEN_FAIL_KEPT, kept).commit()
    }

    fun dismissOpenFailure() { prefs.edit().remove(KEY_OPEN_FAIL_AT).commit() }

    // ---- automatic backup ----
    // The backup password is kept here, encrypted by the Keystore key, so backups can run by themselves.
    // The folder is a document-tree URI the user picked (e.g. Google Drive or Downloads).

    fun autoBackupPassword(): CharArray? = decrypt(prefs.getString(KEY_AUTO_PW, null))?.toCharArray()
    fun autoBackupFolder(): String? = prefs.getString(KEY_AUTO_FOLDER, null)
    fun autoBackupLastAt(): Long = prefs.getLong(KEY_AUTO_LAST, 0L)
    fun autoBackupLastCount(): Int = prefs.getInt(KEY_AUTO_COUNT, 0)
    fun autoBackupProblem(): String? = prefs.getString(KEY_AUTO_PROBLEM, null)
    /** How often the automatic backup runs: 1 (daily), 3 or 7 days. */
    fun autoBackupEveryDays(): Int = prefs.getInt(KEY_AUTO_EVERY, 1).takeIf { it in listOf(1, 3, 7) } ?: 1
    fun setAutoBackupEveryDays(days: Int) { prefs.edit().putInt(KEY_AUTO_EVERY, days).commit() }

    fun setAutoBackup(folder: String, password: CharArray) {
        prefs.edit().putString(KEY_AUTO_FOLDER, folder).putString(KEY_AUTO_PW, encrypt(String(password)))
            .remove(KEY_AUTO_PROBLEM).commit()
    }

    fun clearAutoBackup() {
        prefs.edit().remove(KEY_AUTO_FOLDER).remove(KEY_AUTO_PW).remove(KEY_AUTO_PROBLEM).commit()
    }

    fun markAutoBackup(at: Long, count: Int) {
        prefs.edit().putLong(KEY_AUTO_LAST, at).putInt(KEY_AUTO_COUNT, count).remove(KEY_AUTO_PROBLEM).commit()
    }

    fun setAutoBackupProblem(text: String?) {
        prefs.edit().apply { if (text == null) remove(KEY_AUTO_PROBLEM) else putString(KEY_AUTO_PROBLEM, text) }.commit()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val out = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    /** Returns null (treated as "not set") if the value is missing or cannot be decrypted, e.g. after a key reset. */
    private fun decrypt(stored: String?): String? {
        if (stored == null) return null
        return runCatching {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
            String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        // SAFETY: only create the key when it truly doesn't exist. If it exists but can't be read right
        // now, fail (the database is then kept aside, not lost) instead of replacing it, which would make
        // every value it protects unreadable for good.
        if (ks.containsAlias(KEY_ALIAS)) {
            return (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
                ?: error("Keystore key exists but can't be read now")
        }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private companion object {
        const val PREFS = "kuberlekh_secure_settings"
        const val KEY_OWNER_NAMES = "owner_names"
        const val KEY_DB = "db_key"
        const val KEY_OPEN_FAIL_AT = "open_fail_at"
        const val KEY_OPEN_FAIL_CAUSE = "open_fail_cause"
        const val KEY_OPEN_FAIL_KEPT = "open_fail_kept"
        const val KEY_AUTO_PW = "auto_backup_pw"
        const val KEY_AUTO_FOLDER = "auto_backup_folder"
        const val KEY_AUTO_LAST = "auto_backup_last"
        const val KEY_AUTO_COUNT = "auto_backup_count"
        const val KEY_AUTO_PROBLEM = "auto_backup_problem"
        const val KEY_AUTO_EVERY = "auto_backup_every_days"
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "kuberlekh_settings_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}

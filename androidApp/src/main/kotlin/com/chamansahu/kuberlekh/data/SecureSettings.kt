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

    /** Forgets the database key (used only when starting a fresh database). */
    fun resetDatabaseKey() {
        prefs.edit().remove(KEY_DB).commit()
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
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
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
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "kuberlekh_settings_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}

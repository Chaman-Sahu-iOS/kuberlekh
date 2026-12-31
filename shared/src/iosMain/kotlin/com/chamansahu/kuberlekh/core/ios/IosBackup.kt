@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.chamansahu.kuberlekh.core.ios

import com.chamansahu.kuberlekh.core.app.UiCore
import com.chamansahu.kuberlekh.core.app.UiRestore
import com.chamansahu.kuberlekh.core.backup.BackupCrypto
import com.chamansahu.kuberlekh.core.backup.BackupException
import com.chamansahu.kuberlekh.core.backup.BackupFile
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.create
import platform.posix.memcpy

/**
 * The crypto a backup file needs, written in Swift (CryptoKit AES-GCM is Swift-only; PBKDF2 from
 * CommonCrypto; random bytes from SecRandomCopyBytes). Same algorithms as Android, so a backup from
 * either phone opens on the other. Return null when something fails (e.g. the tag doesn't verify).
 */
interface NativeBackupCrypto {
    fun randomBytes(count: Int): NSData?
    /**
     * PBKDF2-HMAC-SHA256 → 32-byte key. The last parameter is `rounds`, not `iterations`, so the
     * Objective-C selector differs from [BackupCrypto.deriveKey]; otherwise Kotlin/Native mangles
     * this one to `iterations_` and the Swift conformance has to use that label.
     */
    fun deriveKey(password: String, salt: NSData, rounds: Int): NSData?
    /** AES-256-GCM; ciphertext followed by the 16-byte tag. Last parameter named apart from [BackupCrypto.seal] for the same reason. */
    fun seal(key: NSData, iv: NSData, plaintext: NSData, associatedData: NSData): NSData?
    /** null if the tag doesn't verify (wrong password or changed file). */
    fun unseal(key: NSData, iv: NSData, ciphertext: NSData, aad: NSData): NSData?
}

internal class Adapter(private val native: NativeBackupCrypto) : BackupCrypto {
    override fun randomBytes(n: Int) = native.randomBytes(n)?.toByteArray() ?: error("no random bytes")
    override fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int) =
        native.deriveKey(password.concatToString(), salt.toNSData(), iterations)?.toByteArray() ?: error("key")
    override fun seal(key: ByteArray, iv: ByteArray, plaintext: ByteArray, aad: ByteArray) =
        native.seal(key.toNSData(), iv.toNSData(), plaintext.toNSData(), aad.toNSData())?.toByteArray() ?: error("seal")
    override fun open(key: ByteArray, iv: ByteArray, ciphertext: ByteArray, aad: ByteArray) =
        native.unseal(key.toNSData(), iv.toNSData(), ciphertext.toNSData(), aad.toNSData())?.toByteArray() ?: error("tag")
}

/** Backup and export for the iPhone app: the file bytes as NSData (Swift's Data). */
object IosBackup {
    /** The locked backup file. Throws with a message to show (e.g. weak password). */
    @Throws(Throwable::class)
    fun save(ui: UiCore, password: String, ownerNames: List<String>, nowMillis: Long, crypto: NativeBackupCrypto): NSData =
        ui.sealBackup(password, ownerNames, nowMillis, Adapter(crypto)).toNSData()

    /** Replaces everything with the backup. Throws with a message to show (wrong password…). */
    @Throws(Throwable::class)
    fun restore(ui: UiCore, file: NSData, password: String, crypto: NativeBackupCrypto): UiRestore {
        if (file.length.toLong() > BackupFile.MAX_BYTES) {
            throw BackupException(BackupException.Reason.TOO_LARGE, "This file is too large to be a KuberLekh backup.")
        }
        return ui.openBackup(file.toByteArray(), password, Adapter(crypto))
    }

    /** The spreadsheet as UTF-8 bytes. */
    fun csv(ui: UiCore): NSData = ui.csv().encodeToByteArray().toNSData()
}

internal fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

internal fun NSData.toByteArray(): ByteArray {
    val n = length.toInt()
    val out = ByteArray(n)
    if (n > 0) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}

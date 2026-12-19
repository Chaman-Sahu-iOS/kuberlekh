package com.chamansahu.kuberlekh.core.backup

/**
 * Platform crypto the backup file needs. Android: SecureRandom + PBKDF2WithHmacSHA256 + AES/GCM;
 * iOS: SecRandomCopyBytes + CommonCrypto PBKDF2 + CryptoKit AES.GCM.
 */
interface BackupCrypto {
    fun randomBytes(n: Int): ByteArray
    /** PBKDF2-HMAC-SHA256 → 32-byte key. */
    fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): ByteArray
    /** AES-256-GCM; returns ciphertext followed by the 16-byte tag. */
    fun seal(key: ByteArray, iv: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray
    /** Throws if the tag doesn't verify (wrong password or changed file). */
    fun open(key: ByteArray, iv: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray
}

/**
 * The encrypted backup file (".klbackup"). Layout, all big-endian:
 *
 *     "KLBK" | version (1 byte) | PBKDF2 iterations (4) | salt (16) | IV (12) | AES-256-GCM ciphertext + tag
 *
 * The 37-byte header is authenticated as AAD, so changing the iteration count or salt fails to open.
 * The password is never stored anywhere; a forgotten password means the backup can't be opened.
 */
object BackupFile {
    private val MAGIC = byteArrayOf('K'.code.toByte(), 'L'.code.toByte(), 'B'.code.toByte(), 'K'.code.toByte())
    const val FILE_VERSION: Byte = 1
    const val ITERATIONS = 600_000 // OWASP 2023 guidance for PBKDF2-HMAC-SHA256
    private const val MIN_ITERATIONS = 100_000
    private const val MAX_ITERATIONS = 5_000_000 // a crafted file can't make us spin for minutes
    private const val SALT = 16
    private const val IV = 12
    private const val HEADER = 4 + 1 + 4 + SALT + IV
    const val MAX_BYTES = 64L * 1024 * 1024
    const val MIN_PASSWORD = 8

    /** Why [password] is too weak to protect a backup, or null if it's fine. Shown as is. */
    fun passwordProblem(password: String): String? = when {
        password.length < MIN_PASSWORD -> "Use at least $MIN_PASSWORD characters"
        password.isBlank() -> "Use letters or numbers, not only spaces"
        else -> null
    }

    fun seal(json: String, password: CharArray, crypto: BackupCrypto, iterations: Int = ITERATIONS): ByteArray {
        passwordProblem(password.concatToString())?.let { throw BackupException(BackupException.Reason.WEAK_PASSWORD, it) }
        val salt = crypto.randomBytes(SALT)
        val iv = crypto.randomBytes(IV)
        val header = MAGIC + byteArrayOf(FILE_VERSION) + int(iterations) + salt + iv
        val key = crypto.deriveKey(password, salt, iterations)
        try {
            return header + crypto.seal(key, iv, json.encodeToByteArray(), header)
        } finally {
            key.fill(0)
        }
    }

    fun looksLikeBackup(bytes: ByteArray): Boolean = bytes.size > HEADER && bytes.copyOfRange(0, 4).contentEquals(MAGIC)

    fun open(bytes: ByteArray, password: CharArray, crypto: BackupCrypto): String {
        if (bytes.size > MAX_BYTES) throw BackupException(BackupException.Reason.TOO_LARGE, "This file is too large to be a KuberLekh backup.")
        if (!looksLikeBackup(bytes)) throw BackupException(BackupException.Reason.NOT_A_BACKUP, "This isn't a KuberLekh backup (.klbackup) file.")
        if (bytes[4] > FILE_VERSION) throw BackupException(BackupException.Reason.NEWER_VERSION, "This backup is from a newer KuberLekh. Update the app, then restore.")
        val iterations = readInt(bytes, 5)
        if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) throw BackupException(BackupException.Reason.DAMAGED, "This backup file is damaged.")
        val salt = bytes.copyOfRange(9, 9 + SALT)
        val iv = bytes.copyOfRange(9 + SALT, HEADER)
        val header = bytes.copyOfRange(0, HEADER)
        val key = crypto.deriveKey(password, salt, iterations)
        val plain = try {
            crypto.open(key, iv, bytes.copyOfRange(HEADER, bytes.size), header)
        } catch (e: Exception) {
            throw BackupException(BackupException.Reason.WRONG_PASSWORD, "Wrong password, or the file was changed.")
        } finally {
            key.fill(0)
        }
        return plain.decodeToString().also { plain.fill(0) }
    }

    private fun int(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    private fun readInt(b: ByteArray, at: Int) =
        ((b[at].toInt() and 0xff) shl 24) or ((b[at + 1].toInt() and 0xff) shl 16) or ((b[at + 2].toInt() and 0xff) shl 8) or (b[at + 3].toInt() and 0xff)
}

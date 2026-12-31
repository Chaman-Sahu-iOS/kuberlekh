package com.chamansahu.kuberlekh.core.split

import com.chamansahu.kuberlekh.core.backup.BackupCrypto
import com.chamansahu.kuberlekh.core.model.Money
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Phone-to-phone split sync with no internet.
 *
 * Pairing: one phone shows a 20-character code, the friend types it on theirs (on your name). Both
 * derive the same 256-bit key from it; nothing else is exchanged. The phones learn each other's
 * device id from the first file.
 *
 * Sync: "Send update" writes an encrypted `.klsplit` file with your own rows for that friend; you send
 * it any way you like (Quick Share, AirDrop, WhatsApp). The app itself never goes online. Importing
 * adds the friend's rows mirrored (their "you owe me" is your "I owe them"); rows are matched by id,
 * so importing the same file twice changes nothing.
 *
 * File layout, all big-endian:
 *
 *     "KLSP" | version (1) | sender id length (1) | sender id (UTF-8) | IV (12) | AES-256-GCM ciphertext + tag
 *
 * The header is authenticated as AAD, so a changed sender id fails to open.
 */
object SplitSync {
    const val FORMAT = "kuberlekh-split"
    const val VERSION = 1
    const val FILE_EXTENSION = "klsplit"
    const val MAX_BYTES = 5L * 1024 * 1024
    const val MAX_ROWS = 20_000
    /** Two people writing down the same payment within this many days are treated as one (see [twinOf]). */
    const val TWIN_DAYS = 3

    private val MAGIC = "KLSP".encodeToByteArray()
    private const val FILE_VERSION: Byte = 1
    private const val IV = 12
    private const val CODE_LENGTH = 20
    /** Upper case only, so the QR code uses the compact alphanumeric mode. */
    private const val QR_PREFIX = "KUBERLEKH-PAIR:"
    private const val KEY_ROUNDS = 200_000
    private val KEY_SALT = "kuberlekh-split-pair-v1".encodeToByteArray()

    /** Crockford base32: no I, L, O, U, so codes are easy to read out and type. */
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    // ---------------- pairing code ----------------

    /** A new random code, grouped for reading: "K7Q2-M9XA-P3RT-W8LZ-H4DC" (100 bits). */
    fun newCode(crypto: BackupCrypto): String {
        val bytes = crypto.randomBytes(CODE_LENGTH)
        val chars = bytes.map { ALPHABET[(it.toInt() and 0xFF) % 32] } // 256 % 32 == 0: no bias
        return chars.chunked(4).joinToString("-") { it.joinToString("") }
    }

    /** Text in the pairing QR code; [normalizeCode] reads it back (so a scan and typing give the same code). */
    fun qrText(code: String): String = QR_PREFIX + (normalizeCode(code) ?: code)

    /**
     * What the user typed or scanned, cleaned up (QR prefix, spaces, dashes, lower case, O/I/L mistakes),
     * or null if it isn't a code. Any other QR code is refused.
     */
    fun normalizeCode(typed: String): String? {
        val raw = typed.trim()
        val body = if (raw.startsWith(QR_PREFIX, ignoreCase = true)) raw.substring(QR_PREFIX.length) else raw
        if (body.contains(':') || body.contains('/')) return null // a link or another app's QR code
        val clean = body.uppercase().filter { it.isLetterOrDigit() }
            .map { when (it) { 'O' -> '0'; 'I', 'L' -> '1'; else -> it } }
            .joinToString("")
        return clean.takeIf { it.length == CODE_LENGTH && it.all { c -> c in ALPHABET } }
    }

    /** The shared key both phones derive from the same code. Hex, stored in the encrypted database. */
    fun keyFromCode(code: String, crypto: BackupCrypto): String? {
        val clean = normalizeCode(code) ?: return null
        val key = crypto.deriveKey(clean.toCharArray(), KEY_SALT, KEY_ROUNDS)
        return try { hex(key) } finally { key.fill(0) }
    }

    // ---------------- file ----------------

    /** A row as sent to the friend: your view, with a plain label instead of your transaction. */
    data class SentRow(
        val id: String,
        val amount: Money,
        val kind: DueKind,
        val label: String?,
        val atMillis: Long,
        val removedAtMillis: Long?,
    )

    data class Payload(val from: String, val to: String?, val sentAtMillis: Long, val rows: List<SentRow>)

    fun seal(p: Payload, keyHex: String, crypto: BackupCrypto): ByteArray {
        val from = p.from.encodeToByteArray()
        require(from.size in 1..255)
        val iv = crypto.randomBytes(IV)
        val header = MAGIC + byteArrayOf(FILE_VERSION, from.size.toByte()) + from + iv
        val key = unhex(keyHex)
        try {
            return header + crypto.seal(key, iv, encode(p).encodeToByteArray(), header)
        } finally {
            key.fill(0)
        }
    }

    /** The sender's device id from the header, or null if this isn't a split file. */
    fun sender(bytes: ByteArray): String? {
        if (bytes.size < 6 || !bytes.copyOfRange(0, 4).contentEquals(MAGIC) || bytes[4] != FILE_VERSION) return null
        val len = bytes[5].toInt() and 0xFF
        if (len == 0 || bytes.size < 6 + len + IV + 16) return null
        return bytes.copyOfRange(6, 6 + len).decodeToString()
    }

    /** Opens the file with [keyHex]; null if the key doesn't fit (another friend's file, or a changed file). */
    fun open(bytes: ByteArray, keyHex: String, crypto: BackupCrypto): Payload? {
        val from = sender(bytes) ?: return null
        val headerEnd = 6 + from.encodeToByteArray().size + IV
        val header = bytes.copyOfRange(0, headerEnd)
        val iv = bytes.copyOfRange(headerEnd - IV, headerEnd)
        val key = unhex(keyHex)
        val plain = try {
            runCatching { crypto.open(key, iv, bytes.copyOfRange(headerEnd, bytes.size), header) }.getOrNull()
        } finally {
            key.fill(0)
        } ?: return null
        return runCatching { decode(plain.decodeToString()) }.getOrNull()?.takeIf { it.from == from }
    }

    // ---------------- mirroring ----------------

    /** Their row from your side: their "share" (you owe them) is your "they paid for you", and so on. */
    fun mirror(kind: DueKind): DueKind = when (kind) {
        DueKind.SHARE -> DueKind.OWE
        DueKind.OWE -> DueKind.SHARE
        DueKind.SETTLE -> DueKind.SETTLE
    }

    /**
     * Your own row that records the same thing as an incoming one (both of you wrote down the same cash
     * payback, or you added "Rahul paid for me" for the dinner he split): same person, kind and amount,
     * within [TWIN_DAYS]. Each of your rows matches at most one incoming row.
     */
    fun twinOf(incoming: Due, mine: List<Due>, alreadyTwinned: Set<String>): Due? = mine.firstOrNull { d ->
        d.active && d.origin == null && d.id !in alreadyTwinned && d.personId == incoming.personId &&
            d.kind == incoming.kind && d.amount == incoming.amount &&
            kotlin.math.abs(d.atMillis - incoming.atMillis) <= TWIN_DAYS * 86_400_000L
    }

    // ---------------- JSON ----------------

    private fun encode(p: Payload): String = buildJsonObject {
        put("format", FORMAT)
        put("version", VERSION)
        put("from", p.from)
        put("to", p.to)
        put("sentAt", p.sentAtMillis)
        put("rows", buildJsonArray {
            p.rows.forEach { r ->
                add(buildJsonObject {
                    put("id", r.id)
                    put("amount", r.amount.paise)
                    put("kind", r.kind.name)
                    put("label", r.label)
                    put("at", r.atMillis)
                    r.removedAtMillis?.let { put("removedAt", it) }
                })
            }
        })
    }.toString()

    private fun decode(text: String): Payload? {
        val o = Json.parseToJsonElement(text).jsonObject
        if (o.str("format") != FORMAT) return null
        if ((o["version"]?.jsonPrimitive?.longOrNull ?: 0) > VERSION) return null
        val rows = (o["rows"] as? JsonArray).orEmpty().take(MAX_ROWS).mapNotNull { e ->
            val r = e as? JsonObject ?: return@mapNotNull null
            runCatching {
                SentRow(
                    id = r.str("id")!!.take(64),
                    amount = Money(r["amount"]!!.jsonPrimitive.longOrNull!!),
                    kind = DueKind.valueOf(r.str("kind")!!),
                    label = r.str("label")?.take(60),
                    atMillis = r["at"]!!.jsonPrimitive.longOrNull!!,
                    removedAtMillis = r["removedAt"]?.jsonPrimitive?.longOrNull,
                )
            }.getOrNull()
        }
        return Payload(o.str("from") ?: return null, o.str("to"), o["sentAt"]?.jsonPrimitive?.longOrNull ?: 0, rows)
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content

    private fun hex(b: ByteArray): String = b.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
    private fun unhex(s: String): ByteArray = ByteArray(s.length / 2) { i -> s.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}

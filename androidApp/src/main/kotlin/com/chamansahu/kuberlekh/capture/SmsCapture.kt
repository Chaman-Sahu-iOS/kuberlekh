package com.chamansahu.kuberlekh.capture

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony
import com.chamansahu.kuberlekh.EngineHost
import com.chamansahu.kuberlekh.core.IngestResult
import com.chamansahu.kuberlekh.core.model.RawEvent
import com.chamansahu.kuberlekh.core.model.SourceType
import com.chamansahu.kuberlekh.engineHost
import kotlin.concurrent.thread

/**
 * Bank SMS capture (Android).
 *
 * SECURITY / PRIVACY
 * - Only business senders are read: the query asks the system for DLT headers ("AD-HDFCBK") only,
 *   so personal chats (phone-number senders) are never loaded into the app at all.
 * - Message text lives only in memory while it is parsed. The database stores parsed fields;
 *   OTPs, promotions and unparsed messages are dropped (`AlertFilter`, ignore rules).
 * - Nothing is sent anywhere (the app has no INTERNET permission).
 */
object SmsCapture {
    const val IMPORT_DAYS = 180
    private const val PREFS = "kuberlekh_capture"
    private const val KEY_LAST_IMPORTED = "sms_last_imported_at"
    private const val BATCH = 100

    val PERMISSIONS = arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)

    fun allowed(context: Context): Boolean =
        PERMISSIONS.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    data class ImportResult(val read: Int, val saved: Int)

    /**
     * Reads bank SMS from the last [IMPORT_DAYS] days. Safe to run again: messages already saved are
     * recognised by their id and not counted twice (re-reading also fills details older versions
     * didn't keep, like the bank name). Call on a background thread.
     */
    fun importInbox(context: Context, host: EngineHost, onProgress: (Int) -> Unit = {}): ImportResult {
        if (!allowed(context)) return ImportResult(0, 0)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val floor = System.currentTimeMillis() - IMPORT_DAYS * 86_400_000L
        val since = floor

        val events = ArrayList<RawEvent>()
        context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} > ? AND ${Telephony.Sms.ADDRESS} LIKE ?",
            arrayOf(since.toString(), "__-%"), // DLT business headers only
            "${Telephony.Sms.DATE} ASC",
        )?.use { c ->
            val id = c.getColumnIndexOrThrow(Telephony.Sms._ID)
            val address = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val body = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val date = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
            while (c.moveToNext()) {
                val text = c.getString(body) ?: continue
                events += RawEvent("sms-${c.getLong(id)}", SourceType.SMS, c.getString(address) ?: continue, text, c.getLong(date))
            }
        }

        var saved = 0
        events.chunked(BATCH).forEachIndexed { i, chunk ->
            host.write { engine ->
                chunk.forEach { e ->
                    val r = engine.ingest(e)
                    if (r is IngestResult.Created || r is IngestResult.Merged || r is IngestResult.Enriched) saved++
                }
            }
            onProgress(minOf((i + 1) * BATCH, events.size))
        }
        events.maxOfOrNull { it.receivedAtMillis }?.let { prefs.edit().putLong(KEY_LAST_IMPORTED, it).apply() }
        return ImportResult(events.size, saved)
    }

    /** True for DLT business headers like "AD-HDFCBK" or "VM-SBIUPI-S"; false for phone numbers. */
    fun isBusinessSender(address: String?): Boolean =
        address != null && Regex("^[A-Z]{2}-[A-Z0-9]{3,9}(-[A-Z])?$", RegexOption.IGNORE_CASE).matches(address)
}

/** New bank SMS as they arrive. Only the system can send this broadcast (BROADCAST_SMS in the manifest). */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (!SmsCapture.allowed(context)) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        // A long SMS arrives in several parts from the same sender.
        val bySender = parts.filter { SmsCapture.isBusinessSender(it.originatingAddress) }.groupBy { it.originatingAddress!! }
        if (bySender.isEmpty()) return

        val host = context.engineHost
        val receivedAt = System.currentTimeMillis()
        val pending = goAsync()
        thread(name = "sms-ingest") {
            try {
                bySender.forEach { (sender, msgs) ->
                    val text = msgs.joinToString("") { it.messageBody ?: "" }
                    val id = "sms-live-$receivedAt-${sender.hashCode()}"
                    host.write { it.ingest(RawEvent(id, SourceType.SMS, sender, text, receivedAt)) }
                }
            } finally {
                pending.finish()
            }
        }
    }
}

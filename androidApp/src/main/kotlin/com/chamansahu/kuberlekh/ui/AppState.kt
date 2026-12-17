package com.chamansahu.kuberlekh.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.chamansahu.kuberlekh.EngineHost
import com.chamansahu.kuberlekh.capture.NotificationSamples
import com.chamansahu.kuberlekh.capture.PaymentNotificationListener
import com.chamansahu.kuberlekh.capture.SmsCapture
import com.chamansahu.kuberlekh.core.classify.SelfTransferDetector
import com.chamansahu.kuberlekh.core.demo.DemoData
import com.chamansahu.kuberlekh.core.entry.QuickEntry
import com.chamansahu.kuberlekh.core.entry.QuickEntryParser
import com.chamansahu.kuberlekh.core.insights.HomeSummary
import com.chamansahu.kuberlekh.core.insights.Insights
import com.chamansahu.kuberlekh.core.mode.CaptureCapabilities
import com.chamansahu.kuberlekh.core.mode.CaptureMode
import com.chamansahu.kuberlekh.core.mode.CaptureModeResolver
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.Transaction
import kotlin.concurrent.thread

/**
 * Thin UI holder around the shared engine (via [EngineHost]). Screens read [version] so they
 * recompose after any change, including changes made by the SMS receiver in the background.
 */
class AppState(
    private val context: Context,
    private val host: EngineHost,
    private val offsetMinutes: Int,
    /** Debug builds only: shows "Add sample data" in Settings. */
    val canAddSampleData: Boolean = false,
) {
    var version by mutableIntStateOf(0)
        private set

    /** Text for the SMS card in Settings ("Importing… 400", "Imported 1,992 bank alerts"). */
    var smsStatus by mutableStateOf<String?>(null)
        private set

    private val main = Handler(Looper.getMainLooper())
    private val onEngineChanged: () -> Unit = { main.post { version++ } }

    init { host.addListener(onEngineChanged) }

    fun dispose() = host.removeListener(onEngineChanged)

    fun now(): Long = System.currentTimeMillis()

    fun home(): HomeSummary = host.read { Insights.home(it.transactions(), now(), offsetMinutes) }
    fun transactions(): List<Transaction> = host.read { it.transactions() }
    fun toReview(): List<Transaction> = host.read { it.toReview() }

    fun confirm(id: String, categoryId: String? = null) { host.write { it.confirm(id, categoryId) } }
    fun ignore(id: String) { host.write { it.ignore(id) } }
    fun mergeDuplicate(id: String) { host.write { it.mergeDuplicate(id) } }

    /** A spend typed on the keypad or said aloud. The user has already confirmed the fields. */
    fun addSpend(amount: Money, note: String, mode: PaymentMode, categoryId: String?) {
        host.write { it.addManual(amount, note, mode, now(), categoryId) }
    }

    /** Turns spoken or typed text ("200 sabzi cash") into fields for the user to check. */
    fun parseQuickEntry(text: String): QuickEntry = QuickEntryParser.parse(text)

    /** Names on the user's (and family's) bank accounts; payments between them are transfers. */
    fun ownerNames(): List<String> = host.settings.ownerNames()

    /** Saves the names on this device and re-marks matching drafts. Returns how many became transfers. */
    fun saveOwnerNames(names: List<String>): Int {
        val clean = SelfTransferDetector.cleanNames(names)
        host.settings.setOwnerNames(clean)
        return host.write { it.setOwnerNames(clean) }
    }

    fun addSampleData() { host.write { DemoData.seed(it, now(), offsetMinutes) } }

    /** Deletes every transaction on this phone. Settings (your names) are kept. */
    fun deleteAllData() { host.write { it.deleteAllData() } }

    // ---- capture ----

    fun smsAllowed(): Boolean = SmsCapture.allowed(context)

    fun notificationsAllowed(): Boolean = PaymentNotificationListener.enabled(context)

    fun captureMode(): CaptureMode =
        CaptureModeResolver.resolve(CaptureCapabilities(sms = smsAllowed(), notifications = notificationsAllowed(), email = false))

    // Debug-only masked notification samples (for writing templates).
    val canCollectSamples: Boolean get() = NotificationSamples.available(context)
    fun samplesOn(): Boolean = NotificationSamples.isOn(context)
    fun setSamplesOn(on: Boolean) = NotificationSamples.setOn(context, on)
    fun sampleCount(): Int = NotificationSamples.count(context)
    fun clearSamples() = NotificationSamples.clear(context)

    /** Reads bank SMS from the inbox on a background thread (first time: last 6 months). */
    fun importSms() {
        if (!smsAllowed()) return
        smsStatus = "Reading bank SMS…"
        thread(name = "sms-import") {
            val r = runCatching {
                SmsCapture.importInbox(context, host) { n -> main.post { smsStatus = "Reading bank SMS… $n" } }
            }
            main.post {
                smsStatus = r.fold(
                    onSuccess = { if (it.read == 0) "Up to date" else "Read ${it.read} bank messages · ${it.saved} transactions added or updated" },
                    onFailure = { "Couldn't read SMS. Try again." },
                )
            }
        }
    }
}

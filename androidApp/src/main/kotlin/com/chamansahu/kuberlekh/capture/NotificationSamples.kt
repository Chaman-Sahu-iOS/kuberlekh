package com.chamansahu.kuberlekh.capture

import android.content.Context
import android.content.pm.ApplicationInfo
import com.chamansahu.kuberlekh.core.privacy.Masker
import java.io.File

/**
 * DEBUG AND QA BUILDS ONLY, OFF BY DEFAULT: keeps masked copies of allowlisted payment notifications so
 * parser templates can be written for real formats (same workflow as the SMS corpus).
 *
 * - Text is masked (`Masker`: phone numbers, long numbers, emails) before it is written.
 * - Stored in app-private storage, max [MAX_LINES] lines; never uploaded by the app.
 * - A tester sends them with "Share samples" ([shareText]: every digit becomes 9 as well), or on a debug
 *   build: adb exec-out run-as com.chamansahu.kuberlekh.debug cat files/notif-samples.txt
 * - The release build for Play never collects (`R.bool.qa_tools` is false there).
 */
object NotificationSamples {
    private const val FILE = "notif-samples.txt"
    private const val PREFS = "kuberlekh_capture"
    private const val KEY_ON = "notif_samples_on"
    private const val MAX_LINES = 500

    fun available(context: Context) =
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0 ||
            context.resources.getBoolean(com.chamansahu.kuberlekh.R.bool.qa_tools)

    fun isOn(context: Context) =
        available(context) && context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, false)

    fun setOn(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply()
    }

    fun count(context: Context): Int = file(context).takeIf { it.exists() }?.useLines { it.count() } ?: 0

    fun clear(context: Context) { file(context).delete() }

    @Synchronized
    fun record(context: Context, pkg: String, text: String, postedAtMillis: Long) {
        if (!isOn(context)) return
        val f = file(context)
        if (f.exists() && count(context) >= MAX_LINES) return
        // "package | time | masked text": the time lets us match a notification to its bank SMS.
        val line = "$pkg | $postedAtMillis | " + Masker.mask(text).replace('\n', ' ').replace('|', '/')
        f.appendText(line + "\n")
    }

    /** The samples to send to the developer: already masked, and digits turned to 9. */
    fun shareText(context: Context): String =
        file(context).takeIf { it.exists() }?.readLines().orEmpty().joinToString("\n") { line ->
            val parts = line.split(" | ", limit = 3)
            if (parts.size == 3) "${parts[0]} | ${parts[1]} | ${Masker.forSharing(parts[2])}" else Masker.forSharing(line)
        }

    private fun file(context: Context) = File(context.filesDir, FILE)
}

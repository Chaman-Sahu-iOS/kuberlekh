package com.chamansahu.kuberlekh.capture

import android.content.Context
import android.content.pm.ApplicationInfo
import com.chamansahu.kuberlekh.core.privacy.Masker
import java.io.File

/**
 * DEBUG BUILDS ONLY, OFF BY DEFAULT: keeps masked copies of allowlisted payment notifications so
 * parser templates can be written for real formats (same workflow as the SMS corpus).
 *
 * - Text is masked (`Masker`: phone numbers, long numbers, emails) before it is written.
 * - Stored in app-private storage, max [MAX_LINES] lines; never uploaded.
 * - Pull to the Mac with:  adb exec-out run-as com.chamansahu.kuberlekh cat files/notif-samples.txt
 *   (works only for debug builds), then delete it from Settings.
 */
object NotificationSamples {
    private const val FILE = "notif-samples.txt"
    private const val PREFS = "kuberlekh_capture"
    private const val KEY_ON = "notif_samples_on"
    private const val MAX_LINES = 500

    fun available(context: Context) = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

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

    private fun file(context: Context) = File(context.filesDir, FILE)
}

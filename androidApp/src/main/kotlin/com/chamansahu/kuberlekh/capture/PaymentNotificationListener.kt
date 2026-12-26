package com.chamansahu.kuberlekh.capture

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.chamansahu.kuberlekh.core.model.RawEvent
import com.chamansahu.kuberlekh.core.model.SourceType
import com.chamansahu.kuberlekh.core.parse.AlertFilter
import com.chamansahu.kuberlekh.core.parse.BankEmail
import com.chamansahu.kuberlekh.engineHost
import kotlin.concurrent.thread

/**
 * Payment notifications from UPI and shopping apps (Google Pay, PhonePe, Paytm, Swiggy, Zepto...).
 * They name the person or restaurant the bank SMS often doesn't, and they are the only signal
 * when SMS access is off. The engine merges them with the matching bank SMS (one spend, not two).
 *
 * SECURITY / PRIVACY
 * - The package is checked against a fixed allowlist BEFORE the notification's text is read;
 *   chats, email and every other app are ignored without looking at their content.
 * - Text lives only in memory while parsed; only parsed fields are stored. No INTERNET permission.
 * - The user turns this on in Android's own "Notification access" screen and can turn it off there.
 */
class PaymentNotificationListener : NotificationListenerService() {
    private val recent = ArrayDeque<String>() // same notification re-posted (progress updates)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        if (pkg in BankEmail.APPS) { onMail(sbn); return }
        if (pkg !in AlertFilter.DEFAULT_NOTIFICATION_PACKAGES) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val extras = n.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        val text = listOf(title, body).filter { it.isNotBlank() }.joinToString(" · ")
        if (text.isBlank()) return

        val dedupeKey = "${sbn.key}|${text.hashCode()}"
        synchronized(recent) {
            if (dedupeKey in recent) return
            recent.addLast(dedupeKey)
            while (recent.size > 50) recent.removeFirst()
        }

        val context = applicationContext
        val event = RawEvent("ntf-${sbn.postTime}-${sbn.key.hashCode()}", SourceType.NOTIFICATION, pkg, text, sbn.postTime)
        thread(name = "ntf-ingest") {
            NotificationSamples.record(context, pkg, text, sbn.postTime)
            context.engineHost.write { it.ingest(event) }
        }
    }

    /**
     * A mail app's notification. Only its sender name is read first; unless that is a bank (and the
     * user turned bank email alerts on), the notification is left alone without reading anything else.
     */
    private fun onMail(sbn: StatusBarNotification) {
        val context = applicationContext
        if (!BankEmailAlerts.isOn(context)) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = n.extras ?: return
        val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val domain = BankEmail.senderDomain(sender) ?: return
        // A bank's mail: subject and preview (Gmail puts both in the big text).
        val body = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (body.isBlank()) return
        val dedupeKey = "${sbn.key}|${body.hashCode()}"
        synchronized(recent) {
            if (dedupeKey in recent) return
            recent.addLast(dedupeKey)
            while (recent.size > 50) recent.removeFirst()
        }
        val event = RawEvent("eml-${sbn.postTime}-${body.hashCode()}", SourceType.EMAIL, BankEmail.eventSender(domain), body, sbn.postTime)
        thread(name = "eml-ingest") {
            NotificationSamples.record(context, "email:$domain", body, sbn.postTime)
            context.engineHost.write { it.ingest(event) }
        }
    }

    companion object {
        /** Whether the user has granted notification access to this app (Android's own setting). */
        fun enabled(context: Context): Boolean {
            val me = ComponentName(context, PaymentNotificationListener::class.java)
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            return flat.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}

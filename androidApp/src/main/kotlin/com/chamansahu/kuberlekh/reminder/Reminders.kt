package com.chamansahu.kuberlekh.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.chamansahu.kuberlekh.MainActivity
import com.chamansahu.kuberlekh.R
import com.chamansahu.kuberlekh.engineHost
import java.util.Calendar

/**
 * Daily reminder ("Any cash spends today?") and the last-backup date.
 *
 * SECURITY / PRIVACY: the notification never shows amounts, names or categories (lock screen safe),
 * uses an inexact alarm (no exact-alarm permission), runs entirely on the phone, and is off until
 * the user turns it on. Settings here are not sensitive, so plain app-private preferences are used.
 */
object Reminders {
    private const val PREFS = "reminders"
    private const val KEY_ON = "daily_on"
    private const val KEY_HOUR = "daily_hour"
    private const val KEY_MINUTE = "daily_minute"
    private const val KEY_LAST_BACKUP = "last_backup_at"
    private const val KEY_LAST_BACKUP_NUDGE = "last_backup_nudge_at"
    const val CHANNEL = "daily_reminder"
    private const val NOTIFICATION_ID = 41
    const val EXTRA_OPEN = "open"
    const val OPEN_ADD = "add"

    /** No backup for this long → gentle nudge (Home card, and at most weekly in the reminder). */
    const val BACKUP_DUE_DAYS = 30
    private const val DAY = 86_400_000L

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isOn(c: Context) = prefs(c).getBoolean(KEY_ON, false)
    fun hour(c: Context) = prefs(c).getInt(KEY_HOUR, 21)
    fun minute(c: Context) = prefs(c).getInt(KEY_MINUTE, 0)

    /** "No thanks" on Home's reminder suggestion. */
    fun suggestionDismissed(c: Context) = prefs(c).getBoolean("suggest_dismissed", false)
    fun dismissSuggestion(c: Context) { prefs(c).edit().putBoolean("suggest_dismissed", true).apply() }

    fun lastBackupAt(c: Context): Long? = prefs(c).getLong(KEY_LAST_BACKUP, 0L).takeIf { it > 0 }
    fun markBackedUp(c: Context, at: Long = System.currentTimeMillis()) { prefs(c).edit().putLong(KEY_LAST_BACKUP, at).apply() }
    fun backupDue(c: Context, now: Long = System.currentTimeMillis()): Boolean =
        lastBackupAt(c)?.let { now - it > BACKUP_DUE_DAYS * DAY } ?: true

    /** Android 13+ needs the user's OK to show notifications. */
    fun canNotify(c: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun set(c: Context, on: Boolean, hour: Int = hour(c), minute: Int = minute(c)) {
        prefs(c).edit().putBoolean(KEY_ON, on).putInt(KEY_HOUR, hour).putInt(KEY_MINUTE, minute).apply()
        if (on) schedule(c) else cancel(c)
    }

    /** (Re)schedules the daily alarm at the chosen time; called on change, at boot and after updates. */
    fun schedule(c: Context) {
        if (!isOn(c)) return
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour(c)); set(Calendar.MINUTE, minute(c)); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, next, AlarmManager.INTERVAL_DAY, alarmIntent(c))
    }

    fun cancel(c: Context) {
        c.getSystemService(AlarmManager::class.java)?.cancel(alarmIntent(c))
    }

    private fun alarmIntent(c: Context): PendingIntent = PendingIntent.getBroadcast(
        c, 0, Intent(c, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** The notification itself: generic words only, tap opens the Add screen. */
    fun show(c: Context) {
        if (!isOn(c) || !canNotify(c)) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Daily reminder", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "A short daily nudge to add cash spends and check To review"
        })
        val toReview = runCatching { c.engineHost.read { it.recentToReview(System.currentTimeMillis()).size } }.getOrDefault(0)
        val now = System.currentTimeMillis()
        val nudgeBackup = backupDue(c, now) && now - prefs(c).getLong(KEY_LAST_BACKUP_NUDGE, 0L) > 7 * DAY
        if (nudgeBackup) prefs(c).edit().putLong(KEY_LAST_BACKUP_NUDGE, now).apply()
        val text = buildList {
            add("Any cash spends today? Tap to add.")
            if (toReview > 0) add("$toReview waiting in To review.")
            if (nudgeBackup) add("Time for a backup (Settings → Backup).")
        }.joinToString(" ")
        val open = PendingIntent.getActivity(
            c, 1, Intent(c, MainActivity::class.java).putExtra(EXTRA_OPEN, OPEN_ADD).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_activity)
            .setContentTitle("KuberLekh")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_activity).setContentTitle("KuberLekh").setContentText("Daily reminder").build())
            .build()
        nm.notify(NOTIFICATION_ID, n)
    }
}

/** Fired by the daily alarm. Only this app can send it (not exported). */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread { try { Reminders.show(context) } finally { pending.finish() } }.start()
    }
}

/** Alarms are cleared on reboot and app update; put the daily one back if the user turned it on. */
class ReminderRescheduler : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) Reminders.schedule(context)
    }
}

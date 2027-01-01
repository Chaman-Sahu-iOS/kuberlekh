package com.chamansahu.kuberlekh.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.chamansahu.kuberlekh.EngineHost
import com.chamansahu.kuberlekh.core.backup.BackupFile
import com.chamansahu.kuberlekh.core.backup.BackupJson

/**
 * Automatic daily backup to a folder the user picked once (Google Drive, Downloads, a USB drive…),
 * locked with the user's backup password. Two files take turns (…-auto-1 and …-auto-2), so the older
 * one is replaced and a good copy always remains.
 *
 * SAFETY: it never replaces a backup with a much smaller one. If the phone suddenly has far fewer
 * entries than the last backup (data lost, or a bug), it stops and says so, so the backup that
 * could bring everything back isn't overwritten.
 */
object AutoBackup {
    /** A few hours' slack, so "daily" still runs if you open the app a bit earlier than yesterday. */
    private const val SLACK_MILLIS = 4 * 3_600_000L
    private val NAMES = listOf("KuberLekh-auto-1.klbackup", "KuberLekh-auto-2.klbackup")

    fun isOn(host: EngineHost): Boolean = host.settings.autoBackupFolder() != null && host.settings.autoBackupPassword() != null

    /** Every 1, 3 or 7 days (Settings), whenever the app is opened after that. */
    fun due(host: EngineHost, now: Long): Boolean =
        isOn(host) && now - host.settings.autoBackupLastAt() >= host.settings.autoBackupEveryDays() * 86_400_000L - SLACK_MILLIS

    /**
     * Writes the backup now. [force] skips the "far fewer entries" check (the user asked for it).
     * Returns a message for the user, or null when it went fine.
     */
    fun run(context: Context, host: EngineHost, now: Long, force: Boolean): String? {
        val settings = host.settings
        val folder = settings.autoBackupFolder() ?: return "Automatic backup is off."
        val password = settings.autoBackupPassword() ?: return "Automatic backup needs its password again. Turn it off and on in Settings."
        try {
            if (settings.openFailureAt() > 0 && !force) {
                return ("Automatic backup paused: your saved spends couldn't be opened. It won't overwrite your last backup.")
            }
            val (json, count) = host.read { e -> BackupJson.encode(e.backupData(settings.ownerNames(), now)) to e.transactions().size }
            if (count == 0 && !force) return null // nothing to protect yet; never replace a backup with an empty one
            val last = settings.autoBackupLastCount()
            if (!force && last >= 20 && count < last / 2) {
                return ("Automatic backup paused: this phone has $count entries but the last backup had $last. " +
                    "It won't replace that backup. If the drop is expected, tap Back up now.")
            }
            val bytes = BackupFile.seal(json, password, AndroidBackupCrypto)
            write(context, Uri.parse(folder), bytes)
            settings.markAutoBackup(now, count)
            com.chamansahu.kuberlekh.reminder.Reminders.markBackedUp(context, now)
            return null
        } catch (e: SecurityException) {
            return ("Automatic backup can't reach its folder any more. Turn it off and on in Settings to pick the folder again.")
        } catch (e: Exception) {
            return ("Automatic backup didn't finish (${e.javaClass.simpleName}). It will try again next time.")
        } finally {
            password.fill(' ')
        }
    }

    /** Replaces the older of the two backup files in the folder (or creates it). */
    private fun write(context: Context, tree: Uri, bytes: ByteArray) {
        val resolver = context.contentResolver
        val treeId = DocumentsContract.getTreeDocumentId(tree)
        val dir = DocumentsContract.buildDocumentUriUsingTree(tree, treeId)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId)
        val existing = HashMap<String, Pair<Uri, Long>>()
        resolver.query(
            children,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_LAST_MODIFIED),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1) ?: continue
                if (name in NAMES) existing[name] = DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)) to c.getLong(2)
            }
        }
        val target = NAMES.firstOrNull { it !in existing } ?: NAMES.minBy { existing.getValue(it).second }
        val uri = existing[target]?.first
            ?: DocumentsContract.createDocument(resolver, dir, "application/octet-stream", target)
            ?: error("couldn't create the backup file")
        (resolver.openOutputStream(uri, "wt") ?: error("no stream")).use { it.write(bytes) }
    }
}

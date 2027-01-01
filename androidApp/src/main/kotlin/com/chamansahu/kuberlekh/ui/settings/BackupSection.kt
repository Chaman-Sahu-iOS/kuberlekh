package com.chamansahu.kuberlekh.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.chamansahu.kuberlekh.core.backup.BackupFile
import com.chamansahu.kuberlekh.ui.AppState
import com.chamansahu.kuberlekh.ui.SectionCard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Settings → Backup & export. Files go wherever the user picks (Drive, Downloads, USB) through
 * Android's file picker, so the app needs no storage permission and no internet.
 */
@Composable
fun BackupSection(state: AppState) {
    val busy = state.backupBusy
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }

    var csvWarning by remember { mutableStateOf(false) }
    var askBackupPassword by remember { mutableStateOf(false) }
    var backupPassword by remember { mutableStateOf<CharArray?>(null) }
    var restoreUri by remember { mutableStateOf<Uri?>(null) }

    val csvFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) state.exportCsv(uri)
    }
    val backupFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val pw = backupPassword
        backupPassword = null
        if (uri != null && pw != null) state.saveBackup(uri, pw) else pw?.fill(' ')
    }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        restoreUri = uri
    }
    // Automatic backup: password first, then the folder.
    var askAutoPassword by remember { mutableStateOf(false) }
    var autoPassword by remember { mutableStateOf<CharArray?>(null) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val pw = autoPassword
        autoPassword = null
        if (uri != null && pw != null) state.setUpAutoBackup(uri, pw) else pw?.fill(' ')
    }
    val autoOn = remember(state.version) { state.autoBackupOn() }
    val autoLast = remember(state.version) { state.autoBackupLastAt() }
    val autoProblem = remember(state.version) { state.autoBackupProblem() }

    SectionCard {
        Text("Backup & export", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(
            "Your data lives only on this phone. Save a backup to Google Drive, your files or a computer so you " +
                "don't lose it, and to move to a new phone. Backups are locked with a password you choose.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { askBackupPassword = true }, enabled = busy == null, modifier = Modifier.fillMaxWidth()) {
                Text("Save backup")
            }
            OutlinedButton(onClick = { openBackup.launch(arrayOf("*/*")) }, enabled = busy == null, modifier = Modifier.fillMaxWidth()) {
                Text("Restore from backup")
            }
            OutlinedButton(onClick = { csvWarning = true }, enabled = busy == null, modifier = Modifier.fillMaxWidth()) {
                Text("Export spreadsheet (CSV)")
            }
        }
        // Daily automatic backup to a folder: the safety net for a lost phone, an uninstall or a bug.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Automatic backup", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    if (autoOn) "On · " + (if (autoLast > 0) "last ${com.chamansahu.kuberlekh.ui.dayOf(autoLast)}" else "first backup running")
                    else "Recommended. Saves a locked backup to a folder you pick (Google Drive, Downloads…) when you open the app: daily, every 3 days or weekly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = autoOn, onCheckedChange = { on -> if (on) askAutoPassword = true else state.turnOffAutoBackup() }, enabled = busy == null)
        }
        autoProblem?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error) }
        if (autoOn) {
            val every = remember(state.version) { state.autoBackupEveryDays() }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(1 to "Daily", 3 to "Every 3 days", 7 to "Weekly").forEach { (d, label) ->
                    androidx.compose.material3.FilterChip(selected = every == d, onClick = { state.setAutoBackupEveryDays(d) }, label = { Text(label) })
                }
            }
            TextButton(onClick = { state.backupNow(force = true) }, enabled = busy == null) { Text("Back up now") }
        }
        val last = remember(state.version, busy) { state.lastBackupAt() }
        Text(
            if (last == null) "Last backup: never" else "Last backup: ${com.chamansahu.kuberlekh.ui.dayOf(last)}",
            style = MaterialTheme.typography.labelMedium,
            color = if (state.backupDue()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        busy?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
    }

    if (csvWarning) {
        AlertDialog(
            onDismissRequest = { csvWarning = false },
            title = { Text("Export spreadsheet?") },
            text = {
                Text(
                    "The spreadsheet is not locked: anyone who gets the file can read your payments. " +
                        "For moving phones, use Save backup instead."
                )
            },
            confirmButton = {
                TextButton(onClick = { csvWarning = false; csvFile.launch("KuberLekh-spends-$today.csv") }) { Text("Export") }
            },
            dismissButton = { TextButton(onClick = { csvWarning = false }) { Text("Cancel") } },
        )
    }

    if (askBackupPassword) {
        BackupPasswordDialog(
            confirmTwice = true,
            title = "Password for this backup",
            explain = "You'll need it to restore. It isn't saved anywhere, so if you forget it the backup can't be opened.",
            action = "Choose where to save",
            onDismiss = { askBackupPassword = false },
            onPassword = { pw ->
                askBackupPassword = false
                backupPassword = pw
                backupFile.launch("KuberLekh-$today.klbackup")
            },
        )
    }

    if (askAutoPassword) {
        BackupPasswordDialog(
            confirmTwice = true,
            title = "Password for automatic backups",
            explain = "You'll need it to restore on a new phone. It's kept on this phone, locked by its secure hardware, " +
                "so backups can run by themselves. Next, pick the folder (a Google Drive folder keeps a copy off the phone).",
            action = "Choose folder",
            onDismiss = { askAutoPassword = false },
            onPassword = { pw ->
                askAutoPassword = false
                autoPassword = pw
                pickFolder.launch(null)
            },
        )
    }

    restoreUri?.let { uri ->
        BackupPasswordDialog(
            confirmTwice = false,
            title = "Restore backup?",
            explain = "Everything on this phone (transactions, learned payees, your categories and names) will be " +
                "replaced by the backup. This can't be undone.",
            action = "Restore",
            destructive = true,
            onDismiss = { restoreUri = null },
            onPassword = { pw ->
                restoreUri = null
                state.restoreBackup(uri, pw)
            },
        )
    }
}

@Composable
private fun BackupPasswordDialog(
    confirmTwice: Boolean,
    title: String,
    explain: String,
    action: String,
    destructive: Boolean = false,
    onDismiss: () -> Unit,
    onPassword: (CharArray) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var touched by remember { mutableStateOf(false) }
    val problem = if (confirmTwice) BackupFile.passwordProblem(password) else null
    val mismatch = confirmTwice && again.isNotEmpty() && again != password
    val ok = password.isNotEmpty() && problem == null && (!confirmTwice || again == password)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(explain, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it.take(128); touched = true },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Backup password") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    isError = touched && problem != null,
                    supportingText = { if (touched && problem != null) Text(problem) },
                )
                if (confirmTwice) {
                    OutlinedTextField(
                        value = again,
                        onValueChange = { again = it.take(128) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Type it again") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        isError = mismatch,
                        supportingText = { if (mismatch) Text("Passwords don't match") },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = ok, onClick = { onPassword(password.toCharArray()); password = ""; again = "" }) {
                Text(action, color = if (destructive && ok) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

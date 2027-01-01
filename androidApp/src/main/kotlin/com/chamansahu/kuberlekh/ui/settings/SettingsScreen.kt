package com.chamansahu.kuberlekh.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material3.Switch
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.chamansahu.kuberlekh.capture.SmsCapture
import com.chamansahu.kuberlekh.security.AppLock
import androidx.fragment.app.FragmentActivity
import com.chamansahu.kuberlekh.core.mode.CaptureMode
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.chamansahu.kuberlekh.ui.AppState
import com.chamansahu.kuberlekh.ui.theme.AppColors
import com.chamansahu.kuberlekh.ui.category.NewCategoryChip
import com.chamansahu.kuberlekh.ui.Dot
import com.chamansahu.kuberlekh.core.categorize.CategoryCatalog
import androidx.compose.foundation.layout.padding
import com.chamansahu.kuberlekh.ui.SectionCard

@Composable
fun SettingsScreen(state: AppState, contentPadding: PaddingValues, onBack: () -> Unit, onOpenAnalytics: () -> Unit = {}) {
    BackHandler(onBack = onBack)
    var names by remember { mutableStateOf(state.ownerNames()) }
    var input by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var lockOn by remember { mutableStateOf(AppLock.isOn(state.appContext)) }
    var lockMessage by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    var smsAllowed by remember { mutableStateOf(state.smsAllowed()) }
    var smsDenied by remember { mutableStateOf(false) }
    var notifAllowed by remember { mutableStateOf(state.notificationsAllowed()) }
    var samplesOn by remember { mutableStateOf(state.samplesOn()) }
    var sampleCount by remember { mutableStateOf(state.sampleCount()) }

    // Access is granted in Android's own screens: re-check whenever the user comes back.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                smsAllowed = state.smsAllowed()
                notifAllowed = state.notificationsAllowed()
                sampleCount = state.sampleCount()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val smsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        smsAllowed = state.smsAllowed()
        smsDenied = !smsAllowed
        if (smsAllowed) state.importSms()
    }
    var dataMessage by remember { mutableStateOf<String?>(null) }
    var deleteCategory by remember { mutableStateOf<Pair<String, String>?>(null) }

    deleteCategory?.let { (id, label) ->
        val used = remember(id) { state.countInCategory(id) }
        AlertDialog(
            onDismissRequest = { deleteCategory = null },
            title = { Text("Delete “$label”?") },
            text = {
                Text(
                    if (used == 0) "No spends use it." else
                        "$used spends use it. They'll become Uncategorised and payees will no longer be filed under it."
                )
            },
            confirmButton = {
                TextButton(onClick = { state.deleteCategory(id); deleteCategory = null }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleteCategory = null }) { Text("Cancel") } },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete all data?") },
            text = { Text("Every transaction, learned payee and your own categories on this phone will be deleted. This can't be undone. Your names in Settings are kept.") },
            confirmButton = {
                TextButton(onClick = {
                    state.deleteAllData()
                    confirmDelete = false
                    dataMessage = "All transactions deleted"
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }

    fun save(newNames: List<String>) {
        val changed = state.saveOwnerNames(newNames)
        names = state.ownerNames()
        message = when (changed) {
            0 -> "Saved"
            1 -> "Saved · 1 payment is now a transfer"
            else -> "Saved · $changed payments are now transfers"
        }
    }

    fun add() {
        if (input.isBlank()) return
        save(names + input)
        input = ""
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = contentPadding.calculateTopPadding() + 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("← Back") }
                Text("Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
        }
        // QA build only (testers): ask for notification samples and make sharing them one tap.
        if (state.isQaBuild) item {
            SectionCard(container = MaterialTheme.colorScheme.secondaryContainer) {
                Text("Thanks for testing KuberLekh", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Help the app read more payment apps: 1. Allow notification access. 2. Turn on Collect samples. " +
                        "3. After a few days of normal payments, tap Share samples. Numbers, phones and emails are hidden " +
                        "before anything is saved, and you pick the app to send with.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (!notifAllowed) {
                    OutlinedButton(onClick = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }) { Text("Allow notification access") }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Collect samples · $sampleCount saved", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = samplesOn, onCheckedChange = { samplesOn = it; state.setSamplesOn(it) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (sampleCount > 0) Button(onClick = { state.samplesIntent()?.let(context::startActivity) }) { Text("Share samples") }
                    OutlinedButton(onClick = { context.startActivity(state.reportIntent()) }) { Text("Send report") }
                }
            }
        }
        item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("App lock", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "Ask for fingerprint, face or your phone's PIN when KuberLekh opens, and after 30 seconds away.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = lockOn, onCheckedChange = { want ->
                        val activity = context as? FragmentActivity ?: return@Switch
                        val reason = AppLock.unavailableReason(context)
                        if (want && reason != null) { lockMessage = reason; return@Switch }
                        // Prove it's you before turning the lock on or off.
                        AppLock.prompt(activity, if (want) "Turn on app lock" else "Turn off app lock",
                            onSuccess = {
                                AppLock.setOn(context, want); AppLock.unlocked(); lockOn = want; lockMessage = null
                                state.log(com.chamansahu.kuberlekh.core.log.Feature.SETTINGS, if (want) "lock_on" else "lock_off")
                            },
                            onFail = { lockMessage = it },
                        )
                    })
                }
                lockMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        }
        item {
            SectionCard {
                Text("Bank SMS", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (!smsAllowed) {
                    Text(
                        "Let KuberLekh read bank and card alerts to log spends automatically. Only business " +
                            "senders (like AD-HDFCBK) are read, never personal chats or OTPs. Messages are " +
                            "read on this phone and never leave it; only the amount, merchant and date are saved.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = { smsPermission.launch(SmsCapture.PERMISSIONS) }) { Text("Allow SMS access") }
                    if (smsDenied) {
                        Text(
                            "Permission was not given. You can turn it on in the app's settings (Permissions → SMS).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        TextButton(onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }) { Text("Open app settings") }
                    }
                } else {
                    Text(
                        "On · new bank alerts are logged as they arrive",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    OutlinedButton(onClick = { state.importSms() }) {
                        Text("Import last ${SmsCapture.IMPORT_DAYS / 30} months")
                    }
                    Text(
                        "Safe to run again: messages already saved are not counted twice. To turn SMS off, remove the permission in the app's settings.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                state.smsStatus?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
            }
        }
        item {
            SectionCard {
                Text("Payment app notifications", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (!notifAllowed) {
                    Text(
                        "Optional. Adds the sender's name when someone sends you money through PhonePe, Google Pay or " +
                            "similar apps. These apps don't notify for payments you make, so spends come from bank SMS. " +
                            "Only payment and shopping apps are read; chats and other apps are ignored. Nothing leaves the phone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }) { Text("Allow notification access") }
                    Text(
                        "In the list, turn on KuberLekh. If Android says \"Restricted setting\", open the app's settings " +
                            "(button below) → ⋮ menu → Allow restricted settings, then try again.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }) { Text("Open app settings") }
                } else {
                    Text(
                        "On · money-received notifications are matched with your bank alerts",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    // Bank alert emails: banks still email small payments that no longer get an SMS.
                    var emailOn by remember { mutableStateOf(state.bankEmailOn()) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Bank email alerts", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Reads transaction alerts from your bank in Gmail or Outlook notifications, for payments with no SMS. " +
                                    "Only mail from your bank's name is read; all other mail is ignored. Off by default.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = emailOn, onCheckedChange = { emailOn = it; state.setBankEmail(it) })
                    }
                }
                Text(
                    "Mode: " + when (state.captureMode()) {
                        CaptureMode.FULL_AUTO -> "Full auto (SMS + notifications)"
                        CaptureMode.SMS_ONLY -> "SMS only"
                        CaptureMode.NOTIFICATIONS_ONLY -> "Notifications only"
                        CaptureMode.NOTIFICATIONS_AND_EMAIL -> "Notifications + email"
                        CaptureMode.EMAIL_ONLY -> "Email only"
                        CaptureMode.MANUAL -> "Manual (add spends with +)"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.canCollectSamples && notifAllowed) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Collect notification samples (testers)", style = MaterialTheme.typography.bodyMedium)
                            Text("$sampleCount saved on this phone · helps the app read more payment apps. Numbers, phones and emails are hidden; payee names may stay.",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = samplesOn, onCheckedChange = { samplesOn = it; state.setSamplesOn(it) })
                    }
                    if (sampleCount > 0) {
                        val context = androidx.compose.ui.platform.LocalContext.current
                        Row {
                            TextButton(onClick = { state.samplesIntent()?.let(context::startActivity) }) { Text("Share samples") }
                            TextButton(onClick = { state.clearSamples(); sampleCount = 0 }) { Text("Delete samples") }
                        }
                    }
                }
            }
        }
        item {
            SectionCard {
                Text("Names on your bank accounts", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Money sent to or received from these names is a transfer between your own accounts, " +
                        "so it doesn't count as spending or income. Add your name as banks print it " +
                        "(for example on UPI and IMPS alerts), and family members whose accounts you track.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (names.isEmpty()) {
                    Text("No names yet", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                names.forEach { n ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(n, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        TextButton(onClick = { save(names - n) }) { Text("Remove") }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it.take(60) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text("e.g. Ravi Kumar") },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { add() }),
                    )
                    Button(onClick = { add() }, enabled = input.isNotBlank()) { Text("Add") }
                }
                message?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                Text(
                    "Stored only on this phone, encrypted. Never uploaded.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            SectionCard {
                Text("Your categories", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                val custom = remember(state.version) { state.customCategories() }
                if (custom.isEmpty()) {
                    Text(
                        "Make your own with “+ New category” when you pick a category, or here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                var recolor by remember { mutableStateOf<com.chamansahu.kuberlekh.core.categorize.CategoryInfo?>(null) }
                recolor?.let { c -> com.chamansahu.kuberlekh.ui.category.CategoryColorDialog(state, c) { recolor = null } }
                custom.forEach { c ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Dot(AppColors.category(c))
                        Column(Modifier.weight(1f).padding(start = 8.dp)) {
                            Text(c.short, style = MaterialTheme.typography.bodyMedium)
                            Text(CategoryCatalog.groupNames[c.group] ?: "Other", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { recolor = c }) { Text("Colour") }
                        TextButton(onClick = { deleteCategory = c.id to c.short }) {
                            Text("Delete", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                NewCategoryChip(state) { }
            }
        }
        item { ReminderSection(state) }
        item {
            SectionCard {
                Text("App tour", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("See the guided tour on Home and the tip on each screen again.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = { state.replayTour(); onBack() }) { Text("Show the app tour again") }
            }
        }
        item { StatementSection(state) }
        item {
            SectionCard {
                Text("Analytics & logs", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    "What the app did, on this phone only: feature use, how well bank messages are read, and errors. " +
                        "No amounts, names or message text.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val context = androidx.compose.ui.platform.LocalContext.current
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenAnalytics) { Text("Open analytics & logs") }
                    OutlinedButton(onClick = { context.startActivity(state.reportIntent()) }) { Text("Send report") }
                }
                Text(
                    "Something wrong or missing? Send report attaches the log (kept 3 months, no personal data) to an email to the developer. You choose the app and can read it first.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item { BackupSection(state) }
        item {
            SectionCard {
                Text("Your data", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Transactions are kept only on this phone, in a database encrypted with a key from the Android Keystore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.canAddSampleData) {
                    OutlinedButton(onClick = { state.addSampleData(); dataMessage = "Sample data added" }) {
                        Text("Add sample data (testing)")
                    }
                }
                OutlinedButton(onClick = { confirmDelete = true }) {
                    Text("Delete all data", color = MaterialTheme.colorScheme.error)
                }
                dataMessage?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
            }
        }
        item {
            SectionCard {
                Text("Voice entry", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    "🎤 on the Add screen uses your phone's own speech service. KuberLekh needs no microphone " +
                        "permission, never records audio and only receives the text, which you check before saving.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

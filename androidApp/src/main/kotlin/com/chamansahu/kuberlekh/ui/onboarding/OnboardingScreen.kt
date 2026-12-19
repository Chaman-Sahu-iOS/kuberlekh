package com.chamansahu.kuberlekh.ui.onboarding

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.chamansahu.kuberlekh.capture.SmsCapture
import com.chamansahu.kuberlekh.core.mode.CaptureMode
import com.chamansahu.kuberlekh.security.AppLock
import com.chamansahu.kuberlekh.ui.AppState

/** First-run flag. Setup can always be done later from Settings (Me). */
object Onboarding {
    private const val PREFS = "kuberlekh_onboarding"
    private const val KEY_DONE = "done_v1"
    fun isDone(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_DONE, false)
    fun setDone(context: Context) { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_DONE, true).apply() }
}

private const val STEPS = 5

/**
 * Blueprint S2: short first-run setup. Every step can be skipped; the app adapts to whatever
 * access is given (full auto, SMS only, notifications only, or manual).
 */
@Composable
fun OnboardingScreen(state: AppState, onFinish: () -> Unit) {
    val context = LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    var smsAllowed by remember { mutableStateOf(state.smsAllowed()) }
    var notifAllowed by remember { mutableStateOf(state.notificationsAllowed()) }
    var names by rememberSaveable { mutableStateOf(state.ownerNames().joinToString(", ")) }
    var lockOn by remember { mutableStateOf(AppLock.isOn(context)) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmSkip by remember { mutableStateOf(false) }

    // Without SMS access, spends aren't logged automatically (payment apps don't notify for money you pay): say so plainly.
    fun skipSetup() {
        if (state.smsAllowed()) onFinish() else confirmSkip = true
    }
    if (confirmSkip) {
        AlertDialog(
            onDismissRequest = { confirmSkip = false },
            title = { Text("Spends won't be tracked automatically") },
            text = {
                Text(
                    "Without access to bank SMS, KuberLekh can't log your spends on its own (payment apps only " +
                        "notify for money you receive). " +
                        "You'll need to add every spend yourself with + (keypad or voice).\n\n" +
                        "You can turn on automatic tracking any time from Me.",
                )
            },
            confirmButton = { TextButton(onClick = { confirmSkip = false; step = 1 }) { Text("Set up now") } },
            dismissButton = { TextButton(onClick = { confirmSkip = false; onFinish() }) { Text("Skip, I'll add manually") } },
        )
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) { smsAllowed = state.smsAllowed(); notifAllowed = state.notificationsAllowed() }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val smsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        smsAllowed = state.smsAllowed()
        if (smsAllowed) { state.importSms(); step++ } else message = "No problem. You can allow it later in Me → Bank SMS."
    }
    fun next() { message = null; step++ }
    BackHandler(enabled = step > 0) { message = null; step-- }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
            // Progress dots + skip
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(STEPS + 1) { i ->
                        Box(Modifier.size(8.dp).background(
                            if (i <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape))
                    }
                }
                if (step < STEPS) TextButton(onClick = { skipSetup() }) { Text("Skip setup") }
            }
            Spacer(Modifier.height(24.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (step) {
                    0 -> {
                        Text("KuberLekh", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.ExtraBold)
                        Text("Apna hisaab, apne paas.", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary)
                        Body("Your spends from bank SMS, UPI apps and cash, logged for you. You only confirm.")
                        Point("🔒", "Everything stays on this phone, in an encrypted database. The app has no internet access.")
                        Point("✋", "You choose what it can read. Every step here can be skipped.")
                        Point("⚡", "About a minute to set up.")
                    }
                    1 -> {
                        Title("Read bank SMS?")
                        Body("The easiest way: card and UPI alerts from your bank become spends automatically.")
                        Point("✅", "Only business senders like AD-HDFCBK. Personal chats and OTPs are never read.")
                        Point("📱", "Messages are read on this phone; only amount, payee and date are saved.")
                        Point("🕑", "We'll also read the last 6 months so your history is ready.")
                        if (smsAllowed) Done("SMS access is on")
                    }
                    2 -> {
                        Title("Payment app notifications?")
                        Body("Optional. When someone sends you money, PhonePe and similar apps show their name, which bank SMS often don't. These apps don't notify for payments you make, so spends come from bank SMS.")
                        Point("✅", "Only payment and shopping apps. WhatsApp, email and other apps are ignored.")
                        Point("⚙️", "Android opens its Notification access screen: turn on KuberLekh. If it says \"Restricted setting\", open the app's settings → ⋮ → Allow restricted settings.")
                        if (notifAllowed) Done("Notification access is on")
                    }
                    3 -> {
                        Title("Your name as banks print it")
                        Body("Money you send to yourself (or to family whose accounts you track) is a transfer, not spending. Add names exactly as they appear in bank SMS.")
                        OutlinedTextField(
                            value = names,
                            onValueChange = { names = it.take(200) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Names, separated by commas") },
                            placeholder = { Text("e.g. Ravi Kumar, Asha Kumar") },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        )
                        Body("Stored only on this phone, encrypted.")
                    }
                    4 -> {
                        Title("Lock the app?")
                        Body("Ask for fingerprint, face or your phone's PIN when KuberLekh opens. Recommended: this is your money data.")
                        if (lockOn) Done("App lock is on")
                    }
                    else -> {
                        Title("You're set")
                        val mode = state.captureMode()
                        Body(
                            when (mode) {
                                CaptureMode.FULL_AUTO -> "Full auto: bank SMS and payment apps are both read. Check To review now and then."
                                CaptureMode.SMS_ONLY -> "SMS mode: bank alerts are logged automatically. Add cash with +."
                                CaptureMode.NOTIFICATIONS_ONLY, CaptureMode.NOTIFICATIONS_AND_EMAIL ->
                                    "Notifications mode: money you receive is logged, but payment apps don't notify for what you pay. Add spends with +, or allow SMS in Me for automatic tracking."
                                CaptureMode.EMAIL_ONLY, CaptureMode.MANUAL ->
                                    "Manual mode: add spends with + by keypad or voice (\"200 sabzi cash\"). You can allow SMS any time in Me."
                            },
                        )
                        if (smsAllowed) state.smsStatus?.let { Point("📥", it) }
                        Point("💡", "Pick a category once for a new shop; next time it's automatic.")
                    }
                }
                message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }

            // Actions
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (step) {
                    0 -> Button(onClick = { next() }, Modifier.fillMaxWidth().height(50.dp)) { Text("Get started") }
                    1 -> if (smsAllowed) {
                        Button(onClick = { next() }, Modifier.fillMaxWidth().height(50.dp)) { Text("Next") }
                    } else {
                        Button(onClick = { smsPermission.launch(SmsCapture.PERMISSIONS) }, Modifier.fillMaxWidth().height(50.dp)) { Text("Allow SMS access") }
                        TextButton(onClick = { next() }, Modifier.fillMaxWidth()) { Text("Not now") }
                    }
                    2 -> if (notifAllowed) {
                        Button(onClick = { next() }, Modifier.fillMaxWidth().height(50.dp)) { Text("Next") }
                    } else {
                        Button(onClick = {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }, Modifier.fillMaxWidth().height(50.dp)) { Text("Open notification access") }
                        TextButton(onClick = { next() }, Modifier.fillMaxWidth()) { Text("Not now") }
                    }
                    3 -> {
                        Button(onClick = {
                            val list = names.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }
                            if (list.isNotEmpty()) state.saveOwnerNames(list)
                            next()
                        }, Modifier.fillMaxWidth().height(50.dp)) { Text(if (names.isBlank()) "Skip" else "Save and continue") }
                    }
                    4 -> if (lockOn) {
                        Button(onClick = { next() }, Modifier.fillMaxWidth().height(50.dp)) { Text("Next") }
                    } else {
                        Button(onClick = {
                            val activity = context as? FragmentActivity ?: return@Button
                            AppLock.unavailableReason(context)?.let { message = it; return@Button }
                            AppLock.prompt(activity, "Turn on app lock",
                                onSuccess = { AppLock.setOn(context, true); AppLock.unlocked(); lockOn = true; next() },
                                onFail = { message = it },
                            )
                        }, Modifier.fillMaxWidth().height(50.dp)) { Text("Turn on app lock") }
                        TextButton(onClick = { next() }, Modifier.fillMaxWidth()) { Text("Not now") }
                    }
                    else -> Button(onClick = onFinish, Modifier.fillMaxWidth().height(50.dp)) { Text("Start using KuberLekh") }
                }
            }
        }
    }
}

@Composable private fun Title(text: String) =
    Text(text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

@Composable private fun Body(text: String) =
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable private fun Point(icon: String, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(icon, Modifier.padding(end = 10.dp), style = MaterialTheme.typography.titleMedium)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable private fun Done(text: String) =
    Text("✓ $text", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)

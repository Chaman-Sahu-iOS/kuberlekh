package com.chamansahu.kuberlekh.ui.settings

import android.Manifest
import android.app.TimePickerDialog
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.chamansahu.kuberlekh.ui.AppState
import com.chamansahu.kuberlekh.ui.SectionCard

/** Settings → Daily reminder: off by default; asks for notification permission only when turned on. */
@Composable
fun ReminderSection(state: AppState) {
    val context = LocalContext.current
    var on by remember { mutableStateOf(state.reminderOn() && state.canNotify()) }
    var time by remember { mutableStateOf(state.reminderTime()) }
    var denied by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        denied = !ok
        on = ok
        state.setReminder(ok, time.first, time.second)
    }

    fun turn(want: Boolean) {
        if (want && Build.VERSION.SDK_INT >= 33 && !state.canNotify()) {
            ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        on = want
        state.setReminder(want, time.first, time.second)
    }

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Daily reminder", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    "A short nudge to add cash spends and check To review. No amounts or names are shown on the lock screen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = on, onCheckedChange = { turn(it) })
        }
        if (on) {
            TextButton(onClick = {
                TimePickerDialog(context, { _, h, m ->
                    time = h to m
                    state.setReminder(true, h, m)
                }, time.first, time.second, false).show()
            }) { Text("Every day at ${formatTime(time.first, time.second)} · change") }
        }
        if (denied) {
            Text(
                "Notifications are off for KuberLekh. Allow them in Android Settings → Apps → KuberLekh → Notifications.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

fun formatTime(h: Int, m: Int): String {
    val h12 = if (h % 12 == 0) 12 else h % 12
    return "$h12:${m.toString().padStart(2, '0')} ${if (h < 12) "AM" else "PM"}"
}

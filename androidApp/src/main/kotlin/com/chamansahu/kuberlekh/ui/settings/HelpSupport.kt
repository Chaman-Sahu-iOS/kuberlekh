package com.chamansahu.kuberlekh.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.chamansahu.kuberlekh.core.app.UiCore
import com.chamansahu.kuberlekh.core.app.UiHelp
import com.chamansahu.kuberlekh.ui.AppState
import com.chamansahu.kuberlekh.ui.SectionCard

/**
 * Settings → Help & support, in every build: quick answers (offline), ask a question by email,
 * and report a problem (the on-phone log, shown first, sent only by the user from their email app).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HelpSupportSection(state: AppState) {
    val context = LocalContext.current
    var help by remember { mutableStateOf(false) }
    SectionCard {
        Text("Help & support", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(
            "Quick answers work without internet. A question or report goes by your email app, only when you send it.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { help = true; state.logOnce(com.chamansahu.kuberlekh.core.log.Feature.SCREEN, "help_opened") }) { Text("Quick help") }
            OutlinedButton(onClick = {
                try { context.startActivity(state.questionIntent()) } catch (_: android.content.ActivityNotFoundException) { state.noEmailApp() }
            }) { Text("Ask a question") }
            SendReportButton(state, "Report a problem")
        }
    }
    if (help) QuickHelpDialog(onDismiss = { help = false })
}

/** Opens a preview of the report; the user reads it, then picks the app to send it with. */
@Composable
fun SendReportButton(state: AppState, label: String = "Send report", text: Boolean = false) {
    val context = LocalContext.current
    var preview by remember { mutableStateOf<String?>(null) }
    val open = { preview = state.reportText() }
    if (text) TextButton(onClick = open) { Text(label) } else OutlinedButton(onClick = open) { Text(label) }
    preview?.let { report ->
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text("What will be sent") },
            text = {
                Column {
                    Text(
                        "App version, phone model, which features were used, how well bank messages were read, and errors. " +
                            "No amounts, names, account numbers or messages.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(max = 280.dp),
                    ) {
                        Text(
                            report,
                            Modifier.verticalScroll(rememberScrollState()).padding(8.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    preview = null
                    try { context.startActivity(state.reportIntent(report)) } catch (_: android.content.ActivityNotFoundException) { state.noEmailApp() }
                }) { Text("Send") }
            },
            dismissButton = { TextButton(onClick = { preview = null }) { Text("Cancel") } },
        )
    }
}

/** Quick help, full screen: from Settings → Help & support and from the "?" on Home. */
@Composable
fun QuickHelpDialog(onDismiss: () -> Unit) {
    var open by remember { mutableStateOf(-1) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Quick help", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                    TextButton(onClick = onDismiss) { Text("Done") }
                }
                Text("Tap a question to see the answer.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyColumn(Modifier.padding(top = 8.dp)) {
                    itemsIndexed(UiHelp.items) { i, item ->
                        Column(Modifier.fillMaxWidth().clickable { open = if (open == i) -1 else i }.padding(vertical = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(item.question, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(if (open == i) "−" else "+", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary)
                            }
                            if (open == i) Text(item.answer, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                        HorizontalDivider()
                    }
                    item {
                        Text(
                            "Still stuck? Settings > Help & support > Ask a question, or write to ${UiCore.SUPPORT_EMAIL}.",
                            Modifier.padding(top = 16.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

package com.chamansahu.kuberlekh.ui.split

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chamansahu.kuberlekh.core.app.Tone
import com.chamansahu.kuberlekh.core.app.UiPerson
import com.chamansahu.kuberlekh.core.app.UiSettleQuestion
import com.chamansahu.kuberlekh.ui.AppState
import com.chamansahu.kuberlekh.ui.SectionCard
import com.chamansahu.kuberlekh.ui.theme.AppColors

/**
 * Split with friends, fully offline. KuberLekh keeps your side of the hisaab; friends get a text
 * summary from the share sheet. Opens a person's page, or a transaction from there.
 */
@Composable
fun SplitScreen(state: AppState, contentPadding: PaddingValues, onOpenTxn: (String) -> Unit) {
    var openPersonId by rememberSaveable { mutableStateOf<String?>(null) }
    openPersonId?.let { id ->
        PersonScreen(state, id, contentPadding, onBack = { openPersonId = null }, onOpenTxn = onOpenTxn)
        return
    }
    val version = state.version
    val data = remember(version) { state.people() }
    var addPerson by remember { mutableStateOf(false) }
    var paidForMe by remember { mutableStateOf(false) }

    if (addPerson) PersonNameDialog(state, title = "Add a person", initial = "", onDismiss = { addPerson = false }) { name ->
        state.addPerson(name).isNotEmpty()
    }
    if (paidForMe) PaidForMeDialog(state, data.people, onDismiss = { paidForMe = false })
    val importUpdate = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) state.importSplitUpdate(uri) }

    Column(
        Modifier.fillMaxSize().padding(contentPadding).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Split with friends", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
        Text(
            "Works without internet. Split any spend from its page; your share is what counts in your totals.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SectionCard {
            Row {
                Column(Modifier.weight(1f)) {
                    Text("Owed to you", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(data.owedToYou, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = AppColors.good)
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                    Text("You owe", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(data.youOwe, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                }
            }
        }

        data.questions.forEach { q -> SettleQuestionCard(state, q) }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { addPerson = true }) { Text("Add person") }
            if (!data.isEmpty) OutlinedButton(onClick = { paidForMe = true }) { Text("Someone paid for me") }
        }
        if (!data.isEmpty) TextButton(onClick = { importUpdate.launch(arrayOf("*/*")) }) { Text("Import a friend's update") }

        if (data.isEmpty) {
            SectionCard {
                Text("No one yet", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Add the people you share costs with. Then open any spend and tap \"Split this spend\". " +
                        "When they pay you back by UPI, KuberLekh asks if that payment settles it.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            SectionCard {
                data.people.forEach { p ->
                    PersonRow(p, Modifier.clickable { openPersonId = p.id })
                }
            }
        }
    }
}

@Composable
internal fun toneColor(tone: String): Color = when (tone) {
    Tone.IN -> AppColors.good
    Tone.SPEND -> MaterialTheme.colorScheme.onSurface
    else -> MaterialTheme.colorScheme.outline
}

@Composable
internal fun PersonAvatar(letter: String, size: Int = 36) {
    Box(
        Modifier.size(size.dp).background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(size.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(letter, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

@Composable
private fun PersonRow(p: UiPerson, modifier: Modifier) {
    Row(modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        PersonAvatar(p.letter)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (p.last.isNotEmpty()) Text(p.last, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End) {
            if (p.amount.isNotEmpty()) Text(p.amount, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = toneColor(p.tone))
            Text(p.status, style = MaterialTheme.typography.labelSmall, color = toneColor(p.tone))
        }
    }
}

/** "₹400 came in on 23 Dec" → "Paid back by Rahul" / "No". Only the amount matched, so the user decides. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettleQuestionCard(state: AppState, q: UiSettleQuestion) {
    SectionCard(container = MaterialTheme.colorScheme.secondaryContainer) {
        Text(q.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(
            if (q.theyPaid) "Is this someone paying you back?" else "Is this you paying someone back?",
            style = MaterialTheme.typography.bodySmall,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            q.people.forEach { o -> Button(onClick = { state.settleWithPayment(q.paymentId, o.key) }) { Text(o.label) } }
            TextButton(onClick = { state.notASettle(q.paymentId) }) { Text("No") }
        }
    }
}

/** A person's page: balance, settle up, send summary, and every row. */
@Composable
private fun PersonScreen(state: AppState, id: String, contentPadding: PaddingValues, onBack: () -> Unit, onOpenTxn: (String) -> Unit) {
    BackHandler(onBack = onBack)
    val d = remember(id, state.version) { state.person(id) }
    if (d == null) { androidx.compose.runtime.LaunchedEffect(id) { onBack() }; return }
    val context = androidx.compose.ui.platform.LocalContext.current
    var settle by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }

    if (settle) SettleDialog(state, d, onDismiss = { settle = false })
    if (rename) PersonNameDialog(state, title = "Rename", initial = d.person.name, onDismiss = { rename = false }) { name ->
        state.renamePerson(id, name)
    }

    Column(
        Modifier.fillMaxSize().padding(contentPadding).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("← Split") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { rename = true }) { Text("Rename") }
            if (d.canRemovePerson) TextButton(onClick = { if (state.removePerson(id)) onBack() }) {
                Text("Remove", color = MaterialTheme.colorScheme.error)
            }
        }
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PersonAvatar(d.person.letter, size = 44)
                Spacer(Modifier.width(12.dp))
                Text(d.person.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    if (d.person.amount.isNotEmpty()) Text(d.person.amount, style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold, color = toneColor(d.person.tone))
                    Text(d.person.status, style = MaterialTheme.typography.labelMedium, color = toneColor(d.person.tone))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (d.settleAmountText.isNotEmpty()) Button(onClick = { settle = true }) { Text("Settle up") }
                if (d.rows.isNotEmpty()) OutlinedButton(onClick = {
                    val text = state.splitShareText(id)
                    if (text.isNotEmpty()) {
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(android.content.Intent.createChooser(send, "Send hisaab to ${d.person.name}"))
                        state.log(com.chamansahu.kuberlekh.core.log.Feature.SPLIT, "summary_shared")
                    }
                }) { Text("Send summary") }
            }
        }
        SyncCard(state, d)
        if (d.rows.isEmpty()) {
            Text(
                "Nothing yet. Open a spend and tap \"Split this spend\", or use \"Someone paid for me\".",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else SectionCard {
            d.rows.forEach { r ->
                Row(
                    Modifier.fillMaxWidth()
                        .then(if (r.transactionId.isNotEmpty()) Modifier.clickable { onOpenTxn(r.transactionId) } else Modifier)
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(r.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(r.day, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(r.amount, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = toneColor(r.tone))
                    if (r.canRemove) TextButton(onClick = { state.removeSplitRow(r.id) }) { Text("Remove") }
                }
            }
        }
    }
}

/** Pair with this friend's phone and swap encrypted update files; no internet. */
@Composable
private fun SyncCard(state: AppState, d: com.chamansahu.kuberlekh.core.app.UiPersonDetail) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val name = d.person.name
    var code by remember { mutableStateOf<String?>(null) }
    var entering by remember { mutableStateOf(false) }
    var confirmNewCode by remember { mutableStateOf(false) }
    val importUpdate = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) state.importSplitUpdate(uri) }

    code?.let { PairCodeDialog(state, name, it, onDismiss = { code = null }) }
    if (entering) EnterCodeDialog(state, d.person.id, name, onDismiss = { entering = false })
    if (confirmNewCode) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmNewCode = false },
        title = { Text("Pair again?") },
        text = { Text("$name's phone will need the new code before your updates open there.") },
        confirmButton = { TextButton(onClick = { confirmNewCode = false; code = state.pairCode(d.person.id) }) { Text("New code") } },
        dismissButton = { TextButton(onClick = { confirmNewCode = false }) { Text("Cancel") } },
    )

    SectionCard {
        Text("Sync with $name's phone", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(d.syncText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!d.paired) {
            Text(
                "No internet needed. Pair once: one phone shows a code, the other types it on your name. " +
                    "Then send each other an update file with Quick Share, WhatsApp or Bluetooth; only $name's phone can open it.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { code = state.pairCode(d.person.id) }) { Text("Show my code") }
                OutlinedButton(onClick = { entering = true }) { Text("Enter their code") }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val send = state.splitUpdateIntent(d.person.id, name)
                    if (send != null) context.startActivity(send)
                }) { Text("Send update") }
                OutlinedButton(onClick = { importUpdate.launch(arrayOf("*/*")) }) { Text("Import update") }
            }
            Row {
                TextButton(onClick = { confirmNewCode = true }) { Text("Pair again") }
                TextButton(onClick = { state.unpair(d.person.id) }) { Text("Stop syncing", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

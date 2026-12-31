package com.chamansahu.kuberlekh.ui.split

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.chamansahu.kuberlekh.core.app.UiPerson
import com.chamansahu.kuberlekh.core.app.UiPersonDetail
import com.chamansahu.kuberlekh.ui.AppState
import com.chamansahu.kuberlekh.ui.SectionCard

private fun amountOnly(v: String) = v.filter { it.isDigit() || it == '.' }.take(11)

/** Add or rename a person. [onSave] returns false if the name can't be used (the problem is shown). */
@Composable
internal fun PersonNameDialog(state: AppState, title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Boolean) {
    var name by remember { mutableStateOf(initial) }
    var problem by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(40); problem = "" }, singleLine = true,
                    label = { Text("Name") }, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )
                if (problem.isNotEmpty()) Text(problem, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Text("Stays on this phone. Only the name you type, no phone number.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.trim() == initial.trim() && initial.isNotEmpty()) { onDismiss(); return@TextButton }
                val p = state.personNameProblem(name)
                if (p.isNotEmpty()) problem = p else if (onSave(name)) onDismiss() else problem = "Couldn't save this name."
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** "Rahul paid ₹300 for lunch": adds the spend and what you owe. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PaidForMeDialog(state: AppState, people: List<UiPerson>, onDismiss: () -> Unit) {
    var personId by remember { mutableStateOf(people.firstOrNull()?.id ?: "") }
    var amount by remember { mutableStateOf("") }
    var what by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Someone paid for me") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Who paid?", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    people.forEach { p -> FilterChip(selected = p.id == personId, onClick = { personId = p.id }, label = { Text(p.name) }) }
                }
                OutlinedTextField(
                    value = amount, onValueChange = { amount = amountOnly(it); problem = "" }, singleLine = true,
                    label = { Text("Amount (₹)") }, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(
                    value = what, onValueChange = { what = it.take(40) }, singleLine = true,
                    label = { Text("For what (lunch, cab…)") }, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                if (problem.isNotEmpty()) Text(problem, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Text("It's added to your spends, and to what you owe them.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (state.addPaidForMe(personId, amount, what, "", state.now())) onDismiss() else problem = "Pick who paid and enter the amount."
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Settle up by hand (cash, or a payment the app didn't see). */
@Composable
internal fun SettleDialog(state: AppState, d: UiPersonDetail, onDismiss: () -> Unit) {
    var amount by remember { mutableStateOf(d.settleAmountText) }
    var problem by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val name = d.person.name
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (d.theyOwe) "$name paid you back" else "You paid $name back") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = amount, onValueChange = { amount = amountOnly(it); problem = "" }, singleLine = true,
                    label = { Text("Amount (₹)") }, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                if (problem.isNotEmpty()) Text(problem, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Text(
                    "Paid by UPI? You don't need this: when the payment's SMS arrives, KuberLekh asks if it settles $name's share.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            // Disabled after the first tap, so one cash payment is never saved twice.
            TextButton(enabled = !saving, onClick = {
                saving = true
                val p = state.settle(d.person.id, amount, d.theyOwe)
                if (p.isEmpty()) onDismiss() else { problem = p; saving = false }
            }) { Text("Settle") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** On the transaction page: who shares this spend, and the button to split it. */
@Composable
fun SplitSection(state: AppState, txnId: String) {
    val info = remember(txnId, state.version) { state.splitInfo(txnId) }
    if (!info.canSplit && info.summary == null) return
    var editing by remember { mutableStateOf(false) }
    if (editing) SplitEditorDialog(state, txnId, onDismiss = { editing = false })
    SectionCard {
        Text("Split with friends", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        info.summary?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        if (info.canSplit) OutlinedButton(onClick = { editing = true }) {
            Text(if (info.summary == null) "Split this spend" else "Change split")
        }
    }
}

/** Pick people, split equally or type each share; your share is the rest. */
@Composable
private fun SplitEditorDialog(state: AppState, txnId: String, onDismiss: () -> Unit) {
    val editor = remember(txnId) { state.splitEditor(txnId) }
    if (editor == null) { androidx.compose.runtime.LaunchedEffect(txnId) { onDismiss() }; return }
    // Rows keep their order; people added here join the end.
    val ids = remember { mutableStateListOf(*editor.shares.map { it.personId }.toTypedArray()) }
    val names = remember { mutableStateListOf(*editor.shares.map { it.name }.toTypedArray()) }
    val selected = remember { mutableStateListOf(*editor.shares.map { it.selected }.toTypedArray()) }
    val amounts = remember { mutableStateListOf(*editor.shares.map { it.amountText }.toTypedArray()) }
    var newName by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf("") }

    fun chosen() = ids.indices.filter { selected[it] }
    fun splitEqually() {
        val idx = chosen()
        val eq = state.equalShares(editor.totalPaise, idx.size)
        idx.forEachIndexed { k, i -> amounts[i] = eq[k] }
    }
    val yours = state.yourShareText(editor.totalPaise, chosen().map { amounts[it] })

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Split ${editor.title}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Total ${editor.total}. Tick who shares it; you paid.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)

                ids.indices.forEach { i ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = selected[i], onCheckedChange = { on ->
                            selected[i] = on
                            if (!on) amounts[i] = ""
                            splitEqually()
                            problem = ""
                        })
                        Text(names[i], Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        if (selected[i]) OutlinedTextField(
                            value = amounts[i], onValueChange = { amounts[i] = amountOnly(it); problem = "" },
                            singleLine = true, modifier = Modifier.width(120.dp).heightIn(min = 48.dp),
                            prefix = { Text("₹") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newName, onValueChange = { newName = it.take(40); problem = "" }, singleLine = true,
                        label = { Text("Add a person") }, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = {
                        val p = state.personNameProblem(newName)
                        if (p.isNotEmpty()) { problem = p; return@TextButton }
                        val id = state.addPerson(newName)
                        if (id.isNotEmpty()) {
                            ids += id; names += newName.trim(); selected += true; amounts += ""
                            newName = ""
                            splitEqually()
                        }
                    }) { Text("Add") }
                }

                if (chosen().size > 1) TextButton(onClick = { splitEqually() }) { Text("Split equally") }
                Text(yours, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    color = if (yours.startsWith("Your share")) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
                if (problem.isNotEmpty()) Text(problem, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (editor.isSplit) TextButton(onClick = {
                        state.saveSplit(txnId, emptyList(), emptyList())
                        onDismiss()
                    }) { Text("Remove split", color = MaterialTheme.colorScheme.error) }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Button(onClick = {
                        val idx = chosen()
                        val p = state.saveSplit(txnId, idx.map { ids[it] }, idx.map { amounts[it] })
                        if (p.isEmpty()) onDismiss() else problem = p
                    }) { Text("Save") }
                }
            }
        }
    }
}

/**
 * Pairing in one place. This phone shows its code; the friend scans it on their phone, then you tap
 * "Done". Or scan / type the code their phone shows. Nothing is kept if you cancel.
 * [onKept] gets true when this phone used the friend's code (then it should send its update at once).
 */
@Composable
internal fun PairDialog(state: AppState, personId: String, name: String, onDismiss: () -> Unit, onKept: (scannedTheirs: Boolean) -> Unit) {
    val code = remember { state.newPairCode() }
    val qr = remember(code) { qrBitmap(state.pairQrText(code), 640) }
    var typing by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf("") }

    fun keep(text: String, theirs: Boolean) {
        val p = state.enterPairCode(personId, text)
        if (p.isEmpty()) { onDismiss(); onKept(theirs) } else problem = p
    }

    if (scanning) QrScannerDialog(onCode = { scanning = false; keep(it, theirs = true) }, onDismiss = { scanning = false })

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pair with $name's phone") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (!typing) {
                    Text("1. On $name's phone: Split → your name → Pair → Scan their code.", style = MaterialTheme.typography.bodySmall)
                    androidx.compose.foundation.Image(
                        bitmap = qr, contentDescription = "Pairing QR code",
                        modifier = Modifier.size(220.dp),
                        filterQuality = androidx.compose.ui.graphics.FilterQuality.None,
                    )
                    Text(code, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                    Text("2. When $name has scanned it, tap Done.", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { scanning = true }) { Text("Scan their code") }
                        TextButton(onClick = { typing = true }) { Text("Type their code") }
                    }
                } else {
                    OutlinedTextField(
                        value = typed, onValueChange = { typed = it.take(60); problem = "" }, singleLine = true,
                        label = { Text("Code from $name's phone") }, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    )
                }
                if (problem.isNotEmpty()) Text(problem, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            if (typing) TextButton(onClick = { keep(typed, theirs = true) }) { Text("Pair") }
            else TextButton(onClick = { keep(code, theirs = false) }) { Text("Done") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A black-on-white QR code (zxing; drawn on the phone, nothing leaves it). */
private fun qrBitmap(text: String, size: Int): androidx.compose.ui.graphics.ImageBitmap {
    val hints = mapOf(
        com.google.zxing.EncodeHintType.ERROR_CORRECTION to com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.M,
        com.google.zxing.EncodeHintType.MARGIN to 2,
    )
    val m = com.google.zxing.qrcode.QRCodeWriter().encode(text, com.google.zxing.BarcodeFormat.QR_CODE, size, size, hints)
    val pixels = IntArray(m.width * m.height) { i -> if (m.get(i % m.width, i / m.width)) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
    val bmp = android.graphics.Bitmap.createBitmap(pixels, m.width, m.height, android.graphics.Bitmap.Config.ARGB_8888)
    return bmp.asImageBitmap()
}


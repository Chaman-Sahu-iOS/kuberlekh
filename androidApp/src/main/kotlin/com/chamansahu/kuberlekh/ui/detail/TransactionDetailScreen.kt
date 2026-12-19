package com.chamansahu.kuberlekh.ui.detail

import com.chamansahu.kuberlekh.ui.category.NewCategoryChip
import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.chamansahu.kuberlekh.core.categorize.CategoryCatalog
import com.chamansahu.kuberlekh.core.entry.AmountKeypad
import com.chamansahu.kuberlekh.core.model.SourceType
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.core.model.TxnStatus
import com.chamansahu.kuberlekh.ui.AppState
import com.chamansahu.kuberlekh.ui.Dot
import com.chamansahu.kuberlekh.ui.MerchantAvatar
import com.chamansahu.kuberlekh.ui.SectionCard
import com.chamansahu.kuberlekh.ui.dayOf
import com.chamansahu.kuberlekh.ui.prettyMerchant
import com.chamansahu.kuberlekh.ui.sourceLine
import com.chamansahu.kuberlekh.ui.theme.AppColors
import com.chamansahu.kuberlekh.ui.timeOf
import java.util.Calendar

/**
 * One transaction: everything we know about it, and the basic fixes a user needs:
 * rename the payee (optionally for all payments to them), change category, add a note,
 * fix amount/date of spends they added themselves, mark "not a spend" or delete their own entry.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionDetailScreen(state: AppState, id: String, contentPadding: PaddingValues, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val t = remember(id, state.version) { state.transaction(id) }
    if (t == null) { // deleted, or wiped with "Delete all data"
        LaunchedEffect(id) { onClose() }
        return
    }
    val manual = SourceType.MANUAL in t.sourceTypes
    val context = LocalContext.current

    var name by remember(id) { mutableStateOf(prettyMerchant(t.merchant).takeIf { t.merchant != null } ?: "") }
    var rememberName by remember(id) { mutableStateOf(true) }
    var categoryId by remember(id) { mutableStateOf(t.categoryId) }
    var note by remember(id) { mutableStateOf(t.note ?: "") }
    var amountText by remember(id) { mutableStateOf(AmountKeypad.fromMoney(t.amount)) }
    var whenMillis by remember(id) { mutableStateOf(t.occurredAtMillis) }
    var showAllCategories by remember(id) { mutableStateOf(false) }
    var confirmDelete by remember(id) { mutableStateOf(false) }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this entry?") },
            text = {
                Text(
                    if (manual) "It will be removed from your spends."
                    else "It will be removed from your spends and won't come back if you import SMS again. " +
                        "If it simply isn't spending (a transfer, a refund to you), \"Not a spend\" keeps it hidden but findable."
                )
            },
            confirmButton = { TextButton(onClick = { state.delete(id); onClose() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }

    Column(
        Modifier.fillMaxSize().padding(contentPadding).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text("← Back") }
            Spacer(Modifier.weight(1f))
            Text(
                when {
                    t.status == TxnStatus.IGNORED -> "Not a spend"
                    t.needsReview -> "To review"
                    else -> "Confirmed"
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.secondary,
            )
        }

        // Summary
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MerchantAvatar(prettyMerchant(t.merchant), CategoryCatalog.groupOf(categoryId), size = 44)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(prettyMerchant(t.merchant), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("${dayOf(t.occurredAtMillis)} · ${timeOf(t.occurredAtMillis)}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text((if (t.kind == TxnKind.REFUND) "+" else "") + t.amount.format(), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold)
            }
            Detail("Paid with", sourceLine(t))
            Detail("Type", when (t.kind) {
                TxnKind.SPEND -> "Spend"
                TxnKind.REFUND -> "Refund"
                TxnKind.TRANSFER -> "Transfer (not counted as spending)"
                TxnKind.CARD_BILL_PAYMENT -> "Card bill payment (not counted again)"
                TxnKind.INCOME -> "Money received"
                TxnKind.UNKNOWN -> "Unknown"
            })
            Detail("Reported by", t.sourceTypes.joinToString(" + ") {
                when (it) {
                    SourceType.SMS -> "Bank SMS"
                    SourceType.NOTIFICATION -> "App notification"
                    SourceType.MANUAL -> "You"
                    else -> it.name.lowercase().replaceFirstChar { c -> c.uppercase() }
                }
            })
            t.reference?.let { Detail("Reference", it) }
        }

        // Edit
        SectionCard {
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(40) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Paid to") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            )
            if (!manual && name.isNotBlank() && name != prettyMerchant(t.merchant)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = rememberName, onCheckedChange = { rememberName = it })
                    Text("Use this name for all payments to this payee", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (manual) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { v -> amountText = v.filter { it.isDigit() || it == '.' }.take(11) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Amount (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedButton(onClick = {
                    val c = Calendar.getInstance().apply { timeInMillis = whenMillis }
                    DatePickerDialog(context, { _, y, m, d ->
                        whenMillis = Calendar.getInstance().apply { timeInMillis = whenMillis; set(y, m, d) }.timeInMillis
                    }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).apply {
                        datePicker.maxDate = System.currentTimeMillis()
                    }.show()
                }) { Text("Date: ${dayOf(whenMillis)}") }
            }
            OutlinedTextField(
                value = note, onValueChange = { note = it.take(80) }, modifier = Modifier.fillMaxWidth(),
                label = { Text("Note (optional)") }, placeholder = { Text("e.g. Dad's medicines") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        }

        // Category
        SectionCard {
            Text("Category", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            val choices = if (showAllCategories) CategoryCatalog.all.filter { it.id != CategoryCatalog.UNCATEGORISED }
            else (listOfNotNull(categoryId) + state.frequentCategories()).distinct().take(8).map { CategoryCatalog.info(it) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                choices.forEach { c ->
                    FilterChip(selected = categoryId == c.id, onClick = { categoryId = c.id },
                        label = { Text(c.short) }, leadingIcon = { Dot(AppColors.group(c.group)) })
                }
                if (!showAllCategories) TextButton(onClick = { showAllCategories = true }) { Text("All categories") }
                else NewCategoryChip(state) { categoryId = it }
            }
            if (!manual) {
                Text("Future payments to this payee will use the same category.", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Button(
            onClick = {
                state.saveEdit(
                    id = id,
                    merchant = name.trim().takeIf { it.isNotEmpty() && it != prettyMerchant(t.merchant) },
                    categoryId = categoryId,
                    note = note,
                    amount = if (manual) AmountKeypad.toMoney(amountText) else null,
                    occurredAtMillis = if (manual) whenMillis else null,
                    rememberName = rememberName,
                )
                onClose()
            },
            modifier = Modifier.fillMaxWidth().height(50.dp),
        ) { Text("Save") }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (t.status == TxnStatus.IGNORED) {
                OutlinedButton(onClick = { state.restore(id) }) { Text("Count it as a spend again") }
            } else {
                OutlinedButton(onClick = { state.ignore(id); onClose() }) { Text("Not a spend") }
            }
            TextButton(onClick = { confirmDelete = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Row {
        Text(label, Modifier.width(96.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}

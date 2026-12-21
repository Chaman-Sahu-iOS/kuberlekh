package com.chamansahu.kuberlekh.ui.activity

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.IconButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import com.chamansahu.kuberlekh.core.categorize.CategoryCatalog
import com.chamansahu.kuberlekh.core.model.Transaction
import com.chamansahu.kuberlekh.ui.AppState
import com.chamansahu.kuberlekh.ui.Dot
import com.chamansahu.kuberlekh.ui.SectionCard
import com.chamansahu.kuberlekh.ui.dayOf
import com.chamansahu.kuberlekh.ui.prettyMerchant
import com.chamansahu.kuberlekh.ui.sourceLine
import com.chamansahu.kuberlekh.ui.theme.AppColors
import com.chamansahu.kuberlekh.ui.timeOf

/**
 * Bank SMS that don't say who was paid ("A/c debited via UPI, Ref …"): one card with a short row
 * each instead of one card per payment. Nothing is guessed: the user picks, or leaves them
 * uncategorised (still counted as spending).
 */
@Composable
fun NoPayeeGroupCard(list: List<Transaction>, state: AppState, onOpen: (String) -> Unit) {
    var open by remember { mutableStateOf<String?>(null) }
    SectionCard {
        Text("${list.size} payments without a name", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(
            "The bank SMS doesn't say who was paid. Tap one to pick what it was for (› opens its details), or leave them uncategorised. " +
                "They're counted as spending either way.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary,
        )
        val quick = remember(state.version) { state.frequentCategories().take(6) }
        list.forEach { t ->
            HorizontalDivider()
            Row(
                Modifier.fillMaxWidth().clickable { open = if (open == t.id) null else t.id }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("${dayOf(t.occurredAtMillis)} · ${timeOf(t.occurredAtMillis)}", style = MaterialTheme.typography.bodyMedium)
                    Text(sourceLine(t), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                Text(t.myShare.format(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                OpenDetails { onOpen(t.id) }
            }
            if (open == t.id) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    quick.forEach { id ->
                        val info = CategoryCatalog.info(id)
                        FilterChip(selected = false, onClick = { state.confirmWithCategory(t.id, id); open = null },
                            label = { Text(info.short) }, leadingIcon = { Dot(AppColors.group(info.group)) })
                    }
                    AssistChip(onClick = { onOpen(t.id) }, label = { Text("All categories & details") })
                    AssistChip(onClick = { state.ignore(t.id); open = null }, label = { Text("Not a spend") })
                }
            }
        }
        OutlinedButton(onClick = { state.confirmAll(list.map { it.id }) }, modifier = Modifier.fillMaxWidth()) {
            Text("Leave all uncategorised")
        }
    }
}

/** Several "money received" cards → one card: Keep / Delete per row, or Keep all (learns each payer). */
@Composable
fun ReceivedGroupCard(list: List<Transaction>, state: AppState, onOpen: (String) -> Unit) {
    var open by remember { mutableStateOf<String?>(null) }
    SectionCard {
        Text("${list.size} money received", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(
            "Never counted as spending. Tap one to pick what it was (salary, from friends…), or just Keep. " +
                "Once you keep money from someone, their next payments are kept automatically.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary,
        )
        list.forEach { t ->
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable { open = if (open == t.id) null else t.id }) {
                    Text(if (t.merchant.isNullOrBlank()) "Someone" else prettyMerchant(t.merchant), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    Text("${dayOf(t.occurredAtMillis)} · ${sourceLine(t)}", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                Text("+" + t.myShare.format(), color = AppColors.good, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = { state.delete(t.id) }) { Text("Delete") }
                TextButton(onClick = { state.keepReceived(t.id) }) { Text("Keep") }
                OpenDetails { onOpen(t.id) }
            }
            if (open == t.id) MoneyInChips(t.categoryId) { state.keepReceived(t.id, it); open = null }
        }
        OutlinedButton(onClick = { state.keepAll(list.map { it.id }) }, modifier = Modifier.fillMaxWidth()) { Text("Keep all") }
    }
}

/** One-tap "Money in" categories (salary, from friends…); picking one keeps it and learns the payer. */
@Composable
fun MoneyInChips(selected: String?, onPick: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CategoryCatalog.moneyIn.forEach { c ->
            FilterChip(selected = c.id == selected, onClick = { onPick(c.id) },
                label = { Text(c.short) }, leadingIcon = { Dot(AppColors.group(c.group)) })
        }
    }
}

/** "›" at the end of a row: opens the transaction's details page (tapping the row itself shows quick choices). */
@Composable
private fun OpenDetails(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = "Open details" }) {
        Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

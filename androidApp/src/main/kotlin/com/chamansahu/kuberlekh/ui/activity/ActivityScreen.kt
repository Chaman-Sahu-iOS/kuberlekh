package com.chamansahu.kuberlekh.ui.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chamansahu.kuberlekh.core.categorize.CategoryCatalog
import com.chamansahu.kuberlekh.core.model.Transaction
import com.chamansahu.kuberlekh.core.model.TxnStatus
import com.chamansahu.kuberlekh.ui.AppState
import com.chamansahu.kuberlekh.ui.SectionCard
import com.chamansahu.kuberlekh.ui.TransactionRow
import com.chamansahu.kuberlekh.ui.dayOf
import com.chamansahu.kuberlekh.ui.paidWith
import com.chamansahu.kuberlekh.ui.timeOf

/** All spends, with the review queue pinned on top. Review lives here so the tab bar has room for Split. */
@Composable
fun ActivityScreen(state: AppState, contentPadding: PaddingValues) {
    val version = state.version
    val review = remember(version) { state.toReview() }
    val olderCount = remember(version) { state.olderToReviewCount() }
    val all = remember(version) { state.transactions().filter { it.status != TxnStatus.IGNORED } }
    val byDay = remember(all) { all.groupBy { dayOf(it.occurredAtMillis) } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = contentPadding.calculateTopPadding() + 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Text("Activity", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold) }
        state.notice?.let { msg ->
            item(key = "notice") {
                SectionCard(container = MaterialTheme.colorScheme.primaryContainer) {
                    Text(msg, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    TextButton(onClick = { state.clearNotice() }) { Text("OK") }
                }
            }
        }

        if (review.isNotEmpty()) {
            item {
                Text(
                    "To review · ${review.size} (last 30 days)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            items(review, key = { "r-" + it.id }) { t -> ReviewCard(t, state) }
        }

        if (olderCount > 0) {
            item(key = "older") {
                SectionCard(container = MaterialTheme.colorScheme.surfaceVariant) {
                    Text(
                        "$olderCount older spends (before the last 30 days) were never reviewed",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "Mostly from the first SMS import. They are already counted in your totals; ones without a " +
                            "category show as Uncategorised. New spends at the same shops will be asked about as they happen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = { state.acceptOlder() }) { Text("Mark older ones as reviewed") }
                }
            }
        }

        byDay.forEach { (day, list) ->
            item(key = "d-$day") {
                Text(
                    day,
                    Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item(key = "l-$day") {
                SectionCard { list.forEach { t -> TransactionRow(t, "${paidWith(t)} · ${timeOf(t.occurredAtMillis)}") } }
            }
        }
    }
}

@Composable
private fun ReviewCard(t: Transaction, state: AppState) {
    SectionCard {
        TransactionRow(t, "${paidWith(t)} · ${timeOf(t.occurredAtMillis)}")
        when {
            t.possibleDuplicateOf != null -> {
                Text("Looks like a spend you already have. Same amount, minutes apart.", style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { state.confirm(t.id) }, modifier = Modifier.weight(1f)) { Text("Keep both") }
                    Button(onClick = { state.mergeDuplicate(t.id) }, modifier = Modifier.weight(1f)) { Text("Merge") }
                }
            }
            t.categoryId == null -> {
                Text("Who is this? Pick a category", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                CategoryPicker { categoryId -> state.confirmWithCategory(t.id, categoryId) }
                OutlinedButton(onClick = { state.ignore(t.id) }) { Text("Not a spend") }
            }
            else -> {
                var changing by remember(t.id) { mutableStateOf(false) }
                Text(
                    "${CategoryCatalog.info(t.categoryId).name} · ${(t.confidence * 100).toInt()}% sure",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (changing) {
                    CategoryPicker { categoryId -> state.confirmWithCategory(t.id, categoryId) }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { state.ignore(t.id) }, modifier = Modifier.weight(1f)) { Text("Ignore") }
                        OutlinedButton(onClick = { changing = true }, modifier = Modifier.weight(1f)) { Text("Change") }
                        Button(onClick = { state.confirm(t.id) }, modifier = Modifier.weight(1f)) { Text("Confirm") }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryPicker(onPick: (String) -> Unit) {
    val choices = CategoryCatalog.all.filter { it.id != CategoryCatalog.UNCATEGORISED }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        choices.forEach { c ->
            FilledTonalButton(onClick = { onPick(c.id) }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                Text(c.name.substringAfter("› ").ifBlank { c.name }, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

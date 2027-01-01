package com.chamansahu.kuberlekh.ui.activity

import com.chamansahu.kuberlekh.ui.tour.TipCard
import com.chamansahu.kuberlekh.ui.tour.Tour
import com.chamansahu.kuberlekh.core.insights.amountSign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.core.review.ReviewReason
import com.chamansahu.kuberlekh.core.review.reviewReason
import com.chamansahu.kuberlekh.ui.Dot
import com.chamansahu.kuberlekh.ui.category.NewCategoryChip
import com.chamansahu.kuberlekh.ui.MerchantAvatar
import com.chamansahu.kuberlekh.ui.prettyMerchant
import com.chamansahu.kuberlekh.ui.sourceLine
import com.chamansahu.kuberlekh.ui.theme.AppColors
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
import com.chamansahu.kuberlekh.core.insights.TransactionFilter
import com.chamansahu.kuberlekh.core.model.Transaction
import com.chamansahu.kuberlekh.core.model.TxnStatus
import com.chamansahu.kuberlekh.ui.AppState
import com.chamansahu.kuberlekh.ui.SectionCard
import com.chamansahu.kuberlekh.ui.TransactionRow
import com.chamansahu.kuberlekh.ui.dayOf
import com.chamansahu.kuberlekh.ui.timeOf

/** All spends, with the review queue pinned on top. Review lives here so the tab bar has room for Split. */
@Composable
fun ActivityScreen(state: AppState, contentPadding: PaddingValues, onOpen: (String) -> Unit) {
    val version = state.version
    val review = remember(version) { state.toReview() }
    val olderCount = remember(version) { state.olderToReviewCount() }
    val showTip = remember(version) { state.tipVisible(Tour.Tip.ACTIVITY) }
    val all = remember(version) { state.transactions().filter { it.status != TxnStatus.IGNORED } }
    val byDay = remember(all) { all.groupBy { dayOf(it.occurredAtMillis) } }
    // Kept in AppState so a search survives opening a transaction and coming back.
    var filter by state::activityFilter
    val current = remember { state.currentYearMonth() }
    val results = remember(version, filter) { if (filter.isActive) state.search(filter) else null }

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
        if (showTip) item { TipCard(Tour.Tip.ACTIVITY) { state.dismissTip(Tour.Tip.ACTIVITY) } }
        item { SearchAndFilters(filter, current, onChange = { filter = it }) }

        if (results != null) {
            item {
                Text(
                    "${results.transactions.size} ${if (results.transactions.size == 1) "result" else "results"}" +
                        if (!filter.onlyNotSpends) " · ${results.spendTotal.format()} spent" else "",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (results.transactions.isEmpty()) item {
                Text("Nothing matches. Try fewer words or clear a filter.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(results.transactions, key = { "s-" + it.id }) { t ->
                SectionCard {
                    TransactionRow(t, "${dayOf(t.occurredAtMillis)} · ${sourceLine(t)}", Modifier.clickable { onOpen(t.id) })
                }
            }
            return@LazyColumn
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
            // Same-kind cards are grouped into one card so the list stays short.
            val noPayee = review.filter { it.reviewReason() == ReviewReason.NO_PAYEE }
            val received = review.filter { it.reviewReason() == ReviewReason.MONEY_RECEIVED }
            if (received.size > 1) item(key = "g-received") { ReceivedGroupCard(received, state, onOpen) }
            if (noPayee.size > 1) item(key = "g-nopayee") { NoPayeeGroupCard(noPayee, state, onOpen) }
            val single = review.filterNot { (received.size > 1 && it in received) || (noPayee.size > 1 && it in noPayee) }
            items(single, key = { "r-" + it.id }) { t -> ReviewCard(t, state, onOpen) }
        }

        if (olderCount > 0) {
            item(key = "older") {
                SectionCard(container = MaterialTheme.colorScheme.surfaceVariant) {
                    Text(
                        "$olderCount older items (before the last 30 days) were never reviewed",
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
                SectionCard {
                    list.forEach { t ->
                        TransactionRow(t, "${sourceLine(t)} · ${timeOf(t.occurredAtMillis)}", Modifier.clickable { onOpen(t.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewCard(t: Transaction, state: AppState, onOpen: (String) -> Unit) {
    val reason = t.reviewReason()
    var showAll by remember(t.id) { mutableStateOf(false) }
    val name = prettyMerchant(t.merchant)
    SectionCard {
        // Who, when, how much (tap for details / rename / note)
        Row(Modifier.clickable { onOpen(t.id) }, verticalAlignment = Alignment.CenterVertically) {
            MerchantAvatar(name, CategoryCatalog.groupOf(t.categoryId), color = AppColors.category(t.categoryId))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${dayOf(t.occurredAtMillis)} · ${timeOf(t.occurredAtMillis)}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                t.amountSign() + t.myShare.format(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        // Where it came from and how it was paid: "HDFC Bank · Card ··7123", "SBI · UPI · A/c ··3346"
        Text(sourceLine(t), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        // Money someone sent you: no category, just keep it or delete it (Undo on the snackbar).
        if (reason == ReviewReason.MONEY_RECEIVED) {
            Text(reasonText(reason, t), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            MoneyInChips(t.categoryId) { state.keepReceived(t.id, it) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { state.delete(t.id) }, modifier = Modifier.weight(1f)) { Text("Delete") }
                Button(onClick = { state.keepReceived(t.id) }, modifier = Modifier.weight(1f)) { Text("Keep") }
            }
            return@SectionCard
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(AppColors.category(t.categoryId))
            Spacer(Modifier.width(8.dp))
            Text(
                if (t.categoryId == null) "No category yet" else CategoryCatalog.info(t.categoryId).name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
        }
        // Why we're asking
        Text(reasonText(reason, t), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)

        if (reason == ReviewReason.POSSIBLE_DUPLICATE) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { state.confirm(t.id) }, modifier = Modifier.weight(1f)) { Text("Keep both") }
                Button(onClick = { state.mergeDuplicate(t.id) }, modifier = Modifier.weight(1f)) { Text("Merge") }
            }
            return@SectionCard
        }

        // One tap = this category, remembered for this payee. Suggested first, then the ones you use most.
        val quick = remember(t.id, state.version) {
            (listOfNotNull(t.categoryId) + state.frequentCategories()).distinct().take(6)
        }
        if (showAll) {
            CategoryPicker(state) { state.confirmWithCategory(t.id, it) }
        } else {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                quick.forEach { id ->
                    val info = CategoryCatalog.info(id)
                    FilterChip(
                        selected = id == t.categoryId,
                        onClick = { state.confirmWithCategory(t.id, id) },
                        label = { Text(info.short) },
                        leadingIcon = { Dot(AppColors.category(info)) },
                    )
                }
                AssistChip(onClick = { showAll = true }, label = { Text("More…") })
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { state.ignore(t.id) }) { Text("Not a spend") }
            Spacer(Modifier.weight(1f))
            if (t.categoryId != null) {
                Button(onClick = { state.confirm(t.id) }) { Text("Confirm") }
            }
        }
    }
}

private fun reasonText(reason: ReviewReason, t: Transaction): String = when (reason) {
    ReviewReason.POSSIBLE_DUPLICATE -> "Looks like a spend you already have: same amount, minutes apart."
    ReviewReason.NO_BANK_ALERT -> "${prettyMerchant(t.merchant)} said you paid, but no bank SMS came. Paid from another account or wallet? " +
        "Pick a category to keep it, or tap Not a spend."
    ReviewReason.NO_PAYEE -> "The bank SMS doesn't say who was paid. What was it for?"
    ReviewReason.NEW_PAYEE -> "First time paying ${prettyMerchant(t.merchant)}. Pick a category once; next time it's automatic."
    ReviewReason.NOT_SURE -> "Not fully sure about this one. Confirm or pick another category."
    ReviewReason.MONEY_RECEIVED ->
        (if (t.merchant.isNullOrBlank()) "Money received." else "Money received from ${prettyMerchant(t.merchant)}.") +
            " Keep it, or delete it if you don't want to track it. It never counts as spending. Once you keep money from someone, their next payments are kept automatically."
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryPicker(state: AppState, onPick: (String) -> Unit) {
    val choices = CategoryCatalog.all.filter { it.id != CategoryCatalog.UNCATEGORISED }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        choices.forEach { c ->
            FilterChip(
                selected = false,
                onClick = { onPick(c.id) },
                label = { Text(c.short) },
                leadingIcon = { Dot(AppColors.category(c)) },
            )
        }
        NewCategoryChip(state, onCreated = onPick)
    }
}

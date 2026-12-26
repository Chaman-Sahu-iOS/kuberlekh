package com.chamansahu.kuberlekh.ui.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chamansahu.kuberlekh.core.insights.MonthReport
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.ui.AppState
import com.chamansahu.kuberlekh.ui.Dot
import com.chamansahu.kuberlekh.ui.SectionCard
import com.chamansahu.kuberlekh.ui.TransactionRow
import com.chamansahu.kuberlekh.ui.prettyMerchant
import com.chamansahu.kuberlekh.ui.sourceLine
import com.chamansahu.kuberlekh.ui.dayOf
import com.chamansahu.kuberlekh.ui.theme.AppColors

/**
 * Spend analysis (blueprint S10–S11): any month vs the one before, 6-month trend, spending pace vs last
 * month, day by day, category groups as a donut + list (tap for the categories inside), biggest spends,
 * top payees (tap for their spends), payment methods, money in.
 */
@Composable
fun InsightsScreen(state: AppState, contentPadding: PaddingValues, onOpen: (String) -> Unit = {}) {
    val version = state.version
    val (curYear, curMonth) = remember { state.currentYearMonth() }
    var year by rememberSaveable { mutableStateOf(curYear) }
    var month by rememberSaveable { mutableStateOf(curMonth) }
    val r = remember(version, year, month) { state.monthReport(year, month) }
    val showTip = remember(version) { state.tipVisible(com.chamansahu.kuberlekh.ui.tour.Tour.Tip.INSIGHTS) }
    var openGroup by rememberSaveable(year, month) { mutableStateOf<String?>(null) }
    var openMerchant by rememberSaveable(year, month) { mutableStateOf<String?>(null) }
    // A category line (spending or money in) opened to show its entries.
    var openLine by rememberSaveable(year, month) { mutableStateOf<String?>(null) }
    var openDay by rememberSaveable(year, month) { mutableStateOf<Int?>(null) }

    fun shift(by: Int) {
        val idx = year * 12 + (month - 1) + by
        if (idx > curYear * 12 + (curMonth - 1)) return
        year = idx / 12; month = idx % 12 + 1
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
                Text("Insights", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                TextButton(onClick = { shift(-1) }) { Text("‹") }
                Text(r.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = { shift(1) }, enabled = !r.isCurrentMonth) { Text("›") }
            }
        }

        if (showTip) item {
            com.chamansahu.kuberlekh.ui.tour.TipCard(com.chamansahu.kuberlekh.ui.tour.Tour.Tip.INSIGHTS) {
                state.dismissTip(com.chamansahu.kuberlekh.ui.tour.Tour.Tip.INSIGHTS)
            }
        }
        // Summary
        item {
            SectionCard {
                Text(if (r.isCurrentMonth) "Spent so far" else "Spent", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(r.total.format(), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.ExtraBold)
                ChangeChip(r.change, "vs ${r.previousLabel}")
                Text("${r.spendCount} spends · ${r.perDay.format()} a day on average",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Trend
        item { TrendCard(r, onPick = { y, m -> year = y; month = m }) }

        // Pace and day by day
        if (r.daily.isNotEmpty() && r.total.paise > 0) {
            item { PaceCard(r) }
            item { DayByDayCard(r, state, openDay, onPick = { openDay = it }, onOpen = onOpen) }
        }

        // Categories
        item {
            SectionCard {
                Text("Where it went", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (r.groups.isEmpty()) Text("No spends this month.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else SpendDonut(r, openGroup, onPick = { g -> openGroup = if (openGroup == g) null else g })
                val max = (r.groups.maxOfOrNull { it.total.paise } ?: 1L).coerceAtLeast(1L)
                r.groups.forEach { g ->
                    val pct = if (r.total.paise > 0) (g.total.paise * 100 / r.total.paise).toInt() else 0
                    Column(
                        Modifier.fillMaxWidth().clickable { openGroup = if (openGroup == g.group) null else g.group },
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Dot(AppColors.group(g.group))
                            Spacer(Modifier.width(8.dp))
                            Text("${g.name}  ·  $pct%", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text(g.total.format(), fontWeight = FontWeight.SemiBold)
                        }
                        Bar(g.total.paise.toFloat() / max, AppColors.group(g.group))
                        if (g.previous.paise > 0 || g.total.paise > 0) {
                            Text(changeText(g.change, "last month"), style = MaterialTheme.typography.labelSmall,
                                color = if (g.change.paise > 0) AppColors.bad else AppColors.good)
                        }
                        if (openGroup == g.group) {
                            g.categories.forEach { c ->
                                val key = "s:" + (c.categoryId ?: "none")
                                Row(Modifier.fillMaxWidth().clickable { openLine = if (openLine == key) null else key }.padding(start = 18.dp, top = 4.dp, bottom = 4.dp)) {
                                    Text(c.name + "  ·  ${c.transactionIds.size}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                    Text(c.total.format(), style = MaterialTheme.typography.bodySmall)
                                }
                                if (openLine == key) {
                                    c.transactionIds.mapNotNull { state.transaction(it) }.forEach { t ->
                                        TransactionRow(t, "${dayOf(t.occurredAtMillis)} · ${sourceLine(t)}", Modifier.clickable { onOpen(t.id) })
                                    }
                                }
                            }
                        }
                    }
                }
                if (r.groups.isNotEmpty()) Hint("Tap a slice or a row for the categories inside, then a category to see its entries.")
            }
        }

        // Biggest single spends
        item { BiggestSpendsCard(r, state, onOpen) }

        // Top payees
        if (r.topMerchants.isNotEmpty()) item {
            SectionCard {
                Text("Top payees", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                r.topMerchants.forEach { m ->
                    Column(Modifier.fillMaxWidth().clickable { openMerchant = if (openMerchant == m.name) null else m.name }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(prettyMerchant(m.name), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("${m.count} ${if (m.count == 1) "payment" else "payments"}", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(m.total.format(), fontWeight = FontWeight.SemiBold)
                        }
                        if (openMerchant == m.name) {
                            m.transactionIds.mapNotNull { state.transaction(it) }.forEach { t ->
                                TransactionRow(t, "${dayOf(t.occurredAtMillis)} · ${sourceLine(t)}", Modifier.clickable { onOpen(t.id) })
                            }
                        }
                    }
                }
                Hint("Tap a payee to see each payment.")
            }
        }

        // Payment methods
        if (r.byMode.isNotEmpty()) item {
            SectionCard {
                Text("How you paid", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                val max = (r.byMode.maxOfOrNull { it.total.paise } ?: 1L).coerceAtLeast(1L)
                r.byMode.forEach { m ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row {
                            Text("${m.label} · ${m.count}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text(m.total.format(), fontWeight = FontWeight.SemiBold)
                        }
                        Bar(m.total.paise.toFloat() / max, MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        // Money in: separate from spending, never subtracted from it.
        if (r.moneyIn.isNotEmpty()) item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Money in", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("+" + r.moneyInTotal.format(), color = AppColors.good, fontWeight = FontWeight.Bold)
                }
                Text("Not counted in spending. Total leaves out your own accounts and card bill payments.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val max = (r.moneyIn.maxOfOrNull { it.total.paise } ?: 1L).coerceAtLeast(1L)
                r.moneyIn.forEach { c ->
                    val key = "m:" + (c.categoryId ?: "none")
                    Column(Modifier.fillMaxWidth().clickable { openLine = if (openLine == key) null else key }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row {
                            Text(c.name + "  ·  ${c.transactionIds.size}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text("+" + c.total.format(), fontWeight = FontWeight.SemiBold, color = AppColors.good)
                        }
                        Bar(c.total.paise.toFloat() / max, AppColors.good)
                        if (openLine == key) {
                            c.transactionIds.mapNotNull { state.transaction(it) }.forEach { t ->
                                TransactionRow(t, "${dayOf(t.occurredAtMillis)} · ${sourceLine(t)}", Modifier.clickable { onOpen(t.id) })
                            }
                        }
                    }
                }
                Hint("Tap a line to see each entry; \"Not sorted yet\" ones can be sorted from their details.")
            }
        }
        item {
            Hint("Only spends count. Refunds from shops reduce spending. Money received, transfers between your accounts, investments and card bill payments are never counted.")
        }
    }
}

@Composable
private fun TrendCard(r: MonthReport, onPick: (Int, Int) -> Unit) {
    SectionCard {
        Text("Last 6 months", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        val max = (r.trend.maxOfOrNull { it.total.paise } ?: 1L).coerceAtLeast(1L)
        Row(
            Modifier.fillMaxWidth().height(120.dp).semantics { contentDescription = "Monthly spend, last 6 months" },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            r.trend.forEach { m ->
                val selected = m.year == r.year && m.month == r.month
                Column(
                    Modifier.weight(1f).fillMaxHeight().clickable { onPick(m.year, m.month) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Text(short(m.total), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight((m.total.paise.coerceAtLeast(0).toFloat() / max).coerceIn(0.03f, 0.75f))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
                                RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
                            ),
                    )
                    Text(m.label, style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun ChangeChip(change: Money, against: String) {
    val less = change.paise <= 0
    val color = if (less) AppColors.good else AppColors.bad
    Text(
        changeText(change, against),
        Modifier.background(color.copy(alpha = 0.12f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp),
        color = color, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
    )
}

private fun changeText(change: Money, against: String): String = when {
    change.paise == 0L -> "Same as $against"
    change.paise < 0 -> "${Money(-change.paise).format()} less than $against"
    else -> "${change.format()} more than $against"
}

/** ₹12.3k style for the small trend labels. */
private fun short(m: Money): String {
    val r = m.paise / 100
    return when {
        r >= 100_000 -> "₹" + ((r / 10_000) / 10.0).toString() + "L"
        r >= 1_000 -> "₹" + ((r / 100) / 10.0).toString() + "k"
        else -> "₹$r"
    }
}

@Composable
private fun Bar(fraction: Float, color: Color) {
    Box(Modifier.fillMaxWidth().height(8.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0.02f, 1f)).height(8.dp).background(color, RoundedCornerShape(4.dp)))
    }
}

@Composable
private fun Hint(text: String) =
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

package com.chamansahu.kuberlekh.ui.home

import androidx.compose.material3.TextButton
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chamansahu.kuberlekh.core.insights.HomeSummary
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.ui.AppState
import com.chamansahu.kuberlekh.ui.Dot
import com.chamansahu.kuberlekh.ui.SectionCard
import com.chamansahu.kuberlekh.ui.TransactionRow
import com.chamansahu.kuberlekh.ui.sourceLine
import com.chamansahu.kuberlekh.ui.theme.AppColors
import com.chamansahu.kuberlekh.ui.dayOf
import com.chamansahu.kuberlekh.ui.tour.TipCard
import com.chamansahu.kuberlekh.ui.tour.coachTarget
import com.chamansahu.kuberlekh.ui.tour.Tour
import com.chamansahu.kuberlekh.ui.timeOf

@Composable
fun HomeScreen(
    state: AppState,
    contentPadding: PaddingValues,
    onOpenReview: () -> Unit,
    onOpenInsights: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpen: (String) -> Unit = {},
) {
    val version = state.version
    val s = remember(version) { state.home() }
    // Worked out here: the LazyColumn body below isn't a composable context, so no remember() inside it.
    val showBackup = remember(version) { state.backupDue() && state.transactions().size >= 20 }
    val refunds = remember(version) { state.refundsOnTheWay() }
    val gaps = remember(version) { state.balanceGaps() }
    val showTip = remember(version) { state.tipVisible(Tour.Tip.HOME) && state.welcomeSeen() }
    val openFailedAt = remember(version) { state.openFailureAt() }
    val coach = com.chamansahu.kuberlekh.ui.tour.LocalCoachTargets.current
    val suggestReminder = remember(version) { !state.smsAllowed() && !state.reminderOn() && !state.reminderSuggestionDismissed() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = contentPadding.calculateTopPadding() + 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Header(s, onOpenInsights, onOpenSettings) }
        item { Box(Modifier.coachTarget(coach, "home.bars")) { DailyBars(s) } }
        // The saved data couldn't be opened, so the app started empty; the old file was kept aside.
        if (openFailedAt > 0) item {
            SectionCard(container = MaterialTheme.colorScheme.errorContainer) {
                Text("Your saved spends couldn't be opened", style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer)
                Text(
                    (if (state.openFailureKept()) "The app started empty so it keeps working. Your old data file is kept on this phone, not deleted. " else "The app started empty so it keeps working. ") +
                        "Please don't clear the app's data or uninstall it. To get your spends back: Settings → Restore from backup, " +
                        "then Settings → Bank SMS → Import last 6 months.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text("Since ${dayOf(openFailedAt)} · ${state.openFailureCause()}", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer)
                Row {
                    TextButton(onClick = onOpenSettings) { Text("Open Settings") }
                    TextButton(onClick = { state.dismissOpenFailure() }) { Text("Dismiss") }
                }
            }
        }
        if (showTip) item { TipCard(Tour.Tip.HOME) { state.dismissTip(Tour.Tip.HOME) } }
        if (s.toReviewCount > 0) item { Box(Modifier.coachTarget(coach, "home.review")) { ReviewBanner(s.toReviewCount, onOpenReview) } }
        // The balance in a bank SMS fell by more than the recorded spends: money left with no message.
        if (gaps.isNotEmpty()) item {
            SectionCard {
                Text(if (gaps.size == 1) "Spent with no SMS" else "${gaps.size} spends with no SMS",
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("Your bank's balance dropped by more than the spends recorded. Banks don't send SMS for every small payment.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                gaps.take(5).forEach { g ->
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(listOfNotNull(g.institution, "··" + g.accountLast4).joinToString(" "),
                                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text("Between ${dayOf(g.fromMillis)} and ${dayOf(g.toMillis)}", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(g.amount.format(), fontWeight = FontWeight.SemiBold)
                    }
                    Row {
                        TextButton(onClick = { state.addGap(g.id) }) { Text("Add as spend") }
                        TextButton(onClick = { state.ignoreGap(g.id) }) { Text("Ignore") }
                    }
                }
            }
        }
        // Shop said a refund is on its way; it counts only when the bank or card credit arrives.
        if (refunds.isNotEmpty()) item {
            SectionCard {
                Text(if (refunds.size == 1) "Refund on the way" else "${refunds.size} refunds on the way",
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("Not counted yet. Each one reduces your spending when the money reaches your bank or card.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                refunds.forEach { r ->
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(listOfNotNull(r.shop, r.detail).joinToString(" · ").ifBlank { "Refund" },
                                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text("Waiting for the credit until ${dayOf(r.waitUntilMillis)}", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("+" + r.amount.format(), color = AppColors.good, fontWeight = FontWeight.SemiBold)
                    }
                    Row {
                        r.forTransactionId?.let { id -> TextButton(onClick = { onOpen(id) }) { Text("Open order") } }
                        TextButton(onClick = { state.dismissRefund(r.id) }) { Text("Not coming") }
                    }
                }
            }
        }
        // Gentle nudges: no backup in 30 days (once there's something worth keeping), and a daily
        // reminder for people adding spends by hand (no SMS access).
        if (showBackup) item {
            SectionCard {
                val last = state.lastBackupAt()
                Text("Back up your data", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    (if (last == null) "You haven't saved a backup yet. " else "Last backup was over 30 days ago. ") +
                        "Everything lives only on this phone; a backup lets you restore it on a new one.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onOpenSettings) { Text("Back up now in Settings") }
            }
        }
        if (suggestReminder) item {
            SectionCard {
                Text("Adding spends by hand?", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("Turn on a daily reminder so nothing is missed.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row {
                    TextButton(onClick = onOpenSettings) { Text("Set a reminder in Settings") }
                    TextButton(onClick = { state.dismissReminderSuggestion() }) { Text("No thanks") }
                }
            }
        }
        if (s.topGroups.isNotEmpty()) item {
            SectionCard {
                Text("Top categories", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                s.topGroups.take(3).forEach { g ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Dot(AppColors.group(g.group))
                        Spacer(Modifier.width(10.dp))
                        Text(g.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text(g.total.format(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        if (s.recent.isEmpty()) item {
            SectionCard {
                Text("No spends yet", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Tap Me → Bank SMS to log bank and card spends automatically, or tap + to add cash by keypad or voice.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (s.recent.isNotEmpty()) item {
            SectionCard {
                Text("Recent", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                s.recent.forEach { t -> TransactionRow(t, "${sourceLine(t)} · ${timeOf(t.occurredAtMillis)}", Modifier.clickable { onOpen(t.id) }) }
            }
        }
    }
}

@Composable
private fun Header(s: HomeSummary, onOpenInsights: () -> Unit, onOpenSettings: () -> Unit) {
    val coach = com.chamansahu.kuberlekh.ui.tour.LocalCoachTargets.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).coachTarget(coach, "home.total").clickable(onClick = onOpenInsights)) {
                Text(s.monthLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(s.total.format(), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.ExtraBold)
            }
            var help by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
            Box(
                Modifier
                    .padding(end = 8.dp)
                    .size(36.dp)
                    .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable(onClickLabel = "Quick help") { help = true },
                contentAlignment = Alignment.Center,
            ) {
                Text("?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground)
            }
            if (help) com.chamansahu.kuberlekh.ui.settings.QuickHelpDialog(onDismiss = { help = false })
            Box(
                Modifier
                    .coachTarget(coach, "home.me")
                    .size(36.dp)
                    .background(MaterialTheme.colorScheme.onBackground, CircleShape)
                    .clickable(onClickLabel = "Open settings", onClick = onOpenSettings),
                contentAlignment = Alignment.Center,
            ) {
                Text("Me", color = MaterialTheme.colorScheme.background, style = MaterialTheme.typography.labelMedium)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val diff = s.savedVsLastMonth
            val less = diff.paise >= 0
            val chipColor = if (less) AppColors.good else AppColors.bad
            Text(
                (if (less) "${diff.format()} less" else "${Money(-diff.paise).format()} more") + " than last month",
                modifier = Modifier
                    .background(chipColor.copy(alpha = 0.12f), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 3.dp),
                color = chipColor,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text("${s.daysElapsed} days", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DailyBars(s: HomeSummary) {
    val max = (s.dailyTotals.maxOfOrNull { it.paise } ?: 0L).coerceAtLeast(1L)
    SectionCard {
        Row(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .semantics { contentDescription = "Daily spend this month, ${s.dailyTotals.size} days" },
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            s.dailyTotals.forEachIndexed { i, m ->
                val fraction = (m.paise.coerceAtLeast(0L).toFloat() / max).coerceIn(0.04f, 1f)
                val today = i == s.dailyTotals.lastIndex
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(fraction)
                        .background(
                            if (today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                            RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp),
                        ),
                )
            }
        }
    }
}

@Composable
private fun ReviewBanner(count: Int, onOpenReview: () -> Unit) {
    SectionCard(Modifier.clickable(onClick = onOpenReview), container = MaterialTheme.colorScheme.secondaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "$count to review",
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text("Review →", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
        }
    }
}

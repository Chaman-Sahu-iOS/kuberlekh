package com.chamansahu.kuberlekh.ui.tour

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chamansahu.kuberlekh.ui.SectionCard

/**
 * App tour: bubbles on Home the first time the main app opens ([CoachTour]), then a one-time tip at the top of
 * each main screen. Only "seen" flags are stored (no personal data). Settings → "Show the app tour
 * again" clears them.
 */
object Tour {
    private const val PREFS = "tour"
    private const val KEY_WELCOME = "welcome_seen"
    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun welcomeSeen(c: Context) = p(c).getBoolean(KEY_WELCOME, false)
    fun setWelcomeSeen(c: Context) = p(c).edit().putBoolean(KEY_WELCOME, true).apply()
    fun tipSeen(c: Context, key: String) = p(c).getBoolean("tip_$key", false)
    fun setTipSeen(c: Context, key: String) = p(c).edit().putBoolean("tip_$key", true).apply()
    fun reset(c: Context) = p(c).edit().clear().apply()

    /** The one-time tip on each screen. */
    enum class Tip(val title: String, val text: String) {
        HOME("Your month at a glance",
            "Spent this month vs the same days last month. Cards appear only when something needs you: review, a refund on the way, or a backup nudge. Tap any entry for details."),
        ACTIVITY("Review takes a minute",
            "The app asks only when it isn't sure. Pick a category or Keep / Delete once and it handles that payee by itself next time. Use search and filters to find anything."),
        ADD("Cash and money in hand",
            "Choose − Spent or + Received, type the amount, or tap Speak and say \"120 chai\" or \"500 mila Papa se\". Pick Yesterday or a date for older ones."),
        INSIGHTS("See where it went",
            "Move between months with ‹ ›. Tap a day, a donut slice, a category or a payee to see the entries behind it. Money received is shown but never lowers spending."),
        SPLIT("Split in three steps",
            "1. Add the people you share costs with. 2. Open any spend → Split this spend (only your share counts). 3. When they pay back by UPI, tap their name on the question here. Friend has KuberLekh? Pair once and send updates by WhatsApp or Quick Share."),
        DETAIL("Fix anything here",
            "Rename the payee for all payments, change the category, add a note, mark it Not a spend, or delete it (Undo appears right after). The app learns from each change."),
    }
}

private data class Page(val emoji: String, val title: String, val text: String)

private val pages = listOf(
    Page("₹", "Welcome to KuberLekh", "Apna hisaab, apne paas. Your spending, recorded from the bank SMS already on your phone."),
    Page("✓", "Automatic, with you in charge", "Bank, card and UPI messages become entries. A shop's message and the bank's are joined into one, with the real shop name."),
    Page("?", "It asks only when unsure", "New payee? No name in the SMS? Money from someone? It asks once in Review and remembers your answer."),
    Page("=", "Honest totals", "Only spends count, and only shop refunds reduce them. Money from friends, salary, your own transfers and card bills never change \"spent\"."),
    Page("🔒", "Private by design", "Everything stays on this phone, encrypted. No internet permission, no full SMS stored, no amounts in notifications."),
)

/** Full-screen welcome pages (no longer shown: replaced by the bubble tour on Home). [onDone] runs on Skip or after the last page. */
@Composable
fun WelcomeTour(onDone: () -> Unit) {
    var i by rememberSaveable { mutableStateOf(0) }
    BackHandler { if (i > 0) i-- else onDone() }
    val page = pages[i]
    val last = i == pages.lastIndex
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().padding(24.dp)) {
        if (!last) TextButton(onClick = onDone, modifier = Modifier.align(Alignment.TopEnd)) { Text("Skip") }
        Column(
            Modifier.align(Alignment.Center).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                Modifier.size(96.dp).background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.15f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text(page.emoji, fontSize = 40.sp, color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold) }
            Text(page.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onBackground)
            Text(page.text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.semantics { contentDescription = "Page ${i + 1} of ${pages.size}" },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pages.indices.forEach { k ->
                    Box(Modifier.size(width = if (k == i) 20.dp else 8.dp, height = 8.dp).background(
                        if (k == i) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(4.dp),
                    ))
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (i > 0) TextButton(onClick = { i-- }) { Text("Back") } else Spacer(Modifier.width(1.dp))
                Spacer(Modifier.weight(1f))
                Button(onClick = { if (last) onDone() else i++ }) { Text(if (last) "Start" else "Next") }
            }
        }
    }
}

/** A dismissible tip card shown once at the top of a screen. */
@Composable
fun TipCard(tip: Tour.Tip, onGotIt: () -> Unit) {
    SectionCard(container = MaterialTheme.colorScheme.secondary.copy(alpha = 0.10f)) {
        Text("Tip · ${tip.title}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        Text(tip.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
        Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onGotIt) { Text("Got it") }
        }
    }
}

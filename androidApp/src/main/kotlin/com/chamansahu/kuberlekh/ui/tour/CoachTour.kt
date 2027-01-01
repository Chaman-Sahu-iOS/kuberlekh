package com.chamansahu.kuberlekh.ui.tour

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * The app tour: when you first reach Home, the screen dims and a bubble points at each part in turn
 * ("This month so far", the tabs, "Me"…). Next / Skip, or tap anywhere for the next one.
 * Replayed from Settings → "Show the app tour again". Only a "seen" flag is stored.
 */
class CoachTargets {
    /** Where each part is on screen (root coordinates), filled by [coachTarget]. */
    val rects = mutableStateMapOf<String, Rect>()
}

val LocalCoachTargets = staticCompositionLocalOf { CoachTargets() }

/** Marks a part of the screen the tour can point at. */
fun Modifier.coachTarget(targets: CoachTargets, id: String): Modifier =
    onGloballyPositioned { targets.rects[id] = it.boundsInRoot() }

private data class CoachStep(val target: String, val title: String, val text: String)

private val homeSteps = listOf(
    CoachStep("home.total", "Your month so far",
        "What you've spent this month, against the same days last month. Tap it to open Insights."),
    CoachStep("home.bars", "Day by day", "One bar per day of the month; today is the dark one."),
    CoachStep("home.review", "To review",
        "The app asks only when it isn't sure: a new payee, no name in the SMS, money from someone. Answer once and it remembers."),
    CoachStep("tab.activity", "Activity",
        "Every entry by day, with search and filters. Review cards sit on top. Tap any entry to fix it."),
    CoachStep("tab.add", "Add",
        "Cash or money received: type the amount, or say “120 chai” or “500 mila Papa se”. Pick Yesterday for older ones."),
    CoachStep("tab.split", "Split",
        "Split a bill with friends: tap \"Split this spend\" on any spend, only your share counts. Settle up, send a summary, or sync with their KuberLekh, no internet needed."),
    CoachStep("tab.insights", "Insights", "Where your money went: categories, payees, how you paid, month by month."),
    CoachStep("home.me", "Me", "Settings: bank SMS, backups, app lock, daily reminder, your categories and analytics."),
)

@Composable
fun CoachTour(targets: CoachTargets, onDone: () -> Unit) {
    // Only the parts that are on screen now (e.g. no review banner when nothing waits).
    val steps = homeSteps.filter { targets.rects[it.target]?.let { r -> r.width > 0f && r.height > 0f } == true }
    if (steps.isEmpty()) return
    var index by rememberSaveable { mutableIntStateOf(0) }
    val step = steps[index.coerceIn(0, steps.lastIndex)]
    val r = targets.rects[step.target] ?: return
    val last = index >= steps.lastIndex
    fun next() { if (last) onDone() else index++ }
    BackHandler { onDone() }

    val saffron = MaterialTheme.colorScheme.secondary
    val density = LocalDensity.current
    val pad = with(density) { 8.dp.toPx() }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            // Taps anywhere move on; nothing underneath can be pressed during the tour.
            .pointerInput(index) { detectTapGestures { next() } },
    ) {
        Canvas(Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)) {
            drawRect(Color.Black.copy(alpha = 0.62f))
            val tl = Offset(r.left - pad, r.top - pad)
            val sz = Size(r.width + 2 * pad, r.height + 2 * pad)
            val corner = CornerRadius(16.dp.toPx())
            drawRoundRect(Color.Transparent, tl, sz, corner, blendMode = BlendMode.Clear)
            drawRoundRect(saffron, tl, sz, corner, style = Stroke(2.5.dp.toPx()))
        }

        // The bubble goes below the part when it's in the top half, above it otherwise.
        val screenH = with(density) { maxHeight.toPx() }
        val below = r.center.y < screenH / 2
        val bubble = Modifier
            .padding(horizontal = 16.dp)
            .widthIn(max = 420.dp)
            .fillMaxWidth()
        if (below) {
            Box(Modifier.align(Alignment.TopCenter).padding(top = with(density) { (r.bottom + pad + 12f).toDp() })) {
                Bubble(step, index, steps.size, last, saffron, bubble, onSkip = onDone, onNext = ::next)
            }
        } else {
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = with(density) { (screenH - r.top + pad + 12f).toDp() })) {
                Bubble(step, index, steps.size, last, saffron, bubble, onSkip = onDone, onNext = ::next)
            }
        }
    }
}

@Composable
private fun Bubble(
    step: CoachStep, index: Int, count: Int, last: Boolean, accent: Color, modifier: Modifier,
    onSkip: () -> Unit, onNext: () -> Unit,
) {
    Card(
        modifier.semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(step.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = accent)
            Text(step.text, style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${index + 1} of $count", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                if (!last) TextButton(onClick = onSkip) { Text("Skip") }
                Button(onClick = onNext) { Text(if (last) "Got it" else "Next") }
            }
        }
    }
}

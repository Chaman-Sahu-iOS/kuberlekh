package com.chamansahu.kuberlekh.ui.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chamansahu.kuberlekh.core.insights.MonthReport
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.ui.AppState
import com.chamansahu.kuberlekh.ui.SectionCard
import com.chamansahu.kuberlekh.ui.TransactionRow
import com.chamansahu.kuberlekh.ui.dayOf
import com.chamansahu.kuberlekh.ui.sourceLine
import com.chamansahu.kuberlekh.ui.theme.AppColors
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Donut of the month's spending by group. Tap a slice to open that group's categories below.
 * Colours match the group dots in the list, so the list doubles as the legend.
 */
@Composable
fun SpendDonut(r: MonthReport, selected: String?, onPick: (String) -> Unit) {
    val total = r.groups.sumOf { it.total.paise }.coerceAtLeast(1L)
    val gap = if (r.groups.size > 1) 1.5f else 0f
    val slices = run {
        var start = -90f
        r.groups.map { g ->
            val sweep = 360f * g.total.paise / total
            Triple(g, start, sweep).also { start += sweep }
        }
    }
    val sel = r.groups.firstOrNull { it.group == selected }
    Box(
        Modifier.fillMaxWidth().height(190.dp).semantics {
            contentDescription = "Spending by group: " + r.groups.joinToString { "${it.name} ${it.total.format()}" }
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            Modifier.size(180.dp).pointerInput(slices, selected) {
                detectTapGestures { p ->
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val d = hypot(p.x - c.x, p.y - c.y)
                    if (d < size.width * 0.28f || d > size.width / 2f) return@detectTapGestures
                    // Angle from 12 o'clock, clockwise, 0..360.
                    val a = ((Math.toDegrees(atan2((p.y - c.y).toDouble(), (p.x - c.x).toDouble())).toFloat() + 90f) + 360f) % 360f
                    slices.firstOrNull { (_, s, w) -> a >= s + 90f && a < s + 90f + w }?.let { onPick(it.first.group) }
                }
            },
        ) {
            val stroke = size.minDimension * 0.17f
            val inset = stroke / 2 + 4f
            slices.forEach { (g, start, sweep) ->
                val on = selected == null || selected == g.group
                drawArc(
                    color = AppColors.group(g.group).copy(alpha = if (on) 1f else 0.35f),
                    startAngle = start + gap / 2, sweepAngle = (sweep - gap).coerceAtLeast(0.5f), useCenter = false,
                    topLeft = Offset(inset, inset), size = Size(size.width - 2 * inset, size.height - 2 * inset),
                    style = Stroke(width = if (selected == g.group) stroke * 1.15f else stroke),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(sel?.name ?: "Spent", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text((sel?.total ?: r.total).format(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (sel != null) Text("${sel.total.paise * 100 / total}%", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Running total through the month, this month (solid) against the month before (dashed),
 * so you can see whether you're ahead or behind on any day.
 */
@Composable
fun PaceCard(r: MonthReport) {
    if (r.daily.isEmpty()) return
    val primary = MaterialTheme.colorScheme.primary
    val grey = MaterialTheme.colorScheme.outline
    fun cumulative(list: List<Long>): List<Long> { var a = 0L; return list.map { a += it.coerceAtLeast(0); a } }
    val now = cumulative(r.daily.map { it.total.paise })
    val before = cumulative(r.previousDaily.map { it.paise })
    val day = r.daily.size
    val thisSoFar = Money(now.last())
    val lastSameDay = Money(before.getOrNull(minOf(day, before.size) - 1) ?: 0L)
    val xDays = maxOf(r.daysInMonth, before.size).coerceAtLeast(2)
    val yMax = maxOf(now.maxOrNull() ?: 0L, before.maxOrNull() ?: 0L).coerceAtLeast(1L)

    SectionCard {
        Text("Spending pace", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Canvas(
            Modifier.fillMaxWidth().height(140.dp).semantics {
                contentDescription = "Running total: ${thisSoFar.format()} by day $day, ${lastSameDay.format()} by the same day last month"
            },
        ) {
            fun pt(i: Int, v: Long) = Offset(size.width * i / (xDays - 1), size.height - size.height * 0.92f * v / yMax)
            // Baseline
            drawLine(grey.copy(alpha = 0.4f), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            fun line(values: List<Long>, color: Color, dashed: Boolean) {
                if (values.isEmpty()) return
                val path = Path().apply { values.forEachIndexed { i, v -> val p = pt(i, v); if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
                drawPath(path, color, style = Stroke(
                    width = (if (dashed) 1.5f else 2.5f).dp.toPx(), cap = StrokeCap.Round,
                    pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null,
                ))
            }
            line(before, grey, dashed = true)
            line(now, primary, dashed = false)
            drawCircle(primary, 4.dp.toPx(), pt(now.size - 1, now.last()))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Legend(primary, "This month", dashed = false)
            Spacer(Modifier.width(16.dp))
            Legend(grey, "Last month", dashed = true)
        }
        val diff = thisSoFar - lastSameDay
        Text(
            when {
                !r.isCurrentMonth -> "Whole month: ${thisSoFar.format()} vs ${lastSameDay.format()} the month before."
                diff.paise > 0 -> "By day $day you've spent ${diff.format()} more than by the same day last month."
                diff.paise < 0 -> "By day $day you've spent ${Money(-diff.paise).format()} less than by the same day last month."
                else -> "Same as by this day last month."
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (diff.paise > 0) AppColors.bad else AppColors.good,
        )
        if (r.isCurrentMonth && day >= 7 && day < r.daysInMonth) {
            val projected = Money(thisSoFar.paise * r.daysInMonth / day)
            Hint("At this pace, about ${projected.format()} by month end (a rough guide, not a forecast).")
        }
    }
}

@Composable
private fun Legend(color: Color, label: String, dashed: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.width(18.dp).height(8.dp)) {
            drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx(),
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6f, 4f)) else null)
        }
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One bar per day; tap a day to see what was spent on it. */
@Composable
fun DayByDayCard(r: MonthReport, state: AppState, selectedDay: Int?, onPick: (Int?) -> Unit, onOpen: (String) -> Unit) {
    if (r.daily.isEmpty()) return
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    val max = (r.daily.maxOf { it.total.paise }).coerceAtLeast(1L)
    val n = r.daysInMonth
    val busiest = r.daily.maxByOrNull { it.total.paise }?.takeIf { it.total.paise > 0 }
    val noSpend = r.daily.count { it.total.paise <= 0 }

    SectionCard {
        Text("Day by day", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Canvas(
            Modifier.fillMaxWidth().height(110.dp)
                .semantics { contentDescription = "Daily spending; tap a day for its entries" }
                .pointerInput(n, r.daily.size, selectedDay) {
                    detectTapGestures { p ->
                        val day = (p.x / (size.width.toFloat() / n)).toInt() + 1
                        if (day in 1..r.daily.size) onPick(if (selectedDay == day) null else day)
                    }
                },
        ) {
            val slot = size.width / n
            val w = (slot * 0.66f).coerceAtLeast(2f)
            for (i in 0 until n) {
                val x = i * slot + (slot - w) / 2
                val d = r.daily.getOrNull(i)
                if (d == null) { // future day
                    drawRoundRect(track, Offset(x, size.height - 3.dp.toPx()), Size(w, 3.dp.toPx()), CornerRadius(2f))
                    continue
                }
                val h = (size.height * d.total.paise.coerceAtLeast(0) / max).coerceAtLeast(3.dp.toPx())
                val on = selectedDay == null || selectedDay == d.day
                drawRoundRect(
                    if (d.total.paise > 0) primary.copy(alpha = if (on) 1f else 0.3f) else track,
                    Offset(x, size.height - h), Size(w, h), CornerRadius(3f),
                )
            }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf(1, 8, 15, 22, 29).filter { it <= n }.forEach {
                Text("$it", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val sel = selectedDay?.let { d -> r.daily.getOrNull(d - 1) }
        if (sel != null) {
            Text("${sel.day} ${monthShort(r)}: ${sel.total.format()}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            if (sel.transactionIds.isEmpty()) Hint("No spends this day.")
            sel.transactionIds.mapNotNull { state.transaction(it) }.forEach { t ->
                TransactionRow(t, "${dayOf(t.occurredAtMillis)} · ${sourceLine(t)}", Modifier.clickable { onOpen(t.id) })
            }
        } else {
            Text(
                listOfNotNull(
                    busiest?.let { "Busiest: ${it.day} ${monthShort(r)} (${it.total.format()})" },
                    if (noSpend > 0) "$noSpend no-spend ${if (noSpend == 1) "day" else "days"}" else null,
                ).joinToString(" · ").ifEmpty { "No spends yet." },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Hint("Tap a day to see its entries.")
        }
    }
}

/** The month's five largest single spends. */
@Composable
fun BiggestSpendsCard(r: MonthReport, state: AppState, onOpen: (String) -> Unit) {
    val list = r.biggestSpendIds.mapNotNull { state.transaction(it) }
    if (list.isEmpty()) return
    SectionCard {
        Text("Biggest spends", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            list.forEach { t ->
                TransactionRow(t, "${dayOf(t.occurredAtMillis)} · ${sourceLine(t)}", Modifier.clickable { onOpen(t.id) })
            }
        }
        val share = list.sumOf { it.myShare.paise } * 100 / r.total.paise.coerceAtLeast(1L)
        if (r.total.paise > 0) Hint("These ${list.size} are ${share.coerceAtMost(100)}% of the month's spending.")
    }
}

private fun monthShort(r: MonthReport) = r.label.take(3)

@Composable
private fun Hint(text: String) =
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

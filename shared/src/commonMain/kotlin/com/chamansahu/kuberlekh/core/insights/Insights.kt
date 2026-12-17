package com.chamansahu.kuberlekh.core.insights

import com.chamansahu.kuberlekh.core.REVIEW_WINDOW_DAYS

import com.chamansahu.kuberlekh.core.categorize.CategoryCatalog
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.Transaction
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.core.model.TxnStatus

data class GroupSpend(val group: String, val name: String, val total: Money)

data class HomeSummary(
    val monthLabel: String,
    val total: Money,
    val previousMonthToDate: Money,
    /** One entry per day of the month so far (index 0 = 1st). */
    val dailyTotals: List<Money>,
    val topGroups: List<GroupSpend>,
    val toReviewCount: Int,
    val recent: List<Transaction>,
    val daysElapsed: Int,
) {
    /** Positive = spending less than last month by this point. */
    val savedVsLastMonth: Money get() = previousMonthToDate - total
}

/** All spend maths lives here, once, so both apps show identical numbers. */
object Insights {

    /** Net effect of one transaction on spend: spends add your share, refunds subtract it, the rest is ignored. */
    fun spendEffect(t: Transaction): Money = when {
        t.status == TxnStatus.IGNORED -> Money.ZERO
        t.kind == TxnKind.SPEND -> t.myShare
        t.kind == TxnKind.REFUND -> Money(-t.myShare.paise)
        else -> Money.ZERO
    }

    fun total(txns: List<Transaction>, from: Long, until: Long): Money =
        txns.filter { it.occurredAtMillis in from until until }.fold(Money.ZERO) { acc, t -> acc + spendEffect(t) }

    fun home(txns: List<Transaction>, nowMillis: Long, offsetMinutes: Int, recentCount: Int = 5): HomeSummary {
        val today = CalendarMath.localDate(nowMillis, offsetMinutes)
        val monthStartDate = LocalDate(today.year, today.month, 1)
        val monthStart = CalendarMath.startOf(monthStartDate, offsetMinutes)
        val tomorrowStart = CalendarMath.startOf(today, offsetMinutes) + 86_400_000L

        val prevStartDate = CalendarMath.addMonths(monthStartDate, -1)
        val prevStart = CalendarMath.startOf(prevStartDate, offsetMinutes)
        val prevDays = CalendarMath.daysInMonth(prevStartDate.year, prevStartDate.month)
        val prevSameDayEnd = prevStart + minOf(today.day, prevDays) * 86_400_000L

        val thisMonth = txns.filter { it.occurredAtMillis in monthStart until tomorrowStart }
        val daily = MutableList(today.day) { Money.ZERO }
        for (t in thisMonth) {
            val idx = CalendarMath.localDate(t.occurredAtMillis, offsetMinutes).day - 1
            if (idx in daily.indices) daily[idx] = daily[idx] + spendEffect(t)
        }

        val groups = thisMonth
            .groupBy { CategoryCatalog.groupOf(it.categoryId) }
            .map { (g, list) -> GroupSpend(g, CategoryCatalog.groupNames[g] ?: g, list.fold(Money.ZERO) { a, t -> a + spendEffect(t) }) }
            .filter { it.total.paise > 0 }
            .sortedByDescending { it.total }

        return HomeSummary(
            monthLabel = "${CalendarMath.MONTH_NAMES[today.month - 1]} ${today.year}",
            total = thisMonth.fold(Money.ZERO) { a, t -> a + spendEffect(t) },
            previousMonthToDate = total(txns, prevStart, prevSameDayEnd),
            dailyTotals = daily,
            topGroups = groups,
            toReviewCount = txns.count { it.needsReview && it.occurredAtMillis >= nowMillis - REVIEW_WINDOW_DAYS * 86_400_000L },
            recent = txns.filter { it.status != TxnStatus.IGNORED }.sortedByDescending { it.occurredAtMillis }.take(recentCount),
            daysElapsed = today.day,
        )
    }
}

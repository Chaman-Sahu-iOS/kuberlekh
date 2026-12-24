package com.chamansahu.kuberlekh.core.insights

import com.chamansahu.kuberlekh.core.categorize.Categories
import com.chamansahu.kuberlekh.core.categorize.CategoryCatalog
import com.chamansahu.kuberlekh.core.model.Direction
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.Transaction
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.core.model.TxnStatus

/** One category group in a month, with the same group last month for comparison. */
data class GroupLine(
    val group: String,
    val name: String,
    val total: Money,
    val previous: Money,
    /** Categories inside the group, biggest first ("Groceries" → daily needs, quick apps). */
    val categories: List<CategoryLine>,
) {
    val change: Money get() = total - previous
}

data class CategoryLine(
    val categoryId: String?,
    val name: String,
    val total: Money,
    /** Entries behind this line, latest first (tap a line in Insights to see them). */
    val transactionIds: List<String> = emptyList(),
)

data class MerchantLine(val name: String, val total: Money, val count: Int, val transactionIds: List<String>)

data class ModeLine(val label: String, val total: Money, val count: Int)

data class DayLine(val day: Int, val total: Money, val transactionIds: List<String>)

data class MonthTotal(val label: String, val year: Int, val month: Int, val total: Money)

data class MonthReport(
    val year: Int,
    val month: Int,
    val label: String,
    val isCurrentMonth: Boolean,
    val total: Money,
    /** Last month: up to the same day for the current month, the whole month otherwise. */
    val previousTotal: Money,
    val previousLabel: String,
    val spendCount: Int,
    val groups: List<GroupLine>,
    val trend: List<MonthTotal>,
    val topMerchants: List<MerchantLine>,
    val byMode: List<ModeLine>,
    /** Average spend per day so far (current month) or per day of the month (past months). */
    val perDay: Money,
    /** Money that came in (not refunds), by "Money in" category; never part of [total]. */
    val moneyIn: List<CategoryLine> = emptyList(),
    /** Money in from others (excludes your own accounts and card bill payments). */
    val moneyInTotal: Money = Money.ZERO,
    /** Spending on each day of this month (index 0 = the 1st); days after today are absent. */
    val daily: List<DayLine> = emptyList(),
    /** Spending on each day of the month before (whole month), for the pace chart. */
    val previousDaily: List<Money> = emptyList(),
    /** Number of days in this month. */
    val daysInMonth: Int = 30,
    /** The month's biggest single spends, largest first. */
    val biggestSpendIds: List<String> = emptyList(),
) {
    val change: Money get() = total - previousTotal
}

/**
 * The Insights screen's numbers, for any month. Same rules as Home: spends add your share,
 * refunds subtract, transfers / card bills / income / "not a spend" don't count.
 */
object MonthInsights {

    fun report(
        txns: List<Transaction>,
        year: Int,
        month: Int,
        nowMillis: Long,
        offsetMinutes: Int,
        trendMonths: Int = 6,
        topMerchantCount: Int = 5,
    ): MonthReport {
        val today = CalendarMath.localDate(nowMillis, offsetMinutes)
        val isCurrent = today.year == year && today.month == month
        val start = LocalDate(year, month, 1)
        val from = CalendarMath.startOf(start, offsetMinutes)
        val days = CalendarMath.daysInMonth(year, month)
        val until = if (isCurrent) CalendarMath.startOf(today, offsetMinutes) + DAY else from + days * DAY

        val prevStart = CalendarMath.addMonths(start, -1)
        val prevFrom = CalendarMath.startOf(prevStart, offsetMinutes)
        val prevDays = CalendarMath.daysInMonth(prevStart.year, prevStart.month)
        val prevUntil = if (isCurrent) prevFrom + minOf(today.day, prevDays) * DAY else prevFrom + prevDays * DAY

        val counted = txns.filter { it.status != TxnStatus.IGNORED && Insights.spendEffect(it).paise != 0L }
        val inMonth = counted.filter { it.occurredAtMillis in from until until }
        val inPrev = counted.filter { it.occurredAtMillis in prevFrom until prevUntil }

        fun sum(list: List<Transaction>) = list.fold(Money.ZERO) { a, t -> a + Insights.spendEffect(t) }

        val prevByGroup = inPrev.groupBy { CategoryCatalog.groupOf(it.categoryId) }.mapValues { sum(it.value) }
        val groups = inMonth.groupBy { CategoryCatalog.groupOf(it.categoryId) }.map { (g, list) ->
            GroupLine(
                group = g,
                name = CategoryCatalog.groupNames[g] ?: g,
                total = sum(list),
                previous = prevByGroup[g] ?: Money.ZERO,
                categories = list.groupBy { it.categoryId }
                    .map { (c, l) -> CategoryLine(c, if (c == null) "Uncategorised" else CategoryCatalog.info(c).short, sum(l), l.sortedByDescending { it.occurredAtMillis }.map { it.id }) }
                    .filter { it.total.paise > 0 }
                    .sortedByDescending { it.total },
            )
        }.filter { it.total.paise > 0 }.sortedByDescending { it.total }

        val trend = (trendMonths - 1 downTo 0).map { back ->
            val d = CalendarMath.addMonths(start, -back)
            val f = CalendarMath.startOf(d, offsetMinutes)
            val u = f + CalendarMath.daysInMonth(d.year, d.month) * DAY
            MonthTotal(CalendarMath.MONTH_NAMES[d.month - 1].take(3), d.year, d.month, sum(counted.filter { it.occurredAtMillis in f until u }))
        }

        val merchants = inMonth.filter { it.kind == TxnKind.SPEND }
            .groupBy { (it.merchant ?: "Unknown payee").substringBefore(" · ") }
            .map { (name, list) -> MerchantLine(name, sum(list), list.size, list.sortedByDescending { it.occurredAtMillis }.map { it.id }) }
            .sortedByDescending { it.total }
            .take(topMerchantCount)

        val modes = inMonth.filter { it.kind == TxnKind.SPEND }
            .groupBy { modeLabel(it.mode) }
            .map { (label, list) -> ModeLine(label, sum(list), list.size) }
            .sortedByDescending { it.total }

        val credits = txns.filter {
            it.status != TxnStatus.IGNORED && it.direction == Direction.CREDIT && it.kind != TxnKind.REFUND &&
                it.occurredAtMillis in from until until
        }
        fun add(list: List<Transaction>) = list.fold(Money.ZERO) { a, t -> a + t.myShare }
        val moneyIn = credits.groupBy { it.categoryId?.takeIf { c -> CategoryCatalog.isMoneyIn(c) } }
            .map { (c, l) -> CategoryLine(c, if (c == null) "Not sorted yet" else CategoryCatalog.info(c).short, add(l), l.sortedByDescending { it.occurredAtMillis }.map { it.id }) }
            .sortedByDescending { it.total }
        val moneyInTotal = add(credits.filter { it.categoryId != Categories.IN_OWN && it.categoryId != Categories.IN_CARD && it.kind == TxnKind.INCOME })

        val daysCounted0 = if (isCurrent) today.day else days
        val byDay = inMonth.groupBy { ((it.occurredAtMillis - from) / DAY).toInt() }
        val daily = (0 until daysCounted0).map { i ->
            val l = byDay[i].orEmpty()
            DayLine(i + 1, sum(l), l.sortedByDescending { Insights.spendEffect(it).paise }.map { it.id })
        }
        val prevAll = counted.filter { it.occurredAtMillis in prevFrom until prevFrom + prevDays * DAY }
            .groupBy { ((it.occurredAtMillis - prevFrom) / DAY).toInt() }
        val previousDaily = (0 until prevDays).map { sum(prevAll[it].orEmpty()) }
        val biggest = inMonth.filter { it.kind == TxnKind.SPEND }
            .sortedByDescending { Insights.spendEffect(it).paise }.take(5).map { it.id }

        val total = sum(inMonth)
        val daysCounted = if (isCurrent) today.day else days
        return MonthReport(
            year = year, month = month,
            label = "${CalendarMath.MONTH_NAMES[month - 1]} $year",
            isCurrentMonth = isCurrent,
            total = total,
            previousTotal = sum(inPrev),
            previousLabel = CalendarMath.MONTH_NAMES[prevStart.month - 1] + if (isCurrent) " (same days)" else "",
            spendCount = inMonth.count { it.kind == TxnKind.SPEND },
            groups = groups,
            trend = trend,
            topMerchants = merchants,
            byMode = modes,
            perDay = Money(total.paise / daysCounted.coerceAtLeast(1)),
            moneyIn = moneyIn,
            moneyInTotal = moneyInTotal,
            daily = daily,
            previousDaily = previousDaily,
            daysInMonth = days,
            biggestSpendIds = biggest,
        )
    }

    fun modeLabel(mode: PaymentMode): String = when (mode) {
        PaymentMode.UPI -> "UPI"
        PaymentMode.CREDIT_CARD -> "Credit card"
        PaymentMode.DEBIT_CARD -> "Debit card"
        PaymentMode.NETBANKING -> "Bank transfer"
        PaymentMode.WALLET -> "Wallets & meal cards"
        PaymentMode.CASH -> "Cash"
        PaymentMode.UNKNOWN -> "Bank account"
    }

    private const val DAY = 86_400_000L
}

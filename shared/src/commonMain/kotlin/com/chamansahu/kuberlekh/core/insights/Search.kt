package com.chamansahu.kuberlekh.core.insights

import com.chamansahu.kuberlekh.core.categorize.CategoryCatalog
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.Transaction
import com.chamansahu.kuberlekh.core.model.TxnStatus

/** What the Activity search box and filter chips ask for. Everything null/empty = no filter. */
data class TransactionFilter(
    /** Words or an amount: matches payee, note, bank/app, category, account ··1234, or the amount ("240"). */
    val text: String = "",
    /** A month (year to month 1–12), or null for all time. */
    val yearMonth: Pair<Int, Int>? = null,
    /** A category group ("food", "groceries"...). */
    val group: String? = null,
    /** A payment method label from [MonthInsights.modeLabel] ("UPI", "Cash"...). */
    val modeLabel: String? = null,
    /** Show only what was marked "not a spend" (to find and bring something back). */
    val onlyNotSpends: Boolean = false,
) {
    val isActive: Boolean get() = text.isNotBlank() || yearMonth != null || group != null || modeLabel != null || onlyNotSpends
}

data class SearchResult(val transactions: List<Transaction>, val spendTotal: Money)

object Search {

    fun run(txns: List<Transaction>, f: TransactionFilter, offsetMinutes: Int): SearchResult {
        val words = f.text.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val list = txns.asSequence()
            .filter { if (f.onlyNotSpends) it.status == TxnStatus.IGNORED else it.status != TxnStatus.IGNORED }
            .filter { t ->
                f.yearMonth == null || CalendarMath.localDate(t.occurredAtMillis, offsetMinutes).let { d -> d.year == f.yearMonth.first && d.month == f.yearMonth.second }
            }
            .filter { f.group == null || CategoryCatalog.groupOf(it.categoryId) == f.group }
            .filter { f.modeLabel == null || MonthInsights.modeLabel(it.mode) == f.modeLabel }
            .filter { t -> words.all { w -> matches(t, w) } }
            .sortedByDescending { it.occurredAtMillis }
            .toList()
        val total = list.fold(Money.ZERO) { a, t -> a + Insights.spendEffect(t.copy(status = TxnStatus.CONFIRMED)) }
        return SearchResult(list, total)
    }

    private fun matches(t: Transaction, w: String): Boolean {
        val amount = w.removePrefix("₹").removePrefix("rs").replace(",", "")
        if (amount.isNotEmpty() && amount.all { it.isDigit() || it == '.' } && amount.any { it.isDigit() }) {
            val rupees = t.amount.paise / 100
            val paiseText = (t.amount.paise / 100.0).toString()
            if (rupees.toString() == amount || paiseText == amount || paiseText.removeSuffix(".0") == amount) return true
            if (t.accountLast4 != null && t.accountLast4 == amount) return true
        }
        val hay = listOfNotNull(
            t.merchant, t.note, t.institution, t.reference,
            CategoryCatalog.info(t.categoryId).name.takeIf { t.categoryId != null },
            CategoryCatalog.info(t.categoryId).short.takeIf { t.categoryId != null },
            MonthInsights.modeLabel(t.mode),
        ).joinToString(" ").lowercase()
        return w in hay
    }
}

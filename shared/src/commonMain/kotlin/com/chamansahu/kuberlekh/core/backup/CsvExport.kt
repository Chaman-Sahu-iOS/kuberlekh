package com.chamansahu.kuberlekh.core.backup

import com.chamansahu.kuberlekh.core.categorize.CategoryCatalog
import com.chamansahu.kuberlekh.core.insights.CalendarMath
import com.chamansahu.kuberlekh.core.insights.MonthInsights
import com.chamansahu.kuberlekh.core.model.Direction
import com.chamansahu.kuberlekh.core.model.Transaction
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.core.model.TxnStatus

/**
 * Spreadsheet export (opens in Excel, Google Sheets, Numbers). Not encrypted: the app warns
 * before saving. "Not a spend" items are left out; latest first.
 */
object CsvExport {
    val HEADER = listOf(
        "Date", "Time", "Payee", "Amount (INR)", "Debit/Credit", "Type", "Category", "Group",
        "Paid with", "Bank/App", "Account", "Note", "Reference", "Status",
    )

    fun transactions(txns: List<Transaction>, offsetMinutes: Int): String {
        val sb = StringBuilder()
        sb.append('\uFEFF') // BOM so Excel reads ₹ and Hindi names as UTF-8
        sb.append(HEADER.joinToString(",") { cell(it) }).append("\r\n")
        txns.filter { it.status != TxnStatus.IGNORED }
            .sortedByDescending { it.occurredAtMillis }
            .forEach { t -> sb.append(row(t, offsetMinutes).joinToString(",") { cell(it) }).append("\r\n") }
        return sb.toString()
    }

    fun row(t: Transaction, offsetMinutes: Int): List<String> {
        val d = CalendarMath.localDate(t.occurredAtMillis, offsetMinutes)
        val minuteOfDay = ((t.occurredAtMillis + offsetMinutes * 60_000L).mod(86_400_000L) / 60_000L).toInt()
        val cat = t.categoryId?.let { CategoryCatalog.info(it) }
        return listOf(
            "${d.year}-${pad(d.month)}-${pad(d.day)}",
            "${pad(minuteOfDay / 60)}:${pad(minuteOfDay % 60)}",
            t.merchant ?: "",
            rupees(t.amount.paise),
            if (t.direction == Direction.DEBIT) "Debit" else "Credit",
            kindLabel(t.kind),
            cat?.short ?: "",
            cat?.let { CategoryCatalog.groupNames[it.group] } ?: "",
            MonthInsights.modeLabel(t.mode),
            t.institution ?: "",
            t.accountLast4?.let { "··$it" } ?: "",
            t.note ?: "",
            t.reference ?: "",
            if (t.status == TxnStatus.CONFIRMED) "Confirmed" else "To review",
        )
    }

    fun kindLabel(k: TxnKind) = when (k) {
        TxnKind.SPEND -> "Spend"
        TxnKind.REFUND -> "Refund"
        TxnKind.TRANSFER -> "Transfer"
        TxnKind.CARD_BILL_PAYMENT -> "Card bill"
        TxnKind.INCOME -> "Income"
        TxnKind.UNKNOWN -> "Other"
    }

    /** "240.50" — plain number so spreadsheets can sum it. */
    fun rupees(paise: Long): String {
        val abs = if (paise < 0) -paise else paise
        return (if (paise < 0) "-" else "") + "${abs / 100}.${pad((abs % 100).toInt())}"
    }

    /**
     * Quotes when needed, and stops spreadsheet formula injection: a payee or note that starts with
     * = + - @ (or tab/CR) would run as a formula, so it gets a leading apostrophe.
     */
    fun cell(v: String): String {
        val safe = if (v.isNotEmpty() && v[0] in "=+-@\t\r" && !isNumber(v)) "'$v" else v
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    private fun isNumber(v: String) = Regex("^-?\\d+(\\.\\d+)?$").matches(v)
    private fun pad(n: Int) = n.toString().padStart(2, '0')
}

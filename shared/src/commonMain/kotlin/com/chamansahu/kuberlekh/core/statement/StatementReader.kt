package com.chamansahu.kuberlekh.core.statement

import com.chamansahu.kuberlekh.core.insights.CalendarMath
import com.chamansahu.kuberlekh.core.insights.LocalDate
import com.chamansahu.kuberlekh.core.model.Direction
import com.chamansahu.kuberlekh.core.model.Money

/** One line of a bank statement: a single money movement. */
data class StatementRow(
    /** Local noon of the transaction (or value) date: statements carry no time. */
    val atMillis: Long,
    val day: LocalDate,
    val description: String,
    val amount: Money,
    val direction: Direction,
    val balance: Money?,
    val reference: String?,
)

/** What a statement file held, ready to compare with the app's entries. */
data class StatementParse(val rows: List<StatementRow>, val skippedLines: Int, val problem: String? = null)

/**
 * Reads a bank statement exported as a table (CSV, or an Excel sheet turned into rows of cells by the
 * app). Banks name their columns differently, so the header row is found by its words: a date column,
 * a narration column, and either Withdrawal/Debit + Deposit/Credit columns, or one Amount column with a
 * Dr/Cr marker. Lines above the header (name, address, account details) are skipped and never kept.
 */
object StatementReader {

    fun read(table: List<List<String>>, offsetMinutes: Int): StatementParse {
        val headerAt = table.indexOfFirst { row -> Columns.of(row) != null }
        if (headerAt < 0) return StatementParse(emptyList(), table.size, "No header row with a date and amount columns was found.")
        val cols = Columns.of(table[headerAt])!!
        val rows = ArrayList<StatementRow>(); var skipped = 0
        for (r in table.drop(headerAt + 1)) {
            val row = parseRow(r, cols, offsetMinutes)
            if (row == null) skipped++ else rows += row
        }
        return StatementParse(rows, skipped)
    }

    private fun parseRow(r: List<String>, c: Columns, offset: Int): StatementRow? {
        fun cell(i: Int?) = i?.let { r.getOrNull(it)?.trim() }.orEmpty()
        val day = parseDate(cell(c.date)) ?: return null
        val debit = parseAmount(cell(c.debit)); val credit = parseAmount(cell(c.credit))
        val (amount, dir) = when {
            c.amount != null -> {
                val a = parseAmount(cell(c.amount)) ?: return null
                val mark = (cell(c.drCr) + " " + cell(c.amount)).uppercase()
                a to when {
                    Regex("\\bCR\\b|CREDIT").containsMatchIn(mark) -> Direction.CREDIT
                    Regex("\\bDR\\b|DEBIT").containsMatchIn(mark) -> Direction.DEBIT
                    cell(c.amount).trim().startsWith("-") -> Direction.DEBIT
                    else -> return null   // can't tell in from out: never guess
                }
            }
            debit != null && debit.paise > 0 -> debit to Direction.DEBIT
            credit != null && credit.paise > 0 -> credit to Direction.CREDIT
            else -> return null           // opening balance, totals, blank lines
        }
        if (amount.paise <= 0) return null
        val desc = cell(c.description).replace(Regex("\\s+"), " ")
        return StatementRow(
            atMillis = CalendarMath.startOf(day, offset) + 12 * 3_600_000L, day = day,
            description = desc, amount = amount, direction = dir,
            balance = parseAmount(cell(c.balance)), reference = cell(c.reference).ifEmpty { null },
        )
    }

    private class Columns(
        val date: Int, val description: Int?, val debit: Int?, val credit: Int?,
        val amount: Int?, val drCr: Int?, val balance: Int?, val reference: Int?,
    ) {
        companion object {
            fun of(row: List<String>): Columns? {
                val h = row.map { it.lowercase().replace(Regex("[^a-z ]"), " ").replace(Regex("\\s+"), " ").trim() }
                fun find(vararg words: String, not: List<String> = emptyList()) =
                    h.indexOfFirst { cell -> words.any { w -> cell == w || cell.startsWith("$w ") || cell.endsWith(" $w") || cell.contains(" $w ") } && not.none { cell.contains(it) } }
                        .takeIf { it >= 0 }
                val date = find("date", "txn date", "transaction date", "tran date", "value date", "posting date") ?: return null
                val desc = find("narration", "description", "particulars", "details", "remarks", "transaction details")
                val debit = find("withdrawal", "withdrawals", "debit", "debit amount", "withdrawal amt", "dr amount", "withdrawal amount")
                val credit = find("deposit", "deposits", "credit", "credit amount", "deposit amt", "cr amount", "deposit amount")
                val amount = if (debit == null || credit == null) find("amount", "transaction amount", "amt", not = listOf("balance")) else null
                val drCr = find("dr cr", "cr dr", "type", "dr", "cr")
                if (amount == null && (debit == null || credit == null)) return null
                return Columns(
                    date = date, description = desc, debit = debit, credit = credit, amount = amount,
                    drCr = drCr?.takeIf { it != debit && it != credit && it != amount },
                    balance = find("balance", "closing balance", "running balance", "available balance"),
                    reference = find("chq ref no", "ref no", "cheque no", "reference", "chq no", "utr", "ref"),
                )
            }
        }
    }

    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    /** 24/12/26, 24/12/2026, 24-12-2026, 24.12.2026, 24-Dec-2026, 24 Dec 2026, 2026-12-24. Day first, as Indian banks write it. */
    fun parseDate(s: String): LocalDate? {
        // An Excel date cell: a day count (1 = 1900-01-01, 25569 = 1970-01-01), maybe with a time fraction.
        s.trim().toDoubleOrNull()?.let { d ->
            if (d < 32874 || d > 73051) return null
            return CalendarMath.localDate((d.toLong() - 25569) * 86_400_000L, 0)
        }
        val t = s.trim().substringBefore(" 0").substringBefore("T").trim()
        Regex("^(\\d{4})-(\\d{1,2})-(\\d{1,2})").find(t)?.let { m ->
            val (y, mo, d) = m.destructured; return valid(y.toInt(), mo.toInt(), d.toInt())
        }
        Regex("^(\\d{1,2})[/.\\-](\\d{1,2})[/.\\-](\\d{2,4})$").find(t)?.let { m ->
            val (d, mo, y) = m.destructured; return valid(year(y), mo.toInt(), d.toInt())
        }
        Regex("^(\\d{1,2})[\\s/\\-]([A-Za-z]{3})[A-Za-z]*[\\s/\\-,]+(\\d{2,4})$").find(t)?.let { m ->
            val (d, mon, y) = m.destructured
            val mo = MONTHS.indexOf(mon.lowercase()) + 1; if (mo == 0) return null
            return valid(year(y), mo, d.toInt())
        }
        return null
    }

    private fun year(y: String) = if (y.length == 2) 2000 + y.toInt() else y.toInt()
    private fun valid(y: Int, m: Int, d: Int) =
        if (y in 2000..2100 && m in 1..12 && d in 1..CalendarMath.daysInMonth(y, m)) LocalDate(y, m, d) else null

    /** "1,23,456.78", "₹ 500", "500.00 Cr", "-120" → paise. Blank, "-" or text → null. */
    fun parseAmount(s: String): Money? {
        val t = s.replace(",", "").replace("₹", "").replace(Regex("(?i)\\b(INR|Rs\\.?|Cr|Dr)\\b"), "").trim().removePrefix("-").trim()
        if (!Regex("^\\d+(\\.\\d{1,2})?$").matches(t)) return null
        val (whole, frac) = t.split('.').let { it[0] to (it.getOrNull(1) ?: "0") }
        return Money(whole.toLong() * 100 + frac.padEnd(2, '0').take(2).toLong())
    }

    /** Splits CSV text into rows of cells (quotes, commas and line breaks inside quotes handled). */
    fun csv(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>(); var row = ArrayList<String>(); val cell = StringBuilder()
        var quoted = false; var i = 0
        val sep = if (text.lineSequence().take(30).sumOf { it.count { c -> c == ';' } } > text.lineSequence().take(30).sumOf { it.count { c -> c == ',' } }) ';' else ','
        while (i < text.length) {
            val ch = text[i]
            when {
                quoted && ch == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                ch == '"' -> quoted = !quoted
                !quoted && ch == sep -> { row += cell.toString(); cell.clear() }
                !quoted && (ch == '\n' || ch == '\r') -> {
                    if (ch == '\r' && text.getOrNull(i + 1) == '\n') i++
                    row += cell.toString(); cell.clear(); rows += row; row = ArrayList()
                }
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row += cell.toString(); rows += row }
        return rows
    }
}

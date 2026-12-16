package com.chamansahu.kuberlekh.core.insights

/**
 * Month/day boundaries in the user's local time without a date library.
 * Platforms pass their UTC offset (IST = +330 minutes). Civil-date algorithm by Howard Hinnant.
 */
data class LocalDate(val year: Int, val month: Int, val day: Int)

object CalendarMath {
    private const val DAY_MS = 86_400_000L

    fun daysFromCivil(y0: Int, m: Int, d: Int): Long {
        val y = if (m <= 2) y0 - 1 else y0
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val mp = (m + 9) % 12
        val doy = (153 * mp + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146_097L + doe - 719_468L
    }

    fun civilFromDays(z0: Long): LocalDate {
        val z = z0 + 719_468L
        val era = (if (z >= 0) z else z - 146_096L) / 146_097L
        val doe = (z - era * 146_097L).toInt()
        val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
        val y = yoe + (era * 400).toInt()
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = doy - (153 * mp + 2) / 5 + 1
        val m = if (mp < 10) mp + 3 else mp - 9
        return LocalDate(if (m <= 2) y + 1 else y, m, d)
    }

    fun localDate(epochMillis: Long, offsetMinutes: Int): LocalDate =
        civilFromDays((epochMillis + offsetMinutes * 60_000L).floorDiv(DAY_MS))

    /** Epoch millis of local midnight at the start of the given date. */
    fun startOf(date: LocalDate, offsetMinutes: Int): Long =
        daysFromCivil(date.year, date.month, date.day) * DAY_MS - offsetMinutes * 60_000L

    fun monthStart(epochMillis: Long, offsetMinutes: Int): Long {
        val d = localDate(epochMillis, offsetMinutes)
        return startOf(LocalDate(d.year, d.month, 1), offsetMinutes)
    }

    fun addMonths(date: LocalDate, months: Int): LocalDate {
        val index = date.year * 12 + (date.month - 1) + months
        return LocalDate(index.floorDiv(12), index.mod(12) + 1, 1)
    }

    fun daysInMonth(year: Int, month: Int): Int {
        val next = addMonths(LocalDate(year, month, 1), 1)
        return (daysFromCivil(next.year, next.month, 1) - daysFromCivil(year, month, 1)).toInt()
    }

    val MONTH_NAMES = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
}

package com.chamansahu.kuberlekh.core.log

import com.chamansahu.kuberlekh.core.insights.CalendarMath

/** A feature with its actions, for the "Usage" list. */
data class UiUsageGroup(val feature: String, val label: String, val total: Int, val lines: List<UiUsageLine>)

data class UiUsageLine(val label: String, val count: Int, val fraction: Double)

/** Capture health of one sender, display-ready. */
data class UiHealthLine(
    val sender: String,
    val source: String,
    val summary: String,
    /** "3 not recognised: needs a template" etc., or "" when all is well. */
    val warning: String,
    val total: Int,
    val added: Int,
    val matched: Int,
    val skipped: Int,
    val unknown: Int,
)

/** One log line, display-ready. [level] "INFO" | "WARN" | "ERROR". */
data class UiLogRow(val key: String, val time: String, val level: String, val feature: String, val title: String, val detail: String)

data class UiOptionItem(val key: String, val label: String)

/**
 * Turns the [LogBook] into what the Analytics & logs screen shows, the same on both apps.
 * Periods: "today", "7d", "30d", "all".
 */
object LogReport {
    private const val DAY = 86_400_000L

    val periods = listOf(UiOptionItem("today", "Today"), UiOptionItem("7d", "7 days"), UiOptionItem("30d", "30 days"), UiOptionItem("all", "All"))
    val levels = listOf(UiOptionItem("INFO", "Info"), UiOptionItem("WARN", "Warning"), UiOptionItem("ERROR", "Error"))
    val features: List<UiOptionItem> get() = Feature.all.map { UiOptionItem(it, Feature.label(it)) }

    fun since(period: String, nowMillis: Long, offsetMinutes: Int): Long = when (period) {
        "today" -> CalendarMath.startOf(CalendarMath.localDate(nowMillis, offsetMinutes), offsetMinutes)
        "7d" -> nowMillis - 7 * DAY
        "30d" -> nowMillis - 30 * DAY
        else -> 0L
    }

    fun usage(book: LogBook, sinceMillis: Long): List<UiUsageGroup> =
        book.usage(sinceMillis)
            .groupBy { it.feature }
            .map { (f, lines) ->
                val max = (lines.maxOfOrNull { it.count } ?: 1).coerceAtLeast(1)
                UiUsageGroup(f, Feature.label(f), lines.sumOf { it.count },
                    lines.map { UiUsageLine(title(f, it.name, ""), it.count, it.count.toDouble() / max) })
            }

    fun health(book: LogBook, sinceMillis: Long): List<UiHealthLine> = book.captureHealth(sinceMillis).map { h ->
        UiHealthLine(
            sender = h.sender,
            source = sourceLabel(h.source),
            summary = "${h.total} messages · ${h.added} added · ${h.matched} matched · ${h.skipped} skipped",
            warning = when {
                h.unknown > 0 -> "${h.unknown} not recognised: the app may be missing this format"
                h.added + h.matched == 0 && h.total >= 5 -> "Nothing captured: all skipped (offers, OTPs or reminders?)"
                else -> ""
            },
            total = h.total, added = h.added, matched = h.matched, skipped = h.skipped, unknown = h.unknown,
        )
    }

    /** [features] / [levels] empty = all. */
    fun rows(book: LogBook, features: List<String>, levels: List<String>, sinceMillis: Long, text: String, offsetMinutes: Int, limit: Int = 500): List<UiLogRow> {
        val lv = levels.mapNotNull { l -> LogLevel.entries.firstOrNull { it.name == l } }.toSet()
        return book.query(features.toSet(), lv, sinceMillis, text, limit).mapIndexed { i, e ->
            UiLogRow("${e.atMillis}-$i", time(e.atMillis, offsetMinutes), e.level.name, Feature.label(e.feature), title(e.feature, e.name, e.detail), readable(e.detail))
        }
    }

    /**
     * The report a user sends to the developer ("Send report"): app and phone, usage of every feature,
     * capture health per bank sender, then the whole log. Holds no personal data: no amounts, names,
     * message text or account numbers (the log never had them).
     */
    fun report(book: LogBook, offsetMinutes: Int, nowMillis: Long, app: String, device: String): String = buildString {
        append("KuberLekh report\n")
        append("App: $app\nPhone: $device\nMade: ${time(nowMillis, offsetMinutes)}\n")
        val events = book.all()
        append("Log: ${events.size} events")
        events.firstOrNull()?.let { append(" since ${time(it.atMillis, offsetMinutes)}") }
        append(" (kept ${LogBook.KEEP_DAYS} days on the phone)\n")
        append("No personal data: no amounts, names, message text or account numbers.\n\n")
        append("== Usage (all time)\n")
        usage(book, 0).forEach { g ->
            append("${g.label}: ${g.total}\n")
            g.lines.forEach { append("  ${it.label}: ${it.count}\n") }
        }
        append("\n== Capture health (all time)\n")
        val h = health(book, 0)
        if (h.isEmpty()) append("No bank messages yet.\n")
        h.forEach { append("${it.sender} (${it.source}): ${it.summary}${if (it.warning.isNotEmpty()) " · ${it.warning}" else ""}\n") }
        val problems = events.count { it.level != LogLevel.INFO }
        append("\n== Warnings and errors: $problems\n\n")
        append(export(book, offsetMinutes))
    }

    /** Plain text of the whole log, for the user to save or share. Holds no personal data. */
    fun export(book: LogBook, offsetMinutes: Int): String = buildString {
        append("KuberLekh log (no personal data: no amounts, names or message text)\n")
        append("time\tlevel\tfeature\tevent\tdetail\n")
        book.all().forEach { e -> append("${time(e.atMillis, offsetMinutes)}\t${e.level}\t${e.feature}\t${e.name}\t${e.detail}\n") }
    }

    /** "30 Dec 14:05". */
    fun time(millis: Long, offsetMinutes: Int): String {
        val d = CalendarMath.localDate(millis, offsetMinutes)
        val minutes = (millis + offsetMinutes * 60_000L).floorDiv(60_000L).mod(24 * 60L).toInt()
        return "${d.day} ${CalendarMath.MONTH_NAMES[d.month - 1].take(3)} ${(minutes / 60).toString().padStart(2, '0')}:${(minutes % 60).toString().padStart(2, '0')}"
    }

    fun sourceLabel(source: String): String = when (source) {
        "SMS" -> "Bank SMS"
        "NOTIFICATION" -> "App notification"
        "EMAIL" -> "Bank email"
        "STATEMENT" -> "Statement"
        else -> source.lowercase().replaceFirstChar { it.uppercaseChar() }
    }

    private fun readable(detail: String): String = detail.split(' ').filter { it.isNotBlank() }.joinToString(" · ") { part ->
        val k = part.substringBefore('=', ""); val v = part.substringAfter('=')
        when (k) {
            "source" -> sourceLabel(v)
            "sender" -> "from $v"
            "reason" -> reasonLabel(v)
            "" -> part
            else -> "$k $v"
        }
    }

    private fun reasonLabel(r: String): String = when (r) {
        "OTP" -> "OTP"
        "PROMOTIONAL" -> "offer"
        "NOT_FINANCIAL" -> "not about money"
        "INFORMATIONAL" -> "reminder or statement"
        "UNKNOWN_SENDER" -> "not a bank sender"
        "DELETED_BY_USER" -> "you had deleted it"
        "EMPTY" -> "empty"
        else -> r.lowercase()
    }

    /** What an event means, in plain words. */
    fun title(feature: String, name: String, detail: String): String = when ("$feature:$name") {
        "capture:added" -> "Bank message added"
        "capture:matched" -> "Joined an existing entry"
        "capture:enriched" -> "Shop message added detail"
        "capture:held" -> "Shop message waiting for bank SMS"
        "capture:unknown" -> "Money message not recognised"
        "capture:skipped" -> LogBook.field(detail, "reason")?.let { "Skipped: ${reasonLabel(it)}" } ?: "Skipped"
        "capture:repeat" -> "Same message again, ignored"
        "capture:import" -> "SMS import"
        "review:confirm" -> "Confirmed"
        "review:category_picked" -> "Category picked (learned)"
        "review:keep_received" -> "Money received kept"
        "review:not_a_spend" -> "Marked not a spend"
        "review:merge_duplicate" -> "Duplicate merged"
        "review:accept_older" -> "Older items marked reviewed"
        "review:gap_added" -> "Spent with no SMS: added"
        "review:gap_ignored" -> "Spent with no SMS: ignored"
        "review:refund_not_coming" -> "Refund not coming"
        "add:spend" -> "Spend added"
        "add:received" -> "Money received added"
        "edit:save" -> "Entry edited"
        "edit:delete" -> "Entry deleted"
        "edit:undo_delete" -> "Delete undone"
        "edit:change_kind" -> "Type changed"
        "statement:import" -> "Statement imported"
        "statement:result" -> "Statement result"
        "backup:saved" -> "Backup saved"
        "backup:restore" -> "Backup restored"
        "backup:auto" -> "Automatic backup saved"
        "backup:auto_paused" -> "Automatic backup paused"
        "backup:failed" -> "Backup didn't finish"
        "backup:csv" -> "Spreadsheet exported"
        "data:opened" -> "Saved data opened"
        "data:open_failed" -> "Saved data couldn't be opened (kept aside)"
        "data:recovered" -> "Saved data recovered"
        "data:delete_all" -> "All data deleted"
        "settings:category_added" -> "Category added"
        "settings:category_deleted" -> "Category deleted"
        "settings:names_saved" -> "Names on accounts saved"
        "settings:lock_on" -> "App lock on"
        "settings:lock_off" -> "App lock off"
        "settings:reminder_on" -> "Daily reminder on"
        "settings:reminder_off" -> "Daily reminder off"
        "settings:auto_backup_on" -> "Automatic backup on"
        "settings:auto_backup_off" -> "Automatic backup off"
        "settings:bank_email" -> "Bank email alerts changed"
        "app:start" -> "App opened"
        "app:error" -> "Error"
        else -> if (feature == Feature.SCREEN) "Opened ${name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercaseChar() }}"
        else name.replace('_', ' ').replaceFirstChar { it.uppercaseChar() }
    }
}

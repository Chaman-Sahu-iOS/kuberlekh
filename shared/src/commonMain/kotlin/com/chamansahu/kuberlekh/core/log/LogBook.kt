package com.chamansahu.kuberlekh.core.log

/*
 * On-device analytics and logs, shared by both apps.
 *
 * SECURITY / PRIVACY: events never hold personal data: no amounts, payee or person names, message
 * text, notes, account numbers or passwords. Only what happened ("capture added"), where it came
 * from (an SMS sender header like AD-HDFCBK, an app package, a bank's email domain: these are
 * businesses, not people), counts and error class names. Everything stays on the phone; the user
 * can clear it or export it as text they choose to share.
 */

enum class LogLevel { INFO, WARN, ERROR }

/** Feature areas, used for usage counts and the log filter. */
object Feature {
    const val CAPTURE = "capture"     // bank SMS, notifications, emails, Shortcuts
    const val REVIEW = "review"       // To review decisions
    const val ADD = "add"             // spends / money received typed by the user
    const val EDIT = "edit"           // detail page changes, delete, undo
    const val STATEMENT = "statement" // bank statement import
    const val BACKUP = "backup"       // save / restore / automatic backup / CSV
    const val DATA = "data"           // database open, kept aside, recovered, delete all
    const val SETTINGS = "settings"   // names, categories, lock, reminder
    const val SPLIT = "split"         // split with friends, settle up, share summary
    const val SCREEN = "screen"       // which screens are opened
    const val APP = "app"             // start, errors

    val all = listOf(CAPTURE, REVIEW, ADD, EDIT, SPLIT, STATEMENT, BACKUP, DATA, SETTINGS, SCREEN, APP)

    fun label(f: String): String = when (f) {
        CAPTURE -> "Capture"
        REVIEW -> "Review"
        ADD -> "Add"
        EDIT -> "Edit"
        SPLIT -> "Split"
        STATEMENT -> "Statement"
        BACKUP -> "Backup"
        DATA -> "Data"
        SETTINGS -> "Settings"
        SCREEN -> "Screens"
        APP -> "App"
        else -> f
    }
}

data class LogEvent(
    val atMillis: Long,
    val level: LogLevel,
    val feature: String,
    /** What happened, short: "added", "skipped", "restore", "open_failed". */
    val name: String,
    /** Non-personal details: "sender=AD-HDFCBK source=SMS reason=OTP", "count=42". */
    val detail: String = "",
)

/** One line of the usage list: a feature action and how often it happened. */
data class UsageLine(val feature: String, val name: String, val count: Int)

/** How well bank messages from one sender are captured. */
data class SenderHealth(
    val sender: String,
    val source: String,
    val total: Int,
    val added: Int,
    val matched: Int,
    /** OTPs, offers, reminders, not money. */
    val skipped: Int,
    /** Looked like a money message but no template knows the format yet. */
    val unknown: Int,
)

/**
 * The event log: newest last. Kept for [keepMillis] (3 months) and never more than [max] events
 * (about 2 MB on disk), whichever comes first. NOT thread-safe: each app calls it from one place at a
 * time (Android: under the engine lock; iPhone: on the engine queue).
 * The app persists it by appending [encode]d lines ([onRecord]) and loading them back with [load].
 */
class LogBook(
    private val now: () -> Long,
    private val max: Int = 20_000,
    private val keepMillis: Long = KEEP_DAYS * 86_400_000L,
) {
    private val events = ArrayDeque<LogEvent>()

    /** Called after each event, e.g. to append its line to a file. */
    var onRecord: ((LogEvent) -> Unit)? = null

    /** Called when old events were dropped, so the app can rewrite its file from [lines]. */
    var onCompact: (() -> Unit)? = null

    fun load(lines: List<String>) {
        events.clear()
        lines.mapNotNullTo(events, ::decode)
        if (dropOld()) onCompact?.invoke()
    }

    fun record(level: LogLevel, feature: String, name: String, detail: String = "") {
        val e = LogEvent(now(), level, feature, clean(name), clean(detail))
        events.addLast(e)
        onRecord?.invoke(e)
        // Trim in batches (not on every event), so the file is rewritten rarely.
        val first = events.first().atMillis
        if (events.size > max + max / 5 || e.atMillis - first > keepMillis + COMPACT_SLACK) {
            if (dropOld()) onCompact?.invoke()
        }
    }

    /**
     * Records an event at most once per [windowMillis] (search typed, month switched…), so busy
     * screens are counted without filling the log.
     */
    fun once(feature: String, name: String, windowMillis: Long = 60_000L, detail: String = "") {
        val t = now()
        val last = events.lastOrNull { it.feature == feature && it.name == name }
        if (last == null || t - last.atMillis >= windowMillis) info(feature, name, detail)
    }

    /** Drops events older than [keepMillis] and the oldest beyond [max]. True if any were dropped. */
    private fun dropOld(): Boolean {
        val before = events.size
        val from = now() - keepMillis
        while (events.isNotEmpty() && events.first().atMillis < from) events.removeFirst()
        while (events.size > max) events.removeFirst()
        return events.size != before
    }

    fun info(feature: String, name: String, detail: String = "") = record(LogLevel.INFO, feature, name, detail)
    fun warn(feature: String, name: String, detail: String = "") = record(LogLevel.WARN, feature, name, detail)
    fun error(feature: String, name: String, detail: String = "") = record(LogLevel.ERROR, feature, name, detail)

    /** A message arrived for capture and what became of it. */
    fun capture(source: String, sender: String, result: String, reason: String? = null) {
        val level = if (result == "unknown") LogLevel.WARN else LogLevel.INFO
        record(level, Feature.CAPTURE, result, listOfNotNull("source=$source", "sender=${senderKey(sender)}", reason?.let { "reason=$it" }).joinToString(" "))
    }

    fun all(): List<LogEvent> = events.toList()

    fun clear() {
        events.clear()
        onCompact?.invoke()
    }

    fun lines(): List<String> = events.map(::encode)

    /**
     * Events matching the filter, newest first. [features] empty = all; [levels] empty = all;
     * [sinceMillis] 0 = all time; [text] matches name or detail (any case).
     */
    fun query(features: Set<String>, levels: Set<LogLevel>, sinceMillis: Long, text: String, limit: Int = 500): List<LogEvent> {
        val t = text.trim().lowercase()
        return events.asReversed().asSequence()
            .filter { features.isEmpty() || it.feature in features }
            .filter { levels.isEmpty() || it.level in levels }
            .filter { it.atMillis >= sinceMillis }
            .filter { t.isEmpty() || t in it.name.lowercase() || t in it.detail.lowercase() || t in it.feature }
            .take(limit)
            .toList()
    }

    /** How often each feature action happened since [sinceMillis], most used first. */
    fun usage(sinceMillis: Long): List<UsageLine> =
        events.filter { it.atMillis >= sinceMillis }
            .groupingBy { it.feature to it.name }.eachCount()
            .map { (k, n) -> UsageLine(k.first, k.second, n) }
            .sortedWith(compareBy<UsageLine> { Feature.all.indexOf(it.feature).let { i -> if (i < 0) 99 else i } }.thenByDescending { it.count })

    /** Capture results per sender since [sinceMillis]; senders with unrecognised messages first. */
    fun captureHealth(sinceMillis: Long): List<SenderHealth> =
        events.filter { it.feature == Feature.CAPTURE && it.atMillis >= sinceMillis }
            .groupBy { field(it.detail, "sender").orEmpty() to field(it.detail, "source").orEmpty() }
            .filterKeys { it.first.isNotEmpty() }
            .map { (k, list) ->
                SenderHealth(
                    sender = k.first, source = k.second, total = list.size,
                    added = list.count { it.name == "added" },
                    matched = list.count { it.name == "matched" || it.name == "enriched" || it.name == "held" },
                    skipped = list.count { it.name == "skipped" },
                    unknown = list.count { it.name == "unknown" },
                )
            }
            .sortedWith(compareByDescending<SenderHealth> { it.unknown }.thenByDescending { it.total })

    companion object {
        /** How long events are kept on the phone. */
        const val KEEP_DAYS = 90L
        private const val COMPACT_SLACK = 86_400_000L // trim at most about once a day
        private const val TAB = '\t'

        /** One event per line: time, level, feature, name, detail (tabs and new lines removed from values). */
        fun encode(e: LogEvent): String = listOf(e.atMillis.toString(), e.level.name, e.feature, e.name, e.detail).joinToString(TAB.toString())

        fun decode(line: String): LogEvent? {
            val p = line.split(TAB)
            if (p.size < 4) return null
            val at = p[0].toLongOrNull() ?: return null
            val level = LogLevel.entries.firstOrNull { it.name == p[1] } ?: return null
            return LogEvent(at, level, p[2], p[3], p.getOrNull(4).orEmpty())
        }

        private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').take(300)

        /**
         * The sender as a business key: SMS headers keep their brand part ("VM-HDFCBK-S" → "HDFCBK");
         * a phone number becomes "phone number" so no person's number is ever logged.
         */
        fun senderKey(sender: String): String {
            val s = sender.trim()
            if (s.isEmpty()) return "unknown"
            val digits = s.count { it.isDigit() }
            if (digits >= 7 && digits >= s.length - 3) return "phone number"
            if (s.contains('@')) return s.substringAfter('@').lowercase() // email: domain only
            val parts = s.uppercase().split('-')
            return if (parts.size >= 2 && parts[0].length == 2) parts[1] else s
        }

        fun field(detail: String, key: String): String? =
            detail.split(' ').firstOrNull { it.startsWith("$key=") }?.substringAfter('=')
    }
}

package com.chamansahu.kuberlekh.core.app

/*
 * Display-ready values for the iPhone screens (and any other UI): plain strings, numbers and lists,
 * so Swift never handles Kotlin model types. Names avoid Objective-C's "new/copy/init/alloc"
 * prefixes, which Kotlin/Native would rename.
 */

/** How an amount is coloured: "spend" (plain), "in" (green, money coming in), "muted" (grey, not counted). */
object Tone {
    const val SPEND = "spend"
    const val IN = "in"
    const val MUTED = "muted"
}

/** One transaction in a list. */
data class UiTxn(
    val id: String,
    val title: String,
    /** "HDFC Bank · Card ··7123". */
    val source: String,
    /** "Tue, 22 Dec". */
    val day: String,
    /** "13:05". */
    val time: String,
    /** Signed, with your share: "+₹500", "₹240". */
    val amount: String,
    /** "Refund", "Received", "Card bill · not counted"…; null for a plain spend. */
    val tag: String?,
    val tone: String,
    /** Category group, for the colour ("food", "groceries"…). */
    val group: String,
    val letter: String,
    val categoryId: String?,
    /** "No category yet" when there is none. */
    val categoryName: String,
    val occurredAtMillis: Long,
    /** The category's own colour ("#7A5AD8") if the user picked one, else "" (use [group]'s colour). */
    val color: String = "",
)

/** [label] is the short name shown on chips ("Groceries"); [name] the full one ("Food › Groceries"). Not "short": a C keyword, renamed in Swift. */
/** [color] "#7A5AD8" when the user picked one for their own category, else "" (use the group's colour). */
data class UiCategory(val id: String, val label: String, val name: String, val group: String, val color: String = "")

/** A choice in a filter menu. [key] is what goes back in the filter ("food", "UPI", "2026-12"). */
data class UiOption(val key: String, val label: String)

data class UiGroupTotal(val group: String, val name: String, val total: String)

/** "Spent with no SMS": the bank balance fell by more than the recorded spends. */
data class UiGap(val id: String, val account: String, val between: String, val amount: String)

/** A shop said a refund is coming; counted only when the bank credit arrives. */
data class UiRefund(val id: String, val title: String, val waiting: String, val amount: String, val transactionId: String?)

data class UiHome(
    val monthLabel: String,
    val total: String,
    /** "₹1,200 less than last month" / "₹300 more than last month". */
    val compareText: String,
    /** Spending less than last month (green chip). */
    val compareGood: Boolean,
    val daysText: String,
    /** Each day so far, 0…1 of the biggest day; the last one is today. */
    val bars: List<Double>,
    val topGroups: List<UiGroupTotal>,
    val toReviewCount: Int,
    val recent: List<UiTxn>,
    val gapsTitle: String,
    val gaps: List<UiGap>,
    val refundsTitle: String,
    val refunds: List<UiRefund>,
    /** Text for the "Back up your data" card, or null when no nudge is due. */
    val backupNudge: String?,
    val isEmpty: Boolean,
)

/** Why a card is in To review, as a key the screen switches on. */
object ReviewKind {
    const val DUPLICATE = "duplicate"
    const val RECEIVED = "received"
    const val CATEGORY = "category"
}

data class UiReviewCard(
    val txn: UiTxn,
    /** One of [ReviewKind]. */
    val kind: String,
    /** Why we're asking, in plain words. */
    val reason: String,
    val hasCategory: Boolean,
    /** Suggested first, then the ones you use most. */
    val quick: List<UiCategory>,
)

data class UiDay(val label: String, val rows: List<UiTxn>)

data class UiActivity(
    val reviewTitle: String,
    val reviewCount: Int,
    /** Several "money received" cards folded into one (empty when fewer than 2). */
    val receivedGroup: List<UiTxn>,
    /** Several "who was paid?" cards folded into one (empty when fewer than 2). */
    val noPayeeGroup: List<UiTxn>,
    val cards: List<UiReviewCard>,
    val quick: List<UiCategory>,
    /** "12 older items (before the last 30 days) were never reviewed", or null. */
    val olderText: String?,
    val days: List<UiDay>,
)

data class UiSearch(val title: String, val rows: List<UiTxn>)

/** "Undo"-able message shown at the bottom after an action. */
data class UiNotice(val text: String, val canUndo: Boolean)

/** What the Add screen gets from typed or dictated words ("200 sabzi cash"). */
data class UiQuickEntry(
    /** Keypad text ("200", "125.5"), or "" when no amount was found. */
    val amountText: String,
    val note: String,
    val categoryId: String?,
    /** "CASH", "UPI", "CREDIT_CARD"… */
    val mode: String,
    val received: Boolean,
)

data class UiDetailLine(val label: String, val value: String)

/** Everything the transaction page shows and lets you change. */
data class UiDetail(
    val id: String,
    val title: String,
    val letter: String,
    val dayTime: String,
    val amount: String,
    val tone: String,
    /** "To review", "Confirmed", "Kept", "Not a spend". */
    val status: String,
    val lines: List<UiDetailLine>,
    /** Green note when a shop refund for this order is on the way. */
    val refundNote: String?,
    /** Current name for the "Paid to" field ("" when the bank gave none). */
    val name: String,
    /** Only spends you added can change amount and date. */
    val manual: Boolean,
    val amountText: String,
    val occurredAtMillis: Long,
    val categoryId: String?,
    val group: String,
    val note: String,
    /** Whether a category section is shown, and whether it holds "Money in" categories. */
    val showCategory: Boolean,
    val moneyIn: Boolean,
    val categoryHint: String,
    /** "restore" | "notSpend" | "notRefund" | "countAsSpend" | "" (none). */
    val secondaryAction: String,
    val secondaryLabel: String,
    val deleteMessage: String,
)

// ---------------- Insights ----------------

/** One bar of the 6-month trend. Tap = open that month. */
data class UiMonthBar(val label: String, val value: String, val fraction: Double, val year: Int, val month: Int, val selected: Boolean)

/** A line that opens to show its entries: a category, a payee, a money-in kind, a payment method. */
data class UiLine(
    /** Unique within the screen ("s:food.delivery", "p:Swiggy", "m:income.salary"). */
    val key: String,
    val name: String,
    /** "3 payments", "· 4"… */
    val detail: String,
    val total: String,
    /** Bar length, 0…1 of the biggest line in its card. */
    val fraction: Double,
    val rows: List<UiTxn>,
)

data class UiGroupLine(
    val group: String,
    val name: String,
    val total: String,
    val percent: Int,
    /** Bar length, 0…1 of the biggest group. */
    val fraction: Double,
    /** Share of the month for the donut slice, 0…1. */
    val share: Double,
    val changeText: String,
    /** Spent more than last month (red). */
    val changeBad: Boolean,
    val categories: List<UiLine>,
)

data class UiDayBar(val day: Int, val total: String, val fraction: Double, val hasSpend: Boolean, val rows: List<UiTxn>)

data class UiInsights(
    val year: Int,
    val month: Int,
    val label: String,
    val canGoNext: Boolean,
    val spentLabel: String,
    val total: String,
    val changeText: String,
    val changeGood: Boolean,
    /** "12 spends · ₹420 a day on average". */
    val summary: String,
    val trend: List<UiMonthBar>,
    /** Pace chart: running totals as 0…1 of the larger month, one point per day. */
    val showPace: Boolean,
    val paceNow: List<Double>,
    val paceBefore: List<Double>,
    val paceDays: Int,
    val paceText: String,
    val paceBad: Boolean,
    val paceProjection: String?,
    /** Day by day: one bar per day of the month; days after today are absent. */
    val days: List<UiDayBar>,
    val daysInMonth: Int,
    val monthShort: String,
    val daySummary: String,
    val groups: List<UiGroupLine>,
    val biggest: List<UiTxn>,
    val biggestNote: String?,
    val payees: List<UiLine>,
    val modes: List<UiLine>,
    val moneyIn: List<UiLine>,
    val moneyInTotal: String,
)

/** What a restored backup brought: the platform saves [ownerNames] in its secure storage. */
data class UiRestore(val count: Int, val ownerNames: List<String>)

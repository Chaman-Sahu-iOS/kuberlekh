package com.chamansahu.kuberlekh.core.demo

import com.chamansahu.kuberlekh.core.ExpenseEngine
import com.chamansahu.kuberlekh.core.insights.CalendarMath
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.RawEvent
import com.chamansahu.kuberlekh.core.model.SourceType

/**
 * Invented alerts for building and demoing screens before real capture exists.
 * Every message goes through the real filter → parser → matcher pipeline, so the UI shows
 * exactly what the engine would produce. No real data.
 */
object DemoData {
    private data class Spend(val dayOffset: Int, val hour: Int, val rupees: Int, val kind: String, val merchant: String)

    // dayOffset: days before "now". Two months of history so "vs last month" has data.
    private val pattern = listOf(
        Spend(0, 19, 486, "hdfc", "SWIGGY"), Spend(0, 18, 312, "sbi", "BLINKIT"), Spend(0, 8, 150, "cash", "Auto"),
        Spend(1, 13, 240, "sbi", "UDUPI CAFE"), Spend(1, 21, 649, "hdfc", "NETFLIX"),
        Spend(2, 14, 1299, "icici", "AMAZON PAY IN"), Spend(2, 7, 60, "sbi", "RAVI KUMAR"),
        Spend(3, 20, 532, "hdfc", "ZOMATO"), Spend(4, 9, 45, "cash", "Metro"), Spend(4, 19, 278, "sbi", "ZEPTO"),
        Spend(5, 12, 899, "icici", "FLIPKART"), Spend(6, 22, 412, "hdfc", "SWIGGY"), Spend(7, 18, 199, "sbi", "UBER"),
        Spend(8, 8, 60, "sbi", "RAVI KUMAR"), Spend(9, 20, 1450, "hdfc", "BIGBASKET"), Spend(10, 13, 320, "sbi", "UDUPI CAFE"),
        Spend(12, 19, 610, "hdfc", "SWIGGY"), Spend(13, 17, 2499, "icici", "MYNTRA"), Spend(15, 9, 349, "sbi", "AIRTEL"),
        Spend(17, 20, 455, "hdfc", "ZOMATO"), Spend(19, 18, 230, "sbi", "BLINKIT"), Spend(21, 8, 120, "cash", "Sabzi"),
        Spend(24, 19, 540, "hdfc", "SWIGGY"), Spend(27, 14, 1899, "icici", "AMAZON PAY IN"), Spend(30, 19, 380, "sbi", "ZEPTO"),
        Spend(33, 20, 720, "hdfc", "SWIGGY"), Spend(36, 13, 260, "sbi", "UDUPI CAFE"), Spend(39, 18, 3199, "icici", "FLIPKART"),
        Spend(42, 9, 349, "sbi", "AIRTEL"), Spend(45, 19, 610, "hdfc", "ZOMATO"), Spend(48, 18, 980, "hdfc", "BIGBASKET"),
    )

    /** Seeds [engine] relative to [nowMillis]. Also adds one unknown payee and one low-confidence alert for the review screen. */
    fun seed(engine: ExpenseEngine, nowMillis: Long, offsetMinutes: Int) {
        val todayStart = CalendarMath.startOf(CalendarMath.localDate(nowMillis, offsetMinutes), offsetMinutes)
        var n = 0
        for (s in pattern) {
            val at = todayStart - s.dayOffset * 86_400_000L + s.hour * 3_600_000L
            if (at > nowMillis) continue
            val amount = "${s.rupees}.00"
            val id = "demo${++n}"
            when (s.kind) {
                "hdfc" -> engine.ingest(RawEvent(id, SourceType.SMS, "VM-HDFCBK", "Spent Rs.$amount On HDFC Bank Card 4521 At ${s.merchant} On demo.", at))
                "icici" -> engine.ingest(RawEvent(id, SourceType.SMS, "JD-ICICIT", "INR $amount spent using ICICI Bank Card XX8810 on demo on ${s.merchant}. Avl Limit: INR 1,00,000.00.", at))
                "sbi" -> engine.ingest(RawEvent(id, SourceType.SMS, "BZ-SBIUPI", "Dear UPI user A/C X1234 debited by $amount on date demo trf to ${s.merchant} Refno 9${(100_000_000_000L + n)} -SBI", at))
                "cash" -> engine.addManual(Money.rupees(s.rupees.toLong()), s.merchant, PaymentMode.CASH, at,
                    categoryId = if (s.merchant == "Sabzi") "groceries.daily" else if (s.merchant == "Metro") "transport.metro_bus" else "transport.cab")
            }
        }
        // Today's Swiggy notification merges into the SMS above (one spend, richer merchant).
        val swiggyAt = todayStart + 19 * 3_600_000L + 2_000
        if (swiggyAt <= nowMillis) {
            engine.ingest(RawEvent("demo-ntf", SourceType.NOTIFICATION, "in.swiggy.android", "Payment of ₹486 successful. Your order from Meghana Foods is confirmed", swiggyAt))
        }
        // A bank format the templates only half-know: lands in To review with low confidence.
        val genericAt = minOf(nowMillis, todayStart + 10 * 3_600_000L)
        engine.ingest(RawEvent("demo-generic", SourceType.SMS, "VM-SOMEBK", "Rs 2,000.00 has been debited from your A/c XX4433 towards NEFT.", genericAt))
    }
}

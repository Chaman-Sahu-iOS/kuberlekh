package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.model.RawEvent
import com.chamansahu.kuberlekh.core.model.SourceType

/** Small entry point for the starter screens on Android and iOS. */
object CoreInfo {
    const val VERSION = "0.1.0"

    /** Runs a few synthetic (invented) alerts through the engine and describes what happened. */
    fun demoLines(): List<String> {
        val engine = ExpenseEngine()
        val t0 = 1_763_734_323_000L // 21 Nov 2026, 19:42 IST
        val samples = listOf(
            RawEvent("e1", SourceType.SMS, "VM-HDFCBK", "Spent Rs.486.00 On HDFC Bank Card 4521 At SWIGGY On 2026-11-21:19:42:03.", t0),
            RawEvent("e2", SourceType.NOTIFICATION, "in.swiggy.android", "Payment of ₹486 successful. Your order from Meghana Foods is confirmed", t0 + 2_000),
            RawEvent("e3", SourceType.SMS, "VM-HDFCBK", "123456 is your OTP for txn of Rs.499.00 at AMAZON on HDFC Bank card 4521. Do not share it", t0 + 60_000),
            RawEvent("e4", SourceType.SMS, "BZ-SBIUPI", "Dear UPI user A/C X1234 debited by 240.0 on date 21Nov26 trf to UDUPI CAFE Refno 432112345678 -SBI", t0 + 120_000),
            RawEvent("e5", SourceType.SMS, "+919812345678", "Bhai 500 bhej de, sent you the details", t0 + 180_000),
        )
        return samples.map { e ->
            when (val r = engine.ingest(e)) {
                is IngestResult.Created -> "${e.id} new spend ${r.transaction.amount} · ${r.transaction.merchant} · ${r.transaction.categoryId ?: "uncategorised"}"
                is IngestResult.Merged -> "${e.id} merged into same spend → ${r.transaction.merchant} (${r.transaction.sourceEventIds.size} alerts)"
                is IngestResult.Dropped -> "${e.id} dropped before storage: ${r.reason}"
                is IngestResult.Unparsed -> "${e.id} accepted, no template yet (kept for review)"
                is IngestResult.Enriched -> "${e.id} named existing spend → ${r.transaction.merchant}"
                is IngestResult.Held -> "${e.id} merchant message waiting for its bank alert"
            }
        }
    }
}

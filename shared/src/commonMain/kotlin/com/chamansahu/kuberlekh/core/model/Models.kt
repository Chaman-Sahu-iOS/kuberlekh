package com.chamansahu.kuberlekh.core.model

/** Where a raw alert came from. */
enum class SourceType { SMS, NOTIFICATION, EMAIL, STATEMENT, OCR, VOICE, MANUAL }

enum class Direction { DEBIT, CREDIT }

enum class PaymentMode { UPI, CREDIT_CARD, DEBIT_CARD, NETBANKING, WALLET, CASH, UNKNOWN }

/** What a money movement means for spend analysis. Only SPEND counts as an expense. */
enum class TxnKind { SPEND, REFUND, TRANSFER, CARD_BILL_PAYMENT, INCOME, UNKNOWN }

enum class TxnStatus { DRAFT, CONFIRMED, IGNORED }

/** Money is always integer paise. Never use floating point for amounts. */
data class Money(val paise: Long) : Comparable<Money> {
    operator fun plus(other: Money) = Money(paise + other.paise)
    operator fun minus(other: Money) = Money(paise - other.paise)
    override fun compareTo(other: Money) = paise.compareTo(other.paise)

    /** "₹1,42,310.50" with Indian digit grouping. */
    fun format(): String {
        val negative = paise < 0
        val abs = if (negative) -paise else paise
        val rupees = (abs / 100).toString()
        val fraction = (abs % 100).toString().padStart(2, '0')
        val grouped = if (rupees.length <= 3) rupees else {
            val last3 = rupees.takeLast(3)
            val rest = rupees.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
            "$rest,$last3"
        }
        val body = if (fraction == "00") grouped else "$grouped.$fraction"
        return (if (negative) "-₹" else "₹") + body
    }

    override fun toString() = format()

    companion object {
        val ZERO = Money(0)
        fun rupees(r: Long) = Money(r * 100)
    }
}

/**
 * Every SMS / notification / email the app accepted, exactly as received.
 * SECURITY: [text] stays on the device; it is stored encrypted and never synced.
 */
data class RawEvent(
    val id: String,
    val source: SourceType,
    /** SMS sender header (e.g. "VM-HDFCBK"), app package name, or email sender. */
    val sender: String,
    val text: String,
    val receivedAtMillis: Long,
)

/** Structured facts pulled out of one [RawEvent] by a parser template. */
data class ParsedAlert(
    val eventId: String,
    val source: SourceType,
    val templateId: String,
    val amount: Money,
    val direction: Direction,
    val kind: TxnKind,
    val mode: PaymentMode,
    val accountLast4: String?,
    val counterparty: String?,
    val reference: String?,
    val balance: Money?,
    val occurredAtMillis: Long,
    val confidence: Double,
    /** From a merchant message: only adds detail to a matching transaction. */
    val enrichOnly: Boolean = false,
    /** Who sent the alert, from the template: "HDFC Bank", "Google Pay", "Swiggy". */
    val institution: String? = null,
)

/** One real money movement, however many alerts reported it. */
data class Transaction(
    val id: String,
    val amount: Money,
    /** Your share after a split with friends (equal to [amount] when not split); all totals use this. */
    val myShare: Money,
    val direction: Direction,
    val kind: TxnKind,
    val mode: PaymentMode,
    val accountLast4: String?,
    val merchant: String?,
    val categoryId: String?,
    val occurredAtMillis: Long,
    val status: TxnStatus,
    val sourceEventIds: List<String>,
    /** Which kinds of alert reported this spend (SMS, NOTIFICATION, ...). Used by the duplicate matcher. */
    val sourceTypes: Set<SourceType>,
    val reference: String?,
    val confidence: Double,
    /** Set when the matcher was unsure; the review screen asks "Duplicate?". */
    val possibleDuplicateOf: String? = null,
    /** [com.chamansahu.kuberlekh.core.SPLIT_MARK] for a split spend, [com.chamansahu.kuberlekh.core.SETTLE_MARK] for a settle-up payment. */
    val splitId: String? = null,
    /** A merchant message (order paid / refund processed) has already named this transaction. */
    val enriched: Boolean = false,
    /** Where it was reported: "HDFC Bank", or "HDFC Bank · Google Pay" when an app notification matched too. */
    val institution: String? = null,
    /** The user's own note ("Dad's medicines"). */
    val note: String? = null,
    /**
     * Stable key of the payee as the bank wrote it ([com.chamansahu.kuberlekh.core.categorize.MerchantNames.key]).
     * Learned categories and names attach to this, so renaming "B121 SECTOR 5" to "Milk vendor" still
     * matches the next SMS. Null for rows saved by older versions (the key of [merchant] is used then).
     */
    val merchantKey: String? = null,
    /** The account balance (or card's available limit) the bank's message gave after this transaction. */
    val balance: Money? = null,
) {
    /** Only spends need a category; money coming in, transfers and card bill payments never ask "who is this?". */
    val needsReview: Boolean
        get() = status == TxnStatus.DRAFT && (
            confidence < AUTO_CONFIRM_THRESHOLD ||
                possibleDuplicateOf != null ||
                (direction == Direction.DEBIT && kind == TxnKind.SPEND && categoryId == null) ||
                // Money someone sent you: the user decides whether to keep it in the app or delete it.
                (direction == Direction.CREDIT && kind == TxnKind.INCOME)
            )

    companion object {
        const val AUTO_CONFIRM_THRESHOLD = 0.9
    }
}

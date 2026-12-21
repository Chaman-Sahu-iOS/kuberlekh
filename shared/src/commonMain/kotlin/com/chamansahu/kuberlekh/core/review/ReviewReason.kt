package com.chamansahu.kuberlekh.core.review

import com.chamansahu.kuberlekh.core.model.Transaction

/** Why a transaction is in To review, so both apps can say it in plain words. */
enum class ReviewReason {
    /** Same amount minutes apart from another spend. */
    POSSIBLE_DUPLICATE,
    /** A shop/app message said "paid" but no bank SMS came (another account or wallet?). */
    NO_BANK_ALERT,
    /** The bank SMS doesn't say who was paid ("A/c debited by Rs. 196"). */
    NO_PAYEE,
    /** Payee known, category not: first time at this shop or person. */
    NEW_PAYEE,
    /** A format the app only partly trusts. */
    NOT_SURE,
    /** Money someone sent you: keep it, or delete it if it shouldn't be tracked. */
    MONEY_RECEIVED,
}

fun Transaction.reviewReason(): ReviewReason = when {
    possibleDuplicateOf != null -> ReviewReason.POSSIBLE_DUPLICATE
    direction == com.chamansahu.kuberlekh.core.model.Direction.CREDIT -> ReviewReason.MONEY_RECEIVED
    enriched && confidence <= 0.6 -> ReviewReason.NO_BANK_ALERT // see UNCONFIRMED_MERCHANT_PAYMENT
    merchant.isNullOrBlank() -> ReviewReason.NO_PAYEE
    categoryId == null -> ReviewReason.NEW_PAYEE
    else -> ReviewReason.NOT_SURE
}

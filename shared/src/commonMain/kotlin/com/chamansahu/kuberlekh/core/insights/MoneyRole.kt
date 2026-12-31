package com.chamansahu.kuberlekh.core.insights

import com.chamansahu.kuberlekh.core.model.Direction
import com.chamansahu.kuberlekh.core.model.Transaction
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.core.model.TxnStatus

/**
 * How a transaction affects "spent", so lists can show it at a glance (same rules as
 * [Insights.spendEffect]): spends count, refunds reduce spending, everything else is not counted.
 */
enum class MoneyRole {
    /** Counts as spending. Plain amount. */
    SPEND,
    /** Money back from a shop; reduces spending. Green "+". */
    REFUND,
    /** Money someone sent you. Green "+"; never spending. */
    RECEIVED,
    /** Moves money but isn't spending: card bill, own transfer, investment, "Not a spend". Grey. */
    NOT_COUNTED,
}

fun Transaction.moneyRole(): MoneyRole = when {
    status == TxnStatus.IGNORED -> MoneyRole.NOT_COUNTED
    kind == TxnKind.SPEND -> MoneyRole.SPEND
    kind == TxnKind.REFUND -> MoneyRole.REFUND
    kind == TxnKind.INCOME || (kind == TxnKind.UNKNOWN && direction == Direction.CREDIT) -> MoneyRole.RECEIVED
    else -> MoneyRole.NOT_COUNTED
}

/** Short tag shown under the amount for anything that isn't a plain spend, or null for spends. */
fun Transaction.moneyTag(): String? = when {
    status == TxnStatus.IGNORED -> "Not a spend"
    splitId == com.chamansahu.kuberlekh.core.SETTLE_MARK -> "Settle-up · not counted"
    kind == TxnKind.SPEND && myShare.paise < amount.paise -> "Your share of ${amount.format()}"
    kind == TxnKind.SPEND -> null
    kind == TxnKind.REFUND -> "Refund"
    moneyRole() == MoneyRole.RECEIVED -> "Received"
    kind == TxnKind.CARD_BILL_PAYMENT -> if (direction == Direction.DEBIT) "Card bill · not counted" else "Card bill paid · not counted"
    kind == TxnKind.TRANSFER -> if (direction == Direction.CREDIT) "Transfer in · not counted" else "Transfer · not counted"
    else -> "Not counted"
}

/** "+" for money coming in (refunds, money received), nothing otherwise. */
fun Transaction.amountSign(): String = when (moneyRole()) {
    MoneyRole.REFUND, MoneyRole.RECEIVED -> "+"
    MoneyRole.NOT_COUNTED -> if (direction == Direction.CREDIT) "+" else ""
    MoneyRole.SPEND -> ""
}

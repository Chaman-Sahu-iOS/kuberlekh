package com.chamansahu.kuberlekh.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.chamansahu.kuberlekh.core.ExpenseEngine
import com.chamansahu.kuberlekh.core.insights.HomeSummary
import com.chamansahu.kuberlekh.core.insights.Insights
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.Transaction

/**
 * Thin UI holder around the shared engine. Screens read [version] so they recompose after any change.
 * Becomes a ViewModel observing core Flows once storage lands.
 */
class AppState(private val engine: ExpenseEngine, private val offsetMinutes: Int) {
    var version by mutableIntStateOf(0)
        private set

    fun now(): Long = System.currentTimeMillis()

    fun home(): HomeSummary = Insights.home(engine.transactions(), now(), offsetMinutes)
    fun transactions(): List<Transaction> = engine.transactions()
    fun toReview(): List<Transaction> = engine.toReview()

    fun confirm(id: String, categoryId: String? = null) = change { engine.confirm(id, categoryId) }
    fun ignore(id: String) = change { engine.ignore(id) }
    fun mergeDuplicate(id: String) = change { engine.mergeDuplicate(id) }
    fun addCash(rupees: Long, merchant: String, categoryId: String? = null) = change {
        engine.addManual(Money.rupees(rupees), merchant, PaymentMode.CASH, now(), categoryId)
    }

    private fun change(block: () -> Any?) {
        block()
        version++
    }
}

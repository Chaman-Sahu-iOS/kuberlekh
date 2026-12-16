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
import com.chamansahu.kuberlekh.data.SecureSettings
import com.chamansahu.kuberlekh.core.classify.SelfTransferDetector

/**
 * Thin UI holder around the shared engine. Screens read [version] so they recompose after any change.
 * Becomes a ViewModel observing core Flows once storage lands.
 */
class AppState(
    private val engine: ExpenseEngine,
    private val offsetMinutes: Int,
    private val settings: SecureSettings,
) {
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

    /** Names on the user's (and family's) bank accounts; payments between them are transfers. */
    fun ownerNames(): List<String> = settings.ownerNames()

    /** Saves the names on this device and re-marks matching drafts. Returns how many became transfers. */
    fun saveOwnerNames(names: List<String>): Int {
        val clean = SelfTransferDetector.cleanNames(names)
        settings.setOwnerNames(clean)
        val changed = engine.setOwnerNames(clean)
        version++
        return changed
    }

    private fun change(block: () -> Any?) {
        block()
        version++
    }
}

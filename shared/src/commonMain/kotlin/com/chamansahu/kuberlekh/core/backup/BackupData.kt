package com.chamansahu.kuberlekh.core.backup

import com.chamansahu.kuberlekh.core.categorize.CategoryInfo
import com.chamansahu.kuberlekh.core.model.Transaction

/**
 * Everything needed to move KuberLekh to another phone: transactions plus what the user taught it.
 * Merchant messages still waiting for a bank alert are not included (they expire within hours).
 */
data class BackupData(
    val createdAtMillis: Long,
    val transactions: List<Transaction>,
    /** Payee key → category id. */
    val categoryRules: Map<String, String>,
    /** Payee key → name the user gave it. */
    val payeeNames: Map<String, String>,
    val customCategories: List<CategoryInfo>,
    /** Names on the user's bank accounts (for own-transfer detection). */
    val ownerNames: List<String>,
    /** Message ids of transactions the user deleted (so re-importing SMS doesn't bring them back). */
    val deletedEventIds: List<String> = emptyList(),
    /** Split with friends: people, the hisaab rows (removed ones too), and dismissed settle-up questions. */
    val people: List<com.chamansahu.kuberlekh.core.split.Person> = emptyList(),
    val dues: List<com.chamansahu.kuberlekh.core.split.Due> = emptyList(),
    val dismissedSettles: List<String> = emptyList(),
    /** This phone's split-sync id, so a restored phone stays paired with friends. */
    val splitDevice: String? = null,
)

/** What went wrong reading or writing a backup; [message] is shown to the user as is. */
class BackupException(val reason: Reason, message: String) : Exception(message) {
    enum class Reason { NOT_A_BACKUP, WRONG_PASSWORD, NEWER_VERSION, DAMAGED, TOO_LARGE, WEAK_PASSWORD }
}

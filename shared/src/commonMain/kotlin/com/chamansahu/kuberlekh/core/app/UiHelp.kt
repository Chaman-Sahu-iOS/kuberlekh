package com.chamansahu.kuberlekh.core.app

/** One question in Settings → Help & support → Quick help. Plain text, same wording on both apps. */
data class UiHelpItem(val question: String, val answer: String)

/**
 * Help that works with no internet: quick answers, an email question, and the problem report.
 * Nothing here reads or sends user data; the email body holds only app version and phone model.
 */
object UiHelp {
    val items: List<UiHelpItem> = listOf(
        UiHelpItem(
            "A spend is missing",
            "Open Settings > Bank SMS > Import last 6 months. It's safe to repeat; nothing is added twice. " +
                "Banks don't send an SMS for every small UPI payment (HDFC and ICICI skip ₹500 and below), so add those with Add, " +
                "import a bank statement, or use \"Spent with no SMS?\" on Home.",
        ),
        UiHelpItem(
            "A payment shows twice",
            "Tap Merge on the \"Possible duplicate\" card in To review, or open one of them and delete it. Undo appears right after.",
        ),
        UiHelpItem(
            "The name or category is wrong",
            "Open the entry and change it once. The app remembers the category for that payee next time.",
        ),
        UiHelpItem(
            "Money I lent or moved shows as spending",
            "Open the entry and tap Not a spend. Money between your own accounts is skipped when your name in Settings matches the bank's spelling.",
        ),
        UiHelpItem(
            "A refund hasn't come",
            "It waits on Home as \"Refund on the way\" and counts only when the money reaches your bank or card. " +
                "If it went to a shop wallet, tap Not coming.",
        ),
        UiHelpItem(
            "A friend's split update won't open",
            "Both phones must be paired first (Split > friend > Pair). Then tap the file in WhatsApp or Files and choose KuberLekh, " +
                "or use Import update on the Split tab. Old or repeated updates are ignored safely.",
        ),
        UiHelpItem(
            "Moving to a new phone",
            "On the old phone: Settings > Backup & export > Back up now. On the new phone: install KuberLekh and choose Restore from backup, " +
                "with the same password. Restoring replaces what is already in the app on that phone.",
        ),
        UiHelpItem(
            "I forgot my backup password",
            "Nobody can open a backup without its password, not even the developer. Make a new backup now with a new password and write it down.",
        ),
        UiHelpItem(
            "\"Your saved spends couldn't be opened\"",
            "Don't uninstall the app or clear its data: the file is kept and tried again on each start. " +
                "Restore your latest backup, then import SMS again, and tap Report a problem so it can be fixed.",
        ),
        UiHelpItem(
            "Is my data sent anywhere?",
            "No. The app has no internet permission. Entries stay on this phone, encrypted. A report or question leaves the phone only " +
                "when you send it yourself from your email app, and the report never holds amounts, names or messages.",
        ),
    )

    /** Body for "Ask a question": a blank space to write in, then the app version and phone model (no personal data). */
    fun questionBody(app: String, device: String): String =
        "Hi,\n\n\n\n---\nKuberLekh $app\n$device\n(Only this version line is added by the app.)"

    const val QUESTION_SUBJECT = "KuberLekh question"
    const val REPORT_SUBJECT = "KuberLekh problem report"
}

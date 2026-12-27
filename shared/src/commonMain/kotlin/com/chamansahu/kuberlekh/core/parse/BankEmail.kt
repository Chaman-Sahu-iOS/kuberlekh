package com.chamansahu.kuberlekh.core.parse

/**
 * Bank alert emails, read from the mail app's notification (never from the mailbox). Banks still
 * email every transaction after RBI's 2027 SMS change, so this fills in spends of ₹500 or less.
 *
 * Only the notification's sender name is looked at first. Unless it is one of these banks, nothing
 * else in it is read: personal and work mail is ignored without looking at its content.
 */
object BankEmail {
    /** Gmail and Outlook. */
    val APPS = setOf("com.google.android.gm", "com.microsoft.office.outlook")

    private val SENDERS = listOf(
        Regex("\\bhdfc\\s?bank\\b", RegexOption.IGNORE_CASE) to "hdfcbank.net",
        Regex("\\bicici\\s?bank\\b", RegexOption.IGNORE_CASE) to "icicibank.com",
        Regex("\\bstate bank of india\\b|^sbi\\b|\\bsbi (alerts|bank)\\b", RegexOption.IGNORE_CASE) to "sbi.co.in",
        Regex("\\baxis\\s?bank\\b", RegexOption.IGNORE_CASE) to "axisbank.com",
        Regex("\\bkotak\\b", RegexOption.IGNORE_CASE) to "kotak.com",
        Regex("\\bcentral bank of india\\b", RegexOption.IGNORE_CASE) to "centralbank.co.in",
    )

    /** The bank's mail domain for a notification's sender name ("HDFC Bank InstaAlerts"), or null. */
    fun senderDomain(senderName: String): String? = SENDERS.firstOrNull { it.first.containsMatchIn(senderName.trim()) }?.second

    /** The sender used for the event, so templates and the filter see the bank's domain. */
    fun eventSender(domain: String) = "alerts@$domain"
}

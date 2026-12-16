package com.chamansahu.kuberlekh.core.mode

/** What the native layer is allowed to read right now. Reported on launch, resume and permission change. */
data class CaptureCapabilities(
    /** Android SMS permission, or the iOS Shortcuts "Message" automation is set up. */
    val sms: Boolean,
    /** Android notification access, or the iOS 27+ Shortcuts "Notification" automation. */
    val notifications: Boolean,
    /** Gmail (read-only) connected. */
    val email: Boolean,
)

enum class CaptureMode { FULL_AUTO, SMS_ONLY, NOTIFICATIONS_AND_EMAIL, NOTIFICATIONS_ONLY, EMAIL_ONLY, MANUAL }

/** What the screens should show for a mode. Both UIs read this; neither decides on its own. */
data class ModeFeatures(
    val mode: CaptureMode,
    val showReviewSection: Boolean,
    val showSourceSettings: Boolean,
    val showOrderItems: Boolean,
    val promptStatementImport: Boolean,
    val offerDailyReminder: Boolean,
    val homeLeadCard: HomeLeadCard,
)

enum class HomeLeadCard { REVIEW_BANNER, ADD_TODAYS_SPENDS }

object CaptureModeResolver {
    fun resolve(c: CaptureCapabilities): CaptureMode = when {
        c.sms && (c.notifications || c.email) -> CaptureMode.FULL_AUTO
        c.sms -> CaptureMode.SMS_ONLY
        c.notifications && c.email -> CaptureMode.NOTIFICATIONS_AND_EMAIL
        c.notifications -> CaptureMode.NOTIFICATIONS_ONLY
        c.email -> CaptureMode.EMAIL_ONLY
        else -> CaptureMode.MANUAL
    }

    fun features(c: CaptureCapabilities): ModeFeatures {
        val mode = resolve(c)
        val manual = mode == CaptureMode.MANUAL
        return ModeFeatures(
            mode = mode,
            showReviewSection = !manual,
            showSourceSettings = !manual,
            showOrderItems = c.notifications || c.email,
            // Without SMS, card swipes at shops can be missed; the monthly statement catches them.
            promptStatementImport = !c.sms,
            offerDailyReminder = manual,
            homeLeadCard = if (manual) HomeLeadCard.ADD_TODAYS_SPENDS else HomeLeadCard.REVIEW_BANNER,
        )
    }
}

package com.chamansahu.kuberlekh.security

import android.content.Context
import android.os.SystemClock
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * App lock: fingerprint / face, or the phone's own PIN, pattern or password.
 *
 * - Off until the user turns it on in Settings (they must unlock once to turn it on).
 * - When on: asked when the app starts and when it comes back after more than [GRACE_MILLIS]
 *   in the background. The SMS receiver keeps working while locked; nothing is shown until unlocked.
 * - The app never sees the fingerprint, face or PIN: Android checks them and only says yes or no.
 */
object AppLock {
    const val GRACE_MILLIS = 30_000L
    private const val PREFS = "kuberlekh_lock"
    private const val KEY_ON = "lock_on"
    private const val AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL // works on Android 8+; falls back to PIN

    private var backgroundedAt: Long? = null // elapsedRealtime; process death resets it → locks again

    fun isOn(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, false)

    fun setOn(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply()
    }

    /** Null if the phone can lock the app; otherwise a reason to show the user. */
    fun unavailableReason(context: Context): String? =
        when (BiometricManager.from(context).canAuthenticate(AUTHENTICATORS)) {
            BiometricManager.BIOMETRIC_SUCCESS -> null
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                "Set a screen lock (PIN, pattern or fingerprint) on your phone first."
            else -> "This phone doesn't support app lock."
        }

    fun onBackground() { backgroundedAt = SystemClock.elapsedRealtime() }

    /** Should the app ask to unlock now (app start, or back after the grace period)? */
    fun shouldLock(context: Context): Boolean {
        if (!isOn(context)) return false
        val since = backgroundedAt ?: return true
        return SystemClock.elapsedRealtime() - since > GRACE_MILLIS
    }

    fun unlocked() { backgroundedAt = null }

    fun prompt(activity: FragmentActivity, title: String, onSuccess: () -> Unit, onFail: (String) -> Unit) {
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle("Use fingerprint, face or your phone's screen lock")
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build()
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onFail(errString.toString())
        })
        prompt.authenticate(info)
    }
}

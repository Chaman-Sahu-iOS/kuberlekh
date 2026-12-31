package com.chamansahu.kuberlekh

import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import com.chamansahu.kuberlekh.security.AppLock
import com.chamansahu.kuberlekh.ui.AppState
import com.chamansahu.kuberlekh.ui.KuberLekhApp
import com.chamansahu.kuberlekh.ui.LockScreen
import com.chamansahu.kuberlekh.ui.onboarding.Onboarding
import com.chamansahu.kuberlekh.ui.onboarding.OnboardingScreen
import com.chamansahu.kuberlekh.ui.theme.KuberLekhTheme
import java.util.TimeZone

// FragmentActivity (not ComponentActivity) because the system unlock prompt needs it.
class MainActivity : FragmentActivity() {
    private lateinit var state: AppState
    private var locked by mutableStateOf(false)
    private var lockMessage by mutableStateOf<String?>(null)
    private var prompting = false
    private var onboarded by mutableStateOf(true)
    /** A split update file opened or shared from another app; imported once the app is unlocked. */
    private var sharedFile by mutableStateOf<android.net.Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // SECURITY: block screenshots and hide content in the recent-apps switcher. Only the
        // "KuberLekh Dev" build (debuggable, used for testing) allows screenshots; release never does.
        if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) == 0) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        }
        enableEdgeToEdge()

        val now = System.currentTimeMillis()
        val offsetMinutes = TimeZone.getDefault().getOffset(now) / 60_000
        // Engine + encrypted database live in the Application, shared with the SMS receiver.
        val debuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        state = AppState(applicationContext, engineHost, offsetMinutes, debuggable)
        if (savedInstanceState == null) state.log(com.chamansahu.kuberlekh.core.log.Feature.APP, "start")
        locked = AppLock.shouldLock(this)
        onboarded = Onboarding.isDone(this)
        state.openFromReminder = intent?.getStringExtra(com.chamansahu.kuberlekh.reminder.Reminders.EXTRA_OPEN)
        // Not again after a rotation (same intent): importing twice changes nothing, but would say so twice.
        if (savedInstanceState == null) sharedFile = splitFileFrom(intent)

        setContent {
            KuberLekhTheme {
                // While locked nothing from the app is composed, so no amounts or names are drawn.
                when {
                    locked -> LockScreen(lockMessage, onUnlock = ::askToUnlock)
                    !onboarded -> OnboardingScreen(state, onFinish = { Onboarding.setDone(this); onboarded = true })
                    else -> {
                        KuberLekhApp(state)
                        // Only here, after unlock and setup: the notice says what the update changed.
                        androidx.compose.runtime.LaunchedEffect(sharedFile) {
                            sharedFile?.let { state.importSplitUpdate(it) }
                            sharedFile = null
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(com.chamansahu.kuberlekh.reminder.Reminders.EXTRA_OPEN)?.let { state.openFromReminder = it }
        splitFileFrom(intent)?.let { sharedFile = it }
    }

    /** The file in "Open with KuberLekh" (VIEW) or "Share → KuberLekh" (SEND), if any. */
    private fun splitFileFrom(intent: android.content.Intent?): android.net.Uri? = when (intent?.action) {
        android.content.Intent.ACTION_VIEW -> intent.data
        android.content.Intent.ACTION_SEND ->
            androidx.core.content.IntentCompat.getParcelableExtra(intent, android.content.Intent.EXTRA_STREAM, android.net.Uri::class.java)
        else -> null
    }

    override fun onStart() {
        super.onStart()
        // Merchant payments whose bank SMS never came become review drafts (also when no new SMS arrives).
        Thread { engineHost.write { it.releaseExpiredMerchantPayments(System.currentTimeMillis()) } }.start()
        // Daily automatic backup (if turned on), so a lost phone or app never means lost spends.
        state.autoBackupIfDue()
        if (AppLock.shouldLock(this)) locked = true
        if (locked) askToUnlock()
    }

    override fun onStop() {
        AppLock.onBackground()
        super.onStop()
    }

    private fun askToUnlock() {
        if (prompting) return // the PIN screen pauses this activity; don't ask twice when it returns
        prompting = true
        lockMessage = null
        AppLock.prompt(this, "Unlock KuberLekh",
            onSuccess = { prompting = false; AppLock.unlocked(); locked = false },
            onFail = { prompting = false; lockMessage = it },
        )
    }

    override fun onDestroy() {
        state.dispose()
        super.onDestroy()
    }
}

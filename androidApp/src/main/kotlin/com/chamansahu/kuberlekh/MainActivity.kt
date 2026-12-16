package com.chamansahu.kuberlekh

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.chamansahu.kuberlekh.core.ExpenseEngine
import android.content.pm.ApplicationInfo
import com.chamansahu.kuberlekh.data.EncryptedDatabase
import com.chamansahu.kuberlekh.data.SecureSettings
import com.chamansahu.kuberlekh.ui.AppState
import com.chamansahu.kuberlekh.ui.KuberLekhApp
import com.chamansahu.kuberlekh.ui.theme.KuberLekhTheme
import java.util.TimeZone

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // SECURITY: block screenshots and hide content in the recent-apps switcher.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()

        val now = System.currentTimeMillis()
        val offsetMinutes = TimeZone.getDefault().getOffset(now) / 60_000
        val settings = SecureSettings(applicationContext)
        // Encrypted SQLCipher database; transactions survive restarts. Sample data only on request (Settings).
        val store = EncryptedDatabase.openStore(applicationContext, settings)
        val engine = ExpenseEngine(store = store).also { it.setOwnerNames(settings.ownerNames()) }
        val debuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val state = AppState(engine, offsetMinutes, settings, debuggable)

        setContent {
            KuberLekhTheme { KuberLekhApp(state) }
        }
    }
}

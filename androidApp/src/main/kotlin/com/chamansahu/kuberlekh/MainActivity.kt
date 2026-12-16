package com.chamansahu.kuberlekh

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import android.content.pm.ApplicationInfo
import com.chamansahu.kuberlekh.ui.AppState
import com.chamansahu.kuberlekh.ui.KuberLekhApp
import com.chamansahu.kuberlekh.ui.theme.KuberLekhTheme
import java.util.TimeZone

class MainActivity : ComponentActivity() {
    private lateinit var state: AppState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // SECURITY: block screenshots and hide content in the recent-apps switcher.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()

        val now = System.currentTimeMillis()
        val offsetMinutes = TimeZone.getDefault().getOffset(now) / 60_000
        // Engine + encrypted database live in the Application, shared with the SMS receiver.
        val debuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        state = AppState(applicationContext, engineHost, offsetMinutes, debuggable)

        setContent {
            KuberLekhTheme { KuberLekhApp(state) }
        }
    }

    override fun onDestroy() {
        state.dispose()
        super.onDestroy()
    }
}

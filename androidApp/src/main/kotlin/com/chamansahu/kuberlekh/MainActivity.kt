package com.chamansahu.kuberlekh

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.chamansahu.kuberlekh.core.ExpenseEngine
import com.chamansahu.kuberlekh.core.demo.DemoData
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
        // Demo data until capture + storage land. Every sample runs through the real engine pipeline.
        val engine = ExpenseEngine().also { DemoData.seed(it, now, offsetMinutes) }
        val state = AppState(engine, offsetMinutes)

        setContent {
            KuberLekhTheme { KuberLekhApp(state) }
        }
    }
}

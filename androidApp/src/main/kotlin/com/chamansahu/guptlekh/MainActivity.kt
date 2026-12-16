package com.chamansahu.guptlekh

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.chamansahu.guptlekh.core.ExpenseEngine
import com.chamansahu.guptlekh.core.demo.DemoData
import com.chamansahu.guptlekh.ui.AppState
import com.chamansahu.guptlekh.ui.GuptlekhApp
import com.chamansahu.guptlekh.ui.theme.GuptlekhTheme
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
            GuptlekhTheme { GuptlekhApp(state) }
        }
    }
}

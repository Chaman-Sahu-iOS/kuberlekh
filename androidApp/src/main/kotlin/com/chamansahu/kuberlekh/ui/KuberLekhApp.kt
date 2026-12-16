package com.chamansahu.kuberlekh.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chamansahu.kuberlekh.R
import com.chamansahu.kuberlekh.ui.activity.ActivityScreen
import com.chamansahu.kuberlekh.ui.add.AddScreen
import com.chamansahu.kuberlekh.ui.home.HomeScreen
import com.chamansahu.kuberlekh.ui.insights.InsightsScreen
import com.chamansahu.kuberlekh.ui.settings.SettingsScreen
import com.chamansahu.kuberlekh.ui.split.SplitScreen

enum class Tab { HOME, ACTIVITY, ADD, SPLIT, INSIGHTS }

/** Tab bar from the blueprint: Home · Activity · + · Split · Insights. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KuberLekhApp(state: AppState) {
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val version = state.version
    val reviewCount = remember(version) { state.toReview().size }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavigationBarItem(
                    selected = tab == Tab.HOME, onClick = { showSettings = false; tab = Tab.HOME },
                    icon = { Icon(painterResource(R.drawable.ic_home), contentDescription = null) },
                    label = { Text("Home") },
                )
                NavigationBarItem(
                    selected = tab == Tab.ACTIVITY, onClick = { showSettings = false; tab = Tab.ACTIVITY },
                    icon = {
                        BadgedBox(badge = { if (reviewCount > 0) Badge { Text("$reviewCount") } }) {
                            Icon(painterResource(R.drawable.ic_activity), contentDescription = null)
                        }
                    },
                    label = { Text("Activity") },
                )
                NavigationBarItem(
                    selected = tab == Tab.ADD, onClick = { showSettings = false; tab = Tab.ADD },
                    icon = {
                        Box(
                            Modifier.size(44.dp).background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("+", color = MaterialTheme.colorScheme.onSecondary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        }
                    },
                    label = null,
                    alwaysShowLabel = false,
                    modifier = Modifier,
                )
                NavigationBarItem(
                    selected = tab == Tab.SPLIT, onClick = { showSettings = false; tab = Tab.SPLIT },
                    icon = { Icon(painterResource(R.drawable.ic_split), contentDescription = null) },
                    label = { Text("Split") },
                )
                NavigationBarItem(
                    selected = tab == Tab.INSIGHTS, onClick = { showSettings = false; tab = Tab.INSIGHTS },
                    icon = { Icon(painterResource(R.drawable.ic_insights), contentDescription = null) },
                    label = { Text("Insights") },
                )
            }
        },
    ) { padding ->
        if (showSettings) {
            SettingsScreen(state, padding, onBack = { showSettings = false })
            return@Scaffold
        }
        when (tab) {
            Tab.HOME -> HomeScreen(
                state, padding,
                onOpenReview = { tab = Tab.ACTIVITY },
                onOpenInsights = { tab = Tab.INSIGHTS },
                onOpenSettings = { showSettings = true },
            )
            Tab.ACTIVITY -> ActivityScreen(state, padding)
            Tab.ADD -> AddScreen(state, padding, onDone = { tab = Tab.HOME })
            Tab.SPLIT -> SplitScreen(padding)
            Tab.INSIGHTS -> InsightsScreen(state, padding)
        }
    }
}

package com.chamansahu.kuberlekh.ui

import androidx.compose.runtime.saveable.rememberSaveableStateHolder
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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.LaunchedEffect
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
import com.chamansahu.kuberlekh.ui.detail.TransactionDetailScreen
import com.chamansahu.kuberlekh.ui.settings.SettingsScreen
import com.chamansahu.kuberlekh.ui.split.SplitScreen
import com.chamansahu.kuberlekh.ui.tour.coachTarget
import androidx.compose.foundation.layout.fillMaxSize

enum class Tab { HOME, ACTIVITY, ADD, SPLIT, INSIGHTS }

/** Tab bar from the blueprint: Home · Activity · + · Split · Insights. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KuberLekhApp(state: AppState) {
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showAnalytics by rememberSaveable { mutableStateOf(false) }
    var openTxnId by rememberSaveable { mutableStateOf<String?>(null) }
    val tabStates = rememberSaveableStateHolder()
    // Tapping the daily reminder opens the Add screen.
    LaunchedEffect(state.openFromReminder) {
        if (state.openFromReminder == com.chamansahu.kuberlekh.reminder.Reminders.OPEN_ADD) {
            showSettings = false; showAnalytics = false; openTxnId = null; tab = Tab.ADD
        }
        state.openFromReminder = null
    }
    // Which screens are used (analytics, on this phone only).
    LaunchedEffect(tab, showSettings, showAnalytics) {
        state.log(com.chamansahu.kuberlekh.core.log.Feature.SCREEN,
            when { showAnalytics -> "analytics"; showSettings -> "settings"; else -> tab.name.lowercase() })
    }
    val version = state.version
    val reviewCount = remember(version) { state.toReview().size }
    val settleCount = remember(version) { state.splitQuestionCount() }

    // Messages like "Marked as not a spend · Undo" or "Saved. 4 more … updated" show as a snackbar
    // at the bottom of whichever screen is open.
    val snackbar = remember { SnackbarHostState() }
    val notice = state.notice
    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        val canUndo = state.canUndo
        val result = snackbar.showSnackbar(
            message = notice,
            actionLabel = if (canUndo) "Undo" else null,
            withDismissAction = !canUndo,
            duration = if (canUndo) SnackbarDuration.Long else SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed && canUndo) state.undo() else state.clearNotice()
    }

    // First time on Home (or replayed from Settings): bubbles point at each part of the screen.
    val welcomeSeen = remember(version) { state.welcomeSeen() }
    val coach = remember { com.chamansahu.kuberlekh.ui.tour.CoachTargets() }
    LaunchedEffect(welcomeSeen) { if (!welcomeSeen) { showSettings = false; showAnalytics = false; openTxnId = null; tab = Tab.HOME } }

    androidx.compose.runtime.CompositionLocalProvider(com.chamansahu.kuberlekh.ui.tour.LocalCoachTargets provides coach) {
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavigationBarItem(
                    selected = tab == Tab.HOME, onClick = { showSettings = false; showAnalytics = false; openTxnId = null; tab = Tab.HOME },
                    icon = { Icon(painterResource(R.drawable.ic_home), contentDescription = null) },
                    label = { Text("Home") },
                )
                NavigationBarItem(
                    selected = tab == Tab.ACTIVITY, onClick = { showSettings = false; showAnalytics = false; openTxnId = null; tab = Tab.ACTIVITY },
                    modifier = Modifier.coachTarget(coach, "tab.activity"),
                    icon = {
                        BadgedBox(badge = { if (reviewCount > 0) Badge { Text("$reviewCount") } }) {
                            Icon(painterResource(R.drawable.ic_activity), contentDescription = null)
                        }
                    },
                    label = { Text("Activity") },
                )
                NavigationBarItem(
                    selected = tab == Tab.ADD, onClick = { showSettings = false; showAnalytics = false; openTxnId = null; tab = Tab.ADD },
                    modifier = Modifier.coachTarget(coach, "tab.add"),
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
                )
                NavigationBarItem(
                    selected = tab == Tab.SPLIT, onClick = { showSettings = false; showAnalytics = false; openTxnId = null; tab = Tab.SPLIT },
                    modifier = Modifier.coachTarget(coach, "tab.split"),
                    icon = {
                        BadgedBox(badge = { if (settleCount > 0) Badge { Text("$settleCount") } }) {
                            Icon(painterResource(R.drawable.ic_split), contentDescription = null)
                        }
                    },
                    label = { Text("Split") },
                )
                NavigationBarItem(
                    selected = tab == Tab.INSIGHTS, onClick = { showSettings = false; showAnalytics = false; openTxnId = null; tab = Tab.INSIGHTS },
                    modifier = Modifier.coachTarget(coach, "tab.insights"),
                    icon = { Icon(painterResource(R.drawable.ic_insights), contentDescription = null) },
                    label = { Text("Insights") },
                )
            }
        },
    ) { padding ->
        // Each tab keeps its own scroll position, open sections and filters while the detail page
        // or Settings is on top (and when switching tabs), so Back returns to the same place.
        openTxnId?.let { id ->
            TransactionDetailScreen(state, id, padding, onClose = { openTxnId = null })
            return@Scaffold
        }
        if (showAnalytics) {
            com.chamansahu.kuberlekh.ui.settings.AnalyticsScreen(state, padding, onBack = { showAnalytics = false })
            return@Scaffold
        }
        if (showSettings) {
            SettingsScreen(state, padding, onBack = { showSettings = false }, onOpenAnalytics = { showAnalytics = true })
            return@Scaffold
        }
        tabStates.SaveableStateProvider(tab.name) { when (tab) {
            Tab.HOME -> HomeScreen(
                state, padding,
                onOpenReview = { tab = Tab.ACTIVITY },
                onOpenInsights = { tab = Tab.INSIGHTS },
                onOpenSettings = { showSettings = true },
                onOpen = { openTxnId = it },
            )
            Tab.ACTIVITY -> ActivityScreen(state, padding, onOpen = { openTxnId = it })
            Tab.ADD -> AddScreen(state, padding, onDone = { tab = Tab.HOME })
            Tab.SPLIT -> SplitScreen(state, padding, onOpenTxn = { openTxnId = it })
            Tab.INSIGHTS -> InsightsScreen(state, padding, onOpen = { openTxnId = it })
        } }
    }
    // After a split or settle-up with a paired friend: send them the update now (one tap).
    val sendTo = state.sendPrompt
    if (sendTo.isNotEmpty()) {
        val context = androidx.compose.ui.platform.LocalContext.current
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { state.dismissSendPrompt() },
            title = { Text("Send update?") },
            text = { Text("So ${sendTo.joinToString(" and ") { it.label }}'s phone shows the same hisaab. You pick WhatsApp, Quick Share or AirDrop.") },
            confirmButton = {
                androidx.compose.foundation.layout.Column {
                    sendTo.forEach { p ->
                        androidx.compose.material3.TextButton(onClick = {
                            state.splitUpdateIntent(p.key, p.label)?.let(context::startActivity)
                            if (sendTo.size == 1) state.dismissSendPrompt()
                        }) { Text(if (sendTo.size == 1) "Send" else "Send to ${p.label}") }
                    }
                }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { state.dismissSendPrompt() }) { Text("Later") } },
        )
    }
    if (!welcomeSeen && tab == Tab.HOME && !showSettings && !showAnalytics && openTxnId == null) {
        com.chamansahu.kuberlekh.ui.tour.CoachTour(coach, onDone = { state.finishWelcome() })
    }
    }
    }
}

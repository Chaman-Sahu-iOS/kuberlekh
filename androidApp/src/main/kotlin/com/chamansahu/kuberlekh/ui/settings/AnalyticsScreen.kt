package com.chamansahu.kuberlekh.ui.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chamansahu.kuberlekh.core.log.LogReport
import com.chamansahu.kuberlekh.ui.AppState
import com.chamansahu.kuberlekh.ui.SectionCard
import com.chamansahu.kuberlekh.ui.theme.AppColors

/**
 * Analytics & logs, on this phone only: how each feature is used, how well bank messages are read
 * (per sender), and the event log with filters (level, feature, period, text). Nothing personal is
 * recorded: no amounts, names, message text or account numbers.
 */
@Composable
fun AnalyticsScreen(state: AppState, contentPadding: PaddingValues, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var tab by rememberSaveable { mutableStateOf(0) }
    var period by rememberSaveable { mutableStateOf("30d") }
    var levels by remember { mutableStateOf(setOf<String>()) }
    var features by remember { mutableStateOf(setOf<String>()) }
    var text by rememberSaveable { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    val version = state.version

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) runCatching {
            state.appContext.contentResolver.openOutputStream(uri, "wt")?.use { it.write(state.logExport().encodeToByteArray()) }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear the log?") },
            text = { Text("Usage counts and capture health start again from now. Your spends aren't touched.") },
            confirmButton = { TextButton(onClick = { state.clearLog(); confirmClear = false }) { Text("Clear", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }

    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("← Back") }
            Text("Analytics & logs", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        TabRow(selectedTabIndex = tab) {
            listOf("Usage", "Capture", "Log").forEachIndexed { i, t ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LogReport.periods.forEach { p -> FilterChip(selected = period == p.key, onClick = { period = p.key }, label = { Text(p.label) }) }
        }
        when (tab) {
            0 -> UsageList(state, period, version)
            1 -> CaptureList(state, period, version)
            else -> LogList(
                state, period, version, levels, features, text,
                onLevels = { levels = it }, onFeatures = { features = it }, onText = { text = it },
                onExport = { export.launch("KuberLekh-log.txt") }, onClear = { confirmClear = true },
            )
        }
    }
}

@Composable
private fun UsageList(state: AppState, period: String, version: Int) {
    val groups = remember(period, version) { state.analyticsUsage(period) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (groups.isEmpty()) item { Text("Nothing recorded in this period yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(groups, key = { it.feature }) { g ->
            SectionCard {
                Row {
                    Text(g.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("${g.total}", fontWeight = FontWeight.Bold)
                }
                g.lines.forEach { line ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row {
                            Text(line.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text("${line.count}", fontWeight = FontWeight.SemiBold)
                        }
                        Box(Modifier.fillMaxWidth().height(6.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(3.dp))) {
                            Box(Modifier.fillMaxWidth(line.fraction.toFloat().coerceIn(0.02f, 1f)).height(6.dp)
                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp)))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CaptureList(state: AppState, period: String, version: Int) {
    val lines = remember(period, version) { state.analyticsHealth(period) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text(
                "Per sender: how many messages arrived and what became of them. Skipped ones are OTPs, offers and reminders. " +
                    "\"Not recognised\" means a money message in a format the app doesn't know yet.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (lines.isEmpty()) item { Text("No messages in this period.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(lines, key = { it.sender + it.source }) { h ->
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(h.sender, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    Text(h.source, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(if (h.unknown > 0) "⚠" else "✓", color = if (h.unknown > 0) MaterialTheme.colorScheme.secondary else AppColors.good)
                }
                Text(h.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (h.warning.isNotEmpty()) Text(h.warning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            }
        }
    }
}

@Composable
private fun LogList(
    state: AppState, period: String, version: Int,
    levels: Set<String>, features: Set<String>, text: String,
    onLevels: (Set<String>) -> Unit, onFeatures: (Set<String>) -> Unit, onText: (String) -> Unit,
    onExport: () -> Unit, onClear: () -> Unit,
) {
    val rows = remember(period, version, levels, features, text) {
        state.logRows(features.toList(), levels.toList(), period, text)
    }
    LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            OutlinedTextField(value = text, onValueChange = { onText(it.take(40)) }, modifier = Modifier.fillMaxWidth(),
                singleLine = true, placeholder = { Text("🔍  Search events") })
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LogReport.levels.forEach { l ->
                    FilterChip(selected = l.key in levels, onClick = { onLevels(if (l.key in levels) levels - l.key else levels + l.key) },
                        label = { Text(l.label) }, leadingIcon = { LevelDot(l.key) })
                }
            }
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LogReport.features.forEach { f ->
                    FilterChip(selected = f.key in features, onClick = { onFeatures(if (f.key in features) features - f.key else features + f.key) },
                        label = { Text(f.label) })
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${rows.size} events" + if (rows.size >= 500) " (newest 500)" else "", Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge)
                if (levels.isNotEmpty() || features.isNotEmpty()) TextButton(onClick = { onLevels(emptySet()); onFeatures(emptySet()) }) { Text("Clear filters") }
                val context = androidx.compose.ui.platform.LocalContext.current
                TextButton(onClick = { context.startActivity(state.reportIntent()) }) { Text("Send report") }
                TextButton(onClick = onExport) { Text("Export") }
                TextButton(onClick = onClear) { Text("Clear", color = MaterialTheme.colorScheme.error) }
            }
        }
        items(rows, key = { it.key }) { r ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.padding(top = 6.dp)) { LevelDot(r.level) }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(r.title, style = MaterialTheme.typography.bodyMedium)
                    if (r.detail.isNotEmpty()) Text(r.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${r.time} · ${r.feature}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun LevelDot(level: String) {
    val c: Color = when (level) {
        "ERROR" -> AppColors.bad
        "WARN" -> MaterialTheme.colorScheme.secondary
        else -> AppColors.good
    }
    Box(Modifier.size(8.dp).background(c, CircleShape))
}

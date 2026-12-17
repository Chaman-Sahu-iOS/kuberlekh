package com.chamansahu.kuberlekh.ui.activity

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.chamansahu.kuberlekh.core.categorize.CategoryCatalog
import com.chamansahu.kuberlekh.core.insights.CalendarMath
import com.chamansahu.kuberlekh.core.insights.TransactionFilter

private val MODES = listOf("UPI", "Credit card", "Debit card", "Cash", "Wallets & meal cards", "Bank account", "Bank transfer")

/** Search box + filter chips for Activity: month, category group, paid with, not-a-spend. */
@Composable
fun SearchAndFilters(filter: TransactionFilter, current: Pair<Int, Int>, onChange: (TransactionFilter) -> Unit) {
    Column {
        OutlinedTextField(
            value = filter.text,
            onValueChange = { onChange(filter.copy(text = it.take(40))) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("🔍  Search payee, note, amount…") },
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // Month
            val months = (0 until 12).map { back ->
                val idx = current.first * 12 + (current.second - 1) - back
                idx / 12 to idx % 12 + 1
            }
            ChipMenu(
                label = filter.yearMonth?.let { (y, m) -> "${CalendarMath.MONTH_NAMES[m - 1].take(3)} $y" } ?: "Any month",
                selected = filter.yearMonth != null,
                options = listOf("Any month") + months.map { (y, m) -> "${CalendarMath.MONTH_NAMES[m - 1]} $y" },
                onPick = { i -> onChange(filter.copy(yearMonth = if (i == 0) null else months[i - 1])) },
            )
            // Category group
            val groups = CategoryCatalog.groupNames.entries.toList()
            ChipMenu(
                label = filter.group?.let { CategoryCatalog.groupNames[it] } ?: "Any category",
                selected = filter.group != null,
                options = listOf("Any category") + groups.map { it.value },
                onPick = { i -> onChange(filter.copy(group = if (i == 0) null else groups[i - 1].key)) },
            )
            // Paid with
            ChipMenu(
                label = filter.modeLabel ?: "Paid with",
                selected = filter.modeLabel != null,
                options = listOf("Any method") + MODES,
                onPick = { i -> onChange(filter.copy(modeLabel = if (i == 0) null else MODES[i - 1])) },
            )
            FilterChip(
                selected = filter.onlyNotSpends,
                onClick = { onChange(filter.copy(onlyNotSpends = !filter.onlyNotSpends)) },
                label = { Text("Not a spend") },
            )
            if (filter.isActive) TextButton(onClick = { onChange(TransactionFilter()) }) { Text("Clear") }
        }
    }
}

@Composable
private fun ChipMenu(label: String, selected: Boolean, options: List<String>, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(selected = selected, onClick = { open = true }, label = { Text("$label ▾") })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEachIndexed { i, o ->
                DropdownMenuItem(text = { Text(o) }, onClick = { open = false; onPick(i) })
            }
        }
    }
}

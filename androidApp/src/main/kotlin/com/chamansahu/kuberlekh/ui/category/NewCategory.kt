package com.chamansahu.kuberlekh.ui.category

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.chamansahu.kuberlekh.core.categorize.CategoryCatalog
import com.chamansahu.kuberlekh.ui.AppState
import com.chamansahu.kuberlekh.ui.Dot
import com.chamansahu.kuberlekh.ui.theme.AppColors

/** "+ New category" chip; opens [NewCategoryDialog] and hands back the new category's id. */
@Composable
fun NewCategoryChip(state: AppState, moneyIn: Boolean = false, onCreated: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    AssistChip(onClick = { open = true }, label = { Text("+ New category") })
    if (open) NewCategoryDialog(state, moneyIn, onDismiss = { open = false }, onCreated = { open = false; onCreated(it) })
}

/** Name + group. The group decides the colour and where it shows in Insights. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewCategoryDialog(state: AppState, moneyIn: Boolean = false, onDismiss: () -> Unit, onCreated: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    // A "Money in" category (for credits) or a spend category; the two never mix.
    var group by remember { mutableStateOf(if (moneyIn) CategoryCatalog.INCOME_GROUP else "other") }
    var touched by remember { mutableStateOf(false) }
    val problem = CategoryCatalog.nameProblem(name)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (moneyIn) "New money-in category" else "New category") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(CategoryCatalog.MAX_NAME_LENGTH + 5); touched = true },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Name") },
                    placeholder = { Text("e.g. Pet care, Gym, Kids' school") },
                    isError = touched && problem != null,
                    supportingText = { if (touched && problem != null) Text(problem) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                if (!moneyIn) Text("Part of", style = MaterialTheme.typography.labelLarge)
                if (!moneyIn) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CategoryCatalog.groupNames.filterKeys { it != CategoryCatalog.INCOME_GROUP }.forEach { (id, label) ->
                        FilterChip(
                            selected = group == id,
                            onClick = { group = id },
                            label = { Text(label) },
                            leadingIcon = { Dot(AppColors.group(id)) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = problem == null,
                onClick = { state.addCategory(name, group)?.let { onCreated(it) } },
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

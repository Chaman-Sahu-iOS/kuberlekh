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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.animateScrollBy
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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

/** Name, group (where it shows in Insights) and an optional colour (default: the group's). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewCategoryDialog(state: AppState, moneyIn: Boolean = false, onDismiss: () -> Unit, onCreated: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    // A "Money in" category (for credits) or a spend category; the two never mix.
    var group by remember { mutableStateOf(if (moneyIn) CategoryCatalog.INCOME_GROUP else "other") }
    var touched by remember { mutableStateOf(false) }
    var color by remember { mutableStateOf<String?>(null) }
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
                Text("Colour", style = MaterialTheme.typography.labelLarge)
                ColorSwatches(groupColor = AppColors.group(group), selected = color, onPick = { color = it })
            }
        },
        confirmButton = {
            TextButton(
                enabled = problem == null,
                onClick = { state.addCategory(name, group, color)?.let { onCreated(it) } },
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * One tap colour choice: the first circle is the group's colour (no own colour), then the app's palette.
 * The chosen one has a ring.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorSwatches(groupColor: androidx.compose.ui.graphics.Color, selected: String?, onPick: (String?) -> Unit) {
    // One row that scrolls left and right; opens with the chosen colour in view.
    // A plain scrolling Row (not LazyRow) so it is safe inside AlertDialog; 31 dots are cheap.
    val colors = CategoryCatalog.COLORS
    val scroll = androidx.compose.foundation.rememberScrollState()
    val step = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.roundToPx() }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val i = selected?.let { colors.indexOf(it) + 1 } ?: 0
        if (i > 2) scroll.scrollTo((i - 2) * step)
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth()) {
        androidx.compose.foundation.layout.Row(
            Modifier.horizontalScroll(scroll).padding(vertical = 4.dp).padding(end = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Swatch(groupColor, selected == null, "Group colour") { onPick(null) }
            colors.forEachIndexed { i, hex -> Swatch(AppColors.hex(hex), selected == hex, "Colour ${i + 1}") { onPick(hex) } }
        }
        // Arrow on the right says "more colours this way"; tap it to move along. Hidden at the end.
        if (scroll.canScrollForward) {
            val bg = MaterialTheme.colorScheme.surface
            androidx.compose.foundation.layout.Box(
                Modifier.align(androidx.compose.ui.Alignment.CenterEnd)
                    .size(width = 44.dp, height = 40.dp)
                    .background(
                        androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(bg.copy(alpha = 0f), bg, bg)),
                    )
                    .clickable(onClickLabel = "More colours") { scope.launch { scroll.animateScrollBy(step * 5f) } },
                contentAlignment = androidx.compose.ui.Alignment.CenterEnd,
            ) {
                androidx.compose.foundation.layout.Box(
                    Modifier.size(28.dp).background(MaterialTheme.colorScheme.secondaryContainer, androidx.compose.foundation.shape.CircleShape),
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) {
                    Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
        }
    }
}

@Composable
private fun Swatch(color: androidx.compose.ui.graphics.Color, on: Boolean, label: String, onClick: () -> Unit) {
    androidx.compose.foundation.layout.Box(
        Modifier.size(32.dp)
            .border(if (on) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, androidx.compose.foundation.shape.CircleShape)
            .padding(if (on) 5.dp else 0.dp)
            .background(color, androidx.compose.foundation.shape.CircleShape)
            .clickable(onClickLabel = label, onClick = onClick),
    )
}

/** Change the colour of one of your own categories (Settings → Your categories). */
@Composable
fun CategoryColorDialog(state: AppState, info: com.chamansahu.kuberlekh.core.categorize.CategoryInfo, onDismiss: () -> Unit) {
    var color by remember { mutableStateOf(info.color) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Colour for ${info.short}") },
        text = { ColorSwatches(groupColor = AppColors.group(info.group), selected = color, onPick = { color = it }) },
        confirmButton = { TextButton(onClick = { state.setCategoryColor(info.id, color); onDismiss() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

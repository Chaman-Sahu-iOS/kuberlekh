package com.chamansahu.kuberlekh.ui.add

import com.chamansahu.kuberlekh.ui.category.NewCategoryChip
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.app.DatePickerDialog
import androidx.compose.ui.platform.LocalContext
import com.chamansahu.kuberlekh.ui.dayOf
import java.util.Calendar
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chamansahu.kuberlekh.core.categorize.CategoryCatalog
import com.chamansahu.kuberlekh.core.entry.AmountKeypad
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.ui.AppState
import com.chamansahu.kuberlekh.ui.Dot
import com.chamansahu.kuberlekh.ui.theme.AppColors

private val MODES = listOf(PaymentMode.CASH to "Cash", PaymentMode.UPI to "UPI", PaymentMode.CREDIT_CARD to "Card")

private val KEYS = listOf(
    listOf("1", "2", "3"),
    listOf("4", "5", "6"),
    listOf("7", "8", "9"),
    listOf(".", "0", AmountKeypad.BACKSPACE),
)

/**
 * Blueprint S7 + S8: keypad quick add, and voice ("200 sabzi cash").
 * Voice uses the phone's own speech service through a system screen, so the app needs no
 * microphone permission and never handles audio. Only the recognised text comes back, and it
 * only fills the fields: the user still taps Save. (Privacy note shown in Settings.)
 */
@Composable
fun AddScreen(state: AppState, contentPadding: PaddingValues, onDone: () -> Unit) {
    var amountText by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var categoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var categoryPicked by rememberSaveable { mutableStateOf(false) }
    var modeName by rememberSaveable { mutableStateOf(PaymentMode.CASH.name) }
    var heard by rememberSaveable { mutableStateOf<String?>(null) }
    var voiceError by rememberSaveable { mutableStateOf<String?>(null) }
    // When it was spent: null = now. Forgot yesterday's auto? Pick Yesterday or any past date.
    var whenMillis by rememberSaveable { mutableStateOf<Long?>(null) }
    var dateMode by rememberSaveable { mutableStateOf("today") } // today | yesterday | picked
    // Spent (default) or Received (cash from family, rent, salary in cash): never part of spending.
    var received by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val mode = PaymentMode.valueOf(modeName)
    val amount = AmountKeypad.toMoney(amountText)

    fun applyText(text: String) {
        val e = state.parseQuickEntry(text)
        e.amount?.let { amountText = AmountKeypad.fromMoney(it) }
        if (e.note.isNotBlank()) note = e.note
        if (e.received && !received) { received = true; categoryId = null; categoryPicked = false }
        if (e.categoryId != null && !received) { categoryId = e.categoryId; categoryPicked = false }
        modeName = e.mode.name
    }

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode != Activity.RESULT_OK || text.isNullOrBlank()) {
            voiceError = "Didn't catch that. Try again, or use the keypad."
            return@rememberLauncherForActivityResult
        }
        heard = text
        voiceError = null
        applyText(text)
    }

    val showTip = remember(state.version) { state.tipVisible(com.chamansahu.kuberlekh.ui.tour.Tour.Tip.ADD) }

    // Layout: the top part scrolls if needed; keypad, Speak and Save are always visible at the bottom.
    Column(
        Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (showTip) com.chamansahu.kuberlekh.ui.tour.TipCard(com.chamansahu.kuberlekh.ui.tour.Tour.Tip.ADD) {
                state.dismissTip(com.chamansahu.kuberlekh.ui.tour.Tour.Tip.ADD)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = !received, onClick = { if (received) { received = false; categoryId = null; categoryPicked = false } },
                    label = { Text("− Spent") })
                FilterChip(selected = received, onClick = { if (!received) { received = true; categoryId = null; categoryPicked = false } },
                    label = { Text("+ Received") })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (received) "Money received" else "Add a spend", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                MODES.forEach { (m, label) ->
                    FilterChip(
                        selected = mode == m,
                        onClick = { modeName = m.name },
                        label = { Text(label) },
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }

            Text(
                (if (received) "+ ₹ " else "₹ ") + amountText.ifEmpty { "0" },
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Amount ${amountText.ifEmpty { "0" }} rupees" },
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.ExtraBold,
                color = when {
                    amount == null -> MaterialTheme.colorScheme.onSurfaceVariant
                    received -> AppColors.good
                    else -> MaterialTheme.colorScheme.onBackground
                },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val day = 86_400_000L
                val now = System.currentTimeMillis()
                FilterChip(selected = dateMode == "today", onClick = { whenMillis = null; dateMode = "today" }, label = { Text("Today") })
                FilterChip(selected = dateMode == "yesterday", onClick = { whenMillis = now - day; dateMode = "yesterday" }, label = { Text("Yesterday") })
                FilterChip(
                    selected = dateMode == "picked",
                    onClick = {
                        val c = Calendar.getInstance().apply { timeInMillis = whenMillis ?: now }
                        DatePickerDialog(context, { _, y, m, d ->
                            whenMillis = Calendar.getInstance().apply { set(y, m, d) }.timeInMillis.coerceAtMost(System.currentTimeMillis())
                            dateMode = "picked"
                        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).apply {
                            datePicker.maxDate = System.currentTimeMillis()
                        }.show()
                    },
                    label = { Text(if (dateMode == "picked" && whenMillis != null) "📅 ${dayOf(whenMillis!!)}" else "📅 Pick date") },
                )
            }
            heard?.let {
                Text("Heard: “$it”", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            voiceError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }

            OutlinedTextField(
                value = note,
                onValueChange = { v ->
                    note = v.take(40)
                    // Suggest a category from the words until the user picks one themselves.
                    if (!categoryPicked && !received) categoryId = state.parseQuickEntry(note).categoryId
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(if (received) "From whom / what for?" else "What for?") },
                placeholder = { Text(if (received) "e.g. Papa, rent, salary" else "e.g. sabzi, auto, chai") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )

            // One swipeable row of categories; the chosen or suggested one comes first.
            val categories = (if (received) CategoryCatalog.moneyIn else CategoryCatalog.all.filter { it.id != CategoryCatalog.UNCATEGORISED })
                .sortedByDescending { it.id == categoryId }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                categories.forEach { c ->
                    FilterChip(
                        selected = categoryId == c.id,
                        onClick = {
                            categoryId = if (categoryId == c.id) null else c.id
                            categoryPicked = true
                        },
                        label = { Text(c.short) },
                        leadingIcon = { Dot(AppColors.group(c.group)) },
                    )
                }
                NewCategoryChip(state, moneyIn = received) { categoryId = it; categoryPicked = true }
            }
        }

        // Always visible: keypad + actions.
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            KEYS.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { key ->
                        Box(
                            Modifier
                                .weight(1f)
                                .height(48.dp)
                                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
                                .clickable(onClickLabel = if (key == AmountKeypad.BACKSPACE) "Delete" else key) {
                                    amountText = AmountKeypad.press(amountText, key)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(key, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                        .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say amount and what for, e.g. “200 sabzi cash”")
                    voiceError = null
                    try {
                        voice.launch(intent)
                    } catch (e: ActivityNotFoundException) {
                        voiceError = "Voice input isn't available on this phone. Use the keypad."
                    }
                },
                modifier = Modifier.weight(1f).height(50.dp),
            ) { Text("🎤  Speak") }
            Button(
                onClick = {
                    val a = amount ?: return@Button
                    val at = whenMillis ?: System.currentTimeMillis()
                    if (received) {
                        val from = note.trim().ifEmpty { CategoryCatalog.info(categoryId).short.takeIf { categoryId != null } ?: "Cash received" }
                        state.addReceived(a, from, mode, categoryId, at)
                    } else {
                        val label = note.trim().ifEmpty { CategoryCatalog.info(categoryId).short.takeIf { categoryId != null } ?: "Cash spend" }
                        state.addSpend(a, label, mode, categoryId, at)
                    }
                    amountText = ""; note = ""; categoryId = null; categoryPicked = false; heard = null; whenMillis = null; dateMode = "today"; received = false
                    onDone()
                },
                enabled = amount != null,
                modifier = Modifier.weight(1f).height(50.dp),
            ) { Text("Save") }
        }
    }
}

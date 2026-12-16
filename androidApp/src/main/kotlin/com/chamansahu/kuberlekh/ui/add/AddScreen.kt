package com.chamansahu.kuberlekh.ui.add

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
 * only fills the fields: the user still taps Save.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddScreen(state: AppState, contentPadding: PaddingValues, onDone: () -> Unit) {
    var amountText by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var categoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var categoryPicked by rememberSaveable { mutableStateOf(false) }
    var modeName by rememberSaveable { mutableStateOf(PaymentMode.CASH.name) }
    var heard by rememberSaveable { mutableStateOf<String?>(null) }
    var voiceError by rememberSaveable { mutableStateOf<String?>(null) }
    val mode = PaymentMode.valueOf(modeName)
    val amount = AmountKeypad.toMoney(amountText)

    fun applyText(text: String) {
        val e = state.parseQuickEntry(text)
        e.amount?.let { amountText = AmountKeypad.fromMoney(it) }
        if (e.note.isNotBlank()) note = e.note
        if (e.categoryId != null) { categoryId = e.categoryId; categoryPicked = false }
        modeName = e.mode.name
    }

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return@rememberLauncherForActivityResult
        heard = text
        voiceError = null
        applyText(text)
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Add a spend", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        // Amount
        Text(
            "₹ " + amountText.ifEmpty { "0" },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Amount ${amountText.ifEmpty { "0" }} rupees" },
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.ExtraBold,
            color = if (amount == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground,
        )

        heard?.let {
            Text("Heard: “$it”", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        voiceError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }

        // Paid with
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MODES.forEach { (m, label) ->
                FilterChip(selected = mode == m, onClick = { modeName = m.name }, label = { Text(label) })
            }
        }

        OutlinedTextField(
            value = note,
            onValueChange = { v ->
                note = v.take(40)
                // Suggest a category from the words until the user picks one themselves.
                if (!categoryPicked) categoryId = state.parseQuickEntry(note).categoryId
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("What for?") },
            placeholder = { Text("e.g. sabzi, auto, chai") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CategoryCatalog.all.filter { it.id != CategoryCatalog.UNCATEGORISED }.forEach { c ->
                FilterChip(
                    selected = categoryId == c.id,
                    onClick = {
                        categoryId = if (categoryId == c.id) null else c.id
                        categoryPicked = true
                    },
                    label = { Text(c.name.substringAfter("› ")) },
                    leadingIcon = { Dot(AppColors.group(c.group)) },
                )
            }
        }

        // Keypad
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            KEYS.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { key ->
                        Box(
                            Modifier
                                .weight(1f)
                                .height(52.dp)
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
                        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                        .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say amount and what for, e.g. “200 sabzi cash”")
                    try {
                        voice.launch(intent)
                    } catch (e: ActivityNotFoundException) {
                        voiceError = "Voice input isn't available on this phone. Use the keypad."
                    }
                },
                modifier = Modifier.weight(1f).height(52.dp),
            ) { Text("🎤  Speak") }
            Button(
                onClick = {
                    val a = amount ?: return@Button
                    val label = note.trim().ifEmpty { CategoryCatalog.info(categoryId).name.substringAfter("› ").takeIf { categoryId != null } ?: "Cash spend" }
                    state.addSpend(a, label, mode, categoryId)
                    amountText = ""; note = ""; categoryId = null; categoryPicked = false; heard = null
                    onDone()
                },
                enabled = amount != null,
                modifier = Modifier.weight(1f).height(52.dp),
            ) { Text("Save") }
        }
        Text(
            "Voice uses your phone's speech service; KuberLekh gets only the text and never records audio.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

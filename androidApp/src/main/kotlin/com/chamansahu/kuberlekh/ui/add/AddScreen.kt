package com.chamansahu.kuberlekh.ui.add

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.chamansahu.kuberlekh.ui.AppState

/** Placeholder until the keypad and voice screens (blueprint S7, S8) are built. */
@Composable
fun AddScreen(state: AppState, contentPadding: PaddingValues, onDone: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(contentPadding).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Add a spend", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
        Text(
            "Keypad and voice entry are next. Try a quick cash spend to see Home update:",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = { state.addCash(150, "Auto", "transport.cab"); onDone() }, modifier = Modifier.fillMaxWidth()) { Text("Add ₹150 cash · Auto") }
        Button(onClick = { state.addCash(60, "Milk", "groceries.daily"); onDone() }, modifier = Modifier.fillMaxWidth()) { Text("Add ₹60 cash · Milk") }
    }
}

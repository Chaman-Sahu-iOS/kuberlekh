package com.chamansahu.kuberlekh.ui.settings

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chamansahu.kuberlekh.ui.AppState
import com.chamansahu.kuberlekh.ui.SectionCard

/**
 * Settings → Bank statement. The user picks the account, then a CSV or Excel statement downloaded from
 * net banking. The file is read in memory, matched with what the app already has, and only the missing
 * transactions are added, as review cards. The file itself is not kept.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatementSection(state: AppState) {
    val context = LocalContext.current
    val accounts = remember(state.version) { state.knownAccounts() }
    var picked by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var notSure by remember { mutableStateOf(false) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
        val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
        if (bytes == null) state.statementStatus = "Couldn't open that file." else state.importStatement(bytes, name, if (notSure) null else picked)
    }
    SectionCard {
        Text("Bank statement", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(
            "Banks don't send SMS for every small payment. Once a month, import your statement (CSV or Excel " +
                "from net banking): spends already here are matched, and only the missing ones are added for you to review. " +
                "The file is read on this phone and not kept.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("Which account is it for?", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            accounts.forEach { a ->
                FilterChip(selected = !notSure && picked == a, onClick = { picked = a; notSure = false },
                    label = { Text(listOfNotNull(a.second, "··" + a.first).joinToString(" ")) })
            }
            FilterChip(selected = notSure, onClick = { notSure = true; picked = null }, label = { Text("Not sure") })
        }
        OutlinedButton(
            enabled = notSure || picked != null,
            onClick = {
                open.launch(arrayOf(
                    "text/csv", "text/comma-separated-values", "text/plain",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "application/vnd.ms-excel", "application/pdf", "application/octet-stream",
                ))
            },
        ) { Text("Choose statement file") }
        state.statementStatus?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
    }
}

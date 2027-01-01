package com.chamansahu.kuberlekh.ui

import com.chamansahu.kuberlekh.core.insights.amountSign
import com.chamansahu.kuberlekh.core.insights.moneyTag
import com.chamansahu.kuberlekh.core.insights.moneyRole
import com.chamansahu.kuberlekh.core.insights.MoneyRole
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chamansahu.kuberlekh.core.categorize.CategoryCatalog
import com.chamansahu.kuberlekh.core.model.Transaction
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.ui.theme.AppColors

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = container),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
fun MerchantAvatar(name: String, group: String, size: Int = 36, color: Color? = null) {
    Box(
        Modifier.size(size.dp).background(color ?: AppColors.group(group), RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?",
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
fun Dot(color: Color) {
    Box(Modifier.size(10.dp).background(color, CircleShape))
}

@Composable
fun TransactionRow(t: Transaction, subtitle: String, modifier: Modifier = Modifier) {
    val group = CategoryCatalog.groupOf(t.categoryId)
    val name = prettyMerchant(t.merchant)
    Row(modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        MerchantAvatar(name, group, color = AppColors.category(t.categoryId))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Spacer(Modifier.width(8.dp))
        // Spends plain; money in green "+"; anything not counted (card bill, transfer, Not a spend) grey with a tag.
        val role = t.moneyRole()
        val color = when (role) {
            MoneyRole.SPEND -> MaterialTheme.colorScheme.onSurface
            MoneyRole.REFUND, MoneyRole.RECEIVED -> AppColors.good
            MoneyRole.NOT_COUNTED -> MaterialTheme.colorScheme.outline
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                t.amountSign() + t.myShare.format(),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (role == MoneyRole.NOT_COUNTED) FontWeight.Normal else FontWeight.SemiBold,
                color = color,
            )
            t.moneyTag()?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1) }
        }
    }
}

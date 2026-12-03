package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.localization.displayTitle
import com.example.ui.theme.MoneyDebtBlue
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import java.text.DecimalFormat

@Composable
fun TransactionCardItem(
    tx: TransactionRecord,
    partyName: String?,
    boxName: String?,
    timeString: String,
    currencyFormat: DecimalFormat,
    defaultCurrencySymbol: String = "ر.ي",
    onClick: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isEnglish = LocalIsEnglish.current
    val isPositive = tx.type in listOf(
        TransactionType.CUSTOMER_RECEIPT,
        TransactionType.INCOME,
        TransactionType.PRODUCT_SALE
    )
    val color = when (tx.type) {
        TransactionType.CUSTOMER_RECEIPT, TransactionType.INCOME, TransactionType.PRODUCT_SALE -> MoneyIncomeGreen
        TransactionType.SUPPLIER_PAYMENT, TransactionType.EXPENSE -> MoneyExpenseRed
        TransactionType.PRODUCT_PURCHASE -> Color(0xFF0284C7)
        TransactionType.CUSTOMER_NEW_DEBIT -> MoneyDebtBlue
        TransactionType.SUPPLIER_NEW_CREDIT -> Color(0xFFC2185B)
        TransactionType.TRANSFER -> Color(0xFF00897B)
        TransactionType.SETTLEMENT -> Color(0xFF7B1FA2)
    }

    val categoryIcon = getCategoryIcon(tx.category, tx.type)
    val currencyLabel = tx.currency.ifBlank { defaultCurrencySymbol }

    val cardModifier = if (onClick != null) {
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable { onClick() }
    } else {
        modifier.fillMaxWidth()
    }

    Card(
        modifier = cardModifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(color.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = categoryIcon,
                    contentDescription = tx.type.displayTitle(isEnglish),
                    tint = color,
                    modifier = Modifier.size(21.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = tx.type.displayTitle(isEnglish),
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (!partyName.isNullOrBlank()) {
                        Text(
                            text = " • $partyName",
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 3.dp)
                ) {
                    if (tx.referenceNumber.isNotBlank()) {
                        Surface(
                            color = MoneyDebtBlue.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "${AppStrings.referenceColumnHeader(isEnglish)}: ${tx.referenceNumber}",
                                fontSize = 10.sp,
                                color = MoneyDebtBlue,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    if (tx.category.isNotBlank()) {
                        Surface(
                            color = PrimaryGreen.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = tx.category,
                                fontSize = 10.sp,
                                color = PrimaryGreen,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = "${tx.description}${if (!boxName.isNullOrBlank()) " ($boxName)" else ""}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = timeString,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.78f),
                    modifier = Modifier.padding(top = 2.dp)
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${if (isPositive) "+" else if (tx.type == TransactionType.TRANSFER || tx.type == TransactionType.SETTLEMENT) "" else "-"}${currencyFormat.format(tx.amount)} $currencyLabel",
                    fontWeight = FontWeight.ExtraBold,
                    color = color,
                    style = MaterialTheme.typography.titleMedium
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onEdit != null) {
                        IconButton(
                            onClick = onEdit,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = AppStrings.tr(isEnglish, "تعديل العملية", "Edit Transaction"),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = AppStrings.tr(isEnglish, "حذف العملية", "Delete Transaction"),
                            tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun getCategoryIcon(category: String, type: TransactionType): ImageVector {
    val lower = category.lowercase()
    return when {
        lower.contains("بنزين") || lower.contains("نقل") || lower.contains("وقود") || lower.contains("سيارة") -> Icons.Default.DirectionsCar
        lower.contains("فواتير") || lower.contains("كهرباء") || lower.contains("ماء") || lower.contains("انترنت") || lower.contains("هاتف") -> Icons.Default.Bolt
        lower.contains("إيجار") || lower.contains("ايجار") || lower.contains("مكتب") || lower.contains("محل") -> Icons.Default.Home
        lower.contains("رواتب") || lower.contains("أجور") || lower.contains("عمال") || lower.contains("مكافأة") -> Icons.Default.Person
        lower.contains("ضيافة") || lower.contains("قهوة") || lower.contains("طعام") || lower.contains("بوفيه") || lower.contains("شاي") -> Icons.Default.Coffee
        lower.contains("صيانة") || lower.contains("تصليح") || lower.contains("قطع") -> Icons.Default.Build
        lower.contains("بضاعة") || lower.contains("مشتريات") || lower.contains("مخزون") -> Icons.Default.ShoppingBag
        lower.contains("تسويق") || lower.contains("إعلان") || lower.contains("دعاية") -> Icons.Default.Campaign
        type == TransactionType.CUSTOMER_RECEIPT || type == TransactionType.INCOME || type == TransactionType.PRODUCT_SALE -> Icons.Default.ArrowDownward
        type == TransactionType.SUPPLIER_PAYMENT || type == TransactionType.EXPENSE || type == TransactionType.PRODUCT_PURCHASE -> Icons.Default.ArrowUpward
        type == TransactionType.TRANSFER -> Icons.Default.AccountBalanceWallet
        else -> Icons.AutoMirrored.Filled.ReceiptLong
    }
}

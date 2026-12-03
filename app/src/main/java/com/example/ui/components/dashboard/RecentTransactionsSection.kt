package com.example.ui.components.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CashBox
import com.example.data.model.Party
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.components.TransactionCardItem
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RecentTransactionsSection(
    recentTransactions: List<TransactionRecord>,
    parties: List<Party>,
    cashBoxes: List<CashBox>,
    defaultCurrencySymbol: String,
    onNavigateToTransactions: () -> Unit,
    onDeleteTransaction: (TransactionRecord) -> Unit,
    onEditTransaction: ((TransactionRecord) -> Unit)? = null,
    onTransactionClick: ((TransactionRecord) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isEnglish = LocalIsEnglish.current
    var selectedFilter by remember { mutableStateOf("ALL") }

    val partyMap = remember(parties) { parties.associateBy { it.id } }
    val boxMap = remember(cashBoxes) { cashBoxes.associateBy { it.id } }

    val filteredList = remember(recentTransactions, selectedFilter) {
        when (selectedFilter) {
            "RECEIPTS" -> recentTransactions.filter { it.type == TransactionType.CUSTOMER_RECEIPT || it.type == TransactionType.INCOME }
            "PAYMENTS" -> recentTransactions.filter { it.type == TransactionType.SUPPLIER_PAYMENT }
            "EXPENSES" -> recentTransactions.filter { it.type == TransactionType.EXPENSE }
            "DEBTS" -> recentTransactions.filter { it.type == TransactionType.CUSTOMER_NEW_DEBIT || it.type == TransactionType.SUPPLIER_NEW_CREDIT }
            else -> recentTransactions
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = AppStrings.tr(isEnglish, "آخر الحركات والعمليات", "Recent Transactions"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            TextButton(
                onClick = onNavigateToTransactions,
                modifier = Modifier.testTag("dashboard_view_all_transactions_button")
            ) {
                Text(AppStrings.tr(isEnglish, "عرض الكل", "View All"), fontSize = 12.sp)
            }
        }

        // Quick Category Filter Row
        val filters = remember(isEnglish) {
            listOf(
                "ALL" to AppStrings.tr(isEnglish, "الكل", "All"),
                "RECEIPTS" to AppStrings.tr(isEnglish, "مقبوضات", "Receipts"),
                "PAYMENTS" to AppStrings.tr(isEnglish, "مدفوعات", "Payments"),
                "EXPENSES" to AppStrings.tr(isEnglish, "مصروفات", "Expenses"),
                "DEBTS" to AppStrings.tr(isEnglish, "ديون", "Debts")
            )
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(filters, key = { it.first }) { (filterKey, filterLabel) ->
                FilterChip(
                    selected = selectedFilter == filterKey,
                    onClick = { selectedFilter = filterKey },
                    label = { Text(filterLabel, fontSize = 12.sp) }
                )
            }
        }

        if (filteredList.isEmpty()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp)),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = AppStrings.tr(isEnglish, "لا توجد حركات مسجلة ضمن هذا التصنيف", "No transactions in this category"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            val timeFormat = remember(isEnglish) {
                SimpleDateFormat("dd MMM, hh:mm a", if (isEnglish) Locale.ENGLISH else Locale.forLanguageTag("ar"))
            }
            val currencyFormat = remember { DecimalFormat("#,##0.##") }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                filteredList.take(6).forEach { tx ->
                    val partyName = tx.partyId?.let { partyMap[it]?.name }
                    val boxName = tx.cashBoxId?.let { boxMap[it]?.name }
                    val timeString = timeFormat.format(Date(tx.timestamp))

                    TransactionCardItem(
                        tx = tx,
                        partyName = partyName,
                        boxName = boxName,
                        timeString = timeString,
                        currencyFormat = currencyFormat,
                        defaultCurrencySymbol = defaultCurrencySymbol,
                        onClick = { onTransactionClick?.invoke(tx) },
                        onEdit = onEditTransaction?.let { handler -> { handler(tx) } },
                        onDelete = { onDeleteTransaction(tx) }
                    )
                }
            }
        }
    }
}

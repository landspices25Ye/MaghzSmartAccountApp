package com.example.ui.components.reports

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CashBox
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.ReferenceNumberUtils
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ReportSortOrder(val titleAr: String) {
    NEWEST("الأحدث أولاً"),
    OLDEST("الأقدم أولاً"),
    HIGHEST_AMOUNT("الأعلى مبلغاً"),
    REFERENCE_ASC("المرجع (تصاعدي)"),
    REFERENCE_DESC("المرجع (تنازلي)")
}

data class CustomReportLedgerRow(
    val rowNumber: Int,
    val tx: TransactionRecord,
    val debit: Double,
    val credit: Double,
    val runningCumulative: Double
)

@Composable
private fun TableHeaderCell(
    text: String,
    width: Dp,
    alignment: TextAlign = TextAlign.Start
) {
    Text(
        text = text,
        color = Color.White,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = alignment,
        modifier = Modifier
            .width(width)
            .padding(horizontal = 6.dp, vertical = 9.dp)
    )
}

@Composable
private fun TableBodyCell(
    text: String,
    width: Dp,
    color: Color = MaterialTheme.colorScheme.onSurface,
    fontWeight: FontWeight = FontWeight.Normal,
    alignment: TextAlign = TextAlign.Start,
    maxLines: Int = 1
) {
    Text(
        text = text,
        color = color,
        fontSize = 11.sp,
        fontWeight = fontWeight,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        textAlign = alignment,
        modifier = Modifier
            .width(width)
            .padding(horizontal = 6.dp, vertical = 7.dp)
    )
}

/**
 * High-density multi-column ledger table for Tab 0 (Custom Reports).
 * Always calculates cumulative running balance chronologically before applying display sort order.
 */
@Composable
fun CompactCustomReportTable(
    transactions: List<TransactionRecord>,
    partyMap: Map<Long, Party>,
    boxMap: Map<Long, CashBox>,
    sortOrder: ReportSortOrder,
    currencySymbol: String,
    currencyFormat: DecimalFormat,
    onRowClick: (TransactionRecord) -> Unit,
    onEditClick: (TransactionRecord) -> Unit,
    modifier: Modifier = Modifier,
    isEnglish: Boolean = LocalIsEnglish.current
) {
    val dateFormat = remember { SimpleDateFormat("yy/MM/dd HH:mm", Locale.ENGLISH) }
    val scrollState = rememberScrollState()

    val ledgerRows = remember(transactions, sortOrder) {
        val chronological = transactions.sortedWith(compareBy({ it.timestamp }, { it.id }))
        var running = 0.0
        val computed = chronological.mapIndexed { idx, tx ->
            val isInflowSide = tx.type in listOf(
                TransactionType.CUSTOMER_RECEIPT,
                TransactionType.INCOME,
                TransactionType.CUSTOMER_NEW_DEBIT,
                TransactionType.PRODUCT_SALE
            )
            val debit = if (isInflowSide) tx.amount else 0.0
            val credit = if (!isInflowSide && tx.type != TransactionType.TRANSFER) tx.amount else 0.0
            running += (debit - credit)
            CustomReportLedgerRow(
                rowNumber = idx + 1,
                tx = tx,
                debit = debit,
                credit = credit,
                runningCumulative = running
            )
        }
        when (sortOrder) {
            ReportSortOrder.NEWEST -> computed.asReversed()
            ReportSortOrder.OLDEST -> computed
            ReportSortOrder.HIGHEST_AMOUNT -> computed.sortedByDescending { it.tx.amount }
            ReportSortOrder.REFERENCE_ASC -> computed.sortedWith(
                Comparator { a, b ->
                    val refCmp = ReferenceNumberUtils.compareNatural(a.tx.referenceNumber, b.tx.referenceNumber, ascending = true)
                    if (refCmp != 0) refCmp else a.tx.timestamp.compareTo(b.tx.timestamp)
                }
            )
            ReportSortOrder.REFERENCE_DESC -> computed.sortedWith(
                Comparator { a, b ->
                    val refCmp = ReferenceNumberUtils.compareNatural(a.tx.referenceNumber, b.tx.referenceNumber, ascending = false)
                    if (refCmp != 0) refCmp else b.tx.timestamp.compareTo(a.tx.timestamp)
                }
            )
        }
    }

    val totalDebit = remember(ledgerRows) { ledgerRows.sumOf { it.debit } }
    val totalCredit = remember(ledgerRows) { ledgerRows.sumOf { it.credit } }
    val netCumulative = totalDebit - totalCredit

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState)
        ) {
            // Emerald Gradient Header
            Row(
                modifier = Modifier.background(
                    Brush.horizontalGradient(
                        listOf(PrimaryGreen, Color(0xFF147A4B))
                    )
                ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TableHeaderCell("#", 38.dp, TextAlign.Center)
                TableHeaderCell(AppStrings.tr(isEnglish, "سند", "Vouch."), 48.dp, TextAlign.Center)
                TableHeaderCell(AppStrings.referenceColumnHeader(isEnglish), 78.dp, TextAlign.Center)
                TableHeaderCell(AppStrings.tr(isEnglish, "التاريخ والوقت", "Date & Time"), 108.dp)
                TableHeaderCell(AppStrings.tr(isEnglish, "النوع", "Type"), 112.dp)
                TableHeaderCell(AppStrings.tr(isEnglish, "التصنيف", "Category"), 88.dp)
                TableHeaderCell(AppStrings.tr(isEnglish, "الطرف", "Party"), 110.dp)
                TableHeaderCell(AppStrings.tr(isEnglish, "الصندوق", "Cash Box"), 104.dp)
                TableHeaderCell(AppStrings.tr(isEnglish, "البيان والتفاصيل", "Details"), 168.dp)
                TableHeaderCell(AppStrings.tr(isEnglish, "مدين / وارد", "Debit / In"), 94.dp, TextAlign.End)
                TableHeaderCell(AppStrings.tr(isEnglish, "دائن / منصرف", "Credit / Out"), 94.dp, TextAlign.End)
                TableHeaderCell(AppStrings.tr(isEnglish, "التراكمي", "Running"), 100.dp, TextAlign.End)
                TableHeaderCell(AppStrings.tr(isEnglish, "تعديل", "Edit"), 48.dp, TextAlign.Center)
            }

            // Zebra-Striped Data Rows
            ledgerRows.forEachIndexed { visualIndex, item ->
                val tx = item.tx
                val rowBg = if (visualIndex % 2 == 0) {
                    MaterialTheme.colorScheme.surface
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)
                }

                val partyName = tx.partyId?.let { partyMap[it]?.name } ?: "-"
                val boxLabel = when {
                    tx.type == TransactionType.TRANSFER -> {
                        val fromName = tx.cashBoxId?.let { boxMap[it]?.name } ?: AppStrings.tr(isEnglish, "صندوق", "Box")
                        val toName = tx.targetCashBoxId?.let { boxMap[it]?.name } ?: AppStrings.tr(isEnglish, "هدف", "Target")
                        "$fromName ← $toName"
                    }
                    tx.cashBoxId != null -> boxMap[tx.cashBoxId]?.name ?: "-"
                    else -> "-"
                }
                val categoryLabel = tx.category.ifBlank { "-" }
                val refLabel = tx.referenceNumber.ifBlank { "-" }
                val txCurrency = tx.currency.ifBlank { currencySymbol }
                val typeColor = when (tx.type) {
                    TransactionType.CUSTOMER_RECEIPT, TransactionType.INCOME, TransactionType.PRODUCT_SALE -> MoneyIncomeGreen
                    TransactionType.SUPPLIER_PAYMENT, TransactionType.EXPENSE -> MoneyExpenseRed
                    TransactionType.CUSTOMER_NEW_DEBIT -> MoneyDebtBlue
                    TransactionType.TRANSFER -> Color(0xFF00897B)
                    else -> MaterialTheme.colorScheme.primary
                }

                Row(
                    modifier = Modifier
                        .background(rowBg)
                        .clickable { onRowClick(tx) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TableBodyCell(
                        text = "${item.rowNumber}",
                        width = 38.dp,
                        color = MaterialTheme.colorScheme.outline,
                        alignment = TextAlign.Center
                    )
                    TableBodyCell(
                        text = "#${tx.id}",
                        width = 48.dp,
                        color = PrimaryGreen,
                        fontWeight = FontWeight.SemiBold,
                        alignment = TextAlign.Center
                    )
                    TableBodyCell(
                        text = refLabel,
                        width = 78.dp,
                        color = if (refLabel != "-") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        fontWeight = if (refLabel != "-") FontWeight.Bold else FontWeight.Normal,
                        alignment = TextAlign.Center
                    )
                    TableBodyCell(
                        text = dateFormat.format(Date(tx.timestamp)),
                        width = 108.dp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Box(
                        modifier = Modifier
                            .width(112.dp)
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Surface(
                            color = typeColor.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(5.dp)
                        ) {
                            Text(
                                text = tx.type.displayTitle(isEnglish),
                                color = typeColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    TableBodyCell(
                        text = categoryLabel,
                        width = 88.dp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TableBodyCell(
                        text = partyName,
                        width = 110.dp,
                        fontWeight = if (partyName != "-") FontWeight.Medium else FontWeight.Normal
                    )
                    TableBodyCell(
                        text = boxLabel,
                        width = 104.dp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TableBodyCell(
                        text = tx.description.ifBlank { tx.type.displayTitle(isEnglish) },
                        width = 168.dp
                    )
                    TableBodyCell(
                        text = if (item.debit > 0) "+${currencyFormat.format(item.debit)} $txCurrency" else if (tx.type == TransactionType.TRANSFER) "${currencyFormat.format(tx.amount)} ${AppStrings.tr(isEnglish, "تح", "Tr")}" else "-",
                        width = 94.dp,
                        color = if (item.debit > 0) MoneyIncomeGreen else if (tx.type == TransactionType.TRANSFER) Color(0xFF00897B) else MaterialTheme.colorScheme.outline,
                        fontWeight = if (item.debit > 0) FontWeight.Bold else FontWeight.Normal,
                        alignment = TextAlign.End
                    )
                    TableBodyCell(
                        text = if (item.credit > 0) "-${currencyFormat.format(item.credit)} $txCurrency" else "-",
                        width = 94.dp,
                        color = if (item.credit > 0) MoneyExpenseRed else MaterialTheme.colorScheme.outline,
                        fontWeight = if (item.credit > 0) FontWeight.Bold else FontWeight.Normal,
                        alignment = TextAlign.End
                    )
                    TableBodyCell(
                        text = "${currencyFormat.format(item.runningCumulative)} $currencySymbol",
                        width = 100.dp,
                        color = if (item.runningCumulative >= 0) PrimaryGreen else MoneyExpenseRed,
                        fontWeight = FontWeight.Bold,
                        alignment = TextAlign.End
                    )
                    Box(
                        modifier = Modifier.width(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        IconButton(
                            onClick = { onEditClick(tx) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = AppStrings.tr(isEnglish, "تعديل العملية", "Edit Transaction"),
                                tint = PrimaryGreen,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                )
            }

            // Footer Totals Row
            Row(
                modifier = Modifier.background(PrimaryGreen.copy(alpha = 0.12f)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TableBodyCell(
                    text = AppStrings.tr(isEnglish, "الإجمالي (${ledgerRows.size} صف)", "Total (${ledgerRows.size} rows)"),
                    width = 38.dp + 48.dp + 78.dp + 108.dp + 112.dp + 88.dp + 110.dp + 104.dp + 168.dp,
                    color = PrimaryGreen,
                    fontWeight = FontWeight.Bold,
                    alignment = TextAlign.Center
                )
                TableBodyCell(
                    text = "+${currencyFormat.format(totalDebit)} $currencySymbol",
                    width = 94.dp,
                    color = MoneyIncomeGreen,
                    fontWeight = FontWeight.Bold,
                    alignment = TextAlign.End
                )
                TableBodyCell(
                    text = "-${currencyFormat.format(totalCredit)} $currencySymbol",
                    width = 94.dp,
                    color = MoneyExpenseRed,
                    fontWeight = FontWeight.Bold,
                    alignment = TextAlign.End
                )
                TableBodyCell(
                    text = "${currencyFormat.format(netCumulative)} $currencySymbol",
                    width = 100.dp,
                    color = if (netCumulative >= 0) PrimaryGreen else MoneyExpenseRed,
                    fontWeight = FontWeight.Bold,
                    alignment = TextAlign.End
                )
                TableBodyCell("", 48.dp)
            }
        }
    }
}

/**
 * Analytical Breakdown Card & Table summarizing transactions grouped by TransactionType and Expense Category.
 */
@Composable
fun CategoryAndTypeSummaryTable(
    transactions: List<TransactionRecord>,
    currencySymbol: String,
    currencyFormat: DecimalFormat,
    modifier: Modifier = Modifier,
    isEnglish: Boolean = LocalIsEnglish.current
) {
    val typeGroups = remember(transactions) {
        val grandTotal = transactions.sumOf { it.amount }.coerceAtLeast(1.0)
        transactions.groupBy { it.type }
            .map { (type, list) ->
                val sum = list.sumOf { it.amount }
                Triple(type, list.size, Pair(sum, (sum / grandTotal * 100.0).toFloat()))
            }
            .sortedByDescending { it.third.first }
    }

    if (typeGroups.isEmpty()) return

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = AppStrings.tr(isEnglish, "تحليل ملخص التقرير حسب نوع الحركة", "Summary Breakdown by Transaction Type"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = PrimaryGreen
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text(AppStrings.tr(isEnglish, "النوع", "Type"), fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.8f))
                Text(AppStrings.tr(isEnglish, "العدد", "Count"), fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.weight(0.7f))
                Text(AppStrings.tr(isEnglish, "النسبة", "Share"), fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.weight(0.8f))
                Text(AppStrings.tr(isEnglish, "الإجمالي", "Total"), fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.weight(1.3f))
            }

            typeGroups.forEachIndexed { idx, (type, count, sumAndPct) ->
                val (sum, pct) = sumAndPct
                val accent = when (type) {
                    TransactionType.CUSTOMER_RECEIPT, TransactionType.INCOME, TransactionType.PRODUCT_SALE -> MoneyIncomeGreen
                    TransactionType.SUPPLIER_PAYMENT, TransactionType.EXPENSE -> MoneyExpenseRed
                    else -> PrimaryGreen
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (idx % 2 == 1) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f) else Color.Transparent)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(type.displayTitle(isEnglish), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1.8f))
                        Text("$count", fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(0.7f))
                        Text("${String.format(Locale.ENGLISH, "%.1f", pct)}%", fontSize = 11.sp, color = MaterialTheme.colorScheme.outline, textAlign = TextAlign.Center, modifier = Modifier.weight(0.8f))
                        Text(
                            "${currencyFormat.format(sum)} $currencySymbol",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1.3f)
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    LinearProgressIndicator(
                        progress = { (pct / 100f).coerceIn(0f, 1f) },
                        color = accent,
                        trackColor = accent.copy(alpha = 0.12f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }
            }
        }
    }
}

/**
 * High-density multi-column Account Statement table for Tab 1 (كشف حساب تفصيلي).
 */
@Composable
fun CompactPartyLedgerTable(
    party: Party,
    transactions: List<TransactionRecord>,
    boxMap: Map<Long, CashBox>,
    currencySymbol: String,
    currencyFormat: DecimalFormat,
    onRowClick: (TransactionRecord) -> Unit,
    onEditClick: (TransactionRecord) -> Unit,
    modifier: Modifier = Modifier,
    sortOrder: ReportSortOrder = ReportSortOrder.OLDEST,
    isEnglish: Boolean = LocalIsEnglish.current
) {
    val dateFormat = remember { SimpleDateFormat("yy/MM/dd HH:mm", Locale.ENGLISH) }
    val scrollState = rememberScrollState()
    val isCustomer = party.type == PartyType.CUSTOMER

    val rowsData = remember(transactions, party.id, party.type, sortOrder, isEnglish) {
        val sorted = transactions.sortedWith(compareBy({ it.timestamp }, { it.id }))
        var runningBalance = 0.0
        val computed = sorted.mapIndexed { idx, tx ->
            var debit = 0.0
            var credit = 0.0
            if (isCustomer) {
                when (tx.type) {
                    TransactionType.CUSTOMER_NEW_DEBIT, TransactionType.INCOME, TransactionType.PRODUCT_SALE -> {
                        debit = tx.amount
                        runningBalance += tx.amount
                    }
                    TransactionType.CUSTOMER_RECEIPT -> {
                        credit = tx.amount
                        runningBalance -= tx.amount
                    }
                    TransactionType.SETTLEMENT -> {
                        if (tx.amount >= 0) {
                            debit = tx.amount
                            runningBalance += tx.amount
                        } else {
                            credit = -tx.amount
                            runningBalance -= -tx.amount
                        }
                    }
                    else -> {
                        debit = tx.amount
                        runningBalance += tx.amount
                    }
                }
            } else {
                when (tx.type) {
                    TransactionType.SUPPLIER_NEW_CREDIT, TransactionType.EXPENSE, TransactionType.PRODUCT_PURCHASE -> {
                        credit = tx.amount
                        runningBalance += tx.amount
                    }
                    TransactionType.SUPPLIER_PAYMENT -> {
                        debit = tx.amount
                        runningBalance -= tx.amount
                    }
                    TransactionType.SETTLEMENT -> {
                        if (tx.amount >= 0) {
                            credit = tx.amount
                            runningBalance += tx.amount
                        } else {
                            debit = -tx.amount
                            runningBalance -= -tx.amount
                        }
                    }
                    else -> {
                        credit = tx.amount
                        runningBalance += tx.amount
                    }
                }
            }
            val side = if (isCustomer) {
                if (runningBalance >= 0) AppStrings.tr(isEnglish, "عليه", "Dr") else AppStrings.tr(isEnglish, "له", "Cr")
            } else {
                if (runningBalance >= 0) AppStrings.tr(isEnglish, "له", "Cr") else AppStrings.tr(isEnglish, "عليه", "Dr")
            }
            CustomReportLedgerRow(idx + 1, tx, debit, credit, runningBalance) to side
        }
        when (sortOrder) {
            ReportSortOrder.NEWEST -> computed.asReversed()
            ReportSortOrder.OLDEST -> computed
            ReportSortOrder.HIGHEST_AMOUNT -> computed.sortedByDescending { it.first.tx.amount }
            ReportSortOrder.REFERENCE_ASC -> computed.sortedWith(
                Comparator { a, b ->
                    val refCmp = ReferenceNumberUtils.compareNatural(a.first.tx.referenceNumber, b.first.tx.referenceNumber, ascending = true)
                    if (refCmp != 0) refCmp else a.first.tx.timestamp.compareTo(b.first.tx.timestamp)
                }
            )
            ReportSortOrder.REFERENCE_DESC -> computed.sortedWith(
                Comparator { a, b ->
                    val refCmp = ReferenceNumberUtils.compareNatural(a.first.tx.referenceNumber, b.first.tx.referenceNumber, ascending = false)
                    if (refCmp != 0) refCmp else b.first.tx.timestamp.compareTo(a.first.tx.timestamp)
                }
            )
        }
    }

    val totalDebit = remember(rowsData) { rowsData.sumOf { it.first.debit } }
    val totalCredit = remember(rowsData) { rowsData.sumOf { it.first.credit } }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState)
        ) {
            Row(
                modifier = Modifier.background(
                    Brush.horizontalGradient(listOf(PrimaryGreen, Color(0xFF147A4B)))
                ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TableHeaderCell("#", 38.dp, TextAlign.Center)
                TableHeaderCell(AppStrings.referenceColumnHeader(isEnglish), 78.dp, TextAlign.Center)
                TableHeaderCell(AppStrings.tr(isEnglish, "التاريخ والوقت", "Date & Time"), 108.dp)
                TableHeaderCell(AppStrings.tr(isEnglish, "النوع", "Type"), 110.dp)
                TableHeaderCell(AppStrings.tr(isEnglish, "الصندوق", "Cash Box"), 96.dp)
                TableHeaderCell(AppStrings.tr(isEnglish, "البيان والتفاصيل", "Details"), 170.dp)
                TableHeaderCell(AppStrings.tr(isEnglish, "مدين (عليه)", "Debit"), 92.dp, TextAlign.End)
                TableHeaderCell(AppStrings.tr(isEnglish, "دائن (له)", "Credit"), 92.dp, TextAlign.End)
                TableHeaderCell(AppStrings.tr(isEnglish, "الرصيد التراكمي", "Running Bal."), 108.dp, TextAlign.End)
                TableHeaderCell(AppStrings.tr(isEnglish, "الحالة", "Side"), 54.dp, TextAlign.Center)
                TableHeaderCell(AppStrings.tr(isEnglish, "تعديل", "Edit"), 48.dp, TextAlign.Center)
            }

            rowsData.forEachIndexed { idx, (item, side) ->
                val tx = item.tx
                val rowBg = if (idx % 2 == 0) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)
                val boxName = tx.cashBoxId?.let { boxMap[it]?.name } ?: "-"
                val txCurr = tx.currency.ifBlank { currencySymbol }
                val refLabel = tx.referenceNumber.ifBlank { "-" }
                val isDebitSideLabel = side == "عليه" || side == "Dr"

                Row(
                    modifier = Modifier
                        .background(rowBg)
                        .clickable { onRowClick(tx) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TableBodyCell("${item.rowNumber}", 38.dp, color = MaterialTheme.colorScheme.outline, alignment = TextAlign.Center)
                    TableBodyCell(
                        text = refLabel,
                        width = 78.dp,
                        color = if (refLabel != "-") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        fontWeight = if (refLabel != "-") FontWeight.Bold else FontWeight.Normal,
                        alignment = TextAlign.Center
                    )
                    TableBodyCell(dateFormat.format(Date(tx.timestamp)), 108.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TableBodyCell(tx.type.displayTitle(isEnglish), 110.dp, fontWeight = FontWeight.Medium)
                    TableBodyCell(boxName, 96.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TableBodyCell(tx.description.ifBlank { tx.type.displayTitle(isEnglish) }, 170.dp)
                    TableBodyCell(
                        text = if (item.debit > 0) "${currencyFormat.format(item.debit)} $txCurr" else "-",
                        width = 92.dp,
                        color = if (item.debit > 0) MoneyIncomeGreen else MaterialTheme.colorScheme.outline,
                        fontWeight = if (item.debit > 0) FontWeight.Bold else FontWeight.Normal,
                        alignment = TextAlign.End
                    )
                    TableBodyCell(
                        text = if (item.credit > 0) "${currencyFormat.format(item.credit)} $txCurr" else "-",
                        width = 92.dp,
                        color = if (item.credit > 0) MoneyExpenseRed else MaterialTheme.colorScheme.outline,
                        fontWeight = if (item.credit > 0) FontWeight.Bold else FontWeight.Normal,
                        alignment = TextAlign.End
                    )
                    TableBodyCell(
                        text = "${currencyFormat.format(kotlin.math.abs(item.runningCumulative))} $currencySymbol",
                        width = 108.dp,
                        color = PrimaryGreen,
                        fontWeight = FontWeight.Bold,
                        alignment = TextAlign.End
                    )
                    TableBodyCell(
                        text = side,
                        width = 54.dp,
                        color = if (isDebitSideLabel) MoneyIncomeGreen else MoneyExpenseRed,
                        fontWeight = FontWeight.Bold,
                        alignment = TextAlign.Center
                    )
                    Box(modifier = Modifier.width(48.dp), contentAlignment = Alignment.Center) {
                        IconButton(onClick = { onEditClick(tx) }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.Edit, contentDescription = AppStrings.tr(isEnglish, "تعديل العملية", "Edit Transaction"), tint = PrimaryGreen, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            }

            Row(
                modifier = Modifier.background(PrimaryGreen.copy(alpha = 0.12f)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TableBodyCell(
                    text = AppStrings.tr(isEnglish, "إجمالي كشف الحساب (${rowsData.size} حركة)", "Statement Total (${rowsData.size} entries)"),
                    width = 38.dp + 78.dp + 108.dp + 110.dp + 96.dp + 170.dp,
                    color = PrimaryGreen,
                    fontWeight = FontWeight.Bold,
                    alignment = TextAlign.Center
                )
                TableBodyCell(
                    text = "${currencyFormat.format(totalDebit)} $currencySymbol",
                    width = 92.dp,
                    color = MoneyIncomeGreen,
                    fontWeight = FontWeight.Bold,
                    alignment = TextAlign.End
                )
                TableBodyCell(
                    text = "${currencyFormat.format(totalCredit)} $currencySymbol",
                    width = 92.dp,
                    color = MoneyExpenseRed,
                    fontWeight = FontWeight.Bold,
                    alignment = TextAlign.End
                )
                TableBodyCell(
                    text = "${currencyFormat.format(kotlin.math.abs(party.balance))} $currencySymbol",
                    width = 108.dp,
                    color = PrimaryGreen,
                    fontWeight = FontWeight.Bold,
                    alignment = TextAlign.End
                )
                TableBodyCell(
                    text = if (isCustomer) {
                        if (party.balance >= 0) AppStrings.tr(isEnglish, "عليه", "Dr") else AppStrings.tr(isEnglish, "له", "Cr")
                    } else {
                        if (party.balance >= 0) AppStrings.tr(isEnglish, "له", "Cr") else AppStrings.tr(isEnglish, "عليه", "Dr")
                    },
                    width = 54.dp,
                    color = PrimaryGreen,
                    fontWeight = FontWeight.Bold,
                    alignment = TextAlign.Center
                )
                TableBodyCell("", 48.dp)
            }
        }
    }
}

/**
 * High-density multi-column table for Tab 2 (ميزان أرصدة الأطراف الشامل).
 */
@Composable
fun CompactPartiesTrialBalanceTable(
    parties: List<Party>,
    txByParty: Map<Long?, List<TransactionRecord>>,
    currencySymbol: String,
    currencyFormat: DecimalFormat,
    onOpenStatement: (Party) -> Unit,
    onWhatsApp: (Party) -> Unit,
    onExportExcel: (Party, List<TransactionRecord>) -> Unit,
    modifier: Modifier = Modifier,
    isEnglish: Boolean = LocalIsEnglish.current
) {
    val scrollState = rememberScrollState()

    val computedRows = remember(parties, txByParty) {
        parties.mapIndexed { idx, party ->
            val isCustomer = party.type == PartyType.CUSTOMER
            val partyTx = txByParty[party.id] ?: emptyList()
            var partyDebit = 0.0
            var partyCredit = 0.0
            partyTx.forEach { tx ->
                if (isCustomer) {
                    when (tx.type) {
                        TransactionType.CUSTOMER_NEW_DEBIT, TransactionType.INCOME, TransactionType.PRODUCT_SALE -> partyDebit += tx.amount
                        TransactionType.CUSTOMER_RECEIPT -> partyCredit += tx.amount
                        TransactionType.SETTLEMENT -> if (tx.amount >= 0) partyDebit += tx.amount else partyCredit += -tx.amount
                        else -> partyDebit += tx.amount
                    }
                } else {
                    when (tx.type) {
                        TransactionType.SUPPLIER_NEW_CREDIT, TransactionType.EXPENSE, TransactionType.PRODUCT_PURCHASE -> partyCredit += tx.amount
                        TransactionType.SUPPLIER_PAYMENT -> partyDebit += tx.amount
                        TransactionType.SETTLEMENT -> if (tx.amount >= 0) partyCredit += tx.amount else partyDebit += -tx.amount
                        else -> partyCredit += tx.amount
                    }
                }
            }
            Triple(idx + 1, party, Triple(partyTx, partyDebit, partyCredit))
        }
    }

    val grandDebit = remember(computedRows) { computedRows.sumOf { it.third.second } }
    val grandCredit = remember(computedRows) { computedRows.sumOf { it.third.third } }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState)
        ) {
            Row(
                modifier = Modifier.background(
                    Brush.horizontalGradient(listOf(PrimaryGreen, Color(0xFF147A4B)))
                ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TableHeaderCell("#", 38.dp, TextAlign.Center)
                TableHeaderCell(AppStrings.tr(isEnglish, "اسم الطرف", "Party Name"), 136.dp)
                TableHeaderCell(AppStrings.tr(isEnglish, "الفئة", "Type"), 72.dp, TextAlign.Center)
                TableHeaderCell(AppStrings.tr(isEnglish, "الهاتف", "Phone"), 96.dp)
                TableHeaderCell(AppStrings.tr(isEnglish, "حركات", "Entries"), 56.dp, TextAlign.Center)
                TableHeaderCell(AppStrings.tr(isEnglish, "إجمالي مدين", "Total Debit"), 96.dp, TextAlign.End)
                TableHeaderCell(AppStrings.tr(isEnglish, "إجمالي دائن", "Total Credit"), 96.dp, TextAlign.End)
                TableHeaderCell(AppStrings.tr(isEnglish, "الرصيد الصافي", "Net Balance"), 102.dp, TextAlign.End)
                TableHeaderCell(AppStrings.tr(isEnglish, "الحالة", "Status"), 112.dp, TextAlign.Center)
                TableHeaderCell(AppStrings.tr(isEnglish, "إجراءات", "Actions"), 108.dp, TextAlign.Center)
            }

            computedRows.forEachIndexed { idx, (rowNum, party, details) ->
                val (partyTx, partyDebit, partyCredit) = details
                val isCustomer = party.type == PartyType.CUSTOMER
                val rowBg = if (idx % 2 == 0) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)
                val statusLabel = when {
                    party.balance > 0 -> if (isCustomer) AppStrings.tr(isEnglish, "عليه (لنا)", "Owes Us") else AppStrings.tr(isEnglish, "له (علينا)", "Owed To")
                    party.balance < 0 -> if (isCustomer) AppStrings.tr(isEnglish, "له (دائن)", "Credit Bal.") else AppStrings.tr(isEnglish, "عليه (لنا)", "Owes Us")
                    else -> AppStrings.tr(isEnglish, "خالص", "Settled")
                }
                val statusColor = when {
                    party.balance > 0 -> if (isCustomer) MoneyIncomeGreen else MoneyExpenseRed
                    party.balance < 0 -> if (isCustomer) MoneyExpenseRed else MoneyIncomeGreen
                    else -> MaterialTheme.colorScheme.outline
                }

                Row(
                    modifier = Modifier
                        .background(rowBg)
                        .clickable { onOpenStatement(party) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TableBodyCell("$rowNum", 38.dp, color = MaterialTheme.colorScheme.outline, alignment = TextAlign.Center)
                    TableBodyCell(party.name, 136.dp, fontWeight = FontWeight.Bold)
                    TableBodyCell(
                        text = party.type.displayTitle(isEnglish),
                        width = 72.dp,
                        color = if (isCustomer) PrimaryGreen else MoneyDebtBlue,
                        fontWeight = FontWeight.Bold,
                        alignment = TextAlign.Center
                    )
                    TableBodyCell(party.phone.ifBlank { "-" }, 96.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TableBodyCell("${partyTx.size}", 56.dp, alignment = TextAlign.Center)
                    TableBodyCell(
                        text = "${currencyFormat.format(partyDebit)} $currencySymbol",
                        width = 96.dp,
                        color = MoneyIncomeGreen,
                        fontWeight = FontWeight.SemiBold,
                        alignment = TextAlign.End
                    )
                    TableBodyCell(
                        text = "${currencyFormat.format(partyCredit)} $currencySymbol",
                        width = 96.dp,
                        color = MoneyExpenseRed,
                        fontWeight = FontWeight.SemiBold,
                        alignment = TextAlign.End
                    )
                    TableBodyCell(
                        text = "${currencyFormat.format(kotlin.math.abs(party.balance))} $currencySymbol",
                        width = 102.dp,
                        color = statusColor,
                        fontWeight = FontWeight.Bold,
                        alignment = TextAlign.End
                    )
                    TableBodyCell(statusLabel, 112.dp, color = statusColor, fontWeight = FontWeight.Bold, alignment = TextAlign.Center)
                    Row(
                        modifier = Modifier.width(108.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { onOpenStatement(party) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = AppStrings.tr(isEnglish, "كشف حساب", "Account Statement"), tint = PrimaryGreen, modifier = Modifier.size(16.dp))
                        }
                        if (party.phone.isNotBlank()) {
                            IconButton(onClick = { onWhatsApp(party) }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = AppStrings.tr(isEnglish, "واتساب", "WhatsApp"), tint = Color(0xFF25D366), modifier = Modifier.size(16.dp))
                            }
                        }
                        IconButton(onClick = { onExportExcel(party, partyTx) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.TableChart, contentDescription = AppStrings.tr(isEnglish, "إكسل", "Excel"), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            }

            Row(
                modifier = Modifier.background(PrimaryGreen.copy(alpha = 0.12f)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TableBodyCell(
                    text = AppStrings.tr(isEnglish, "إجمالي حركة الأطراف (${computedRows.size})", "Total Party Activity (${computedRows.size})"),
                    width = 38.dp + 136.dp + 72.dp + 96.dp + 56.dp,
                    color = PrimaryGreen,
                    fontWeight = FontWeight.Bold,
                    alignment = TextAlign.Center
                )
                TableBodyCell(
                    text = "${currencyFormat.format(grandDebit)} $currencySymbol",
                    width = 96.dp,
                    color = MoneyIncomeGreen,
                    fontWeight = FontWeight.Bold,
                    alignment = TextAlign.End
                )
                TableBodyCell(
                    text = "${currencyFormat.format(grandCredit)} $currencySymbol",
                    width = 96.dp,
                    color = MoneyExpenseRed,
                    fontWeight = FontWeight.Bold,
                    alignment = TextAlign.End
                )
                TableBodyCell("", 102.dp + 112.dp + 108.dp)
            }
        }
    }
}

package com.example.ui.components.chat

import android.content.Context
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import android.widget.Toast
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CashBox
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.export.ExcelExportHelper
import com.example.export.PdfExportHelper
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import com.example.ui.viewmodel.ChatMessage
import com.example.ui.viewmodel.ChatReportAction
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AiChatMessageBubble(
    message: ChatMessage,
    parties: List<Party>,
    cashBoxes: List<CashBox>,
    transactions: List<TransactionRecord>,
    defaultCurrencySymbol: String,
    batchItemsSnapshot: List<com.example.domain.BatchCommandItem>? = null,
    onOpenBatchInspector: ((List<com.example.domain.BatchCommandItem>) -> Unit)? = null,
    onOpenTransactionById: ((Long) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isEnglish = LocalIsEnglish.current
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val timeFormat = remember(isEnglish) {
        SimpleDateFormat("hh:mm a", if (isEnglish) Locale.ENGLISH else Locale.forLanguageTag("ar"))
    }
    val timeString = remember(message.timestamp, timeFormat) { timeFormat.format(Date(message.timestamp)) }

    val isUser = message.isUser

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        if (!isUser) {
            Surface(
                color = PrimaryGreen,
                shape = CircleShape,
                modifier = Modifier
                    .size(32.dp)
                    .padding(top = 2.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
        }

        val bubbleMaxWidth = if (!isUser && message.reportAction?.payload != null) 340.dp else 310.dp
        Column(
            modifier = Modifier.widthIn(max = bubbleMaxWidth),
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
        ) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 18.dp,
                    topEnd = 18.dp,
                    bottomStart = if (isUser) 18.dp else 4.dp,
                    bottomEnd = if (isUser) 4.dp else 18.dp
                ),
                color = if (isUser) PrimaryGreen else MaterialTheme.colorScheme.surface,
                tonalElevation = if (isUser) 0.dp else 2.dp,
                shadowElevation = 1.dp
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    SelectionContainer {
                        Text(
                            text = message.text,
                            color = if (isUser) Color.White else MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodyMedium,
                            lineHeight = 20.sp
                        )
                    }

                    // Learned memory indicator card
                    if (!message.learnedMemoryText.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = if (isUser) Color.White.copy(alpha = 0.2f) else PrimaryGreen.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Psychology,
                                    contentDescription = null,
                                    tint = if (isUser) Color.White else PrimaryGreen,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = AppStrings.tr(
                                        isEnglish,
                                        "تم الحفظ في الذاكرة: \"${message.learnedMemoryText}\"",
                                        "Saved to memory: \"${message.learnedMemoryText}\""
                                    ),
                                    fontSize = 11.sp,
                                    color = if (isUser) Color.White else PrimaryGreen,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // Interactive Rich Report Card (or legacy summary fallback)
                    message.reportAction?.let { report ->
                        Spacer(modifier = Modifier.height(10.dp))
                        val structuredPayload = report.payload
                        if (structuredPayload != null) {
                            AiChatRichReportCard(
                                payload = structuredPayload,
                                onOpenTransactionById = onOpenTransactionById
                            )
                        } else {
                            ChatReportExportCard(
                                report = report,
                                context = context,
                                parties = parties,
                                cashBoxes = cashBoxes,
                                transactions = transactions,
                                currencySymbol = defaultCurrencySymbol
                            )
                        }
                    }

                    // Batch Inspector Bridge for multi-command chat responses
                    if (!batchItemsSnapshot.isNullOrEmpty() && onOpenBatchInspector != null) {
                        val reviewCount = batchItemsSnapshot.count { it.needsPostExecutionReview }
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { onOpenBatchInspector(batchItemsSnapshot) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("open_chat_batch_inspector_${message.id}"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ElectricBolt,
                                contentDescription = null,
                                tint = if (reviewCount > 0) Color(0xFFD97706) else PrimaryGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (reviewCount > 0) {
                                    AppStrings.tr(
                                        isEnglish,
                                        "مراجعة غير المنفذ: تعديل / تجاوز / حذف ($reviewCount)",
                                        "Review Pending: Edit / Override / Delete ($reviewCount)"
                                    )
                                } else {
                                    AppStrings.tr(
                                        isEnglish,
                                        "معاينة وإدارة الحزمة (${batchItemsSnapshot.size})",
                                        "Inspect & Manage Batch (${batchItemsSnapshot.size})"
                                    )
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (reviewCount > 0) Color(0xFFD97706) else PrimaryGreen
                            )
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = timeString,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    fontSize = 10.sp
                )
                IconButton(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(message.text))
                        Toast.makeText(
                            context,
                            AppStrings.tr(isEnglish, "تم نسخ النص بالكامل", "Full message copied"),
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("copy_chat_message_${message.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = AppStrings.tr(isEnglish, "نسخ الرسالة", "Copy Message"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        if (isUser) {
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = CircleShape,
                modifier = Modifier
                    .size(32.dp)
                    .padding(top = 2.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatReportExportCard(
    report: ChatReportAction,
    context: Context,
    parties: List<Party>,
    cashBoxes: List<CashBox>,
    transactions: List<TransactionRecord>,
    currencySymbol: String
) {
    val isEnglish = LocalIsEnglish.current
    val formatter = remember { DecimalFormat("#,##0.##") }

    // Accurately resolve target party or cash box
    val matchedParty = remember(report, parties) {
        if (report.partyId != null) {
            parties.firstOrNull { it.id == report.partyId }
        } else if (!report.partyName.isNullOrBlank()) {
            parties.firstOrNull { it.name.contains(report.partyName, ignoreCase = true) }
        } else null
    }

    val matchedCashBox = remember(report, cashBoxes) {
        if (report.cashBoxId != null) {
            cashBoxes.firstOrNull { it.id == report.cashBoxId }
        } else if (!report.cashBoxName.isNullOrBlank()) {
            cashBoxes.firstOrNull { it.name.contains(report.cashBoxName, ignoreCase = true) }
        } else null
    }

    // Filter transactions specifically for this requested report only
    val filteredTransactions = remember(report, transactions, matchedParty, matchedCashBox) {
        when {
            matchedParty != null -> {
                transactions.filter { it.partyId == matchedParty.id }
            }
            matchedCashBox != null -> {
                transactions.filter { it.cashBoxId == matchedCashBox.id || it.targetCashBoxId == matchedCashBox.id }
            }
            report.reportType.equals("DAILY", ignoreCase = true) -> {
                val cal = java.util.Calendar.getInstance().apply {
                    set(java.util.Calendar.HOUR_OF_DAY, 0)
                    set(java.util.Calendar.MINUTE, 0)
                    set(java.util.Calendar.SECOND, 0)
                    set(java.util.Calendar.MILLISECOND, 0)
                }
                val startOfDay = cal.timeInMillis
                transactions.filter { it.timestamp >= startOfDay }
            }
            else -> transactions
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "📊 ${report.reportTitle}",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (matchedParty != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = AppStrings.tr(isEnglish, "مدين (عليه): ", "Debit (Receivable): ") + "${formatter.format(report.totalIn)} $currencySymbol",
                        fontSize = 11.sp,
                        color = MoneyIncomeGreen,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = AppStrings.tr(isEnglish, "دائن (له): ", "Credit (Payable): ") + "${formatter.format(report.totalOut)} $currencySymbol",
                        fontSize = 11.sp,
                        color = MoneyExpenseRed,
                        fontWeight = FontWeight.Bold
                    )
                }
                val isCustomer = matchedParty.type == PartyType.CUSTOMER
                val balanceSide = if (isCustomer) {
                    if (report.netBalance >= 0) AppStrings.tr(isEnglish, "عليه (لنا عنده)", "Owes Us") else AppStrings.tr(isEnglish, "له (علينا له)", "We Owe")
                } else {
                    if (report.netBalance >= 0) AppStrings.tr(isEnglish, "له (علينا له)", "We Owe") else AppStrings.tr(isEnglish, "عليه (لنا عنده)", "Owes Us")
                }
                Text(
                    text = AppStrings.tr(isEnglish, "الرصيد الصافي: ", "Net Balance: ") + "${formatter.format(Math.abs(report.netBalance))} $currencySymbol ($balanceSide)",
                    fontSize = 11.sp,
                    color = PrimaryGreen,
                    fontWeight = FontWeight.Bold
                )
            } else if (report.totalIn > 0 || report.totalOut > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (report.totalIn > 0) {
                        Text(
                            text = AppStrings.tr(isEnglish, "وارد (+): ", "Inflow (+): ") + "${formatter.format(report.totalIn)} $currencySymbol",
                            fontSize = 11.sp,
                            color = MoneyIncomeGreen,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (report.totalOut > 0) {
                        Text(
                            text = AppStrings.tr(isEnglish, "منصرف (-): ", "Outflow (-): ") + "${formatter.format(report.totalOut)} $currencySymbol",
                            fontSize = 11.sp,
                            color = MoneyExpenseRed,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Export Buttons (PDF & Excel)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = {
                        val partyMap = parties.associateBy { it.id }
                        val boxMap = cashBoxes.associateBy { it.id }
                        val activity = context as? android.app.Activity
                        if (activity != null) {
                            if (matchedParty != null) {
                                PdfExportHelper.printPartyStatement(
                                    activity = activity,
                                    party = matchedParty,
                                    transactions = filteredTransactions,
                                    cashBoxes = boxMap,
                                    currencySymbol = currencySymbol,
                                    isEnglish = isEnglish
                                )
                            } else {
                                PdfExportHelper.printTransactionsReport(
                                    activity = activity,
                                    transactions = filteredTransactions,
                                    parties = partyMap,
                                    cashBoxes = boxMap,
                                    title = report.reportTitle,
                                    currencySymbol = currencySymbol,
                                    isEnglish = isEnglish
                                )
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen)
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("PDF", fontSize = 11.sp)
                }

                OutlinedButton(
                    onClick = {
                        val partyMap = parties.associateBy { it.id }
                        val boxMap = cashBoxes.associateBy { it.id }

                        val file = if (matchedParty != null) {
                            ExcelExportHelper.exportAccountStatementToExcel(
                                context = context,
                                party = matchedParty,
                                transactions = filteredTransactions,
                                cashBoxes = boxMap,
                                currencySymbol = currencySymbol,
                                isEnglish = isEnglish
                            )
                        } else {
                            val calcTotalIn = if (report.totalIn > 0) report.totalIn else filteredTransactions.filter { it.type == TransactionType.CUSTOMER_RECEIPT || it.type == TransactionType.INCOME }.sumOf { it.amount }
                            val calcTotalOut = if (report.totalOut > 0) report.totalOut else filteredTransactions.filter { it.type == TransactionType.SUPPLIER_PAYMENT || it.type == TransactionType.EXPENSE }.sumOf { it.amount }
                            val calcNet = if (report.netBalance != 0.0) report.netBalance else (calcTotalIn - calcTotalOut)

                            ExcelExportHelper.exportTransactionsToExcel(
                                context = context,
                                reportTitle = report.reportTitle,
                                transactions = filteredTransactions,
                                parties = partyMap,
                                cashBoxes = boxMap,
                                totalInflow = calcTotalIn,
                                totalOutflow = calcTotalOut,
                                netBalance = calcNet,
                                currencySymbol = currencySymbol,
                                isEnglish = isEnglish
                            )
                        }
                        if (file != null) {
                            ExcelExportHelper.shareFile(context, file)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Excel", fontSize = 11.sp)
                }
            }
        }
    }
}

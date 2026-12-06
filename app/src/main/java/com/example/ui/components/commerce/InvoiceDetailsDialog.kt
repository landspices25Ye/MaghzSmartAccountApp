package com.example.ui.components.commerce

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Warehouse
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.model.InvoiceType
import com.example.data.model.InvoiceWithLines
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

@Composable
fun InvoiceDetailsDialog(
    invoiceWithLines: InvoiceWithLines,
    currencySymbol: String = "ر.ي",
    onEdit: (() -> Unit)? = null,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val invoice = invoiceWithLines.invoice
    val lines = invoiceWithLines.lines
    val isSale = invoice.type == InvoiceType.SALE || invoice.type == InvoiceType.SALE_RETURN
    val accentColor = if (isSale) MoneyIncomeGreen else Color(0xFF0284C7)

    val decimalFormat = remember { DecimalFormat("#,##0.##") }
    val dateFormat = remember(isEnglish) {
        SimpleDateFormat("dd MMM yyyy - hh:mm a", if (isEnglish) Locale.ENGLISH else Locale("ar"))
    }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(AppStrings.tr(isEnglish, "تأكيد حذف الفاتورة", "Confirm Invoice Deletion"), fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    AppStrings.tr(
                        isEnglish,
                        "سيتم إلغاء الفاتورة ${invoice.invoiceNumber} وإرجاع كميات المخزن وأرصدة الصندوق والعميل/المورد والقيود المحاسبية تلقائياً.",
                        "Invoice ${invoice.invoiceNumber} will be reversed, restoring warehouse stock, cash box, party balance, and journal entries automatically."
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(AppStrings.tr(isEnglish, "حذف وإرجاع الأرصدة", "Delete & Reverse"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(AppStrings.tr(isEnglish, "تراجع", "Cancel"))
                }
            }
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("invoice_details_dialog"),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "${invoice.type.displayTitle(isEnglish)} • ${invoice.invoiceNumber}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                        Text(
                            text = dateFormat.format(Date(invoice.timestamp)),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = AppStrings.tr(isEnglish, "إغلاق", "Close"))
                    }
                }

                // Meta Card
                Surface(
                    color = accentColor.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(AppStrings.tr(isEnglish, "صافي الفاتورة:", "Net Invoice Total:"), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(
                                "${decimalFormat.format(invoice.totalAmount)} $currencySymbol",
                                fontWeight = FontWeight.Black,
                                fontSize = 18.sp,
                                color = accentColor
                            )
                        }
                        if (invoice.referenceNumber.isNotBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("invoice_details_ref_row"),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${AppStrings.referenceLongColumnHeader(isEnglish)}:", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(invoice.referenceNumber, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MoneyDebtBlue)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(AppStrings.tr(isEnglish, "الجهة / الطرف:", "Party:"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(invoice.partyName ?: AppStrings.tr(isEnglish, "نقدي عام", "General Cash"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Warehouse, contentDescription = null, modifier = Modifier.size(14.dp), tint = PrimaryGreen)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(AppStrings.tr(isEnglish, "المخزن:", "Warehouse:"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(invoice.warehouseName, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(AppStrings.tr(isEnglish, "حالة السداد:", "Payment Status:"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(invoice.paymentStatus.displayTitle(isEnglish), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MoneyDebtBlue)
                        }
                        if (invoice.remainingAmount > 0.0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(AppStrings.tr(isEnglish, "المدفوع / المتبقي:", "Paid / Remaining:"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    "${decimalFormat.format(invoice.paidAmount)} / ${decimalFormat.format(invoice.remainingAmount)} $currencySymbol",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MoneyExpenseRed
                                )
                            }
                        }
                        if (isSale && invoice.totalCostOfGoods > 0.0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(AppStrings.tr(isEnglish, "تكلفة البضاعة / الربح:", "COGS / Profit:"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    "${decimalFormat.format(invoice.totalCostOfGoods)} / +${decimalFormat.format(invoice.estimatedProfit)} $currencySymbol",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PrimaryGreen
                                )
                            }
                        }
                    }
                }

                Text(
                    text = AppStrings.tr(isEnglish, "بنود الفاتورة (${lines.size}):", "Invoice Items (${lines.size}):"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        lines.forEachIndexed { idx, line ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(line.productName, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(
                                        "${decimalFormat.format(line.quantity)} ${line.unit} × ${decimalFormat.format(line.unitPrice)} $currencySymbol",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.outline
                                    )
                                }
                                Text(
                                    "${decimalFormat.format(line.lineTotal)} $currencySymbol",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = accentColor
                                )
                            }
                            if (idx < lines.lastIndex) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            }
                        }
                    }
                }

                if (invoice.note.isNotBlank()) {
                    Text(
                        text = "${AppStrings.tr(isEnglish, "ملاحظات", "Notes")}: ${invoice.note}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onEdit != null) {
                        Button(
                            onClick = onEdit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("edit_invoice_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0F766E))
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = AppStrings.tr(isEnglish, "تعديل الفاتورة والأصناف", "Edit Invoice & Items"),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("delete_invoice_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(AppStrings.tr(isEnglish, "حذف وإلغاء", "Delete"))
                        }

                        Button(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(AppStrings.tr(isEnglish, "إغلاق", "Close"), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

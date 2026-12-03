package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CashBox
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.export.PdfExportHelper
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
fun TransactionDetailsDialog(
    transaction: TransactionRecord,
    party: Party?,
    cashBox: CashBox?,
    currencySymbol: String = "ر.ي",
    onEdit: (() -> Unit)? = null,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val isEnglish = LocalIsEnglish.current
    val currencyFormat = remember { DecimalFormat("#,##0.##") }
    val dateFormat = remember(isEnglish) {
        SimpleDateFormat("EEEE, dd MMM yyyy - hh:mm a", if (isEnglish) Locale.ENGLISH else Locale.forLanguageTag("ar"))
    }

    var showDeleteConfirmation by remember { mutableStateOf(false) }

    val (voucherName, voucherColor) = when (transaction.type) {
        TransactionType.CUSTOMER_RECEIPT, TransactionType.INCOME ->
            AppStrings.tr(isEnglish, "سند قبض مالي", "Cash Receipt Voucher") to MoneyIncomeGreen
        TransactionType.SUPPLIER_PAYMENT, TransactionType.EXPENSE ->
            AppStrings.tr(isEnglish, "سند صرف مالي", "Cash Payment Voucher") to MoneyExpenseRed
        TransactionType.TRANSFER ->
            AppStrings.tr(isEnglish, "إشعار تحويل نقدية", "Cash Transfer Notice") to Color(0xFF00897B)
        TransactionType.CUSTOMER_NEW_DEBIT ->
            AppStrings.tr(isEnglish, "سند رصيد افتتاحي عميل", "Customer Opening Balance Voucher") to MoneyDebtBlue
        TransactionType.SUPPLIER_NEW_CREDIT ->
            AppStrings.tr(isEnglish, "سند قيد مشتريات (ذمة دائنة)", "Supplier Credit Note") to Color(0xFFC2185B)
        TransactionType.SETTLEMENT ->
            AppStrings.tr(isEnglish, "سند تسوية حساب", "Account Settlement Voucher") to Color(0xFF7B1FA2)
        TransactionType.PRODUCT_SALE ->
            AppStrings.tr(isEnglish, "فاتورة مبيعات مخزنية", "Inventory Sales Invoice") to MoneyIncomeGreen
        TransactionType.PRODUCT_PURCHASE ->
            AppStrings.tr(isEnglish, "فاتورة مشتريات وتوريد", "Inventory Purchase Invoice") to Color(0xFF0284C7)
    }

    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmation = false },
            title = { Text(AppStrings.tr(isEnglish, "تأكيد حذف العملية", "Confirm Deletion"), fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    AppStrings.tr(
                        isEnglish,
                        "هل أنت متأكد من رغبتك في حذف هذا السند نهائياً؟ سيتم تحديث أرصدة الحسابات والصناديق تلقائياً.",
                        "Are you sure you want to permanently delete this voucher? Party and cash box balances will update automatically."
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirmation = false
                        onDelete()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(AppStrings.tr(isEnglish, "نعم، احذف", "Yes, Delete"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmation = false }) {
                    Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel"))
                }
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = voucherName,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        color = voucherColor
                    )
                    val refPart = if (transaction.referenceNumber.isNotBlank()) {
                        " • ${AppStrings.referenceColumnHeader(isEnglish)}: ${transaction.referenceNumber}"
                    } else ""
                    Text(
                        text = "${AppStrings.tr(isEnglish, "سند رقم", "Voucher")} #${transaction.id}$refPart",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onEdit != null) {
                        IconButton(
                            onClick = {
                                onDismiss()
                                onEdit()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(PrimaryGreen.copy(alpha = 0.12f))
                        ) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = AppStrings.tr(isEnglish, "تعديل العملية", "Edit Transaction"),
                                tint = PrimaryGreen,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = AppStrings.tr(isEnglish, "إغلاق", "Close"))
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Large Amount Banner
                Surface(
                    color = voucherColor.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = AppStrings.tr(isEnglish, "المبلغ المالي", "Amount"),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.outline
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${currencyFormat.format(transaction.amount)} $currencySymbol",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Black,
                            color = voucherColor
                        )
                        Text(
                            text = transaction.type.displayTitle(isEnglish),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = voucherColor
                        )
                    }
                }

                // Details List Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (transaction.referenceNumber.isNotBlank()) {
                            VoucherDetailRow(
                                label = "${AppStrings.referenceLongColumnHeader(isEnglish)}:",
                                value = transaction.referenceNumber
                            )
                        }

                        // Date & Time
                        VoucherDetailRow(
                            label = AppStrings.tr(isEnglish, "التاريخ والوقت:", "Date & Time:"),
                            value = dateFormat.format(Date(transaction.timestamp))
                        )

                        // Party
                        if (party != null) {
                            val role = party.type.displayTitle(isEnglish)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(AppStrings.tr(isEnglish, "الطرف المعني:", "Party:"), fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                                    Text("${party.name} ($role)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                                if (party.phone.isNotBlank()) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        IconButton(
                                            onClick = {
                                                try {
                                                    val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${party.phone}"))
                                                    context.startActivity(dialIntent)
                                                } catch (e: Exception) {
                                                    Toast.makeText(context, AppStrings.tr(isEnglish, "تعذر فتح الهاتف", "Cannot open dialer"), Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(Icons.Default.Call, contentDescription = AppStrings.tr(isEnglish, "اتصال", "Call"), tint = PrimaryGreen, modifier = Modifier.size(16.dp))
                                        }
                                        IconButton(
                                            onClick = {
                                                shareVoucherViaWhatsApp(context, transaction, party, cashBox, currencySymbol, isEnglish)
                                            },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = AppStrings.tr(isEnglish, "واتساب", "WhatsApp"), tint = Color(0xFF25D366), modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }

                        // CashBox
                        VoucherDetailRow(
                            label = AppStrings.tr(isEnglish, "الصندوق / الخزينة:", "Cash Box:"),
                            value = cashBox?.name ?: AppStrings.tr(isEnglish, "الخزينة الرئيسية", "Main Treasury")
                        )

                        // Category
                        if (transaction.category.isNotBlank()) {
                            VoucherDetailRow(label = AppStrings.tr(isEnglish, "التصنيف:", "Category:"), value = transaction.category)
                        }

                        // Description
                        VoucherDetailRow(
                            label = AppStrings.tr(isEnglish, "البيان والشرح:", "Description:"),
                            value = transaction.description.ifBlank { transaction.type.displayTitle(isEnglish) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onEdit != null) {
                    Button(
                        onClick = {
                            onDismiss()
                            onEdit()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0F766E)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(AppStrings.tr(isEnglish, "تعديل العملية وتحديث الأرصدة", "Edit Entry & Update Balances"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Print PDF Button
                    Button(
                        onClick = {
                            if (activity != null) {
                                PdfExportHelper.printTransactionVoucher(
                                    activity = activity,
                                    transaction = transaction,
                                    party = party,
                                    cashBox = cashBox,
                                    currencySymbol = currencySymbol,
                                    isEnglish = isEnglish
                                )
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(AppStrings.tr(isEnglish, "طباعة PDF", "Print PDF"), fontSize = 12.sp)
                    }

                    // Share via WhatsApp Button
                    OutlinedButton(
                        onClick = {
                            shareVoucherViaWhatsApp(context, transaction, party, cashBox, currencySymbol, isEnglish)
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(AppStrings.tr(isEnglish, "مشاركة", "Share"), fontSize = 12.sp)
                    }

                    // Delete Button
                    IconButton(
                        onClick = { showDeleteConfirmation = true },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f))
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = AppStrings.tr(isEnglish, "حذف السند", "Delete Voucher"),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        },
        dismissButton = null
    )
}

@Composable
private fun VoucherDetailRow(label: String, value: String) {
    Column {
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

private fun shareVoucherViaWhatsApp(
    context: Context,
    transaction: TransactionRecord,
    party: Party?,
    cashBox: CashBox?,
    currencySymbol: String,
    isEnglish: Boolean
) {
    val amountFormatted = DecimalFormat("#,##0.##").format(transaction.amount)
    val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ENGLISH).format(Date(transaction.timestamp))

    val voucherTitle = if (isEnglish) {
        when (transaction.type) {
            TransactionType.CUSTOMER_RECEIPT, TransactionType.INCOME -> "Official Receipt Voucher"
            TransactionType.SUPPLIER_PAYMENT, TransactionType.EXPENSE -> "Official Payment Voucher"
            TransactionType.TRANSFER -> "Cash Transfer Notice"
            TransactionType.PRODUCT_SALE -> "Official Sales Invoice"
            TransactionType.PRODUCT_PURCHASE -> "Purchase Invoice"
            else -> "Financial Journal Voucher"
        }
    } else {
        when (transaction.type) {
            TransactionType.CUSTOMER_RECEIPT, TransactionType.INCOME -> "سند قبض مالي رسمي"
            TransactionType.SUPPLIER_PAYMENT, TransactionType.EXPENSE -> "سند صرف مالي رسمي"
            TransactionType.TRANSFER -> "إشعار تحويل نقدية"
            TransactionType.PRODUCT_SALE -> "فاتورة مبيعات رسمية"
            TransactionType.PRODUCT_PURCHASE -> "فاتورة مشتريات وتوريد"
            else -> "إشعار قيد مالي"
        }
    }

    val refLine = if (transaction.referenceNumber.isNotBlank()) {
        if (isEnglish) "\n🔖 *Paper Ref #:* ${transaction.referenceNumber}" else "\n🔖 *رقم المرجع الورقي:* ${transaction.referenceNumber}"
    } else ""

    val message = if (isEnglish) {
        """
        🧾 *$voucherTitle - Smart Accountant*
        ━━━━━━━━━━━━━━━━━━━━
        📌 *Voucher #:* #${transaction.id}$refLine
        📅 *Date:* $dateFormat
        💰 *Amount:* $amountFormatted $currencySymbol
        👤 *Party:* ${party?.name ?: "General Cash"}
        🏦 *Cash Box:* ${cashBox?.name ?: "Main Treasury"}
        📝 *Details:* ${transaction.description.ifBlank { transaction.type.displayTitle(true) }}
        ━━━━━━━━━━━━━━━━━━━━
        ✅ *Verified and recorded in accounting ledger.*
        """.trimIndent()
    } else {
        """
        🧾 *$voucherTitle - محاسبي الذكي*
        ━━━━━━━━━━━━━━━━━━━━
        📌 *رقم السند:* #${transaction.id}$refLine
        📅 *التاريخ:* $dateFormat
        💰 *المبلغ:* $amountFormatted $currencySymbol
        👤 *الجهة / الطرف:* ${party?.name ?: "نقدي عام"}
        🏦 *الصندوق / الحساب:* ${cashBox?.name ?: "الخزينة الرئيسية"}
        📝 *البيان والتفاصيل:* ${transaction.description.ifBlank { transaction.type.titleAr }}
        ━━━━━━━━━━━━━━━━━━━━
        ✅ *تم التوثيق والاعتماد في النظام المحاسبي.*
        """.trimIndent()
    }

    val chooserTitle = AppStrings.tr(isEnglish, "مشاركة السند المالي عبر:", "Share voucher via:")

    try {
        if (party != null && party.phone.isNotBlank()) {
            val cleanPhone = party.phone.replace(Regex("[^0-9+]"), "")
            val uri = Uri.parse("https://api.whatsapp.com/send?phone=$cleanPhone&text=${Uri.encode(message)}")
            val intent = Intent(Intent.ACTION_VIEW, uri)
            context.startActivity(intent)
        } else {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, message)
            }
            context.startActivity(Intent.createChooser(shareIntent, chooserTitle))
        }
    } catch (e: Exception) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
        }
        context.startActivity(Intent.createChooser(shareIntent, chooserTitle))
    }
}

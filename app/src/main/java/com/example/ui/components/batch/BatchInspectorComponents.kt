package com.example.ui.components.batch

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.TransactionType
import com.example.domain.BatchCommandItem
import com.example.domain.BatchCommandStatus
import com.example.domain.BatchExecutionSummary
import com.example.domain.BatchVerificationReport
import com.example.domain.ConflictSeverity
import com.example.domain.VerificationStatus
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import java.text.DecimalFormat

enum class BatchPreviewFilter(val titleAr: String) {
    ALL("الكل"),
    WARNINGS("تحذيرات"),
    FAILED("متعثرة")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatchPreviewSummaryHeader(
    items: List<BatchCommandItem>,
    coverageInfo: String?,
    directivesSummary: String?,
    verificationReport: BatchVerificationReport? = null,
    activeFilter: BatchPreviewFilter,
    isExecuting: Boolean,
    currencySymbol: String,
    decimalFormat: DecimalFormat,
    onFilterChanged: (BatchPreviewFilter) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onOpenConflictDetails: (() -> Unit)? = null,
    onApplyQuickAutoFix: (() -> Unit)? = null
) {
    val selectedCount = items.count { it.isSelected }
    val warningsCount = items.count { it.isSelected && it.hasAnyWarning }
    val failedCount = items.count { it.status == BatchCommandStatus.FAILED }

    val totalInflow = items.filter { it.isSelected }.sumOf { item ->
        val txType = item.parsedIntent?.transactionType
        if (txType == TransactionType.CUSTOMER_RECEIPT ||
            txType == TransactionType.INCOME ||
            txType == TransactionType.PRODUCT_SALE ||
            item.parsedIntent?.action == "SALE_INVOICE"
        ) {
            item.parsedIntent?.amount ?: 0.0
        } else 0.0
    }
    val totalOutflow = items.filter { it.isSelected }.sumOf { item ->
        val txType = item.parsedIntent?.transactionType
        if (txType == TransactionType.SUPPLIER_PAYMENT ||
            txType == TransactionType.EXPENSE ||
            txType == TransactionType.PRODUCT_PURCHASE ||
            item.parsedIntent?.action == "PURCHASE_INVOICE"
        ) {
            item.parsedIntent?.amount ?: 0.0
        } else 0.0
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // KPI Summary Bar
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "المحدد: $selectedCount / ${items.size}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (totalInflow > 0) {
                            Text(
                                text = "+${decimalFormat.format(totalInflow)} $currencySymbol",
                                color = MoneyIncomeGreen,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (totalOutflow > 0) {
                            Text(
                                text = "-${decimalFormat.format(totalOutflow)} $currencySymbol",
                                color = MoneyExpenseRed,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (!coverageInfo.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Verified,
                            contentDescription = null,
                            tint = PrimaryGreen,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = coverageInfo,
                            fontSize = 11.sp,
                            color = PrimaryGreen,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Internal Verification Layer Status Card
        if (verificationReport != null && verificationReport.totalCommandsInspected > 0) {
            val (cardBg, accentColor, statusIcon) = when (verificationReport.status) {
                VerificationStatus.BLOCKED -> Triple(
                    Color(0xFFFEE2E2),
                    Color(0xFFB91C1C),
                    Icons.Default.Error
                )
                VerificationStatus.PASSED_WITH_WARNINGS -> Triple(
                    Color(0xFFFEF3C7),
                    Color(0xFFB45309),
                    Icons.Default.Warning
                )
                VerificationStatus.PASSED -> Triple(
                    PrimaryGreen.copy(alpha = 0.12f),
                    PrimaryGreen,
                    Icons.Default.Verified
                )
            }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("batch_internal_verification_banner"),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = cardBg)
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = "حالة التحقق الداخلي",
                            tint = accentColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = verificationReport.summaryMessage,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                    }
                    if (verificationReport.interCommandConflicts.isNotEmpty()) {
                        verificationReport.interCommandConflicts.take(3).forEach { conflict ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "• ${conflict.message}",
                                    fontSize = 10.sp,
                                    color = accentColor,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (!conflict.suggestion.isNullOrBlank()) {
                                    Text(
                                        text = "   💡 ${conflict.suggestion}",
                                        fontSize = 9.5.sp,
                                        color = accentColor.copy(alpha = 0.9f)
                                    )
                                }
                            }
                        }
                    }
                    if (verificationReport.hasAnyIssues && (onOpenConflictDetails != null || onApplyQuickAutoFix != null)) {
                        val hasAutoFix = remember(items) {
                            com.example.domain.BatchInternalVerifier.suggestAutoFixForBatch(items) != null
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (onOpenConflictDetails != null) {
                                TextButton(
                                    onClick = onOpenConflictDetails,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.testTag("open_conflict_details_button")
                                ) {
                                    Text(
                                        text = "عرض نافذة الاقتراحات والتصحيح",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = accentColor
                                    )
                                }
                            }
                            if (hasAutoFix && onApplyQuickAutoFix != null) {
                                TextButton(
                                    onClick = onApplyQuickAutoFix,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.testTag("banner_quick_autofix_button")
                                ) {
                                    Text(
                                        text = "✨ تطبيق الإصلاح التلقائي",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PrimaryGreen
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Directives banner
        if (!directivesSummary.isNullOrBlank()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = directivesSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Filter & Select All Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = activeFilter == BatchPreviewFilter.ALL,
                    onClick = { onFilterChanged(BatchPreviewFilter.ALL) },
                    label = { Text("الكل (${items.size})", fontSize = 11.sp) }
                )
                if (warningsCount > 0 || activeFilter == BatchPreviewFilter.WARNINGS) {
                    FilterChip(
                        selected = activeFilter == BatchPreviewFilter.WARNINGS,
                        onClick = { onFilterChanged(BatchPreviewFilter.WARNINGS) },
                        label = { Text("تحذيرات ($warningsCount)", fontSize = 11.sp) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = null,
                                tint = Color(0xFFD97706),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    )
                }
                if (failedCount > 0 || activeFilter == BatchPreviewFilter.FAILED) {
                    FilterChip(
                        selected = activeFilter == BatchPreviewFilter.FAILED,
                        onClick = { onFilterChanged(BatchPreviewFilter.FAILED) },
                        label = { Text("متعثرة ($failedCount)", fontSize = 11.sp) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Error,
                                contentDescription = null,
                                tint = Color.Red,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    )
                }
            }

            if (!isExecuting && items.isNotEmpty()) {
                val allSelected = items.all { it.isSelected }
                TextButton(
                    onClick = { onSelectAll(!allSelected) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (allSelected) "إلغاء الكل" else "تحديد الكل",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun BatchItemInspectorCard(
    item: BatchCommandItem,
    currencySymbol: String,
    decimalFormat: DecimalFormat,
    isExecuting: Boolean,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
    onSaveEdit: (String) -> Unit
) {
    val intent = item.parsedIntent
    val clipboardManager = LocalClipboardManager.current
    var isEditingInline by remember(item.id) { mutableStateOf(false) }
    var draftText by remember(item.id, item.rawText) { mutableStateOf(item.rawText) }

    val badgeColor = when {
        intent?.transactionType == TransactionType.CUSTOMER_RECEIPT ||
            intent?.transactionType == TransactionType.INCOME ||
            intent?.transactionType == TransactionType.PRODUCT_SALE ||
            intent?.action == "SALE_INVOICE" -> MoneyIncomeGreen
        intent?.transactionType == TransactionType.SUPPLIER_PAYMENT ||
            intent?.transactionType == TransactionType.EXPENSE -> MoneyExpenseRed
        intent?.transactionType == TransactionType.PRODUCT_PURCHASE ||
            intent?.action == "PURCHASE_INVOICE" -> Color(0xFF0284C7)
        intent?.transactionType == TransactionType.CUSTOMER_NEW_DEBIT -> Color(0xFF1E40AF)
        intent?.transactionType == TransactionType.SUPPLIER_NEW_CREDIT -> Color(0xFFB45309)
        intent?.transactionType == TransactionType.TRANSFER || intent?.action == "WAREHOUSE_TRANSFER" -> Color(0xFF0D9488)
        else -> MaterialTheme.colorScheme.primary
    }

    val actionLabel = when {
        intent?.transactionType == TransactionType.PRODUCT_SALE || intent?.action == "SALE_INVOICE" -> "فاتورة مبيعات"
        intent?.transactionType == TransactionType.PRODUCT_PURCHASE || intent?.action == "PURCHASE_INVOICE" -> "فاتورة مشتريات"
        intent?.action == "WAREHOUSE_TRANSFER" -> "تحويل مخزني"
        intent?.action == "ADJUST_STOCK" -> "جرد مخزن"
        intent?.action == "MANAGE_ENTITY" && intent.entityType == "WAREHOUSE" -> "إدارة مخزن"
        intent?.action == "MANAGE_ENTITY" && intent.entityType == "PRODUCT" -> "إدارة صنف"
        intent?.transactionType == TransactionType.CUSTOMER_RECEIPT -> "سند قبض"
        intent?.transactionType == TransactionType.SUPPLIER_PAYMENT -> "سند دفع مورد"
        intent?.transactionType == TransactionType.EXPENSE -> "مصروف"
        intent?.transactionType == TransactionType.INCOME -> "إيراد"
        intent?.transactionType == TransactionType.CUSTOMER_NEW_DEBIT -> "قيد عميل"
        intent?.transactionType == TransactionType.SUPPLIER_NEW_CREDIT -> "التزام مورد"
        intent?.transactionType == TransactionType.TRANSFER -> "تحويل نقدي"
        else -> intent?.action ?: "أمر مالي"
    }

    val borderStroke = when {
        item.status == BatchCommandStatus.PROCESSING -> BorderStroke(1.5.dp, PrimaryGreen)
        item.status == BatchCommandStatus.FAILED -> BorderStroke(1.dp, Color.Red.copy(alpha = 0.6f))
        item.hasCriticalWarning -> BorderStroke(1.dp, MoneyExpenseRed.copy(alpha = 0.7f))
        else -> null
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("batch_item_card_${item.id}"),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (item.isSelected) {
                MaterialTheme.colorScheme.surface
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
            }
        ),
        border = borderStroke
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Checkbox(
                    checked = item.isSelected,
                    onCheckedChange = { onToggle() },
                    enabled = !isExecuting && item.status != BatchCommandStatus.SUCCESS
                )

                Spacer(modifier = Modifier.width(4.dp))

                Column(modifier = Modifier.weight(1f)) {
                    // Badges & status header
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Surface(
                                color = badgeColor.copy(alpha = 0.15f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = actionLabel,
                                    color = badgeColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }

                            Surface(
                                color = if (item.wasCompiledByAi) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = if (item.isEdited) "معدّل" else if (item.wasCompiledByAi) "AI" else "محلي",
                                    color = if (item.wasCompiledByAi) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }

                            if (intent?.action == "SALE_INVOICE" || intent?.action == "PURCHASE_INVOICE") {
                                val isCredit = intent.isCash == false
                                Surface(
                                    color = if (isCredit) Color(0xFFFEF3C7) else MoneyIncomeGreen.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = if (isCredit) "آجل" else "نقدي",
                                        color = if (isCredit) Color(0xFFB45309) else MoneyIncomeGreen,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            if (!intent?.transactionDateLabel.isNullOrBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "📅 ${intent?.transactionDateLabel}",
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        when (item.status) {
                            BatchCommandStatus.PENDING -> {
                                if (intent != null && intent.amount > 0) {
                                    Text(
                                        text = "${decimalFormat.format(intent.amount)} $currencySymbol",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = badgeColor
                                    )
                                }
                            }
                            BatchCommandStatus.PROCESSING -> {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            }
                            BatchCommandStatus.SUCCESS -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MoneyIncomeGreen, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Text("تم", fontSize = 10.sp, color = MoneyIncomeGreen, fontWeight = FontWeight.Bold)
                                }
                            }
                            BatchCommandStatus.FAILED -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Error, contentDescription = null, tint = Color.Red, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Text("تعثر", fontSize = 10.sp, color = Color.Red, fontWeight = FontWeight.Bold)
                                }
                            }
                            BatchCommandStatus.SKIPPED -> {
                                Text("مستبعد", fontSize = 10.sp, color = Color.Gray)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    if (isEditingInline) {
                        OutlinedTextField(
                            value = draftText,
                            onValueChange = { draftText = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("batch_item_edit_field_${item.id}"),
                            textStyle = MaterialTheme.typography.bodySmall,
                            singleLine = false,
                            maxLines = 3,
                            shape = RoundedCornerShape(10.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = {
                                    draftText = item.rawText
                                    isEditingInline = false
                                }
                            ) {
                                Text("إلغاء", fontSize = 11.sp)
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Button(
                                onClick = {
                                    onSaveEdit(draftText)
                                    isEditingInline = false
                                },
                                enabled = draftText.isNotBlank(),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("save_batch_edit_${item.id}")
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("حفظ وإعادة فحص", fontSize = 11.sp)
                            }
                        }
                    } else {
                        SelectionContainer {
                            Text(
                                text = item.rawText,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (intent != null) {
                            val details = mutableListOf<String>()
                            if (intent.productItems.isNotEmpty()) {
                                details.add("الأصناف: ${intent.productItems.joinToString("، ") { "${it.productName} (${decimalFormat.format(it.quantity)})" }}")
                            } else if (!intent.newName.isNullOrBlank()) {
                                details.add("الاسم: ${intent.newName}")
                            }
                            if (!intent.warehouseName.isNullOrBlank()) details.add("المخزن: ${intent.warehouseName}")
                            if (!intent.targetWarehouseName.isNullOrBlank()) details.add("إلى: ${intent.targetWarehouseName}")
                            if (!intent.partyName.isNullOrBlank()) details.add("الطرف: ${intent.partyName}")
                            if (!intent.category.isNullOrBlank()) details.add("البند: ${intent.category}")
                            if (!intent.cashBoxName.isNullOrBlank()) details.add("الصندوق: ${intent.cashBoxName}")
                            if (!intent.targetCashBoxName.isNullOrBlank()) details.add("إلى صندوق: ${intent.targetCashBoxName}")
                            details.add("التاريخ: ${intent.transactionDateLabel ?: "تاريخ الجهاز"}")

                            if (details.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = details.joinToString(" • "),
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                    }
                }
            }

            // Copy, Edit & Delete action bar (48dp accessible hit targets)
            if (!isEditingInline) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { clipboardManager.setText(AnnotatedString(item.rawText)) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("copy_batch_item_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "نسخ الأمر كاملاً",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    if (!isExecuting && item.status != BatchCommandStatus.SUCCESS) {
                        IconButton(
                            onClick = { isEditingInline = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("edit_batch_item_${item.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "تعديل السطر",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "حذف السطر",
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }

            // Inline Conflict & Stock Shortfall Warnings
            AnimatedVisibility(visible = item.warnings.isNotEmpty() && !isEditingInline && item.status != BatchCommandStatus.SUCCESS) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    item.warnings.forEach { warn ->
                        val (bg, fg, icon) = when (warn.severity) {
                            ConflictSeverity.CRITICAL -> Triple(
                                Color(0xFFFEE2E2),
                                Color(0xFFB91C1C),
                                Icons.Default.Error
                            )
                            ConflictSeverity.WARNING -> Triple(
                                Color(0xFFFEF3C7),
                                Color(0xFFB45309),
                                Icons.Default.Warning
                            )
                            ConflictSeverity.INFO -> Triple(
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                                MaterialTheme.colorScheme.onSecondaryContainer,
                                Icons.Default.Info
                            )
                        }
                        Surface(
                            color = bg,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(13.dp).padding(top = 1.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = warn.message,
                                        color = fg,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    if (!warn.suggestion.isNullOrBlank()) {
                                        Text(
                                            text = "💡 ${warn.suggestion}",
                                            color = fg.copy(alpha = 0.9f),
                                            fontSize = 9.5.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Failed Execution Banner
            if (!item.executionMessage.isNullOrBlank() && item.status == BatchCommandStatus.FAILED && !isEditingInline) {
                Surface(
                    color = Color(0xFFFEE2E2),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    Text(
                        text = "سبب التعثر: ${item.executionMessage} — يمكنك تعديل السطر أو إعادة المحاولة",
                        fontSize = 10.sp,
                        color = Color(0xFFB91C1C),
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun BatchReportSummaryTab(
    summary: BatchExecutionSummary?,
    isExecuting: Boolean,
    currencySymbol: String,
    decimalFormat: DecimalFormat,
    onRetryFailed: () -> Unit,
    onEditFailedInPreview: () -> Unit,
    onDone: () -> Unit,
    onCopyReport: (String) -> Unit
) {
    if (summary == null) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (summary.failedCount == 0) MoneyIncomeGreen.copy(alpha = 0.12f) else Color(0xFFFEF3C7)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = if (summary.failedCount == 0) Icons.Default.CheckCircle else Icons.Default.ElectricBolt,
                        contentDescription = null,
                        tint = if (summary.failedCount == 0) MoneyIncomeGreen else Color(0xFFD97706),
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (summary.failedCount == 0) "اكتمل تنفيذ الحزمة المحاسبية بنجاح!" else "اكتمل التنفيذ مع ${summary.failedCount} عمليات متعثرة",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "العمليات الناجحة: ${summary.successfulCount} من ${summary.totalCommands} • مع ترحيل قيود اليومية والمخزون",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (summary.salesTotal > 0 || summary.purchasesTotal > 0 || summary.warehouseTransfersCount > 0) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (summary.salesTotal > 0) {
                                Text("مبيعات: ${decimalFormat.format(summary.salesTotal)} $currencySymbol", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MoneyIncomeGreen)
                            }
                            if (summary.purchasesTotal > 0) {
                                Text("مشتريات: ${decimalFormat.format(summary.purchasesTotal)} $currencySymbol", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0284C7))
                            }
                            if (summary.warehouseTransfersCount > 0) {
                                Text("تحويلات مخزنية: ${summary.warehouseTransfersCount}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0D9488))
                            }
                        }
                    }
                }
            }

            if (summary.failedCount > 0) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onEditFailedInPreview,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        enabled = !isExecuting
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("مراجعة وتعديل المتعثرة", fontSize = 12.sp)
                    }
                    Button(
                        onClick = onRetryFailed,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("retry_failed_report_button"),
                        shape = RoundedCornerShape(10.dp),
                        enabled = !isExecuting,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706))
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("إعادة محاولة المتعثر (${summary.failedCount})", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                ) {
                    item {
                        SelectionContainer {
                            Text(
                                text = summary.executionReport,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { onCopyReport(summary.executionReport) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("نسخ التقرير")
            }

            Button(
                onClick = onDone,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("تم وإغلاق", fontWeight = FontWeight.Bold)
            }
        }
    }
}

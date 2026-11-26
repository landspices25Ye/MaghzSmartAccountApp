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
    FAILED("متعثرة"),
    NEEDS_REVIEW("للمراجعة")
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
    val reviewCount = items.count { it.needsPostExecutionReview }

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
                if (reviewCount > 0 || activeFilter == BatchPreviewFilter.NEEDS_REVIEW) {
                    FilterChip(
                        selected = activeFilter == BatchPreviewFilter.NEEDS_REVIEW,
                        onClick = { onFilterChanged(BatchPreviewFilter.NEEDS_REVIEW) },
                        label = { Text("للمراجعة ($reviewCount)", fontSize = 11.sp) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Edit,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatchItemInspectorCard(
    item: BatchCommandItem,
    currencySymbol: String,
    decimalFormat: DecimalFormat,
    isExecuting: Boolean,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
    onSaveEdit: (String) -> Unit,
    onToggleBypass: (() -> Unit)? = null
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
        intent?.action == "MANAGE_ENTITY" && intent.entityOperation == "ADD_PARTY" -> "إضافة طرف"
        intent?.action == "MANAGE_ENTITY" && intent.entityOperation == "TRANSFER_CASH" -> "تحويل نقدي"
        intent?.transactionType == TransactionType.CUSTOMER_RECEIPT -> "سند قبض"
        intent?.transactionType == TransactionType.SUPPLIER_PAYMENT -> "سند دفع مورد"
        intent?.transactionType == TransactionType.EXPENSE -> "مصروف"
        intent?.transactionType == TransactionType.INCOME -> "إيراد"
        intent?.transactionType == TransactionType.CUSTOMER_NEW_DEBIT -> "قيد عميل"
        intent?.transactionType == TransactionType.SUPPLIER_NEW_CREDIT -> "التزام مورد"
        intent?.transactionType == TransactionType.TRANSFER -> "تحويل نقدي"
        intent?.action == "REPORT" -> "استعلام / تقرير"
        intent?.action == "QUESTION" || intent?.action == "CHAT" -> "غير مكتمل / يحتاج توضيح"
        else -> intent?.action ?: "أمر مالي"
    }

    val borderStroke = when {
        item.status == BatchCommandStatus.PROCESSING -> BorderStroke(1.5.dp, PrimaryGreen)
        item.status == BatchCommandStatus.FAILED -> BorderStroke(1.dp, Color.Red.copy(alpha = 0.6f))
        item.isLeftUnexecutedForReview -> BorderStroke(1.2.dp, Color(0xFFD97706).copy(alpha = 0.75f))
        item.isBypassed -> BorderStroke(1.dp, PrimaryGreen.copy(alpha = 0.55f))
        item.hasBlockingWarning -> BorderStroke(1.dp, MoneyExpenseRed.copy(alpha = 0.7f))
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
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.weight(1f, fill = false)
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

                            if (item.isBypassed) {
                                Surface(
                                    color = PrimaryGreen.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "تم التجاوز ✓",
                                        color = PrimaryGreen,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            if (item.isLeftUnexecutedForReview && item.status != BatchCommandStatus.FAILED) {
                                Surface(
                                    color = Color(0xFFFEF3C7),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "بلا تنفيذ للمراجعة",
                                        color = Color(0xFFB45309),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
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

                        // Transparent Parsing Breakdown ("كيف تم تحليل هذا الأمر")
                        if (intent != null) {
                            val parsedChips = buildList {
                                add("العملية: $actionLabel")
                                if (intent.amount > 0) {
                                    add("المبلغ: ${decimalFormat.format(intent.amount)} $currencySymbol")
                                }
                                if (intent.productItems.isNotEmpty()) {
                                    val itemsStr = intent.productItems.joinToString("، ") {
                                        val pricePart = it.unitPrice?.let { p -> "×${decimalFormat.format(p)}" } ?: ""
                                        "${it.productName} (${decimalFormat.format(it.quantity)}$pricePart)"
                                    }
                                    add("الأصناف: $itemsStr")
                                } else if (!intent.newName.isNullOrBlank()) {
                                    add("الاسم الجديد: ${intent.newName}")
                                }
                                if (intent.action == "SALE_INVOICE" || intent.action == "PURCHASE_INVOICE") {
                                    add("الدفع: ${if (intent.isCash == false) "آجل" else "نقدي"}")
                                }
                                if (!intent.partyName.isNullOrBlank()) {
                                    add("الطرف: ${intent.partyName}")
                                }
                                if (!intent.warehouseName.isNullOrBlank()) {
                                    add("المخزن: ${intent.warehouseName}")
                                }
                                if (!intent.targetWarehouseName.isNullOrBlank()) {
                                    add("إلى مخزن: ${intent.targetWarehouseName}")
                                }
                                if (!intent.cashBoxName.isNullOrBlank()) {
                                    add("الصندوق: ${intent.cashBoxName}")
                                }
                                if (!intent.targetCashBoxName.isNullOrBlank()) {
                                    add("إلى صندوق: ${intent.targetCashBoxName}")
                                }
                                if (!intent.category.isNullOrBlank()) {
                                    add("البند: ${intent.category}")
                                }
                                add("التاريخ: ${intent.transactionDateLabel ?: "تاريخ الجهاز"}")
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("batch_item_parse_breakdown_${item.id}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "كيف تم تحليل الأمر:",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        parsedChips.forEach { chipText ->
                                            Surface(
                                                color = MaterialTheme.colorScheme.surface,
                                                shape = RoundedCornerShape(6.dp),
                                                border = BorderStroke(
                                                    0.5.dp,
                                                    MaterialTheme.colorScheme.outlineVariant
                                                )
                                            ) {
                                                Text(
                                                    text = chipText,
                                                    fontSize = 9.5.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Action bar: Bypass (when warning), Copy, Edit & Delete (48dp accessible hit targets)
            if (!isEditingInline) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isExecuting && item.status != BatchCommandStatus.SUCCESS && item.hasAnyWarning && onToggleBypass != null) {
                        TextButton(
                            onClick = onToggleBypass,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("bypass_batch_item_${item.id}"),
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Icon(
                                imageVector = if (item.isBypassed) Icons.Default.CheckCircle else Icons.Default.Verified,
                                contentDescription = if (item.isBypassed) "إلغاء التجاوز" else "تجاوز التنبيه وتنفيذ الأمر",
                                tint = if (item.isBypassed) PrimaryGreen else Color(0xFFD97706),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (item.isBypassed) "إلغاء التجاوز" else "تجاوز التنبيه",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (item.isBypassed) PrimaryGreen else Color(0xFFD97706)
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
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
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("delete_batch_item_${item.id}")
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
            }

            // Inline Conflict & Stock Shortfall Warnings
            AnimatedVisibility(visible = item.warnings.isNotEmpty() && !isEditingInline && item.status != BatchCommandStatus.SUCCESS) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (item.isBypassed) {
                        Surface(
                            color = PrimaryGreen.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "✓ تم تجاوز التنبيه بناءً على اختيارك — سيُنفذ الأمر عند التشغيل",
                                color = PrimaryGreen,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                    item.warnings.forEach { warn ->
                        val (bg, fg, icon) = when {
                            item.isBypassed -> Triple(
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                MaterialTheme.colorScheme.onSurfaceVariant,
                                Icons.Default.Info
                            )
                            warn.severity == ConflictSeverity.CRITICAL -> Triple(
                                Color(0xFFFEE2E2),
                                Color(0xFFB91C1C),
                                Icons.Default.Error
                            )
                            warn.severity == ConflictSeverity.WARNING -> Triple(
                                Color(0xFFFEF3C7),
                                Color(0xFFB45309),
                                Icons.Default.Warning
                            )
                            else -> Triple(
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

            // Failed or Left-Unexecuted Review Banner
            if (!item.executionMessage.isNullOrBlank() &&
                (item.status == BatchCommandStatus.FAILED || item.isLeftUnexecutedForReview) &&
                !isEditingInline
            ) {
                val isDeferredReview = item.isLeftUnexecutedForReview && item.status != BatchCommandStatus.FAILED
                val bannerBg = if (isDeferredReview) Color(0xFFFEF3C7) else Color(0xFFFEE2E2)
                val bannerFg = if (isDeferredReview) Color(0xFFB45309) else Color(0xFFB91C1C)
                Surface(
                    color = bannerBg,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    Text(
                        text = "${item.executionMessage} — يمكنك التعديل أو التجاوز أو الحذف",
                        fontSize = 10.sp,
                        color = bannerFg,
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
    currentItems: List<BatchCommandItem> = emptyList(),
    isExecuting: Boolean,
    currencySymbol: String,
    decimalFormat: DecimalFormat,
    onRetryFailed: () -> Unit,
    onEditFailedInPreview: () -> Unit,
    onDone: () -> Unit,
    onCopyReport: (String) -> Unit,
    onEditReviewItem: ((String, String) -> Unit)? = null,
    onBypassReviewItem: ((String) -> Unit)? = null,
    onDeleteReviewItem: ((String) -> Unit)? = null,
    onExecuteReviewedItems: (() -> Unit)? = null
) {
    if (summary == null) return

    val activeReviewItems = remember(currentItems, summary) {
        if (currentItems.isNotEmpty()) {
            currentItems.filter { it.needsPostExecutionReview || (it.isEdited && it.status == BatchCommandStatus.PENDING) || (it.isBypassed && it.status == BatchCommandStatus.PENDING) }
        } else {
            summary.returnedForReviewItems
        }
    }
    val hasIssues = summary.failedCount > 0 || summary.unexecutedForReviewCount > 0 || activeReviewItems.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 8.dp)
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (!hasIssues) MoneyIncomeGreen.copy(alpha = 0.12f) else Color(0xFFFEF3C7)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = if (!hasIssues) Icons.Default.CheckCircle else Icons.Default.ElectricBolt,
                            contentDescription = null,
                            tint = if (!hasIssues) MoneyIncomeGreen else Color(0xFFD97706),
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (!hasIssues) {
                                "اكتمل تنفيذ الحزمة المحاسبية بنجاح!"
                            } else {
                                "تم تنفيذ ${summary.successfulCount} أمر وبقي ${activeReviewItems.size.coerceAtLeast(summary.failedCount)} أمر للمراجعة"
                            },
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
            }

            if (activeReviewItems.isNotEmpty()) {
                item {
                    Surface(
                        color = Color(0xFFFEF3C7).copy(alpha = 0.65f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color(0xFFD97706).copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("post_execution_review_queue")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "⏸️ أوامر بقيت بلا تنفيذ للمراجعة (${activeReviewItems.size}) — عدّل أو تجاوز أو احذف:",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFB45309)
                            )

                            activeReviewItems.forEach { reviewItem ->
                                PostExecutionReviewItemCard(
                                    item = reviewItem,
                                    isExecuting = isExecuting,
                                    onSaveEdit = { newText -> onEditReviewItem?.invoke(reviewItem.id, newText) },
                                    onBypass = { onBypassReviewItem?.invoke(reviewItem.id) },
                                    onDelete = { onDeleteReviewItem?.invoke(reviewItem.id) }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onEditFailedInPreview,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    enabled = !isExecuting
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("فتح في المعاينة", fontSize = 11.5.sp)
                                }
                                Button(
                                    onClick = { (onExecuteReviewedItems ?: onRetryFailed)() },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("retry_failed_report_button"),
                                    shape = RoundedCornerShape(10.dp),
                                    enabled = !isExecuting,
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706))
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("تنفيذ المتبقي (${activeReviewItems.size})", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            } else if (summary.failedCount > 0) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onEditFailedInPreview,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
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
                                .height(48.dp)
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
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                ) {
                    SelectionContainer {
                        Text(
                            text = summary.executionReport,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { onCopyReport(summary.executionReport) },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("نسخ التقرير")
            }

            Button(
                onClick = onDone,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("تم وإغلاق", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PostExecutionReviewItemCard(
    item: BatchCommandItem,
    isExecuting: Boolean,
    onSaveEdit: (String) -> Unit,
    onBypass: () -> Unit,
    onDelete: () -> Unit
) {
    var editing by remember(item.id) { mutableStateOf(false) }
    var draft by remember(item.id, item.rawText) { mutableStateOf(item.rawText) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("review_queue_item_${item.id}"),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (editing) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodySmall,
                    maxLines = 3,
                    shape = RoundedCornerShape(8.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = {
                            draft = item.rawText
                            editing = false
                        }
                    ) { Text("إلغاء", fontSize = 11.sp) }
                    Button(
                        onClick = {
                            onSaveEdit(draft)
                            editing = false
                        },
                        enabled = draft.isNotBlank()
                    ) { Text("حفظ", fontSize = 11.sp) }
                }
            } else {
                SelectionContainer {
                    Text(
                        text = item.rawText,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                val reasonText = item.executionMessage
                    ?: item.warnings.firstOrNull { it.severity != ConflictSeverity.INFO }?.message
                    ?: "يحتاج مراجعة"
                Text(
                    text = reasonText,
                    fontSize = 10.sp,
                    color = if (item.isBypassed) PrimaryGreen else Color(0xFFB45309)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { editing = true },
                        enabled = !isExecuting,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = "تعديل", modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("تعديل", fontSize = 11.sp)
                    }
                    TextButton(
                        onClick = onBypass,
                        enabled = !isExecuting,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(
                            imageVector = if (item.isBypassed) Icons.Default.CheckCircle else Icons.Default.Verified,
                            contentDescription = "تجاوز",
                            tint = PrimaryGreen,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (item.isBypassed) "متجاوز ✓" else "تجاوز",
                            fontSize = 11.sp,
                            color = PrimaryGreen,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    IconButton(
                        onClick = onDelete,
                        enabled = !isExecuting,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "حذف من الحزمة",
                            tint = MoneyExpenseRed,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

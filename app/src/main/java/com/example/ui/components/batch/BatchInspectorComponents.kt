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
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.theme.InfoCyan
import com.example.ui.theme.MoneyDebtBlue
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
    onApplyQuickAutoFix: (() -> Unit)? = null,
    atomicMode: Boolean = false,
    onAtomicModeChanged: ((Boolean) -> Unit)? = null,
    searchQuery: String = "",
    onSearchQueryChanged: ((String) -> Unit)? = null
) {
    val isEnglish = LocalIsEnglish.current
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
                        text = AppStrings.tr(isEnglish, "المحدد: $selectedCount / ${items.size}", "Selected: $selectedCount / ${items.size}"),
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

        // Atomic All-or-Nothing Mode Card & Optional Search Box
        if (onAtomicModeChanged != null) {
            Surface(
                color = if (atomicMode) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    if (atomicMode) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = if (atomicMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = AppStrings.tr(isEnglish, "التنفيذ الذري الموحّد (الكل أو لا شيء)", "Atomic Execution (All-or-Nothing)"),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = AppStrings.tr(
                                    isEnglish,
                                    "يتراجع عن كل القيود تلقائياً إذا تعثر أي أمر داخل الحزمة",
                                    "Rolls back all batch writes automatically if any command fails"
                                ),
                                fontSize = 9.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = atomicMode,
                        onCheckedChange = onAtomicModeChanged,
                        enabled = !isExecuting,
                        modifier = Modifier.testTag("batch_atomic_mode_switch")
                    )
                }
            }
        }

        if (onSearchQueryChanged != null && items.size > 4) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChanged,
                singleLine = true,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = AppStrings.tr(isEnglish, "بحث داخل الحزمة", "Search batch items"),
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChanged("") }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = AppStrings.tr(isEnglish, "مسح البحث", "Clear search"),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                },
                placeholder = {
                    Text(
                        AppStrings.tr(isEnglish, "تصفية الأوامر بالاسم أو الصنف أو الطرف...", "Filter by keyword, product, or party..."),
                        fontSize = 11.5.sp
                    )
                },
                textStyle = MaterialTheme.typography.bodySmall,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("batch_preview_search_field")
            )
        }

        // Internal Verification Layer Status Card
        if (verificationReport != null && verificationReport.totalCommandsInspected > 0) {
            val (cardBg, accentColor, statusIcon) = when (verificationReport.status) {
                VerificationStatus.BLOCKED -> Triple(
                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                    MaterialTheme.colorScheme.error,
                    Icons.Default.Error
                )
                VerificationStatus.PASSED_WITH_WARNINGS -> Triple(
                    MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                    MaterialTheme.colorScheme.onTertiaryContainer,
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
                            contentDescription = AppStrings.tr(isEnglish, "حالة التحقق الداخلي", "Internal Verification Status"),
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
                                        text = AppStrings.tr(isEnglish, "عرض نافذة الاقتراحات والتصحيح", "View Suggestions & Fixes"),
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
                                        text = AppStrings.tr(isEnglish, "✨ تطبيق الإصلاح التلقائي", "✨ Apply Auto-Fix"),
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
                    label = { Text(AppStrings.tr(isEnglish, "الكل (${items.size})", "All (${items.size})"), fontSize = 11.sp) }
                )
                if (warningsCount > 0 || activeFilter == BatchPreviewFilter.WARNINGS) {
                    FilterChip(
                        selected = activeFilter == BatchPreviewFilter.WARNINGS,
                        onClick = { onFilterChanged(BatchPreviewFilter.WARNINGS) },
                        label = { Text(AppStrings.tr(isEnglish, "تحذيرات ($warningsCount)", "Warnings ($warningsCount)"), fontSize = 11.sp) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    )
                }
                if (reviewCount > 0 || activeFilter == BatchPreviewFilter.NEEDS_REVIEW) {
                    FilterChip(
                        selected = activeFilter == BatchPreviewFilter.NEEDS_REVIEW,
                        onClick = { onFilterChanged(BatchPreviewFilter.NEEDS_REVIEW) },
                        label = { Text(AppStrings.tr(isEnglish, "للمراجعة ($reviewCount)", "Review ($reviewCount)"), fontSize = 11.sp) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    )
                }
                if (failedCount > 0 || activeFilter == BatchPreviewFilter.FAILED) {
                    FilterChip(
                        selected = activeFilter == BatchPreviewFilter.FAILED,
                        onClick = { onFilterChanged(BatchPreviewFilter.FAILED) },
                        label = { Text(AppStrings.tr(isEnglish, "متعثرة ($failedCount)", "Failed ($failedCount)"), fontSize = 11.sp) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Error,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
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
                        text = if (allSelected) AppStrings.tr(isEnglish, "إلغاء الكل", "Deselect All")
                        else AppStrings.tr(isEnglish, "تحديد الكل", "Select All"),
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
    val isEnglish = LocalIsEnglish.current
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
            intent?.action == "PURCHASE_INVOICE" -> MaterialTheme.colorScheme.secondary
        intent?.transactionType == TransactionType.CUSTOMER_NEW_DEBIT -> MoneyDebtBlue
        intent?.transactionType == TransactionType.SUPPLIER_NEW_CREDIT -> MaterialTheme.colorScheme.tertiary
        intent?.transactionType == TransactionType.TRANSFER || intent?.action == "WAREHOUSE_TRANSFER" -> InfoCyan
        else -> MaterialTheme.colorScheme.primary
    }

    val actionLabel = when {
        intent?.transactionType == TransactionType.PRODUCT_SALE || intent?.action == "SALE_INVOICE" -> AppStrings.tr(isEnglish, "فاتورة مبيعات", "Sales Invoice")
        intent?.transactionType == TransactionType.PRODUCT_PURCHASE || intent?.action == "PURCHASE_INVOICE" -> AppStrings.tr(isEnglish, "فاتورة مشتريات", "Purchase Invoice")
        intent?.action == "WAREHOUSE_TRANSFER" -> AppStrings.tr(isEnglish, "تحويل مخزني", "Stock Transfer")
        intent?.action == "ADJUST_STOCK" -> AppStrings.tr(isEnglish, "جرد مخزن", "Stock Adjustment")
        intent?.action == "MANAGE_ENTITY" && intent.entityType == "WAREHOUSE" -> AppStrings.tr(isEnglish, "إدارة مخزن", "Manage Warehouse")
        intent?.action == "MANAGE_ENTITY" && intent.entityType == "PRODUCT" -> AppStrings.tr(isEnglish, "إدارة صنف", "Manage Product")
        intent?.action == "MANAGE_ENTITY" && intent.entityOperation == "ADD_PARTY" -> AppStrings.tr(isEnglish, "إضافة طرف", "Add Party")
        intent?.action == "MANAGE_ENTITY" && intent.entityOperation == "TRANSFER_CASH" -> AppStrings.tr(isEnglish, "تحويل نقدي", "Cash Transfer")
        intent?.transactionType == TransactionType.CUSTOMER_RECEIPT -> AppStrings.tr(isEnglish, "سند قبض", "Receipt Voucher")
        intent?.transactionType == TransactionType.SUPPLIER_PAYMENT -> AppStrings.tr(isEnglish, "سند دفع مورد", "Payment Voucher")
        intent?.transactionType == TransactionType.EXPENSE -> AppStrings.tr(isEnglish, "مصروف", "Expense")
        intent?.transactionType == TransactionType.INCOME -> AppStrings.tr(isEnglish, "إيراد", "Income")
        intent?.transactionType == TransactionType.CUSTOMER_NEW_DEBIT -> AppStrings.tr(isEnglish, "قيد عميل", "Customer Debit")
        intent?.transactionType == TransactionType.SUPPLIER_NEW_CREDIT -> AppStrings.tr(isEnglish, "التزام مورد", "Supplier Credit")
        intent?.transactionType == TransactionType.TRANSFER -> AppStrings.tr(isEnglish, "تحويل نقدي", "Cash Transfer")
        intent?.action == "REPORT" -> AppStrings.tr(isEnglish, "استعلام / تقرير", "Query / Report")
        intent?.action == "QUESTION" || intent?.action == "CHAT" -> AppStrings.tr(isEnglish, "غير مكتمل / يحتاج توضيح", "Incomplete / Needs Clarification")
        else -> intent?.action ?: AppStrings.tr(isEnglish, "أمر مالي", "Financial Command")
    }

    val borderStroke = when {
        item.status == BatchCommandStatus.PROCESSING -> BorderStroke(1.5.dp, PrimaryGreen)
        item.status == BatchCommandStatus.FAILED -> BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f))
        item.isLeftUnexecutedForReview -> BorderStroke(1.2.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.75f))
        item.isBypassed && !item.hasNonBypassableCriticalWarning -> BorderStroke(1.dp, PrimaryGreen.copy(alpha = 0.55f))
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
                                    text = if (item.isEdited) AppStrings.tr(isEnglish, "معدّل", "Edited")
                                    else if (item.wasCompiledByAi) "AI"
                                    else AppStrings.tr(isEnglish, "محلي", "Local"),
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
                                        text = AppStrings.tr(isEnglish, "تم التجاوز ✓", "Bypassed ✓"),
                                        color = PrimaryGreen,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            if (item.isLeftUnexecutedForReview && item.status != BatchCommandStatus.FAILED) {
                                Surface(
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = AppStrings.tr(isEnglish, "بلا تنفيذ للمراجعة", "Deferred for Review"),
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            if (intent?.action == "SALE_INVOICE" || intent?.action == "PURCHASE_INVOICE") {
                                val isCredit = intent.isCash == false
                                Surface(
                                    color = if (isCredit) MaterialTheme.colorScheme.tertiaryContainer else MoneyIncomeGreen.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = if (isCredit) AppStrings.tr(isEnglish, "آجل", "Credit")
                                        else AppStrings.tr(isEnglish, "نقدي", "Cash"),
                                        color = if (isCredit) MaterialTheme.colorScheme.onTertiaryContainer else MoneyIncomeGreen,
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
                                    Text(AppStrings.tr(isEnglish, "تم", "Done"), fontSize = 10.sp, color = MoneyIncomeGreen, fontWeight = FontWeight.Bold)
                                }
                            }
                            BatchCommandStatus.FAILED -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Text(AppStrings.tr(isEnglish, "تعثر", "Failed"), fontSize = 10.sp, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                                }
                            }
                            BatchCommandStatus.SKIPPED -> {
                                Text(AppStrings.tr(isEnglish, "مستبعد", "Skipped"), fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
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
                                Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel"), fontSize = 11.sp)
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
                                Text(AppStrings.tr(isEnglish, "حفظ وإعادة فحص", "Save & Re-check"), fontSize = 11.sp)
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
                                add("${AppStrings.tr(isEnglish, "العملية", "Action")}: $actionLabel")
                                if (intent.amount > 0) {
                                    add("${AppStrings.tr(isEnglish, "المبلغ", "Amount")}: ${decimalFormat.format(intent.amount)} $currencySymbol")
                                }
                                if (!intent.referenceNumber.isNullOrBlank()) {
                                    add("${AppStrings.referenceColumnHeader(isEnglish)}: ${intent.referenceNumber}")
                                }
                                if (intent.productItems.isNotEmpty()) {
                                    val itemsStr = intent.productItems.joinToString(if (isEnglish) ", " else "، ") {
                                        val pricePart = it.unitPrice?.let { p -> "×${decimalFormat.format(p)}" } ?: ""
                                        "${it.productName} (${decimalFormat.format(it.quantity)}$pricePart)"
                                    }
                                    add("${AppStrings.tr(isEnglish, "الأصناف", "Items")}: $itemsStr")
                                } else if (!intent.newName.isNullOrBlank()) {
                                    add("${AppStrings.tr(isEnglish, "الاسم الجديد", "New Name")}: ${intent.newName}")
                                }
                                if (intent.action == "SALE_INVOICE" || intent.action == "PURCHASE_INVOICE") {
                                    val payLabel = if (intent.isCash == false) AppStrings.tr(isEnglish, "آجل", "Credit") else AppStrings.tr(isEnglish, "نقدي", "Cash")
                                    add("${AppStrings.tr(isEnglish, "الدفع", "Payment")}: $payLabel")
                                }
                                if (!intent.partyName.isNullOrBlank()) {
                                    add("${AppStrings.tr(isEnglish, "الطرف", "Party")}: ${intent.partyName}")
                                }
                                if (!intent.partyPhone.isNullOrBlank()) {
                                    add("${AppStrings.tr(isEnglish, "الهاتف", "Phone")}: ${intent.partyPhone}")
                                }
                                if (!intent.productSku.isNullOrBlank()) {
                                    add("${AppStrings.tr(isEnglish, "الكود", "SKU")}: ${intent.productSku}")
                                }
                                if (intent.minAlertQuantity != null) {
                                    add("${AppStrings.tr(isEnglish, "حد التنبيه", "Min Alert")}: ${decimalFormat.format(intent.minAlertQuantity)}")
                                }
                                if (!intent.warehouseName.isNullOrBlank()) {
                                    add("${AppStrings.tr(isEnglish, "المخزن", "Warehouse")}: ${intent.warehouseName}")
                                }
                                if (!intent.warehouseLocation.isNullOrBlank()) {
                                    add("${AppStrings.tr(isEnglish, "الموقع", "Location")}: ${intent.warehouseLocation}")
                                }
                                if (!intent.warehouseManager.isNullOrBlank()) {
                                    add("${AppStrings.tr(isEnglish, "المدير", "Manager")}: ${intent.warehouseManager}")
                                }
                                if (!intent.targetWarehouseName.isNullOrBlank()) {
                                    add("${AppStrings.tr(isEnglish, "إلى مخزن", "To Warehouse")}: ${intent.targetWarehouseName}")
                                }
                                if (!intent.cashBoxName.isNullOrBlank()) {
                                    add("${AppStrings.tr(isEnglish, "الصندوق", "Cash Box")}: ${intent.cashBoxName}")
                                }
                                if (!intent.targetCashBoxName.isNullOrBlank()) {
                                    add("${AppStrings.tr(isEnglish, "إلى صندوق", "To Cash Box")}: ${intent.targetCashBoxName}")
                                }
                                if (!intent.category.isNullOrBlank()) {
                                    add("${AppStrings.tr(isEnglish, "البند/التصنيف", "Category")}: ${intent.category}")
                                }
                                if (intent.monthlyBudget != null) {
                                    add("${AppStrings.tr(isEnglish, "الميزانية", "Budget")}: ${decimalFormat.format(intent.monthlyBudget)} $currencySymbol")
                                }
                                val dateStr = intent.transactionDateLabel ?: AppStrings.tr(isEnglish, "تاريخ الجهاز", "Device Date")
                                add("${AppStrings.tr(isEnglish, "التاريخ", "Date")}: $dateStr")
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
                                        text = AppStrings.tr(isEnglish, "كيف تم تحليل الأمر:", "Parsed breakdown:"),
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

                                    if (!intent.extraNotes.isNullOrBlank()) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("batch_item_extra_notes_${item.id}")
                                        ) {
                                            Text(
                                                text = AppStrings.tr(
                                                    isEnglish,
                                                    "📝 محفوظ في حقل الملاحظات: ${intent.extraNotes}",
                                                    "📝 Saved in Notes field: ${intent.extraNotes}"
                                                ),
                                                fontSize = 9.5.sp,
                                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                            )
                                        }
                                    }

                                    if (intent.defaultedFields.isNotEmpty()) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("batch_item_defaulted_fields_${item.id}")
                                        ) {
                                            Text(
                                                text = AppStrings.tr(
                                                    isEnglish,
                                                    "⚙️ قيم افتراضية: ${intent.defaultedFields.joinToString(" • ")}",
                                                    "⚙️ Schema defaults: ${intent.defaultedFields.joinToString(" • ")}"
                                                ),
                                                fontSize = 9.sp,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                            )
                                        }
                                    }

                                    if (intent.missingRequiredFields.isNotEmpty()) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.errorContainer,
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("batch_item_missing_fields_${item.id}")
                                        ) {
                                            Text(
                                                text = AppStrings.tr(
                                                    isEnglish,
                                                    "⛔ حقول مطلوبة ناقصة: ${intent.missingRequiredFields.joinToString("، ")}",
                                                    "⛔ Missing required fields: ${intent.missingRequiredFields.joinToString(", ")}"
                                                ),
                                                fontSize = 9.5.sp,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Action bar: Bypass (when warning & bypassable), Mandatory-fix Lock, Copy, Edit & Delete (48dp accessible hit targets)
            if (!isEditingInline) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isExecuting && item.status != BatchCommandStatus.SUCCESS && item.hasNonBypassableCriticalWarning) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("mandatory_fix_badge_${item.id}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = AppStrings.tr(isEnglish, "خطأ إلزامي غير قابل للتجاوز", "Mandatory non-bypassable fix"),
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = AppStrings.tr(isEnglish, "يتطلب تعديل إلزامي", "Edit Required"),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    } else if (!isExecuting && item.status != BatchCommandStatus.SUCCESS && item.canBypass && onToggleBypass != null) {
                        TextButton(
                            onClick = onToggleBypass,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("bypass_batch_item_${item.id}"),
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Icon(
                                imageVector = if (item.isBypassed) Icons.Default.CheckCircle else Icons.Default.Verified,
                                contentDescription = if (item.isBypassed) {
                                    AppStrings.tr(isEnglish, "إلغاء التجاوز", "Undo Bypass")
                                } else {
                                    AppStrings.tr(isEnglish, "تجاوز التنبيه وتنفيذ الأمر", "Bypass Warning & Execute")
                                },
                                tint = if (item.isBypassed) PrimaryGreen else MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (item.isBypassed) {
                                    AppStrings.tr(isEnglish, "إلغاء التجاوز", "Undo Bypass")
                                } else {
                                    AppStrings.tr(isEnglish, "تجاوز التنبيه", "Bypass")
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (item.isBypassed) PrimaryGreen else MaterialTheme.colorScheme.tertiary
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
                                contentDescription = AppStrings.tr(isEnglish, "نسخ الأمر كاملاً", "Copy Full Command"),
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
                                    contentDescription = AppStrings.tr(isEnglish, "تعديل السطر", "Edit Line"),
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
                                    contentDescription = AppStrings.tr(isEnglish, "حذف السطر", "Delete Line"),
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
                    if (item.isBypassed && !item.hasNonBypassableCriticalWarning) {
                        Surface(
                            color = PrimaryGreen.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = AppStrings.tr(
                                    isEnglish,
                                    "✓ تم تجاوز التنبيه بناءً على اختيارك — سيُنفذ الأمر عند التشغيل",
                                    "✓ Warning bypassed — command will execute on run"
                                ),
                                color = PrimaryGreen,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                    item.warnings.forEach { warn ->
                        val isEffectivelyBypassed = item.isBypassed && warn.effectivelyBypassable
                        val (bg, fg, icon) = when {
                            isEffectivelyBypassed -> Triple(
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                MaterialTheme.colorScheme.onSurfaceVariant,
                                Icons.Default.Info
                            )
                            warn.severity == ConflictSeverity.CRITICAL -> Triple(
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                                MaterialTheme.colorScheme.onErrorContainer,
                                Icons.Default.Error
                            )
                            warn.severity == ConflictSeverity.WARNING -> Triple(
                                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                                MaterialTheme.colorScheme.onTertiaryContainer,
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
                val bannerBg = if (isDeferredReview) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.errorContainer
                val bannerFg = if (isDeferredReview) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onErrorContainer
                Surface(
                    color = bannerBg,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    Text(
                        text = AppStrings.tr(
                            isEnglish,
                            "${item.executionMessage} — يمكنك التعديل أو الحذف",
                            "${item.executionMessage} — you can edit or delete"
                        ),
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
    val isEnglish = LocalIsEnglish.current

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
                val bannerColor = when {
                    summary.rolledBackOnFailure -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
                    summary.wasCancelled -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
                    !hasIssues -> MoneyIncomeGreen.copy(alpha = 0.12f)
                    else -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
                }
                val bannerTint = when {
                    summary.rolledBackOnFailure -> MaterialTheme.colorScheme.error
                    summary.wasCancelled -> MaterialTheme.colorScheme.tertiary
                    !hasIssues -> MoneyIncomeGreen
                    else -> MaterialTheme.colorScheme.tertiary
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = bannerColor)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = when {
                                summary.rolledBackOnFailure -> Icons.Default.Shield
                                !hasIssues && !summary.wasCancelled -> Icons.Default.CheckCircle
                                else -> Icons.Default.ElectricBolt
                            },
                            contentDescription = null,
                            tint = bannerTint,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = when {
                                summary.rolledBackOnFailure -> AppStrings.tr(
                                    isEnglish,
                                    "تم التراجع الذري الكامل عن الحزمة — لم تُرحّل أي تغييرات جزئية",
                                    "Atomic Rollback Applied — Zero Partial Writes Committed"
                                )
                                summary.wasCancelled -> AppStrings.tr(
                                    isEnglish,
                                    "تم إيقاف تنفيذ الحزمة بناءً على طلبك (${summary.successfulCount} منفذة)",
                                    "Batch Execution Stopped (${summary.successfulCount} succeeded)"
                                )
                                !hasIssues -> AppStrings.tr(
                                    isEnglish,
                                    "اكتمل تنفيذ الحزمة المحاسبية بنجاح!",
                                    "Batch execution completed successfully!"
                                )
                                else -> {
                                    val remCount = activeReviewItems.size.coerceAtLeast(summary.failedCount)
                                    AppStrings.tr(
                                        isEnglish,
                                        "تم تنفيذ ${summary.successfulCount} أمر وبقي $remCount أمر للمراجعة",
                                        "Executed ${summary.successfulCount} commands, $remCount left for review"
                                    )
                                }
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        val durationSuffix = if (summary.durationMs > 0) " • ${summary.durationMs}ms" else ""
                        Text(
                            text = AppStrings.tr(
                                isEnglish,
                                "العمليات الناجحة: ${summary.successfulCount} من ${summary.totalCommands}$durationSuffix",
                                "Succeeded: ${summary.successfulCount} of ${summary.totalCommands}$durationSuffix"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (summary.salesTotal > 0 || summary.purchasesTotal > 0 || summary.warehouseTransfersCount > 0) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (summary.salesTotal > 0) {
                                    Text(
                                        "${AppStrings.tr(isEnglish, "مبيعات", "Sales")}: ${decimalFormat.format(summary.salesTotal)} $currencySymbol",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MoneyIncomeGreen
                                    )
                                }
                                if (summary.purchasesTotal > 0) {
                                    Text(
                                        "${AppStrings.tr(isEnglish, "مشتريات", "Purchases")}: ${decimalFormat.format(summary.purchasesTotal)} $currencySymbol",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                                if (summary.warehouseTransfersCount > 0) {
                                    Text(
                                        "${AppStrings.tr(isEnglish, "تحويلات مخزنية", "Transfers")}: ${summary.warehouseTransfersCount}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = InfoCyan
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (activeReviewItems.isNotEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("post_execution_review_queue")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = AppStrings.tr(
                                    isEnglish,
                                    "⏸️ أوامر بقيت بلا تنفيذ للمراجعة (${activeReviewItems.size}) — عدّل أو تجاوز أو احذف:",
                                    "⏸️ Commands pending review (${activeReviewItems.size}) — edit, bypass, or delete:"
                                ),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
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
                                    Text(AppStrings.tr(isEnglish, "فتح في المعاينة", "Open Preview"), fontSize = 11.5.sp)
                                }
                                Button(
                                    onClick = { (onExecuteReviewedItems ?: onRetryFailed)() },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("retry_failed_report_button"),
                                    shape = RoundedCornerShape(10.dp),
                                    enabled = !isExecuting,
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(AppStrings.tr(isEnglish, "تنفيذ المتبقي (${activeReviewItems.size})", "Run Remaining (${activeReviewItems.size})"), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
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
                            Text(AppStrings.tr(isEnglish, "مراجعة وتعديل المتعثرة", "Review Failed"), fontSize = 12.sp)
                        }
                        Button(
                            onClick = onRetryFailed,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("retry_failed_report_button"),
                            shape = RoundedCornerShape(10.dp),
                            enabled = !isExecuting,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(AppStrings.tr(isEnglish, "إعادة محاولة المتعثر (${summary.failedCount})", "Retry Failed (${summary.failedCount})"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                Text(AppStrings.tr(isEnglish, "نسخ التقرير", "Copy Report"))
            }

            Button(
                onClick = onDone,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(AppStrings.tr(isEnglish, "تم وإغلاق", "Done & Close"), fontWeight = FontWeight.Bold)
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
    val isEnglish = LocalIsEnglish.current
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
                    ) { Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel"), fontSize = 11.sp) }
                    Button(
                        onClick = {
                            onSaveEdit(draft)
                            editing = false
                        },
                        enabled = draft.isNotBlank()
                    ) { Text(AppStrings.tr(isEnglish, "حفظ", "Save"), fontSize = 11.sp) }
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
                    ?: AppStrings.tr(isEnglish, "يحتاج مراجعة", "Needs Review")
                Text(
                    text = reasonText,
                    fontSize = 10.sp,
                    color = if (item.isBypassed && !item.hasNonBypassableCriticalWarning) PrimaryGreen else MaterialTheme.colorScheme.onTertiaryContainer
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
                        Icon(Icons.Default.Edit, contentDescription = AppStrings.tr(isEnglish, "تعديل", "Edit"), modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(AppStrings.tr(isEnglish, "تعديل", "Edit"), fontSize = 11.sp)
                    }
                    if (!item.hasNonBypassableCriticalWarning) {
                        TextButton(
                            onClick = onBypass,
                            enabled = !isExecuting,
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(
                                imageVector = if (item.isBypassed) Icons.Default.CheckCircle else Icons.Default.Verified,
                                contentDescription = AppStrings.tr(isEnglish, "تجاوز", "Bypass"),
                                tint = PrimaryGreen,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = if (item.isBypassed) AppStrings.tr(isEnglish, "متجاوز ✓", "Bypassed ✓")
                                else AppStrings.tr(isEnglish, "تجاوز", "Bypass"),
                                fontSize = 11.sp,
                                color = PrimaryGreen,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    IconButton(
                        onClick = onDelete,
                        enabled = !isExecuting,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = AppStrings.tr(isEnglish, "حذف من الحزمة", "Delete from batch"),
                            tint = MoneyExpenseRed,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

package com.example.ui.screens

import android.app.Activity
import android.app.DatePickerDialog
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import android.content.Intent
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material.icons.filled.Tune
import com.example.ui.theme.MoneyDebtBlue
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.ReferenceNumberUtils
import com.example.data.model.ReportTemplate
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.export.ExcelExportHelper
import com.example.export.PdfExportHelper
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.localization.displayTitle
import com.example.ui.components.EditTransactionDialog
import com.example.ui.components.SaveTemplateDialog
import com.example.ui.components.TransactionCardItem
import com.example.ui.components.TransactionDetailsDialog
import com.example.ui.components.common.ModernSearchFilterBar
import com.example.ui.components.common.ModernSegmentedTabBar
import com.example.ui.components.common.SegmentedTabItem
import com.example.ui.components.reports.CategoryAndTypeSummaryTable
import com.example.ui.components.reports.CompactCustomReportTable
import com.example.ui.components.reports.CompactPartiesTrialBalanceTable
import com.example.ui.components.reports.CompactPartyLedgerTable
import com.example.ui.components.reports.ReportSortOrder
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import com.example.ui.viewmodel.AccountingViewModel
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    viewModel: AccountingViewModel,
    preselectedParty: Party? = null
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val isEnglish = LocalIsEnglish.current

    val transactions by viewModel.transactions.collectAsStateWithLifecycle()
    val cashBoxes by viewModel.cashBoxes.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val reportTemplates by viewModel.reportTemplates.collectAsStateWithLifecycle()
    val defaultCurrency by viewModel.defaultCurrency.collectAsStateWithLifecycle()
    val currencySymbol = defaultCurrency?.symbol?.ifBlank { AppStrings.tr(isEnglish, "ر.ي", "YER") } ?: AppStrings.tr(isEnglish, "ر.ي", "YER")

    var selectedTabIndex by remember { mutableIntStateOf(if (preselectedParty != null) 1 else 0) } // 0: Custom Reports, 1: Statements & Daily

    val currencyFormat = remember { DecimalFormat("#,##0.##") }
    val ymdFormat = remember { SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH) }
    val todayDateString = remember(isEnglish) {
        SimpleDateFormat("EEEE، dd MMMM yyyy", if (isEnglish) Locale.ENGLISH else Locale.forLanguageTag("ar")).format(Date())
    }

    // --- Custom Report Filter States ---
    var reportName by remember(isEnglish) { mutableStateOf(AppStrings.tr(isEnglish, "تقرير مالي مخصص", "Custom Financial Report")) }
    var selectedDatePreset by remember { mutableStateOf("ALL") } // ALL, TODAY, YESTERDAY, THIS_WEEK, THIS_MONTH, LAST_30_DAYS, CUSTOM
    var customStartDate by remember { mutableStateOf<Long?>(null) }
    var customEndDate by remember { mutableStateOf<Long?>(null) }

    // Accounts Scope: ALL, CASH_ALL, CASH_SPECIFIC, CUSTOMERS_ALL, CUSTOMER_SPECIFIC, SUPPLIERS_ALL, SUPPLIER_SPECIFIC
    var selectedAccountScope by remember { mutableStateOf("ALL") }
    var specificCashBoxId by remember { mutableStateOf<Long?>(null) }
    var specificPartyId by remember { mutableStateOf<Long?>(null) }

    // Transaction Types Selection
    var selectedTypes by remember { mutableStateOf(TransactionType.values().toSet()) }
    var activeVoucherPreset by remember { mutableStateOf("ALL_OPERATIONS") }

    // Amount Range, Quick Search, Paper Ref Filter & Density Controls
    var minAmountText by remember { mutableStateOf("") }
    var maxAmountText by remember { mutableStateOf("") }
    var inReportSearchQuery by remember { mutableStateOf("") }
    var withReferenceOnly by remember { mutableStateOf(false) }
    var sortOrder by remember { mutableStateOf(ReportSortOrder.NEWEST) }
    var statementSortOrder by remember { mutableStateOf(ReportSortOrder.OLDEST) }
    var useCompactTableView by remember { mutableStateOf(true) }

    var isFiltersExpanded by remember { mutableStateOf(false) }
    var showSaveTemplateDialog by remember { mutableStateOf(false) }

    // --- Party Statement States for Tab 1 ---
    var selectedStatementPartyId by remember(preselectedParty) { mutableStateOf(preselectedParty?.id) }
    var partyDropdownExpanded by remember { mutableStateOf(false) }

    // --- Trial Balance / All Parties States for Tab 2 ---
    var trialSearchQuery by remember { mutableStateOf("") }
    var trialFilterType by remember { mutableStateOf("ALL") } // ALL, CUSTOMERS, SUPPLIERS, NON_ZERO
    var voucherTxForDetails by remember { mutableStateOf<TransactionRecord?>(null) }
    var txToEdit by remember { mutableStateOf<TransactionRecord?>(null) }

    val partyMap = remember(parties) { parties.associateBy { it.id } }
    val boxMap = remember(cashBoxes) { cashBoxes.associateBy { it.id } }

    // Calculate Date Range Bounds
    val dateRangeBounds = remember(selectedDatePreset, customStartDate, customEndDate) {
        val nowCal = Calendar.getInstance()
        when (selectedDatePreset) {
            "TODAY" -> {
                val start = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                Pair(start, nowCal.timeInMillis)
            }
            "YESTERDAY" -> {
                val yCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
                val start = Calendar.getInstance().apply {
                    timeInMillis = yCal.timeInMillis
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                val end = Calendar.getInstance().apply {
                    timeInMillis = yCal.timeInMillis
                    set(Calendar.HOUR_OF_DAY, 23)
                    set(Calendar.MINUTE, 59)
                    set(Calendar.SECOND, 59)
                    set(Calendar.MILLISECOND, 999)
                }.timeInMillis
                Pair(start, end)
            }
            "THIS_WEEK" -> {
                val start = Calendar.getInstance().apply {
                    set(Calendar.DAY_OF_WEEK, firstDayOfWeek)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                }.timeInMillis
                Pair(start, nowCal.timeInMillis)
            }
            "THIS_MONTH" -> {
                val start = Calendar.getInstance().apply {
                    set(Calendar.DAY_OF_MONTH, 1)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                }.timeInMillis
                Pair(start, nowCal.timeInMillis)
            }
            "LAST_30_DAYS" -> {
                val start = Calendar.getInstance().apply {
                    add(Calendar.DAY_OF_YEAR, -30)
                }.timeInMillis
                Pair(start, nowCal.timeInMillis)
            }
            "CUSTOM" -> {
                Pair(customStartDate, customEndDate)
            }
            else -> Pair(null, null)
        }
    }

    // Filtered Transactions for Custom Report
    val filteredCustomReport = remember(
        transactions,
        dateRangeBounds,
        selectedAccountScope,
        specificCashBoxId,
        specificPartyId,
        selectedTypes,
        minAmountText,
        maxAmountText,
        inReportSearchQuery,
        withReferenceOnly,
        isEnglish
    ) {
        val minAmt = minAmountText.toDoubleOrNull()
        val maxAmt = maxAmountText.toDoubleOrNull()
        val (startTs, endTs) = dateRangeBounds
        val queryTrim = inReportSearchQuery.trim()

        transactions.filter { tx ->
            // Date Filter
            if (startTs != null && tx.timestamp < startTs) return@filter false
            if (endTs != null && tx.timestamp > endTs) return@filter false

            // Type Filter
            if (!selectedTypes.contains(tx.type)) return@filter false

            // Paper Reference Only Filter
            if (withReferenceOnly && tx.referenceNumber.isBlank()) return@filter false

            // Account Scope Filter
            when (selectedAccountScope) {
                "CASH_ALL" -> {
                    if (tx.cashBoxId == null && tx.targetCashBoxId == null) return@filter false
                }
                "CASH_SPECIFIC" -> {
                    if (specificCashBoxId != null && tx.cashBoxId != specificCashBoxId && tx.targetCashBoxId != specificCashBoxId) {
                        return@filter false
                    }
                }
                "CUSTOMERS_ALL" -> {
                    val p = tx.partyId?.let { partyMap[it] }
                    if (p == null || p.type != PartyType.CUSTOMER) return@filter false
                }
                "CUSTOMER_SPECIFIC" -> {
                    if (specificPartyId != null && tx.partyId != specificPartyId) return@filter false
                }
                "SUPPLIERS_ALL" -> {
                    val p = tx.partyId?.let { partyMap[it] }
                    if (p == null || p.type != PartyType.SUPPLIER) return@filter false
                }
                "SUPPLIER_SPECIFIC" -> {
                    if (specificPartyId != null && tx.partyId != specificPartyId) return@filter false
                }
            }

            // Amount Filter
            if (minAmt != null && tx.amount < minAmt) return@filter false
            if (maxAmt != null && tx.amount > maxAmt) return@filter false

            // Instant keyword filter across description, category, party, cashBox, referenceNumber, and ID
            if (queryTrim.isNotEmpty()) {
                val partyName = tx.partyId?.let { partyMap[it]?.name } ?: ""
                val boxName = tx.cashBoxId?.let { boxMap[it]?.name } ?: ""
                val matches = tx.description.contains(queryTrim, ignoreCase = true) ||
                    tx.referenceNumber.contains(queryTrim, ignoreCase = true) ||
                    tx.category.contains(queryTrim, ignoreCase = true) ||
                    tx.type.titleAr.contains(queryTrim, ignoreCase = true) ||
                    tx.type.displayTitle(isEnglish).contains(queryTrim, ignoreCase = true) ||
                    partyName.contains(queryTrim, ignoreCase = true) ||
                    boxName.contains(queryTrim, ignoreCase = true) ||
                    "#${tx.id}".contains(queryTrim)
                if (!matches) return@filter false
            }

            true
        }
    }

    // Summaries for Custom Report
    val customReportSummary = remember(filteredCustomReport) {
        var totalIn = 0.0
        var totalOut = 0.0
        filteredCustomReport.forEach { tx ->
            when (tx.type) {
                TransactionType.CUSTOMER_RECEIPT, TransactionType.INCOME, TransactionType.PRODUCT_SALE -> totalIn += tx.amount
                TransactionType.SUPPLIER_PAYMENT, TransactionType.EXPENSE, TransactionType.PRODUCT_PURCHASE -> totalOut += tx.amount
                else -> {}
            }
        }
        Triple(totalIn, totalOut, totalIn - totalOut)
    }

    // Date Description text
    val dateRangeDescription = remember(selectedDatePreset, customStartDate, customEndDate, isEnglish) {
        when (selectedDatePreset) {
            "TODAY" -> AppStrings.tr(isEnglish, "اليوم", "Today")
            "YESTERDAY" -> AppStrings.tr(isEnglish, "أمس", "Yesterday")
            "THIS_WEEK" -> AppStrings.tr(isEnglish, "هذا الأسبوع", "This Week")
            "THIS_MONTH" -> AppStrings.tr(isEnglish, "هذا الشهر", "This Month")
            "LAST_30_DAYS" -> AppStrings.tr(isEnglish, "آخر 30 يوم", "Last 30 Days")
            "CUSTOM" -> {
                val s = customStartDate?.let { ymdFormat.format(Date(it)) } ?: AppStrings.tr(isEnglish, "البداية", "Start")
                val e = customEndDate?.let { ymdFormat.format(Date(it)) } ?: AppStrings.tr(isEnglish, "النهاية", "End")
                AppStrings.tr(isEnglish, "من $s إلى $e", "From $s to $e")
            }
            else -> AppStrings.tr(isEnglish, "جميع التواريخ", "All Dates")
        }
    }

    // Accounts Description text
    val accountsDescription = remember(selectedAccountScope, specificCashBoxId, specificPartyId, cashBoxes, parties, isEnglish) {
        when (selectedAccountScope) {
            "CASH_ALL" -> AppStrings.tr(isEnglish, "كافة الصناديق والخزائن", "All Cash Boxes")
            "CASH_SPECIFIC" -> AppStrings.tr(isEnglish, "صندوق: ", "Cash Box: ") + (cashBoxes.firstOrNull { it.id == specificCashBoxId }?.name ?: AppStrings.tr(isEnglish, "محدد", "Selected"))
            "CUSTOMERS_ALL" -> AppStrings.tr(isEnglish, "كافة العملاء (المدينون)", "All Customers (Receivables)")
            "CUSTOMER_SPECIFIC" -> AppStrings.tr(isEnglish, "عميل: ", "Customer: ") + (parties.firstOrNull { it.id == specificPartyId }?.name ?: AppStrings.tr(isEnglish, "محدد", "Selected"))
            "SUPPLIERS_ALL" -> AppStrings.tr(isEnglish, "كافة الموردين (الدائنون)", "All Suppliers (Payables)")
            "SUPPLIER_SPECIFIC" -> AppStrings.tr(isEnglish, "مورد: ", "Supplier: ") + (parties.firstOrNull { it.id == specificPartyId }?.name ?: AppStrings.tr(isEnglish, "محدد", "Selected"))
            else -> AppStrings.tr(isEnglish, "كافة الحسابات", "All Accounts")
        }
    }

    val typesDescription = remember(selectedTypes, isEnglish) {
        if (selectedTypes.size == TransactionType.values().size) AppStrings.tr(isEnglish, "كافة أنواع العمليات", "All Transaction Types")
        else selectedTypes.joinToString(if (isEnglish) ", " else "، ") { it.displayTitle(isEnglish) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ModernSegmentedTabBar(
            tabs = listOf(
                SegmentedTabItem(title = AppStrings.tr(isEnglish, "مخصص", "Custom")),
                SegmentedTabItem(title = AppStrings.tr(isEnglish, "كشف حساب", "Statement")),
                SegmentedTabItem(title = AppStrings.tr(isEnglish, "الأطراف", "Parties")),
                SegmentedTabItem(title = AppStrings.tr(isEnglish, "القوائم", "Statements"))
            ),
            selectedIndex = selectedTabIndex,
            onTabSelected = { idx ->
                selectedTabIndex = idx
                if (idx == 3) {
                    viewModel.refreshFinancialStatements()
                }
            }
        )

        if (selectedTabIndex == 0) {
            // === TAB 0: Customizable Reports & Saved Templates ===
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 80.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Quick Voucher Reports Bar (تقارير السندات الجاهزة)
                item {
                    val voucherPresets = remember(isEnglish) {
                        listOf(
                            Triple("all_operations", AppStrings.tr(isEnglish, "الكل", "All")) {
                                activeVoucherPreset = "ALL_OPERATIONS"
                                reportName = AppStrings.tr(isEnglish, "تقرير مالي مخصص", "Custom Financial Report")
                                selectedTypes = TransactionType.values().toSet()
                            },
                            Triple("all_vouchers", AppStrings.tr(isEnglish, "كل السندات", "All Vouchers")) {
                                activeVoucherPreset = "ALL_VOUCHERS"
                                reportName = AppStrings.tr(isEnglish, "تقرير السندات الشامل", "Comprehensive Vouchers Register")
                                selectedTypes = setOf(
                                    TransactionType.CUSTOMER_RECEIPT,
                                    TransactionType.SUPPLIER_PAYMENT,
                                    TransactionType.INCOME,
                                    TransactionType.EXPENSE,
                                    TransactionType.CUSTOMER_NEW_DEBIT,
                                    TransactionType.SUPPLIER_NEW_CREDIT,
                                    TransactionType.TRANSFER,
                                    TransactionType.SETTLEMENT
                                )
                            },
                            Triple("receipts", AppStrings.tr(isEnglish, "سندات القبض", "Receipts")) {
                                activeVoucherPreset = "RECEIPTS"
                                reportName = AppStrings.tr(isEnglish, "تقرير سندات القبض والإيرادات", "Receipt & Income Vouchers Report")
                                selectedTypes = setOf(TransactionType.CUSTOMER_RECEIPT, TransactionType.INCOME)
                            },
                            Triple("payments", AppStrings.tr(isEnglish, "سندات الصرف", "Payments")) {
                                activeVoucherPreset = "PAYMENTS"
                                reportName = AppStrings.tr(isEnglish, "تقرير سندات الصرف والمدفوعات", "Payment & Expense Vouchers Report")
                                selectedTypes = setOf(TransactionType.SUPPLIER_PAYMENT, TransactionType.EXPENSE)
                            },
                            Triple("credit_notes", AppStrings.tr(isEnglish, "سندات الافتتاحي والقيد", "Opening & Credit")) {
                                activeVoucherPreset = "CREDIT_NOTES"
                                reportName = AppStrings.tr(isEnglish, "تقرير سندات الرصيد الافتتاحي والقيد", "Opening Balance & Credit Notes Report")
                                selectedTypes = setOf(TransactionType.CUSTOMER_NEW_DEBIT, TransactionType.SUPPLIER_NEW_CREDIT)
                            },
                            Triple("transfers", AppStrings.tr(isEnglish, "سندات التحويل", "Transfers")) {
                                activeVoucherPreset = "TRANSFERS"
                                reportName = AppStrings.tr(isEnglish, "تقرير سندات التحويل بين الصناديق", "Cash Box Transfer Vouchers Report")
                                selectedTypes = setOf(TransactionType.TRANSFER)
                            },
                            Triple("settlements", AppStrings.tr(isEnglish, "سندات التسوية", "Settlements")) {
                                activeVoucherPreset = "SETTLEMENTS"
                                reportName = AppStrings.tr(isEnglish, "تقرير سندات التسويات", "Account Settlements Report")
                                selectedTypes = setOf(TransactionType.SETTLEMENT)
                            },
                            Triple("invoices", AppStrings.tr(isEnglish, "فواتير البضاعة", "Invoices")) {
                                activeVoucherPreset = "INVOICES"
                                reportName = AppStrings.tr(isEnglish, "تقرير فواتير وسندات البضاعة", "Merchandise Invoices Report")
                                selectedTypes = setOf(TransactionType.PRODUCT_SALE, TransactionType.PRODUCT_PURCHASE)
                            }
                        )
                    }

                    ElevatedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("voucher_reports_card"),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.elevatedCardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                                        contentDescription = AppStrings.tr(isEnglish, "تقارير السندات", "Voucher Reports"),
                                        tint = PrimaryGreen,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = AppStrings.tr(isEnglish, "تقارير السندات السريعة", "Quick Voucher Reports"),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = "${filteredCustomReport.size} ${AppStrings.tr(isEnglish, "سجل", "rows")}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PrimaryGreen
                                )
                            }

                            Text(
                                text = AppStrings.tr(
                                    isEnglish,
                                    "اختر نوع السند لاستعراض جدوله المفصل وتصديره PDF أو Excel أو اضغط على أي صف لطباعة السند.",
                                    "Select a voucher preset to view its detailed register, export PDF/Excel, or tap any row to print its voucher."
                                ),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(voucherPresets, key = { it.first }) { (key, label, onApply) ->
                                    val isSelected = activeVoucherPreset.equals(key, ignoreCase = true)
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = onApply,
                                        label = {
                                            Text(
                                                text = label,
                                                fontSize = 12.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = PrimaryGreen.copy(alpha = 0.16f),
                                            selectedLabelColor = PrimaryGreen
                                        ),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("voucher_preset_$key")
                                    )
                                }
                            }
                        }
                    }
                }

                // Saved Report Templates Carousel
                item {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = AppStrings.tr(isEnglish, "قوالب التقارير المحفوظة 📑", "Saved Report Templates 📑"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            TextButton(
                                onClick = { showSaveTemplateDialog = true },
                                modifier = Modifier.testTag("save_as_template_btn")
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(AppStrings.tr(isEnglish, "حفظ كقالب جديد", "Save Template"), fontSize = 12.sp)
                            }
                        }

                        if (reportTemplates.isNotEmpty()) {
                            LazyRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(reportTemplates, key = { it.id }) { template ->
                                    TemplateChipItem(
                                        template = template,
                                        isEnglish = isEnglish,
                                        onSelect = {
                                            reportName = template.name
                                            selectedDatePreset = template.datePreset
                                            customStartDate = template.customStartDate
                                            customEndDate = template.customEndDate
                                            selectedAccountScope = template.accountScope
                                            specificCashBoxId = template.targetCashBoxId
                                            specificPartyId = template.targetPartyId
                                            if (template.transactionTypes == "ALL" || template.transactionTypes.isBlank()) {
                                                selectedTypes = TransactionType.values().toSet()
                                                activeVoucherPreset = "ALL_OPERATIONS"
                                            } else {
                                                val typeNames = template.transactionTypes.split(",")
                                                selectedTypes = typeNames.mapNotNull { name ->
                                                    try { TransactionType.valueOf(name) } catch (e: Exception) { null }
                                                }.toSet()
                                                activeVoucherPreset = "CUSTOM"
                                            }
                                            Toast.makeText(context, "${AppStrings.tr(isEnglish, "تم تطبيق قالب:", "Template applied:")} ${template.name}", Toast.LENGTH_SHORT).show()
                                        },
                                        onDelete = {
                                            viewModel.deleteReportTemplate(template)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Interactive Customization Panel (Accordion Card)
                item {
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { isFiltersExpanded = !isFiltersExpanded },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Tune, contentDescription = null, tint = PrimaryGreen)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = AppStrings.tr(isEnglish, "تخصيص معايير التقرير", "Customize Report Criteria"),
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        if (!isFiltersExpanded) {
                                            Text(
                                                text = "$dateRangeDescription • $accountsDescription • ${AppStrings.tr(isEnglish, "اضغط للتصفية", "Tap to filter")}",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.outline
                                            )
                                        }
                                    }
                                }
                                Icon(
                                    imageVector = if (isFiltersExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = if (isFiltersExpanded) AppStrings.tr(isEnglish, "طي الفلاتر", "Collapse Filters") else AppStrings.tr(isEnglish, "توسيع الفلاتر", "Expand Filters")
                                )
                            }

                            AnimatedVisibility(visible = isFiltersExpanded) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    // 1. Date Range
                                    Text(AppStrings.tr(isEnglish, "1. الفترة الزمنية:", "1. Date Range:"), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        val presets = listOf(
                                            "ALL" to AppStrings.tr(isEnglish, "الكل", "All"),
                                            "TODAY" to AppStrings.tr(isEnglish, "اليوم", "Today"),
                                            "YESTERDAY" to AppStrings.tr(isEnglish, "أمس", "Yesterday"),
                                            "THIS_WEEK" to AppStrings.tr(isEnglish, "هذا الأسبوع", "This Week"),
                                            "THIS_MONTH" to AppStrings.tr(isEnglish, "هذا الشهر", "This Month"),
                                            "LAST_30_DAYS" to AppStrings.tr(isEnglish, "آخر 30 يوم", "Last 30 Days"),
                                            "CUSTOM" to AppStrings.tr(isEnglish, "تخصيص تاريخ...", "Custom Dates...")
                                        )
                                        items(presets) { (preset, label) ->
                                            FilterChip(
                                                selected = selectedDatePreset == preset,
                                                onClick = { selectedDatePreset = preset },
                                                label = { Text(label, fontSize = 12.sp) }
                                            )
                                        }
                                    }

                                    // Custom Date Range Picker Fields
                                    if (selectedDatePreset == "CUSTOM") {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedTextField(
                                                value = customStartDate?.let { ymdFormat.format(Date(it)) } ?: "",
                                                onValueChange = {},
                                                readOnly = true,
                                                label = { Text(AppStrings.tr(isEnglish, "من تاريخ", "From Date")) },
                                                trailingIcon = {
                                                    IconButton(onClick = {
                                                        showDatePicker(context) { time -> customStartDate = time }
                                                    }) {
                                                        Icon(Icons.Default.CalendarMonth, contentDescription = null)
                                                    }
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                            OutlinedTextField(
                                                value = customEndDate?.let { ymdFormat.format(Date(it)) } ?: "",
                                                onValueChange = {},
                                                readOnly = true,
                                                label = { Text(AppStrings.tr(isEnglish, "إلى تاريخ", "To Date")) },
                                                trailingIcon = {
                                                    IconButton(onClick = {
                                                        showDatePicker(context) { time -> customEndDate = time }
                                                    }) {
                                                        Icon(Icons.Default.CalendarMonth, contentDescription = null)
                                                    }
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }

                                    // 2. Accounts Scope
                                    Text(AppStrings.tr(isEnglish, "2. الحسابات والجهات:", "2. Accounts & Parties:"), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        val scopes = listOf(
                                            "ALL" to AppStrings.tr(isEnglish, "كافة الحسابات", "All Accounts"),
                                            "CASH_ALL" to AppStrings.tr(isEnglish, "الصناديق فقط", "Cash Boxes Only"),
                                            "CUSTOMERS_ALL" to AppStrings.tr(isEnglish, "العملاء فقط (مدينون)", "Customers Only"),
                                            "SUPPLIERS_ALL" to AppStrings.tr(isEnglish, "الموردين فقط (دائنون)", "Suppliers Only")
                                        )
                                        items(scopes) { (scope, label) ->
                                            FilterChip(
                                                selected = selectedAccountScope == scope,
                                                onClick = {
                                                    selectedAccountScope = scope
                                                    specificCashBoxId = null
                                                    specificPartyId = null
                                                },
                                                label = { Text(label, fontSize = 12.sp) }
                                            )
                                        }
                                    }

                                    // 3. Transaction Types Multi-Select
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(AppStrings.tr(isEnglish, "3. أنواع العمليات:", "3. Transaction Types:"), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                        Row {
                                            TextButton(onClick = { selectedTypes = TransactionType.values().toSet() }) {
                                                Text(AppStrings.tr(isEnglish, "الكل", "All"), fontSize = 11.sp)
                                            }
                                            TextButton(onClick = { selectedTypes = emptySet() }) {
                                                Text(AppStrings.tr(isEnglish, "مسح", "Clear"), fontSize = 11.sp)
                                            }
                                        }
                                    }
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(TransactionType.values()) { type ->
                                            val isSelected = selectedTypes.contains(type)
                                            FilterChip(
                                                selected = isSelected,
                                                onClick = {
                                                    selectedTypes = if (isSelected) selectedTypes - type else selectedTypes + type
                                                    activeVoucherPreset = if (selectedTypes.size == TransactionType.values().size) "ALL_OPERATIONS" else "CUSTOM"
                                                },
                                                label = { Text(type.displayTitle(isEnglish), fontSize = 11.sp) }
                                            )
                                        }
                                    }

                                    // 4. Amount Range (Optional)
                                    Text(AppStrings.tr(isEnglish, "4. نطاق المبلغ (اختياري):", "4. Amount Range (Optional):"), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = minAmountText,
                                            onValueChange = { minAmountText = it },
                                            label = { Text(AppStrings.tr(isEnglish, "الحد الأدنى ($currencySymbol)", "Min Amount ($currencySymbol)")) },
                                            modifier = Modifier.weight(1f),
                                            singleLine = true
                                        )
                                        OutlinedTextField(
                                            value = maxAmountText,
                                            onValueChange = { maxAmountText = it },
                                            label = { Text(AppStrings.tr(isEnglish, "الحد الأقصى ($currencySymbol)", "Max Amount ($currencySymbol)")) },
                                            modifier = Modifier.weight(1f),
                                            singleLine = true
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Summary KPIs Card & Export Buttons
                item {
                    val (totalIn, totalOut, netBal) = customReportSummary

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "$reportName 📊",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "$dateRangeDescription • $accountsDescription",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.outline
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(AppStrings.tr(isEnglish, "المقبوضات (+)", "Inflow (+)"), fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                                    Text(
                                        text = "${currencyFormat.format(totalIn)} $currencySymbol",
                                        fontWeight = FontWeight.Bold,
                                        color = MoneyIncomeGreen,
                                        fontSize = 15.sp
                                    )
                                }
                                Column {
                                    Text(AppStrings.tr(isEnglish, "المدفوعات (-)", "Outflow (-)"), fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                                    Text(
                                        text = "${currencyFormat.format(totalOut)} $currencySymbol",
                                        fontWeight = FontWeight.Bold,
                                        color = MoneyExpenseRed,
                                        fontSize = 15.sp
                                    )
                                }
                                Column {
                                    Text(AppStrings.tr(isEnglish, "صافي الحركة", "Net Flow"), fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                                    Text(
                                        text = "${currencyFormat.format(netBal)} $currencySymbol",
                                        fontWeight = FontWeight.Bold,
                                        color = if (netBal >= 0) MoneyIncomeGreen else MoneyExpenseRed,
                                        fontSize = 15.sp
                                    )
                                }
                                Column {
                                    Text(AppStrings.tr(isEnglish, "عدد الحركات", "Entries"), fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                                    Text(
                                        text = "${filteredCustomReport.size}",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            // Action Buttons (Export to Excel & PDF)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        val file = ExcelExportHelper.exportCustomReportToExcel(
                                            context = context,
                                            reportTitle = reportName,
                                            dateRangeText = dateRangeDescription,
                                            accountsText = accountsDescription,
                                            typesText = typesDescription,
                                            transactions = filteredCustomReport,
                                            parties = partyMap,
                                            cashBoxes = boxMap,
                                            totalInflow = totalIn,
                                            totalOutflow = totalOut,
                                            netBalance = netBal,
                                            currencySymbol = currencySymbol,
                                            sortOrder = sortOrder,
                                            isEnglish = isEnglish
                                        )
                                        if (file != null) {
                                            ExcelExportHelper.shareFile(context, file)
                                        } else {
                                            Toast.makeText(context, AppStrings.tr(isEnglish, "فشل إنشاء ملف إكسل", "Failed to create Excel file"), Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("export_custom_excel_btn"),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF107C41))
                                ) {
                                    Icon(Icons.Default.TableChart, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(AppStrings.tr(isEnglish, "تصدير Excel", "Export Excel"))
                                }

                                Button(
                                    onClick = {
                                        if (activity != null) {
                                            PdfExportHelper.printCustomReport(
                                                activity = activity,
                                                reportTitle = reportName,
                                                dateRangeText = dateRangeDescription,
                                                accountsText = accountsDescription,
                                                typesText = typesDescription,
                                                transactions = filteredCustomReport,
                                                parties = partyMap,
                                                cashBoxes = boxMap,
                                                totalInflow = totalIn,
                                                totalOutflow = totalOut,
                                                netBalance = netBal,
                                                currencySymbol = currencySymbol,
                                                sortOrder = sortOrder,
                                                isEnglish = isEnglish
                                            )
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("export_custom_pdf_btn"),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))
                                ) {
                                    Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(AppStrings.tr(isEnglish, "طباعة PDF", "Print PDF"))
                                }
                            }
                        }
                    }
                }

                // Toolbar: Instant Search, Sort Order & Table/Card Mode Switcher
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${AppStrings.tr(isEnglish, "سجل التقرير التفصيلي", "Detailed Report Register")} (${filteredCustomReport.size} ${AppStrings.tr(isEnglish, "صف", "rows")})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(
                                    selected = useCompactTableView,
                                    onClick = { useCompactTableView = true },
                                    leadingIcon = { Icon(Icons.Default.TableRows, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    label = { Text(AppStrings.tr(isEnglish, "جدول مكثف", "Table"), fontSize = 11.sp) }
                                )
                                FilterChip(
                                    selected = !useCompactTableView,
                                    onClick = { useCompactTableView = false },
                                    leadingIcon = { Icon(Icons.Default.GridView, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    label = { Text(AppStrings.tr(isEnglish, "بطاقات", "Cards"), fontSize = 11.sp) }
                                )
                            }
                        }

                        ModernSearchFilterBar(
                            query = inReportSearchQuery,
                            onQueryChange = { inReportSearchQuery = it },
                            placeholder = AppStrings.tr(isEnglish, "بحث سريع في الصفوف (مرجع، بيان، طرف، تصنيف، #)...", "Quick row search (ref #, note, party, #)..."),
                            searchTestTag = "report_rows_search_input"
                        )

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(
                                    selected = withReferenceOnly,
                                    onClick = { withReferenceOnly = !withReferenceOnly },
                                    label = { Text(AppStrings.tr(isEnglish, "فقط برقم مرجع", "With Paper Ref Only"), fontSize = 11.sp) },
                                    modifier = Modifier.testTag("filter_with_ref_only")
                                )
                            }
                            items(ReportSortOrder.values()) { order ->
                                FilterChip(
                                    selected = sortOrder == order,
                                    onClick = { sortOrder = order },
                                    leadingIcon = { Icon(Icons.Default.Sort, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                    label = { Text(order.displayTitle(isEnglish), fontSize = 11.sp) },
                                    modifier = Modifier.testTag("sort_${order.name.lowercase()}")
                                )
                            }
                        }
                    }
                }

                // Results View (High-Density Multi-Column Table or Card List)
                if (filteredCustomReport.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(AppStrings.tr(isEnglish, "لا توجد حركات مطابقة لمعايير هذا التقرير", "No transactions match this report's criteria"), fontWeight = FontWeight.Bold)
                                Text(AppStrings.tr(isEnglish, "قم بتعديل الفترة أو الحسابات أو أنواع العمليات أعلاه", "Adjust the date range, accounts, or transaction types above"), fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                            }
                        }
                    }
                } else if (useCompactTableView) {
                    item {
                        CompactCustomReportTable(
                            transactions = filteredCustomReport,
                            partyMap = partyMap,
                            boxMap = boxMap,
                            sortOrder = sortOrder,
                            currencySymbol = currencySymbol,
                            currencyFormat = currencyFormat,
                            onRowClick = { voucherTxForDetails = it },
                            onEditClick = { txToEdit = it },
                            isEnglish = isEnglish
                        )
                    }
                    item {
                        CategoryAndTypeSummaryTable(
                            transactions = filteredCustomReport,
                            currencySymbol = currencySymbol,
                            currencyFormat = currencyFormat,
                            isEnglish = isEnglish
                        )
                    }
                } else {
                    val sortedCards = when (sortOrder) {
                        ReportSortOrder.NEWEST -> filteredCustomReport.sortedByDescending { it.timestamp }
                        ReportSortOrder.OLDEST -> filteredCustomReport.sortedBy { it.timestamp }
                        ReportSortOrder.HIGHEST_AMOUNT -> filteredCustomReport.sortedByDescending { it.amount }
                        ReportSortOrder.REFERENCE_ASC -> filteredCustomReport.sortedWith(
                            Comparator { a, b ->
                                val refCmp = ReferenceNumberUtils.compareNatural(a.referenceNumber, b.referenceNumber, ascending = true)
                                if (refCmp != 0) refCmp else a.timestamp.compareTo(b.timestamp)
                            }
                        )
                        ReportSortOrder.REFERENCE_DESC -> filteredCustomReport.sortedWith(
                            Comparator { a, b ->
                                val refCmp = ReferenceNumberUtils.compareNatural(a.referenceNumber, b.referenceNumber, ascending = false)
                                if (refCmp != 0) refCmp else b.timestamp.compareTo(a.timestamp)
                            }
                        )
                    }
                    items(sortedCards, key = { it.id }) { tx ->
                        val partyName = tx.partyId?.let { id -> partyMap[id]?.name }
                        val boxName = tx.cashBoxId?.let { id -> boxMap[id]?.name }

                        TransactionCardItem(
                            tx = tx,
                            partyName = partyName,
                            boxName = boxName,
                            timeString = SimpleDateFormat("dd MMM yyyy", if (isEnglish) Locale.ENGLISH else Locale.forLanguageTag("ar")).format(Date(tx.timestamp)),
                            currencyFormat = currencyFormat,
                            defaultCurrencySymbol = currencySymbol,
                            onClick = { voucherTxForDetails = tx },
                            onEdit = { txToEdit = tx },
                            onDelete = { viewModel.deleteTransaction(tx) }
                        )
                    }
                    item {
                        CategoryAndTypeSummaryTable(
                            transactions = filteredCustomReport,
                            currencySymbol = currencySymbol,
                            currencyFormat = currencyFormat,
                            isEnglish = isEnglish
                        )
                    }
                }
            }
        } else if (selectedTabIndex == 1) {
            // === TAB 1: Statements & Daily Report ===
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(top = 16.dp, bottom = 80.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Daily Report Section
                item {
                    val todayStart = remember {
                        Calendar.getInstance().apply {
                            set(Calendar.HOUR_OF_DAY, 0)
                            set(Calendar.MINUTE, 0)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }.timeInMillis
                    }
                    val todayTransactions = transactions.filter { it.timestamp >= todayStart }
                    val todayReceipts = todayTransactions.filter { it.type == TransactionType.CUSTOMER_RECEIPT || it.type == TransactionType.INCOME || it.type == TransactionType.PRODUCT_SALE }.sumOf { it.amount }
                    val todayPayments = todayTransactions.filter { it.type == TransactionType.SUPPLIER_PAYMENT || it.type == TransactionType.EXPENSE || it.type == TransactionType.PRODUCT_PURCHASE }.sumOf { it.amount }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = AppStrings.tr(isEnglish, "تقرير اليوم المالي 📅", "Today's Financial Summary 📅"),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = todayDateString,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(AppStrings.tr(isEnglish, "مقبوضات اليوم (+)", "Today Receipts (+)"), fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                                    Text(
                                        text = "${currencyFormat.format(todayReceipts)} $currencySymbol",
                                        fontWeight = FontWeight.Bold,
                                        color = MoneyIncomeGreen,
                                        fontSize = 15.sp
                                    )
                                }
                                Column {
                                    Text(AppStrings.tr(isEnglish, "مدفوعات اليوم (-)", "Today Payments (-)"), fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                                    Text(
                                        text = "${currencyFormat.format(todayPayments)} $currencySymbol",
                                        fontWeight = FontWeight.Bold,
                                        color = MoneyExpenseRed,
                                        fontSize = 15.sp
                                    )
                                }
                                Column {
                                    Text(AppStrings.tr(isEnglish, "صافي حركة اليوم", "Today Net Flow"), fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                                    val netToday = todayReceipts - todayPayments
                                    Text(
                                        text = "${currencyFormat.format(netToday)} $currencySymbol",
                                        fontWeight = FontWeight.Bold,
                                        color = if (netToday >= 0) MoneyIncomeGreen else MoneyExpenseRed,
                                        fontSize = 15.sp
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "${AppStrings.tr(isEnglish, "عدد العمليات المسجلة اليوم:", "Transactions recorded today:")} ${todayTransactions.size} ${AppStrings.tr(isEnglish, "حركة", "entries")}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }

                // Party Statement Selector Card
                item {
                    val selectedParty = parties.firstOrNull { it.id == selectedStatementPartyId }
                    val partyTransactions = if (selectedStatementPartyId != null) {
                        transactions.filter { it.partyId == selectedStatementPartyId }
                    } else emptyList()

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = AppStrings.tr(isEnglish, "كشف حساب تفصيلي لطرف (عميل / مورد)", "Detailed Account Statement (Customer / Supplier)"),
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            ExposedDropdownMenuBox(
                                expanded = partyDropdownExpanded,
                                onExpandedChange = { partyDropdownExpanded = !partyDropdownExpanded }
                            ) {
                                OutlinedTextField(
                                    value = selectedParty?.name ?: AppStrings.tr(isEnglish, "اختر عميل أو مورد لعرض كشف حسابه...", "Select a customer or supplier..."),
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text(AppStrings.tr(isEnglish, "الطرف المعني", "Account Party")) },
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = partyDropdownExpanded) },
                                    modifier = Modifier
                                        .menuAnchor(MenuAnchorType.PrimaryNotEditable, true)
                                        .fillMaxWidth()
                                )
                                ExposedDropdownMenu(
                                    expanded = partyDropdownExpanded,
                                    onDismissRequest = { partyDropdownExpanded = false }
                                ) {
                                    parties.forEach { party ->
                                        val label = party.type.displayTitle(isEnglish)
                                        val balWord = AppStrings.tr(isEnglish, "رصيد:", "Balance:")
                                        DropdownMenuItem(
                                            text = { Text("${party.name} ($label - $balWord ${currencyFormat.format(party.balance)} $currencySymbol)") },
                                            onClick = {
                                                selectedStatementPartyId = party.id
                                                partyDropdownExpanded = false
                                            }
                                        )
                                    }
                                }
                            }

                            if (selectedParty != null) {
                                Spacer(modifier = Modifier.height(14.dp))
                                val isCustomer = selectedParty.type == PartyType.CUSTOMER

                                // Calculate Debit, Credit, and progressive running balance
                                val sortedPartyTx = partyTransactions.sortedBy { it.timestamp }
                                var totalDebit = 0.0
                                var totalCredit = 0.0

                                val ledgerItems = sortedPartyTx.map { tx ->
                                    var debit = 0.0
                                    var credit = 0.0

                                    if (isCustomer) {
                                        when (tx.type) {
                                            TransactionType.CUSTOMER_NEW_DEBIT, TransactionType.INCOME, TransactionType.PRODUCT_SALE -> debit = tx.amount
                                            TransactionType.CUSTOMER_RECEIPT -> credit = tx.amount
                                            TransactionType.SETTLEMENT -> {
                                                if (tx.amount >= 0) debit = tx.amount else credit = -tx.amount
                                            }
                                            else -> debit = tx.amount
                                        }
                                    } else {
                                        when (tx.type) {
                                            TransactionType.SUPPLIER_NEW_CREDIT, TransactionType.EXPENSE, TransactionType.PRODUCT_PURCHASE -> credit = tx.amount
                                            TransactionType.SUPPLIER_PAYMENT -> debit = tx.amount
                                            TransactionType.SETTLEMENT -> {
                                                if (tx.amount >= 0) credit = tx.amount else debit = -tx.amount
                                            }
                                            else -> credit = tx.amount
                                        }
                                    }

                                    totalDebit += debit
                                    totalCredit += credit

                                    Triple(tx, debit, credit)
                                }

                                val finalBalanceSide = if (isCustomer) {
                                    if (selectedParty.balance >= 0) AppStrings.tr(isEnglish, "دين عليه (لنا عنده)", "Receivable (Owes Us)") else AppStrings.tr(isEnglish, "دين له (علينا له)", "Credit (We Owe)")
                                } else {
                                    if (selectedParty.balance >= 0) AppStrings.tr(isEnglish, "دين له (علينا له)", "Payable (We Owe)") else AppStrings.tr(isEnglish, "دين عليه (لنا عنده)", "Debit (Owes Us)")
                                }

                                // 3 Metric Summary Cards: Debit, Credit, Balance
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        color = MoneyIncomeGreen.copy(alpha = 0.08f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Text(AppStrings.tr(isEnglish, "إجمالي مدين (عليه)", "Total Debit"), fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = "${currencyFormat.format(totalDebit)} $currencySymbol",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = MoneyIncomeGreen
                                            )
                                        }
                                    }

                                    Surface(
                                        color = MoneyExpenseRed.copy(alpha = 0.08f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Text(AppStrings.tr(isEnglish, "إجمالي دائن (له)", "Total Credit"), fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = "${currencyFormat.format(totalCredit)} $currencySymbol",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = MoneyExpenseRed
                                            )
                                        }
                                    }

                                    Surface(
                                        color = PrimaryGreen.copy(alpha = 0.08f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Text(AppStrings.tr(isEnglish, "الرصيد الصافي", "Net Balance"), fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = "${currencyFormat.format(Math.abs(selectedParty.balance))} $currencySymbol",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = PrimaryGreen
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "${AppStrings.tr(isEnglish, "حالة الرصيد النهائي:", "Balance Status:")} $finalBalanceSide • (${partyTransactions.size} ${AppStrings.tr(isEnglish, "حركة مسجلة", "entries")})",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.outline
                                )

                                Spacer(modifier = Modifier.height(12.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            val file = ExcelExportHelper.exportAccountStatementToExcel(
                                                context = context,
                                                party = selectedParty,
                                                transactions = partyTransactions,
                                                cashBoxes = boxMap,
                                                currencySymbol = currencySymbol,
                                                sortOrder = statementSortOrder,
                                                isEnglish = isEnglish
                                            )
                                            if (file != null) {
                                                ExcelExportHelper.shareFile(context, file)
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(AppStrings.tr(isEnglish, "إكسل (مدين/دائن/رصيد)", "Excel (Statement)"), fontSize = 11.sp)
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            if (activity != null) {
                                                PdfExportHelper.printPartyStatement(
                                                    activity = activity,
                                                    party = selectedParty,
                                                    transactions = partyTransactions,
                                                    cashBoxes = boxMap,
                                                    currencySymbol = currencySymbol,
                                                    sortOrder = statementSortOrder,
                                                    isEnglish = isEnglish
                                                )
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(AppStrings.tr(isEnglish, "طباعة PDF", "Print PDF"), fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                // Party Ledger Transactions List (مدين / دائن / الرصيد)
                if (selectedStatementPartyId != null) {
                    val selectedParty = parties.firstOrNull { it.id == selectedStatementPartyId }
                    if (selectedParty != null) {
                        val isCustomer = selectedParty.type == PartyType.CUSTOMER
                        val sortedPartyTx = transactions.filter { it.partyId == selectedParty.id }.sortedWith(compareBy({ it.timestamp }, { it.id }))

                        if (sortedPartyTx.isEmpty()) {
                            item {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(AppStrings.tr(isEnglish, "لا توجد حركات مسجلة لهذا الطرف حتى الآن", "No transactions recorded for this party yet"), fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        } else {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${AppStrings.tr(isEnglish, "جدول حركات الحساب", "Account Ledger Table")} (${sortedPartyTx.size} ${AppStrings.tr(isEnglish, "صف", "rows")}):",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            FilterChip(
                                                selected = useCompactTableView,
                                                onClick = { useCompactTableView = true },
                                                label = { Text(AppStrings.tr(isEnglish, "جدول", "Table"), fontSize = 11.sp) }
                                            )
                                            FilterChip(
                                                selected = !useCompactTableView,
                                                onClick = { useCompactTableView = false },
                                                label = { Text(AppStrings.tr(isEnglish, "بطاقات", "Cards"), fontSize = 11.sp) }
                                            )
                                        }
                                    }
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(ReportSortOrder.values()) { order ->
                                            FilterChip(
                                                selected = statementSortOrder == order,
                                                onClick = { statementSortOrder = order },
                                                leadingIcon = { Icon(Icons.Default.Sort, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                                label = { Text(order.displayTitle(isEnglish), fontSize = 11.sp) }
                                            )
                                        }
                                    }
                                }
                            }

                            if (useCompactTableView) {
                                item {
                                    CompactPartyLedgerTable(
                                        party = selectedParty,
                                        transactions = sortedPartyTx,
                                        boxMap = boxMap,
                                        currencySymbol = currencySymbol,
                                        currencyFormat = currencyFormat,
                                        onRowClick = { voucherTxForDetails = it },
                                        onEditClick = { txToEdit = it },
                                        sortOrder = statementSortOrder,
                                        isEnglish = isEnglish
                                    )
                                }
                            } else {
                                var runningProgBalance = 0.0
                                val computedLedgerCards = sortedPartyTx.mapIndexed { idx, tx ->
                                    var debit = 0.0
                                    var credit = 0.0

                                    if (isCustomer) {
                                        when (tx.type) {
                                            TransactionType.CUSTOMER_NEW_DEBIT, TransactionType.INCOME, TransactionType.PRODUCT_SALE -> {
                                                debit = tx.amount
                                                runningProgBalance += tx.amount
                                            }
                                            TransactionType.CUSTOMER_RECEIPT -> {
                                                credit = tx.amount
                                                runningProgBalance -= tx.amount
                                            }
                                            TransactionType.SETTLEMENT -> {
                                                if (tx.amount >= 0) {
                                                    debit = tx.amount
                                                    runningProgBalance += tx.amount
                                                } else {
                                                    credit = -tx.amount
                                                    runningProgBalance -= -tx.amount
                                                }
                                            }
                                            else -> {
                                                debit = tx.amount
                                                runningProgBalance += tx.amount
                                            }
                                        }
                                    } else {
                                        when (tx.type) {
                                            TransactionType.SUPPLIER_NEW_CREDIT, TransactionType.EXPENSE, TransactionType.PRODUCT_PURCHASE -> {
                                                credit = tx.amount
                                                runningProgBalance += tx.amount
                                            }
                                            TransactionType.SUPPLIER_PAYMENT -> {
                                                debit = tx.amount
                                                runningProgBalance -= tx.amount
                                            }
                                            TransactionType.SETTLEMENT -> {
                                                if (tx.amount >= 0) {
                                                    credit = tx.amount
                                                    runningProgBalance += tx.amount
                                                } else {
                                                    debit = -tx.amount
                                                    runningProgBalance -= -tx.amount
                                                }
                                            }
                                            else -> {
                                                credit = tx.amount
                                                runningProgBalance += tx.amount
                                            }
                                        }
                                    }

                                    val balanceSide = if (isCustomer) {
                                        if (runningProgBalance >= 0) AppStrings.tr(isEnglish, "عليه", "Dr") else AppStrings.tr(isEnglish, "له", "Cr")
                                    } else {
                                        if (runningProgBalance >= 0) AppStrings.tr(isEnglish, "له", "Cr") else AppStrings.tr(isEnglish, "عليه", "Dr")
                                    }

                                    Triple(idx + 1, tx, Triple(debit, credit, runningProgBalance to balanceSide))
                                }

                                val displayCards = when (statementSortOrder) {
                                    ReportSortOrder.NEWEST -> computedLedgerCards.asReversed()
                                    ReportSortOrder.OLDEST -> computedLedgerCards
                                    ReportSortOrder.HIGHEST_AMOUNT -> computedLedgerCards.sortedByDescending { it.second.amount }
                                    ReportSortOrder.REFERENCE_ASC -> computedLedgerCards.sortedWith(
                                        Comparator { a, b ->
                                            val refCmp = ReferenceNumberUtils.compareNatural(a.second.referenceNumber, b.second.referenceNumber, ascending = true)
                                            if (refCmp != 0) refCmp else a.second.timestamp.compareTo(b.second.timestamp)
                                        }
                                    )
                                    ReportSortOrder.REFERENCE_DESC -> computedLedgerCards.sortedWith(
                                        Comparator { a, b ->
                                            val refCmp = ReferenceNumberUtils.compareNatural(a.second.referenceNumber, b.second.referenceNumber, ascending = false)
                                            if (refCmp != 0) refCmp else b.second.timestamp.compareTo(a.second.timestamp)
                                        }
                                    )
                                }

                                items(displayCards, key = { it.second.id }) { (rowIndex, tx, nums) ->
                                    val boxName = tx.cashBoxId?.let { boxMap[it]?.name }
                                    PartyStatementLedgerItem(
                                        tx = tx,
                                        index = rowIndex,
                                        debit = nums.first,
                                        credit = nums.second,
                                        runningBalance = nums.third.first,
                                        balanceSide = nums.third.second,
                                        boxName = boxName,
                                        currencySymbol = currencySymbol,
                                        currencyFormat = currencyFormat,
                                        isEnglish = isEnglish,
                                        onClick = { voucherTxForDetails = tx }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else if (selectedTabIndex == 2) {
            // === TAB 2: Trial Balance / All Parties Balances (ميزان الأرصدة الشامل - مدين / دائن / رصيد) ===
            val txByParty = remember(transactions) { transactions.groupBy { it.partyId } }

            val totalCustomersDebit = remember(parties) {
                parties.filter { it.type == PartyType.CUSTOMER && it.balance > 0 }.sumOf { it.balance }
            }
            val totalSuppliersCredit = remember(parties) {
                parties.filter { it.type == PartyType.SUPPLIER && it.balance > 0 }.sumOf { it.balance }
            }
            val netMarketDebtPosition = remember(totalCustomersDebit, totalSuppliersCredit) {
                totalCustomersDebit - totalSuppliersCredit
            }

            val filteredTrialParties = remember(parties, trialSearchQuery, trialFilterType) {
                parties.filter { party ->
                    when (trialFilterType) {
                        "CUSTOMERS" -> party.type == PartyType.CUSTOMER
                        "SUPPLIERS" -> party.type == PartyType.SUPPLIER
                        "NON_ZERO" -> party.balance != 0.0
                        else -> true
                    }
                }.filter { party ->
                    trialSearchQuery.isBlank() ||
                        party.name.contains(trialSearchQuery, ignoreCase = true) ||
                        party.phone.contains(trialSearchQuery)
                }.sortedWith(compareBy({ it.type }, { -Math.abs(it.balance) }))
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(top = 16.dp, bottom = 80.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header KPIs Summary Card
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = AppStrings.tr(isEnglish, "ميزان أرصدة الأطراف والديون ⚖️", "Parties & Balances Trial Balance ⚖️"),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = "${parties.size} ${AppStrings.tr(isEnglish, "طرف مسجل", "parties")}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    color = MoneyIncomeGreen.copy(alpha = 0.08f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(AppStrings.tr(isEnglish, "ديون العملاء (لنا عندهم)", "Customer Receivables"), fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "${currencyFormat.format(totalCustomersDebit)} $currencySymbol",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = MoneyIncomeGreen
                                        )
                                    }
                                }

                                Surface(
                                    color = MoneyExpenseRed.copy(alpha = 0.08f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(AppStrings.tr(isEnglish, "التزامات الموردين (علينا)", "Supplier Payables"), fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "${currencyFormat.format(totalSuppliersCredit)} $currencySymbol",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = MoneyExpenseRed
                                        )
                                    }
                                }

                                Surface(
                                    color = PrimaryGreen.copy(alpha = 0.08f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(AppStrings.tr(isEnglish, "صافي مركز الديون", "Net Debt Position"), fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "${currencyFormat.format(Math.abs(netMarketDebtPosition))} $currencySymbol",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = if (netMarketDebtPosition >= 0) PrimaryGreen else MoneyExpenseRed
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            // Export buttons for the entire Trial Balance
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        val file = ExcelExportHelper.exportTrialBalanceToExcel(
                                            context = context,
                                            parties = parties,
                                            transactions = transactions,
                                            currencySymbol = currencySymbol,
                                            isEnglish = isEnglish
                                        )
                                        if (file != null) {
                                            ExcelExportHelper.shareFile(context, file)
                                        } else {
                                            Toast.makeText(context, AppStrings.tr(isEnglish, "فشل إنشاء ملف الإكسل", "Failed to create Excel file"), Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen)
                                ) {
                                    Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(AppStrings.tr(isEnglish, "تصدير إكسل (CSV)", "Export Excel (CSV)"), fontSize = 11.sp)
                                }

                                OutlinedButton(
                                    onClick = {
                                        if (activity != null) {
                                            PdfExportHelper.printTrialBalanceReport(
                                                activity = activity,
                                                parties = parties,
                                                transactions = transactions,
                                                currencySymbol = currencySymbol,
                                                isEnglish = isEnglish
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(AppStrings.tr(isEnglish, "طباعة PDF رسمي", "Print Official PDF"), fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }

                // Search & Filter Toolbar
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ModernSearchFilterBar(
                            query = trialSearchQuery,
                            onQueryChange = { trialSearchQuery = it },
                            placeholder = AppStrings.tr(isEnglish, "بحث باسم الطرف أو الهاتف...", "Search by party name or phone...")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                val filters = listOf(
                                    "ALL" to "${AppStrings.tr(isEnglish, "الكل", "All")} (${parties.size})",
                                    "CUSTOMERS" to AppStrings.tr(isEnglish, "العملاء", "Customers"),
                                    "SUPPLIERS" to AppStrings.tr(isEnglish, "الموردين", "Suppliers"),
                                    "NON_ZERO" to AppStrings.tr(isEnglish, "النشطة", "Active")
                                )
                                items(filters) { (type, label) ->
                                    FilterChip(
                                        selected = trialFilterType == type,
                                        onClick = { trialFilterType = type },
                                        label = { Text(label, fontSize = 11.sp) }
                                    )
                                }
                            }
                            IconButton(
                                onClick = { useCompactTableView = !useCompactTableView },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = if (useCompactTableView) Icons.Default.GridView else Icons.Default.TableRows,
                                    contentDescription = AppStrings.tr(isEnglish, "تبديل عرض الجدول", "Toggle Table View"),
                                    tint = PrimaryGreen
                                )
                            }
                        }
                    }
                }

                // List/Table of parties in Trial Balance with Debit, Credit, and Balance
                if (filteredTrialParties.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (trialSearchQuery.isNotBlank()) AppStrings.tr(isEnglish, "لم يتم العثور على أطراف مطابقة للبحث", "No matching parties found") else AppStrings.tr(isEnglish, "لا توجد أطراف مسجلة بعد", "No parties registered yet"),
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                    }
                } else if (useCompactTableView) {
                    item {
                        CompactPartiesTrialBalanceTable(
                            parties = filteredTrialParties,
                            txByParty = txByParty,
                            currencySymbol = currencySymbol,
                            currencyFormat = currencyFormat,
                            onOpenStatement = { party ->
                                selectedStatementPartyId = party.id
                                selectedTabIndex = 1
                            },
                            onWhatsApp = { party -> openPartyWhatsApp(context, party, currencySymbol, isEnglish) },
                            onExportExcel = { party, partyTx ->
                                val file = ExcelExportHelper.exportAccountStatementToExcel(
                                    context = context,
                                    party = party,
                                    transactions = partyTx,
                                    cashBoxes = boxMap,
                                    currencySymbol = currencySymbol,
                                    isEnglish = isEnglish
                                )
                                if (file != null) {
                                    ExcelExportHelper.shareFile(context, file)
                                }
                            },
                            isEnglish = isEnglish
                        )
                    }
                } else {
                    items(filteredTrialParties, key = { it.id }) { party ->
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

                        val statusLabel = when {
                            party.balance > 0 -> if (isCustomer) AppStrings.tr(isEnglish, "دين عليه (لنا عنده)", "Receivable (Owes Us)") else AppStrings.tr(isEnglish, "دين له (علينا له)", "Payable (We Owe)")
                            party.balance < 0 -> if (isCustomer) AppStrings.tr(isEnglish, "دين له (علينا له)", "Credit (We Owe)") else AppStrings.tr(isEnglish, "دين عليه (لنا عنده)", "Advance (Owes Us)")
                            else -> AppStrings.tr(isEnglish, "خالص (0.00)", "Settled (0.00)")
                        }

                        val statusColor = when {
                            party.balance > 0 -> if (isCustomer) MoneyIncomeGreen else MoneyExpenseRed
                            party.balance < 0 -> if (isCustomer) MoneyExpenseRed else MoneyIncomeGreen
                            else -> Color.Gray
                        }

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Surface(
                                            color = if (isCustomer) PrimaryGreen.copy(alpha = 0.12f) else MoneyDebtBlue.copy(alpha = 0.12f),
                                            shape = CircleShape,
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = if (isCustomer) Icons.Default.Person else Icons.Default.Store,
                                                    contentDescription = null,
                                                    tint = if (isCustomer) PrimaryGreen else MoneyDebtBlue,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column {
                                            Text(party.name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                            Text(
                                                text = "${party.type.displayTitle(isEnglish)} ${if (party.phone.isNotBlank()) "• ${party.phone}" else ""}",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.outline
                                            )
                                        }
                                    }

                                    Surface(
                                        color = statusColor.copy(alpha = 0.12f),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = statusLabel,
                                            fontSize = 10.sp,
                                            color = statusColor,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                // Debit, Credit, Balance Row
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(AppStrings.tr(isEnglish, "إجمالي مدين (عليه)", "Total Debit"), fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                        Text(
                                            text = "${currencyFormat.format(partyDebit)} $currencySymbol",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = MoneyIncomeGreen
                                        )
                                    }
                                    Column {
                                        Text(AppStrings.tr(isEnglish, "إجمالي دائن (له)", "Total Credit"), fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                        Text(
                                            text = "${currencyFormat.format(partyCredit)} $currencySymbol",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = MoneyExpenseRed
                                        )
                                    }
                                    Column {
                                        Text(AppStrings.tr(isEnglish, "الرصيد الصافي", "Net Balance"), fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                        Text(
                                            text = "${currencyFormat.format(Math.abs(party.balance))} $currencySymbol",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = statusColor
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                // Quick Actions: View Statement in Tab 1, WhatsApp, Excel
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = {
                                            selectedStatementPartyId = party.id
                                            selectedTabIndex = 1
                                        }
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp), tint = PrimaryGreen)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(AppStrings.tr(isEnglish, "كشف الحساب التفصيلي", "Detailed Statement"), fontSize = 11.sp, color = PrimaryGreen, fontWeight = FontWeight.Bold)
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (party.phone.isNotBlank()) {
                                            IconButton(
                                                onClick = { openPartyWhatsApp(context, party, currencySymbol, isEnglish) },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(Icons.Default.Chat, contentDescription = AppStrings.tr(isEnglish, "واتساب", "WhatsApp"), tint = Color(0xFF25D366), modifier = Modifier.size(16.dp))
                                            }
                                        }

                                        IconButton(
                                            onClick = {
                                                val file = ExcelExportHelper.exportAccountStatementToExcel(
                                                    context = context,
                                                    party = party,
                                                    transactions = partyTx,
                                                    cashBoxes = boxMap,
                                                    currencySymbol = currencySymbol,
                                                    isEnglish = isEnglish
                                                )
                                                if (file != null) {
                                                    ExcelExportHelper.shareFile(context, file)
                                                }
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(Icons.Default.TableChart, contentDescription = AppStrings.tr(isEnglish, "إكسل", "Excel"), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            com.example.ui.components.reports.FinancialStatementsView(
                viewModel = viewModel,
                currencySymbol = currencySymbol
            )
        }
    }

    // Save Template Dialog
    if (showSaveTemplateDialog) {
        val summaryText = "$dateRangeDescription • $accountsDescription • $typesDescription"
        SaveTemplateDialog(
            currentFilterSummary = summaryText,
            onDismiss = { showSaveTemplateDialog = false },
            onConfirm = { name ->
                val template = ReportTemplate(
                    name = name,
                    datePreset = selectedDatePreset,
                    customStartDate = customStartDate,
                    customEndDate = customEndDate,
                    accountScope = selectedAccountScope,
                    targetCashBoxId = specificCashBoxId,
                    targetPartyId = specificPartyId,
                    transactionTypes = if (selectedTypes.size == TransactionType.values().size) "ALL" else selectedTypes.joinToString(",") { it.name },
                    minAmount = minAmountText.toDoubleOrNull(),
                    maxAmount = maxAmountText.toDoubleOrNull()
                )
                viewModel.saveReportTemplate(template)
                showSaveTemplateDialog = false
            }
        )
    }

    voucherTxForDetails?.let { tx ->
        val party = parties.firstOrNull { it.id == tx.partyId }
        val box = cashBoxes.firstOrNull { it.id == tx.cashBoxId }
        TransactionDetailsDialog(
            transaction = tx,
            party = party,
            cashBox = box,
            currencySymbol = currencySymbol,
            onEdit = { txToEdit = tx },
            onDelete = { viewModel.deleteTransaction(tx) },
            onDismiss = { voucherTxForDetails = null }
        )
    }

    txToEdit?.let { editingTx ->
        EditTransactionDialog(
            viewModel = viewModel,
            transaction = editingTx,
            onDismiss = { txToEdit = null }
        )
    }
}

@Composable
fun TemplateChipItem(
    template: ReportTemplate,
    isEnglish: Boolean = false,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    ElevatedCard(
        onClick = onSelect,
        modifier = Modifier.height(44.dp),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Bookmark, contentDescription = null, tint = PrimaryGreen, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(template.name, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(24.dp)
            ) {
                Icon(Icons.Default.Close, contentDescription = AppStrings.tr(isEnglish, "حذف القالب", "Delete Template"), modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.outline)
            }
        }
    }
}

private fun showDatePicker(context: android.content.Context, onDateSelected: (Long) -> Unit) {
    val cal = Calendar.getInstance()
    DatePickerDialog(
        context,
        { _, year, month, dayOfMonth ->
            val selected = Calendar.getInstance().apply {
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month)
                set(Calendar.DAY_OF_MONTH, dayOfMonth)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
            }.timeInMillis
            onDateSelected(selected)
        },
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH),
        cal.get(Calendar.DAY_OF_MONTH)
    ).show()
}

@Composable
fun PartyStatementLedgerItem(
    tx: TransactionRecord,
    index: Int,
    debit: Double,
    credit: Double,
    runningBalance: Double,
    balanceSide: String,
    boxName: String?,
    currencySymbol: String,
    currencyFormat: DecimalFormat,
    isEnglish: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val cardModifier = if (onClick != null) {
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
    } else {
        Modifier.fillMaxWidth()
    }

    Card(
        modifier = cardModifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = PrimaryGreen.copy(alpha = 0.12f),
                        shape = CircleShape,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(text = "$index", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PrimaryGreen)
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = SimpleDateFormat("dd MMM yyyy, hh:mm a", if (isEnglish) Locale.ENGLISH else Locale.forLanguageTag("ar")).format(Date(tx.timestamp)),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (tx.referenceNumber.isNotBlank()) {
                        Surface(
                            color = MoneyDebtBlue.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = AppStrings.tr(isEnglish, "المرجع: ${tx.referenceNumber}", "Ref: ${tx.referenceNumber}"),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MoneyDebtBlue,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = tx.type.displayTitle(isEnglish),
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = tx.description.ifBlank { tx.type.displayTitle(isEnglish) },
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (!boxName.isNullOrBlank() && boxName != "-") {
                Text(
                    text = "${AppStrings.tr(isEnglish, "الصندوق:", "Cash Box:")} $boxName",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.outline
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Debit, Credit, Running Balance Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Debit (عليه)
                Column(horizontalAlignment = Alignment.Start) {
                    Text(AppStrings.tr(isEnglish, "مدين (عليه)", "Debit"), fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                    Text(
                        text = if (debit > 0) "+${currencyFormat.format(debit)} $currencySymbol" else "-",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (debit > 0) MoneyIncomeGreen else Color.Gray
                    )
                }

                // Credit (له)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(AppStrings.tr(isEnglish, "دائن (له)", "Credit"), fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                    Text(
                        text = if (credit > 0) "-${currencyFormat.format(credit)} $currencySymbol" else "-",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (credit > 0) MoneyExpenseRed else Color.Gray
                    )
                }

                // Balance (الرصيد بعد الحركة)
                Column(horizontalAlignment = Alignment.End) {
                    Text(AppStrings.tr(isEnglish, "الرصيد بعد الحركة", "Running Balance"), fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                    Text(
                        text = "${currencyFormat.format(Math.abs(runningBalance))} $currencySymbol ($balanceSide)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

private fun openPartyWhatsApp(
    context: android.content.Context,
    party: Party,
    currencySymbol: String,
    isEnglish: Boolean = false
) {
    val amountFormatted = DecimalFormat("#,##0.##").format(Math.abs(party.balance))
    val isCustomer = party.type == PartyType.CUSTOMER
    val message = if (isEnglish) {
        if (isCustomer) {
            "Hello ${party.name},\nYour recorded account balance is $amountFormatted $currencySymbol (${if (party.balance >= 0) "Receivable / Due to us" else "Credit balance"}).\nThank you for your business."
        } else {
            "Hello ${party.name},\nRegarding our supplier account, our recorded balance is $amountFormatted $currencySymbol (${if (party.balance >= 0) "Payable / Due to you" else "Advance balance"}).\nThank you for your partnership."
        }
    } else {
        if (isCustomer) {
            "السلام عليكم ورحمة الله أخي الكريم ${party.name}،\nنود إحاطتكم بأن رصيد الحساب المسجل لدينا هو $amountFormatted $currencySymbol (${if (party.balance >= 0) "مستحق عليكم" else "لكم علينا"}).\nشاكرين ومقدرين حسن تعاونكم الدائم معنا."
        } else {
            "السلام عليكم ورحمة الله أخي الكريم ${party.name}،\nبخصوص حسابنا لديكم، مسجل لدينا رصيد قدره $amountFormatted $currencySymbol (${if (party.balance >= 0) "مستحق لكم علينا" else "لنا لديكم"}).\nشاكرين ومقدرين حسن تعاونكم الدائم معنا."
        }
    }

    try {
        val cleanPhone = party.phone.replace(Regex("[^0-9+]"), "")
        val uri = Uri.parse("https://api.whatsapp.com/send?phone=$cleanPhone&text=${Uri.encode(message)}")
        val intent = Intent(Intent.ACTION_VIEW, uri)
        context.startActivity(intent)
    } catch (e: Exception) {
        Toast.makeText(context, AppStrings.tr(isEnglish, "تعذر فتح تطبيق واتساب", "Could not open WhatsApp"), Toast.LENGTH_SHORT).show()
    }
}

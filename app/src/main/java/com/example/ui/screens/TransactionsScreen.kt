package com.example.ui.screens

import android.app.Activity
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.TransactionType
import com.example.export.ExcelExportHelper
import com.example.export.PdfExportHelper
import com.example.search.IntelligentSearchEngine
import com.example.ui.components.AddTransactionDialog
import com.example.ui.components.TransactionCardItem
import com.example.ui.components.TransactionDetailsDialog
import com.example.ui.components.common.ModernSearchFilterBar
import com.example.ui.components.common.ModernSegmentedTabBar
import com.example.ui.components.common.SegmentedTabItem
import com.example.ui.components.transactions.JournalEntriesView
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.viewmodel.AccountingViewModel
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionsScreen(viewModel: AccountingViewModel) {
    val context = LocalContext.current
    val activity = context as? Activity

    val transactions by viewModel.transactions.collectAsStateWithLifecycle()
    val cashBoxes by viewModel.cashBoxes.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val currencies by viewModel.currencies.collectAsStateWithLifecycle()
    val expenseCategories by viewModel.expenseCategories.collectAsStateWithLifecycle()
    val defaultCurrency by viewModel.defaultCurrency.collectAsStateWithLifecycle()
    val currencySymbol = defaultCurrency?.symbol?.ifBlank { "ر.س" } ?: "ر.س"
    val journalEntriesWithLines by viewModel.journalEntriesWithLines.collectAsStateWithLifecycle()

    var activeTab by remember { mutableIntStateOf(0) } // 0: الحركات, 1: دفتر اليومية المزدوج
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategoryFilter by remember { mutableStateOf("الكل") }
    var isQuickFiltersExpanded by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showVoiceDialog by remember { mutableStateOf(false) }
    var selectedTxForDetails by remember { mutableStateOf<com.example.data.model.TransactionRecord?>(null) }
    var txToEdit by remember { mutableStateOf<com.example.data.model.TransactionRecord?>(null) }

    var filterDatePreset by remember { mutableStateOf("ALL") }
    var filterMinAmount by remember { mutableStateOf<Double?>(null) }
    var filterMaxAmount by remember { mutableStateOf<Double?>(null) }

    val currencyFormat = remember { DecimalFormat("#,##0.##") }
    val timeFormat = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }

    val activeFilterCount = (if (selectedCategoryFilter != "الكل") 1 else 0) +
        (if (filterMinAmount != null || filterMaxAmount != null || filterDatePreset != "ALL") 1 else 0)

    val searchSummary = remember(transactions, parties, cashBoxes, searchQuery, selectedCategoryFilter, filterDatePreset, filterMinAmount, filterMaxAmount) {
        val initialSummary = IntelligentSearchEngine.executeSearch(
            query = searchQuery,
            transactions = transactions,
            parties = parties,
            cashBoxes = cashBoxes
        )

        var list = initialSummary.transactions

        if (selectedCategoryFilter != "الكل") {
            list = list.filter { tx ->
                when (selectedCategoryFilter) {
                    "مبيعات" -> tx.type == TransactionType.PRODUCT_SALE
                    "مشتريات" -> tx.type == TransactionType.PRODUCT_PURCHASE
                    "مقبوضات" -> tx.type == TransactionType.CUSTOMER_RECEIPT || tx.type == TransactionType.INCOME || tx.type == TransactionType.PRODUCT_SALE
                    "مدفوعات" -> tx.type == TransactionType.SUPPLIER_PAYMENT || tx.type == TransactionType.EXPENSE || tx.type == TransactionType.PRODUCT_PURCHASE
                    "ديون" -> tx.type == TransactionType.CUSTOMER_NEW_DEBIT || tx.type == TransactionType.SUPPLIER_NEW_CREDIT
                    "مصروفات" -> tx.type == TransactionType.EXPENSE
                    "تحويلات" -> tx.type == TransactionType.TRANSFER
                    else -> true
                }
            }
        }

        if (filterMinAmount != null) {
            list = list.filter { it.amount >= filterMinAmount!! }
        }
        if (filterMaxAmount != null) {
            list = list.filter { it.amount <= filterMaxAmount!! }
        }

        var total = 0.0
        var inflow = 0.0
        var outflow = 0.0
        list.forEach { tx ->
            total += tx.amount
            when (tx.type) {
                TransactionType.CUSTOMER_RECEIPT, TransactionType.INCOME, TransactionType.PRODUCT_SALE -> inflow += tx.amount
                TransactionType.SUPPLIER_PAYMENT, TransactionType.EXPENSE, TransactionType.PRODUCT_PURCHASE -> outflow += tx.amount
                else -> {}
            }
        }

        searchSummaryCopy(
            list,
            total,
            inflow,
            outflow,
            initialSummary.matchedCriteriaDescription
        )
    }

    val partyMap = remember(parties) { parties.associateBy { it.id } }
    val boxMap = remember(cashBoxes) { cashBoxes.associateBy { it.id } }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                modifier = Modifier.testTag("add_transaction_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "عملية جديدة")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            ModernSegmentedTabBar(
                tabs = listOf(
                    SegmentedTabItem(
                        title = "الحركات والعمليات",
                        icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        badgeCount = transactions.size
                    ),
                    SegmentedTabItem(
                        title = "دفتر اليومية المزدوج",
                        icon = Icons.Default.MenuBook
                    )
                ),
                selectedIndex = activeTab,
                onTabSelected = { idx ->
                    activeTab = idx
                    if (idx == 1) {
                        viewModel.refreshFinancialStatements()
                    }
                }
            )

            if (activeTab == 1) {
                JournalEntriesView(
                    entriesWithLines = journalEntriesWithLines,
                    currencySymbol = currencySymbol
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ModernSearchFilterBar(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        placeholder = "بحث ذكي (كلمة، تاريخ، مبلغ > 500، شخص)...",
                        searchTestTag = "intelligent_search_input",
                        onVoiceClick = { showVoiceDialog = true },
                        showFilterButton = true,
                        activeFilterCount = activeFilterCount,
                        isFilterExpanded = isQuickFiltersExpanded,
                        onFilterClick = { isQuickFiltersExpanded = !isQuickFiltersExpanded }
                    )

                    AnimatedVisibility(visible = isQuickFiltersExpanded) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "استعلامات ذكية سريعة",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    val smartQueries = listOf(
                                        "> 500 $currencySymbol",
                                        "اليوم",
                                        "أمس",
                                        "هذا الأسبوع",
                                        "هذا الشهر",
                                        "بنزين",
                                        "مقبوضات",
                                        "مصروف"
                                    )
                                    items(smartQueries) { queryExample ->
                                        AssistChip(
                                            onClick = { searchQuery = queryExample },
                                            label = { Text(queryExample, fontSize = 11.sp) }
                                        )
                                    }
                                }

                                Text(
                                    text = "نوع الحركة",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    val filters = listOf("الكل", "مبيعات", "مشتريات", "مقبوضات", "مدفوعات", "ديون", "مصروفات", "تحويلات")
                                    items(filters) { filter ->
                                        FilterChip(
                                            selected = selectedCategoryFilter == filter,
                                            onClick = { selectedCategoryFilter = filter },
                                            label = { Text(filter, fontSize = 11.sp) }
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(
                                        onClick = { showFilterSheet = true },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Icon(Icons.Default.FilterList, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = if (filterMinAmount != null || filterMaxAmount != null) "نطاق المبلغ (مفعّل)" else "تصفية متقدمة بالمبلغ",
                                            fontSize = 11.5.sp
                                        )
                                    }

                                    if (activeFilterCount > 0 || searchQuery.isNotBlank()) {
                                        TextButton(
                                            onClick = {
                                                searchQuery = ""
                                                selectedCategoryFilter = "الكل"
                                                filterMinAmount = null
                                                filterMaxAmount = null
                                                filterDatePreset = "ALL"
                                            }
                                        ) {
                                            Icon(Icons.Default.Clear, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("مسح الكل", fontSize = 11.5.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Active Search Criteria Badge
                    if (searchQuery.isNotBlank() && searchSummary.matchedCriteriaDescription.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = "🔍 تحليل البحث: ${searchSummary.matchedCriteriaDescription}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    // Slim Single-Line Results Metrics & Export Bar
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "${searchSummary.count} حركة",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp
                                )
                                if (searchSummary.totalInflow > 0) {
                                    Text(
                                        text = "+${currencyFormat.format(searchSummary.totalInflow)}",
                                        color = MoneyIncomeGreen,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                if (searchSummary.totalOutflow > 0) {
                                    Text(
                                        text = "-${currencyFormat.format(searchSummary.totalOutflow)}",
                                        color = MoneyExpenseRed,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(
                                    onClick = {
                                        val file = ExcelExportHelper.exportCustomReportToExcel(
                                            context = context,
                                            reportTitle = if (searchQuery.isNotBlank()) "بحث_$searchQuery" else "العمليات_المالية",
                                            dateRangeText = "حسب البحث والفلترة",
                                            accountsText = "كافة الحسابات المطابقة",
                                            typesText = selectedCategoryFilter,
                                            transactions = searchSummary.transactions,
                                            parties = partyMap,
                                            cashBoxes = boxMap,
                                            totalInflow = searchSummary.totalInflow,
                                            totalOutflow = searchSummary.totalOutflow,
                                            netBalance = searchSummary.netBalance
                                        )
                                        if (file != null) {
                                            ExcelExportHelper.shareFile(context, file)
                                        } else {
                                            Toast.makeText(context, "فشل إنشاء ملف إكسل", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.TableChart, contentDescription = "تصدير نتائج البحث إكسل", tint = Color(0xFF107C41), modifier = Modifier.size(19.dp))
                                }

                                IconButton(
                                    onClick = {
                                        if (activity != null) {
                                            PdfExportHelper.printCustomReport(
                                                activity = activity,
                                                reportTitle = if (searchQuery.isNotBlank()) "نتائج البحث: $searchQuery" else "كشف العمليات المالية",
                                                dateRangeText = "حسب معايير البحث",
                                                accountsText = "الحسابات المطابقة",
                                                typesText = selectedCategoryFilter,
                                                transactions = searchSummary.transactions,
                                                parties = partyMap,
                                                cashBoxes = boxMap,
                                                totalInflow = searchSummary.totalInflow,
                                                totalOutflow = searchSummary.totalOutflow,
                                                netBalance = searchSummary.netBalance
                                            )
                                        }
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.PictureAsPdf, contentDescription = "طباعة نتائج البحث PDF", tint = Color(0xFFD32F2F), modifier = Modifier.size(19.dp))
                                }
                            }
                        }
                    }

                    // Transactions List taking full remaining viewport height
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(top = 2.dp, bottom = 84.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (searchSummary.transactions.isEmpty()) {
                            item {
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 24.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text("لا توجد حركات مالية مطابقة للبحث", fontWeight = FontWeight.Bold)
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            "جرّب البحث بكلمة أخرى، أو مسح الفلاتر، أو التحدث بالصوت",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.outline
                                        )
                                        if (searchQuery.isNotEmpty() || activeFilterCount > 0) {
                                            Spacer(modifier = Modifier.height(12.dp))
                                            OutlinedButton(
                                                onClick = {
                                                    searchQuery = ""
                                                    selectedCategoryFilter = "الكل"
                                                    filterMinAmount = null
                                                    filterMaxAmount = null
                                                }
                                            ) {
                                                Text("إعادة ضبط معايير البحث")
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            items(searchSummary.transactions, key = { it.id }) { tx ->
                                val partyName = tx.partyId?.let { id -> parties.firstOrNull { it.id == id }?.name }
                                val boxName = tx.cashBoxId?.let { id -> cashBoxes.firstOrNull { it.id == id }?.name }

                                TransactionCardItem(
                                    tx = tx,
                                    partyName = partyName,
                                    boxName = boxName,
                                    timeString = timeFormat.format(Date(tx.timestamp)),
                                    currencyFormat = currencyFormat,
                                    defaultCurrencySymbol = currencySymbol,
                                    onClick = { selectedTxForDetails = tx },
                                    onEdit = { txToEdit = tx },
                                    onDelete = { viewModel.deleteTransaction(tx) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        com.example.ui.components.transactions.TransactionFilterSheet(
            currencySymbol = currencySymbol,
            minAmount = filterMinAmount,
            maxAmount = filterMaxAmount,
            onMinAmountChanged = { filterMinAmount = it },
            onMaxAmountChanged = { filterMaxAmount = it },
            onReset = {
                filterMinAmount = null
                filterMaxAmount = null
            },
            onDismiss = { showFilterSheet = false }
        )
    }

    if (showAddDialog) {
        AddTransactionDialog(
            cashBoxes = cashBoxes,
            parties = parties,
            categories = expenseCategories,
            currencies = currencies,
            defaultCurrencySymbol = currencySymbol,
            onDismiss = { showAddDialog = false },
            onConfirm = { type, amount, cashBoxId, partyId, description, targetCashBoxId, cat, curr ->
                viewModel.recordDirectTransaction(
                    type = type,
                    amount = amount,
                    cashBoxId = cashBoxId,
                    partyId = partyId,
                    description = description,
                    targetCashBoxId = targetCashBoxId,
                    category = cat,
                    currency = curr
                )
                showAddDialog = false
            }
        )
    }

    if (showVoiceDialog) {
        com.example.ui.components.VoiceTransactionDialog(
            viewModel = viewModel,
            onDismiss = { showVoiceDialog = false },
            onSuccess = { _ -> showVoiceDialog = false }
        )
    }

    selectedTxForDetails?.let { tx ->
        val party = parties.firstOrNull { it.id == tx.partyId }
        val box = cashBoxes.firstOrNull { it.id == tx.cashBoxId }
        TransactionDetailsDialog(
            transaction = tx,
            party = party,
            cashBox = box,
            currencySymbol = currencySymbol,
            onEdit = { txToEdit = tx },
            onDelete = { viewModel.deleteTransaction(tx) },
            onDismiss = { selectedTxForDetails = null }
        )
    }

    txToEdit?.let { editingTx ->
        com.example.ui.components.EditTransactionDialog(
            viewModel = viewModel,
            transaction = editingTx,
            onDismiss = { txToEdit = null }
        )
    }
}

private fun searchSummaryCopy(
    list: List<com.example.data.model.TransactionRecord>,
    total: Double,
    inflow: Double,
    outflow: Double,
    desc: String
): com.example.search.SearchSummary {
    return com.example.search.SearchSummary(
        transactions = list,
        count = list.size,
        totalAmount = total,
        totalInflow = inflow,
        totalOutflow = outflow,
        netBalance = inflow - outflow,
        matchedCriteriaDescription = desc
    )
}

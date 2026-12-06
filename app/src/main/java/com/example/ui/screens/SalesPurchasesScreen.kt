package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Warehouse
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.InvoiceType
import com.example.data.model.InvoiceWithLines
import com.example.data.model.PaymentStatus
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.localization.displayTitle
import com.example.ui.components.commerce.CreateInvoiceDialog
import com.example.ui.components.commerce.InvoiceDetailsDialog
import com.example.ui.components.common.ModernSearchFilterBar
import com.example.ui.components.common.ModernSegmentedTabBar
import com.example.ui.components.common.SegmentedTabItem
import com.example.ui.theme.InfoCyan
import com.example.ui.theme.MoneyDebtBlue
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.MoneyGold
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import com.example.ui.viewmodel.AccountingViewModel
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SalesPurchasesScreen(
    viewModel: AccountingViewModel,
    initialTab: Int = 0,
    modifier: Modifier = Modifier
) {
    val isEnglish = LocalIsEnglish.current
    val salesInvoices by viewModel.salesInvoices.collectAsStateWithLifecycle()
    val purchaseInvoices by viewModel.purchaseInvoices.collectAsStateWithLifecycle()
    val totalSalesRevenue by viewModel.totalSalesRevenue.collectAsStateWithLifecycle()
    val totalPurchasesAmount by viewModel.totalPurchasesAmount.collectAsStateWithLifecycle()
    val totalSalesGrossProfit by viewModel.totalSalesGrossProfit.collectAsStateWithLifecycle()

    val products by viewModel.products.collectAsStateWithLifecycle()
    val warehouses by viewModel.warehouses.collectAsStateWithLifecycle()
    val warehouseStocks by viewModel.warehouseStocks.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val cashBoxes by viewModel.cashBoxes.collectAsStateWithLifecycle()
    val defaultCurrency by viewModel.defaultCurrency.collectAsStateWithLifecycle()
    val currencySymbol = defaultCurrency?.symbol?.ifBlank { AppStrings.tr(isEnglish, "ر.ي", "YER") } ?: AppStrings.tr(isEnglish, "ر.ي", "YER")

    var selectedTab by remember { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    LaunchedEffect(initialTab) {
        selectedTab = initialTab.coerceIn(0, 1)
    }

    var searchQuery by remember { mutableStateOf("") }
    var paymentFilter by remember { mutableStateOf<PaymentStatus?>(null) }
    var isFilterExpanded by remember { mutableStateOf(false) }
    var createDialogType by remember { mutableStateOf<InvoiceType?>(null) }
    var selectedInvoiceForDetails by remember { mutableStateOf<InvoiceWithLines?>(null) }
    var invoiceToEdit by remember { mutableStateOf<InvoiceWithLines?>(null) }

    val decimalFormat = remember { DecimalFormat("#,##0.##") }
    val dateFormat = remember(isEnglish) {
        SimpleDateFormat("dd MMM yyyy • hh:mm a", if (isEnglish) Locale.ENGLISH else Locale.forLanguageTag("ar"))
    }

    val activeInvoices = if (selectedTab == 0) salesInvoices else purchaseInvoices
    val filteredInvoices = remember(activeInvoices, searchQuery, paymentFilter) {
        activeInvoices.filter { item ->
            val inv = item.invoice
            val matchesPayment = paymentFilter == null || inv.paymentStatus == paymentFilter
            val matchesSearch = searchQuery.isBlank() ||
                inv.invoiceNumber.contains(searchQuery, ignoreCase = true) ||
                inv.referenceNumber.contains(searchQuery, ignoreCase = true) ||
                (inv.partyName?.contains(searchQuery, ignoreCase = true) == true) ||
                inv.warehouseName.contains(searchQuery, ignoreCase = true) ||
                item.lines.any { it.productName.contains(searchQuery, ignoreCase = true) }
            matchesPayment && matchesSearch
        }
    }

    val pendingCreditAmount = remember(activeInvoices) {
        activeInvoices.sumOf { it.invoice.remainingAmount }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    createDialogType = if (selectedTab == 0) InvoiceType.SALE else InvoiceType.PURCHASE
                },
                containerColor = if (selectedTab == 0) MoneyIncomeGreen else InfoCyan,
                contentColor = Color.White,
                modifier = Modifier.testTag("create_invoice_fab")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Add, contentDescription = AppStrings.tr(isEnglish, "فاتورة جديدة", "New Invoice"))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (selectedTab == 0) AppStrings.tr(isEnglish, "فاتورة بيع", "Sales Invoice") else AppStrings.tr(isEnglish, "فاتورة شراء", "Purchase Invoice"),
                        fontWeight = FontWeight.Bold
                    )
                }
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
                        title = AppStrings.tr(isEnglish, "فواتير المبيعات", "Sales Invoices"),
                        icon = Icons.Default.Receipt,
                        badgeCount = salesInvoices.size,
                        testTag = "sales_tab_btn"
                    ),
                    SegmentedTabItem(
                        title = AppStrings.tr(isEnglish, "فواتير المشتريات", "Purchase Invoices"),
                        icon = Icons.Default.LocalShipping,
                        badgeCount = purchaseInvoices.size,
                        testTag = "purchases_tab_btn"
                    )
                ),
                selectedIndex = selectedTab,
                onTabSelected = { selectedTab = it }
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModernSearchFilterBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = AppStrings.tr(isEnglish, "ابحث برقم الفاتورة، رقم المرجع، العميل/المورد، الصنف...", "Search invoice #, paper ref #, customer/supplier, item..."),
                    searchTestTag = "invoices_search_input",
                    showFilterButton = true,
                    activeFilterCount = if (paymentFilter != null) 1 else 0,
                    isFilterExpanded = isFilterExpanded,
                    onFilterClick = { isFilterExpanded = !isFilterExpanded }
                )

                AnimatedVisibility(visible = isFilterExpanded || paymentFilter != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            item {
                                FilterChip(
                                    selected = paymentFilter == null,
                                    onClick = { paymentFilter = null },
                                    label = { Text("${AppStrings.tr(isEnglish, "الكل", "All")} (${activeInvoices.size})", fontSize = 11.sp) }
                                )
                            }
                            PaymentStatus.entries.forEach { status ->
                                item {
                                    FilterChip(
                                        selected = paymentFilter == status,
                                        onClick = { paymentFilter = if (paymentFilter == status) null else status },
                                        label = { Text(status.displayTitle(isEnglish), fontSize = 11.sp) }
                                    )
                                }
                            }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 84.dp)
                ) {
                    // Scrollable KPI Summary Header (frees space while browsing invoices)
                    item(key = "commerce_kpi_summary") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CommerceKpiTile(
                                title = AppStrings.tr(isEnglish, "إجمالي المبيعات", "Total Sales"),
                                value = "${decimalFormat.format(totalSalesRevenue)} $currencySymbol",
                                sub = "${AppStrings.tr(isEnglish, "الربح:", "Profit:")} ${decimalFormat.format(totalSalesGrossProfit)} $currencySymbol",
                                color = MoneyIncomeGreen,
                                modifier = Modifier.weight(1f)
                            )
                            CommerceKpiTile(
                                title = AppStrings.tr(isEnglish, "إجمالي المشتريات", "Total Purchases"),
                                value = "${decimalFormat.format(totalPurchasesAmount)} $currencySymbol",
                                sub = "${AppStrings.tr(isEnglish, "متبقي آجل:", "Credit Due:")} ${decimalFormat.format(pendingCreditAmount)} $currencySymbol",
                                color = InfoCyan,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (filteredInvoices.isEmpty()) {
                        item(key = "empty_invoices_state") {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 24.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = if (selectedTab == 0) Icons.Default.Receipt else Icons.Default.LocalShipping,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.outline,
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = if (selectedTab == 0) AppStrings.tr(isEnglish, "لا توجد فواتير مبيعات مسجلة بعد", "No sales invoices recorded yet") else AppStrings.tr(isEnglish, "لا توجد فواتير مشتريات مسجلة بعد", "No purchase invoices recorded yet"),
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = AppStrings.tr(isEnglish, "أصدر فاتورة جديدة بالضغط على الزر أدناه أو عبر محاسب AI", "Create a new invoice below or via Mohaseb AI"),
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.outline
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    OutlinedButton(
                                        onClick = {
                                            createDialogType = if (selectedTab == 0) InvoiceType.SALE else InvoiceType.PURCHASE
                                        }
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (selectedTab == 0) AppStrings.tr(isEnglish, "إصدار أول فاتورة بيع", "Create First Sales Invoice") else AppStrings.tr(isEnglish, "تسجيل أول فاتورة شراء", "Record First Purchase Invoice"))
                                    }
                                }
                            }
                        }
                    } else {
                        items(filteredInvoices, key = { it.invoice.id }) { item ->
                            InvoiceCardItem(
                                item = item,
                                dateStr = dateFormat.format(Date(item.invoice.timestamp)),
                                currencySymbol = currencySymbol,
                                decimalFormat = decimalFormat,
                                isEnglish = isEnglish,
                                onClick = { selectedInvoiceForDetails = item }
                            )
                        }
                    }
                }
            }
        }
    }

    createDialogType?.let { type ->
        CreateInvoiceDialog(
            invoiceType = type,
            products = products,
            warehouses = warehouses,
            warehouseStocks = warehouseStocks,
            parties = parties,
            cashBoxes = cashBoxes,
            currencySymbol = currencySymbol,
            onDismiss = { createDialogType = null },
            onConfirm = { lines, warehouseId, partyId, cashBoxId, discount, paidAmount, isCash, note, ref ->
                if (type == InvoiceType.SALE) {
                    viewModel.createSaleInvoice(lines, warehouseId, partyId, cashBoxId, discount, paidAmount, isCash, note, referenceNumber = ref)
                } else {
                    viewModel.createPurchaseInvoice(lines, warehouseId, partyId, cashBoxId, discount, paidAmount, isCash, note, referenceNumber = ref)
                }
                createDialogType = null
            }
        )
    }

    selectedInvoiceForDetails?.let { details ->
        val canEditInvoice = details.invoice.type == InvoiceType.SALE || details.invoice.type == InvoiceType.PURCHASE
        InvoiceDetailsDialog(
            invoiceWithLines = details,
            currencySymbol = currencySymbol,
            onEdit = if (canEditInvoice) {
                {
                    invoiceToEdit = details
                    selectedInvoiceForDetails = null
                }
            } else null,
            onDelete = { viewModel.deleteInvoice(details.invoice.id) },
            onDismiss = { selectedInvoiceForDetails = null }
        )
    }

    invoiceToEdit?.let { editing ->
        CreateInvoiceDialog(
            invoiceType = editing.invoice.type,
            products = products,
            warehouses = warehouses,
            warehouseStocks = warehouseStocks,
            parties = parties,
            cashBoxes = cashBoxes,
            currencySymbol = currencySymbol,
            initialInvoice = editing,
            onDismiss = { invoiceToEdit = null },
            onConfirm = { lines, warehouseId, partyId, cashBoxId, discount, paidAmount, isCash, note, ref ->
                viewModel.updateInvoice(
                    invoiceId = editing.invoice.id,
                    lines = lines,
                    warehouseId = warehouseId,
                    partyId = partyId,
                    cashBoxId = cashBoxId,
                    discount = discount,
                    paidAmount = paidAmount,
                    isCash = isCash,
                    note = note,
                    referenceNumber = ref
                )
                invoiceToEdit = null
            }
        )
    }
}

@Composable
private fun CommerceKpiTile(
    title: String,
    value: String,
    sub: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = color.copy(alpha = 0.09f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.25f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(11.dp)) {
            Text(title, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(2.dp))
            Text(value, fontSize = 14.5.sp, fontWeight = FontWeight.Black, color = color, maxLines = 1)
            Text(sub, fontSize = 10.sp, color = MaterialTheme.colorScheme.outline, maxLines = 1)
        }
    }
}

@Composable
private fun InvoiceCardItem(
    item: InvoiceWithLines,
    dateStr: String,
    currencySymbol: String,
    decimalFormat: DecimalFormat,
    isEnglish: Boolean,
    onClick: () -> Unit
) {
    val inv = item.invoice
    val isSale = inv.type == InvoiceType.SALE
    val accent = if (isSale) MoneyIncomeGreen else InfoCyan
    val payBadgeColor = when (inv.paymentStatus) {
        PaymentStatus.CASH -> PrimaryGreen
        PaymentStatus.CREDIT -> MoneyExpenseRed
        PaymentStatus.PARTIAL -> MoneyGold
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .testTag("invoice_card_${inv.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = accent.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = inv.invoiceNumber,
                            color = accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    if (inv.referenceNumber.isNotBlank()) {
                        Surface(
                            color = MoneyDebtBlue.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("invoice_ref_badge_${inv.id}")
                        ) {
                            Text(
                                text = AppStrings.tr(isEnglish, "المرجع: ${inv.referenceNumber}", "Ref: ${inv.referenceNumber}"),
                                color = MoneyDebtBlue,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        text = inv.partyName ?: if (isSale) AppStrings.tr(isEnglish, "عميل نقدي", "Cash Customer") else AppStrings.tr(isEnglish, "مورد عام", "General Supplier"),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }

                Surface(
                    color = payBadgeColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = inv.paymentStatus.displayTitle(isEnglish),
                        color = payBadgeColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }

            val itemsSummary = if (item.lines.isEmpty()) {
                inv.note.ifBlank { inv.type.displayTitle(isEnglish) }
            } else {
                item.lines.joinToString(" • ") { "${it.productName} (${decimalFormat.format(it.quantity)})" }
            }
            Text(
                text = itemsSummary,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Warehouse, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.outline)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "${inv.warehouseName} • $dateStr",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.outline
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${decimalFormat.format(inv.totalAmount)} $currencySymbol",
                        fontWeight = FontWeight.Black,
                        fontSize = 15.sp,
                        color = accent
                    )
                    if (isSale && inv.totalCostOfGoods > 0.0) {
                        Text(
                            text = "${AppStrings.tr(isEnglish, "ربح:", "Profit:")} +${decimalFormat.format(inv.estimatedProfit)} $currencySymbol",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryGreen
                        )
                    } else if (inv.remainingAmount > 0.0) {
                        Text(
                            text = "${AppStrings.tr(isEnglish, "متبقي:", "Due:")} ${decimalFormat.format(inv.remainingAmount)} $currencySymbol",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MoneyDebtBlue
                        )
                    }
                }
            }
        }
    }
}

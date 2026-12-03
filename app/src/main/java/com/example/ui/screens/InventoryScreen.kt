package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Warehouse
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.Product
import com.example.data.model.Warehouse
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.components.common.ModernSearchFilterBar
import com.example.ui.components.common.ModernSegmentedTabBar
import com.example.ui.components.common.SegmentedTabItem
import com.example.ui.components.inventory.AddEditProductDialog
import com.example.ui.components.inventory.AddEditWarehouseDialog
import com.example.ui.components.inventory.ProductAdjustmentDialog
import com.example.ui.components.inventory.ProductHistoryDialog
import com.example.ui.components.inventory.ProductPurchaseDialog
import com.example.ui.components.inventory.ProductSaleDialog
import com.example.ui.components.inventory.WarehouseMovementsTab
import com.example.ui.components.inventory.WarehouseTransferDialog
import com.example.ui.components.inventory.WarehousesOverviewTab
import com.example.ui.theme.InfoCyan
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.MoneyGold
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import com.example.ui.viewmodel.AccountingViewModel
import java.text.DecimalFormat

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InventoryScreen(
    viewModel: AccountingViewModel,
    modifier: Modifier = Modifier
) {
    val isEnglish = LocalIsEnglish.current
    val products by viewModel.products.collectAsStateWithLifecycle()
    val warehouses by viewModel.warehouses.collectAsStateWithLifecycle()
    val warehouseStocks by viewModel.warehouseStocks.collectAsStateWithLifecycle()
    val movements by viewModel.inventoryMovements.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val cashBoxes by viewModel.cashBoxes.collectAsStateWithLifecycle()
    val defaultCurrency by viewModel.defaultCurrency.collectAsStateWithLifecycle()
    val currencySymbol = defaultCurrency?.symbol?.ifBlank { AppStrings.tr(isEnglish, "ر.ي", "YER") } ?: AppStrings.tr(isEnglish, "ر.ي", "YER")

    val totalCostValue by viewModel.totalInventoryCostValue.collectAsStateWithLifecycle()
    val totalSellingValue by viewModel.totalInventorySellingValue.collectAsStateWithLifecycle()
    val lowStockCount by viewModel.lowStockCount.collectAsStateWithLifecycle()

    val decimalFormat = remember { DecimalFormat("#,##0.##") }

    var activeTab by remember { mutableIntStateOf(0) } // 0: المخازن, 1: الأصناف, 2: الحركات والتحويلات
    var searchQuery by remember { mutableStateOf("") }
    var selectedWarehouseFilterId by remember { mutableStateOf<Long?>(null) }
    var selectedStockFilter by remember { mutableStateOf("ALL") }
    var selectedCategoryFilter by remember { mutableStateOf("ALL") }
    var isFilterExpanded by remember { mutableStateOf(false) }

    var showAddProductDialog by remember { mutableStateOf(false) }
    var productToEdit by remember { mutableStateOf<Product?>(null) }
    var productForSale by remember { mutableStateOf<Product?>(null) }
    var productForPurchase by remember { mutableStateOf<Product?>(null) }
    var productForAdjustment by remember { mutableStateOf<Product?>(null) }
    var productForHistory by remember { mutableStateOf<Product?>(null) }
    var productToDelete by remember { mutableStateOf<Product?>(null) }

    var showAddWarehouseDialog by remember { mutableStateOf(false) }
    var warehouseToEdit by remember { mutableStateOf<Warehouse?>(null) }
    var warehouseToDelete by remember { mutableStateOf<Warehouse?>(null) }
    var showTransferDialog by remember { mutableStateOf(false) }
    var transferInitialProductId by remember { mutableStateOf<Long?>(null) }

    val categories = remember(products) {
        listOf("ALL") + products.map { it.category }.distinct().filter { it.isNotBlank() }
    }

    val warehouseNameMap = remember(warehouses) { warehouses.associate { it.id to it.name } }

    val activeFilterCount = (if (selectedWarehouseFilterId != null) 1 else 0) +
        (if (selectedStockFilter != "ALL") 1 else 0) +
        (if (selectedCategoryFilter != "ALL") 1 else 0)

    fun displayQtyForProduct(p: Product): Double {
        val wId = selectedWarehouseFilterId ?: return p.quantity
        return warehouseStocks.firstOrNull { it.warehouseId == wId && it.productId == p.id }?.quantity ?: 0.0
    }

    val filteredProducts = remember(products, warehouseStocks, searchQuery, selectedWarehouseFilterId, selectedStockFilter, selectedCategoryFilter) {
        products.filter { p ->
            val matchesSearch = searchQuery.isBlank() ||
                p.name.contains(searchQuery, ignoreCase = true) ||
                p.sku.contains(searchQuery, ignoreCase = true) ||
                p.category.contains(searchQuery, ignoreCase = true)
            val matchesCategory = selectedCategoryFilter == "ALL" || p.category == selectedCategoryFilter
            val qty = displayQtyForProduct(p)
            val matchesWh = selectedWarehouseFilterId == null || qty > 0.0 ||
                warehouseStocks.any { it.warehouseId == selectedWarehouseFilterId && it.productId == p.id }
            val matchesStock = when (selectedStockFilter) {
                "AVAILABLE" -> qty > p.minAlertQuantity
                "LOW_STOCK" -> qty > 0 && qty <= p.minAlertQuantity
                "OUT_OF_STOCK" -> qty <= 0.0
                else -> true
            }
            matchesSearch && matchesCategory && matchesWh && matchesStock
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    when (activeTab) {
                        0 -> showAddWarehouseDialog = true
                        1 -> showAddProductDialog = true
                        else -> {
                            transferInitialProductId = null
                            showTransferDialog = true
                        }
                    }
                },
                containerColor = PrimaryGreen,
                contentColor = Color.White,
                modifier = Modifier.testTag("add_product_fab")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (activeTab == 2) Icons.Default.CompareArrows else Icons.Default.Add,
                        contentDescription = AppStrings.tr(isEnglish, "إجراء جديد", "New Action")
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = when (activeTab) {
                            0 -> AppStrings.tr(isEnglish, "مخزن جديد", "New Warehouse")
                            1 -> AppStrings.tr(isEnglish, "صنف جديد", "New Product")
                            else -> AppStrings.tr(isEnglish, "تحويل مخزني", "Stock Transfer")
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            ModernSegmentedTabBar(
                tabs = listOf(
                    SegmentedTabItem(
                        title = AppStrings.tr(isEnglish, "المخازن", "Warehouses"),
                        icon = Icons.Default.Warehouse,
                        badgeCount = warehouses.size,
                        testTag = "warehouses_tab_btn"
                    ),
                    SegmentedTabItem(
                        title = AppStrings.tr(isEnglish, "الأصناف", "Products"),
                        icon = Icons.Default.Inventory2,
                        badgeCount = products.size,
                        testTag = "products_tab_btn"
                    ),
                    SegmentedTabItem(
                        title = AppStrings.tr(isEnglish, "الحركات", "Movements"),
                        icon = Icons.Default.CompareArrows,
                        badgeCount = movements.size,
                        testTag = "movements_tab_btn"
                    )
                ),
                selectedIndex = activeTab,
                onTabSelected = { activeTab = it }
            )

            when (activeTab) {
                0 -> WarehousesOverviewTab(
                    warehouses = warehouses,
                    products = products,
                    warehouseStocks = warehouseStocks,
                    currencySymbol = currencySymbol,
                    decimalFormat = decimalFormat,
                    onAddWarehouse = { showAddWarehouseDialog = true },
                    onEditWarehouse = { warehouseToEdit = it },
                    onSetDefaultWarehouse = { viewModel.setDefaultWarehouse(it) },
                    onDeleteWarehouse = { warehouseToDelete = it },
                    onOpenTransfer = {
                        transferInitialProductId = null
                        showTransferDialog = true
                    },
                    onSelectWarehouseProducts = { wId ->
                        selectedWarehouseFilterId = wId
                        activeTab = 1
                    }
                )

                1 -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ModernSearchFilterBar(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        placeholder = AppStrings.tr(isEnglish, "بحث باسم الصنف، الباركود، التصنيف...", "Search item name, SKU, category..."),
                        searchTestTag = "inventory_search_bar",
                        showFilterButton = true,
                        activeFilterCount = activeFilterCount,
                        isFilterExpanded = isFilterExpanded,
                        onFilterClick = { isFilterExpanded = !isFilterExpanded }
                    )

                    AnimatedVisibility(visible = isFilterExpanded) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (warehouses.isNotEmpty()) {
                                    Text(
                                        text = AppStrings.tr(isEnglish, "المخزن", "Warehouse"),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        item {
                                            FilterChip(
                                                selected = selectedWarehouseFilterId == null,
                                                onClick = { selectedWarehouseFilterId = null },
                                                label = { Text(AppStrings.tr(isEnglish, "كل المخازن", "All Warehouses"), fontSize = 11.sp) }
                                            )
                                        }
                                        items(warehouses, key = { it.id }) { wh ->
                                            FilterChip(
                                                selected = selectedWarehouseFilterId == wh.id,
                                                onClick = {
                                                    selectedWarehouseFilterId = if (selectedWarehouseFilterId == wh.id) null else wh.id
                                                },
                                                label = { Text(wh.name, fontSize = 11.sp) }
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = AppStrings.tr(isEnglish, "حالة المخزون", "Stock Status"),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    item {
                                        FilterChip(
                                            selected = selectedStockFilter == "ALL",
                                            onClick = { selectedStockFilter = "ALL" },
                                            label = { Text("${AppStrings.tr(isEnglish, "الكل", "All")} (${products.size})", fontSize = 11.sp) }
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = selectedStockFilter == "AVAILABLE",
                                            onClick = { selectedStockFilter = "AVAILABLE" },
                                            label = { Text(AppStrings.tr(isEnglish, "متوفر", "In Stock"), fontSize = 11.sp) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MoneyIncomeGreen.copy(alpha = 0.2f),
                                                selectedLabelColor = MoneyIncomeGreen
                                            )
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = selectedStockFilter == "LOW_STOCK",
                                            onClick = { selectedStockFilter = "LOW_STOCK" },
                                            label = { Text(AppStrings.tr(isEnglish, "نواقص", "Low Stock"), fontSize = 11.sp) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MoneyGold.copy(alpha = 0.2f),
                                                selectedLabelColor = MoneyGold
                                            )
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = selectedStockFilter == "OUT_OF_STOCK",
                                            onClick = { selectedStockFilter = "OUT_OF_STOCK" },
                                            label = { Text(AppStrings.tr(isEnglish, "نفد", "Out of Stock"), fontSize = 11.sp) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MoneyExpenseRed.copy(alpha = 0.2f),
                                                selectedLabelColor = MoneyExpenseRed
                                            )
                                        )
                                    }
                                }

                                if (categories.size > 2) {
                                    Text(
                                        text = AppStrings.tr(isEnglish, "التصنيف", "Category"),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        categories.forEach { cat ->
                                            FilterChip(
                                                selected = selectedCategoryFilter == cat,
                                                onClick = { selectedCategoryFilter = cat },
                                                label = { Text(if (cat == "ALL") AppStrings.tr(isEnglish, "جميع التصنيفات", "All Categories") else cat, fontSize = 10.5.sp) }
                                            )
                                        }
                                    }
                                }

                                if (activeFilterCount > 0) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        TextButton(
                                            onClick = {
                                                selectedWarehouseFilterId = null
                                                selectedStockFilter = "ALL"
                                                selectedCategoryFilter = "ALL"
                                            }
                                        ) {
                                            Icon(Icons.Default.Clear, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(AppStrings.tr(isEnglish, "إعادة ضبط الفلاتر", "Reset Filters"), fontSize = 11.5.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Slim active filters indicator when drawer is collapsed
                    AnimatedVisibility(visible = !isFilterExpanded && activeFilterCount > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val summaryParts = buildList {
                                selectedWarehouseFilterId?.let { id ->
                                    warehouseNameMap[id]?.let { add("${AppStrings.tr(isEnglish, "المخزن:", "Warehouse:")} $it") }
                                }
                                if (selectedStockFilter != "ALL") {
                                    add(
                                        when (selectedStockFilter) {
                                            "AVAILABLE" -> AppStrings.tr(isEnglish, "متوفر", "In Stock")
                                            "LOW_STOCK" -> AppStrings.tr(isEnglish, "نواقص", "Low Stock")
                                            "OUT_OF_STOCK" -> AppStrings.tr(isEnglish, "نفد", "Out of Stock")
                                            else -> ""
                                        }
                                    )
                                }
                                if (selectedCategoryFilter != "ALL") add(selectedCategoryFilter)
                            }
                            Text(
                                text = "${AppStrings.tr(isEnglish, "تصفية:", "Filter:")} ${summaryParts.joinToString(" • ")}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                            TextButton(
                                onClick = {
                                    selectedWarehouseFilterId = null
                                    selectedStockFilter = "ALL"
                                    selectedCategoryFilter = "ALL"
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(AppStrings.tr(isEnglish, "مسح", "Clear"), fontSize = 11.sp)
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
                        // Scrollable Inventory KPI Summary inside LazyColumn
                        item(key = "inventory_kpi_summary") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        color = PrimaryGreen.copy(alpha = 0.1f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(modifier = Modifier.padding(8.dp)) {
                                            Text(AppStrings.tr(isEnglish, "قيمة التكلفة", "Cost Value"), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(
                                                "${decimalFormat.format(totalCostValue)} $currencySymbol",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PrimaryGreen,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    Surface(
                                        color = MoneyIncomeGreen.copy(alpha = 0.1f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(modifier = Modifier.padding(8.dp)) {
                                            Text(AppStrings.tr(isEnglish, "القيمة البيعية", "Selling Value"), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(
                                                "${decimalFormat.format(totalSellingValue)} $currencySymbol",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MoneyIncomeGreen,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    Surface(
                                        color = if (lowStockCount > 0) MoneyExpenseRed.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(0.8f)
                                    ) {
                                        Column(modifier = Modifier.padding(8.dp)) {
                                            Text(AppStrings.tr(isEnglish, "النواقص", "Low Stock"), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(
                                                text = if (lowStockCount > 0) "⚠️ $lowStockCount" else AppStrings.tr(isEnglish, "سليم ✓", "OK ✓"),
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (lowStockCount > 0) MoneyExpenseRed else MoneyIncomeGreen,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (filteredProducts.isEmpty()) {
                            item(key = "empty_products_state") {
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
                                            Icons.Default.Inventory2,
                                            contentDescription = null,
                                            modifier = Modifier.size(48.dp),
                                            tint = MaterialTheme.colorScheme.outline
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = if (products.isEmpty()) AppStrings.tr(isEnglish, "لا توجد منتجات مسجلة بعد. أضف منتجك الأول!", "No products recorded yet. Add your first item!") else AppStrings.tr(isEnglish, "لا توجد أصناف تطابق معايير البحث.", "No products match your search criteria."),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (searchQuery.isNotBlank() || activeFilterCount > 0) {
                                            Spacer(modifier = Modifier.height(10.dp))
                                            OutlinedButton(
                                                onClick = {
                                                    searchQuery = ""
                                                    selectedWarehouseFilterId = null
                                                    selectedStockFilter = "ALL"
                                                    selectedCategoryFilter = "ALL"
                                                }
                                            ) {
                                                Text(AppStrings.tr(isEnglish, "إعادة ضبط البحث والفلاتر", "Reset Search & Filters"))
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            items(filteredProducts, key = { it.id }) { product ->
                                val stocksForProd = warehouseStocks.filter { it.productId == product.id && it.quantity > 0.0 }
                                ProductCardItem(
                                    product = product,
                                    displayQty = displayQtyForProduct(product),
                                    warehouseBadges = stocksForProd.mapNotNull { ws ->
                                        warehouseNameMap[ws.warehouseId]?.let { wName ->
                                            "$wName: ${decimalFormat.format(ws.quantity)}"
                                        }
                                    },
                                    currencySymbol = currencySymbol,
                                    decimalFormat = decimalFormat,
                                    isEnglish = isEnglish,
                                    onSaleClick = { productForSale = product },
                                    onPurchaseClick = { productForPurchase = product },
                                    onTransferClick = {
                                        transferInitialProductId = product.id
                                        showTransferDialog = true
                                    },
                                    onAdjustClick = { productForAdjustment = product },
                                    onHistoryClick = { productForHistory = product },
                                    onEditClick = { productToEdit = product },
                                    onDeleteClick = { productToDelete = product }
                                )
                            }
                        }
                    }
                }

                else -> WarehouseMovementsTab(
                    movements = movements,
                    currencySymbol = currencySymbol,
                    decimalFormat = decimalFormat,
                    onOpenTransfer = {
                        transferInitialProductId = null
                        showTransferDialog = true
                    }
                )
            }
        }
    }

    // Dialogs
    if (showAddProductDialog) {
        AddEditProductDialog(
            warehouses = warehouses,
            currencySymbol = currencySymbol,
            onDismiss = { showAddProductDialog = false },
            onConfirm = { name, sku, unit, costPrice, sellingPrice, qty, minAlert, cat, note, wId ->
                viewModel.addProduct(name, sku, unit, costPrice, sellingPrice, qty, minAlert, cat, note, wId)
                showAddProductDialog = false
            }
        )
    }

    productToEdit?.let { product ->
        AddEditProductDialog(
            productToEdit = product,
            warehouses = warehouses,
            currencySymbol = currencySymbol,
            onDismiss = { productToEdit = null },
            onConfirm = { name, sku, unit, costPrice, sellingPrice, _, minAlert, cat, note, _ ->
                viewModel.updateProduct(product, name, sku, unit, costPrice, sellingPrice, minAlert, cat, note)
                productToEdit = null
            }
        )
    }

    productForSale?.let { product ->
        ProductSaleDialog(
            product = product,
            parties = parties,
            cashBoxes = cashBoxes,
            warehouses = warehouses,
            warehouseStocks = warehouseStocks,
            currencySymbol = currencySymbol,
            onDismiss = { productForSale = null },
            onConfirm = { qty, unitPrice, partyId, cashBoxId, isCash, note, wId, ref ->
                viewModel.recordProductSale(product.id, qty, unitPrice, partyId, cashBoxId, isCash, note, wId, referenceNumber = ref)
                productForSale = null
            }
        )
    }

    productForPurchase?.let { product ->
        ProductPurchaseDialog(
            product = product,
            parties = parties,
            cashBoxes = cashBoxes,
            warehouses = warehouses,
            currencySymbol = currencySymbol,
            onDismiss = { productForPurchase = null },
            onConfirm = { qty, purchaseCost, partyId, cashBoxId, isCash, note, wId, ref ->
                viewModel.recordProductPurchase(product.id, qty, purchaseCost, partyId, cashBoxId, isCash, note, wId, referenceNumber = ref)
                productForPurchase = null
            }
        )
    }

    productForAdjustment?.let { product ->
        ProductAdjustmentDialog(
            product = product,
            warehouses = warehouses,
            warehouseStocks = warehouseStocks,
            onDismiss = { productForAdjustment = null },
            onConfirm = { newPhysicalQty, note, wId ->
                viewModel.adjustProductStock(product.id, newPhysicalQty, note, wId)
                productForAdjustment = null
            }
        )
    }

    productForHistory?.let { product ->
        val productMvs = remember(movements, product) { movements.filter { it.productId == product.id } }
        ProductHistoryDialog(
            product = product,
            movements = productMvs,
            currencySymbol = currencySymbol,
            onDismiss = { productForHistory = null }
        )
    }

    if (showAddWarehouseDialog) {
        AddEditWarehouseDialog(
            onDismiss = { showAddWarehouseDialog = false },
            onConfirm = { name, loc, mgr, note, isDef ->
                viewModel.addWarehouse(name, loc, mgr, note, isDef)
                showAddWarehouseDialog = false
            }
        )
    }

    warehouseToEdit?.let { wh ->
        AddEditWarehouseDialog(
            warehouseToEdit = wh,
            onDismiss = { warehouseToEdit = null },
            onConfirm = { name, loc, mgr, note, isDef ->
                viewModel.updateWarehouse(wh, name, loc, mgr, note, isDef)
                warehouseToEdit = null
            }
        )
    }

    if (showTransferDialog) {
        WarehouseTransferDialog(
            products = products,
            warehouses = warehouses,
            warehouseStocks = warehouseStocks,
            initialProductId = transferInitialProductId,
            onDismiss = { showTransferDialog = false },
            onConfirm = { prodId, fromId, toId, qty, note ->
                viewModel.transferWarehouseStock(prodId, fromId, toId, qty, note)
                showTransferDialog = false
            }
        )
    }

    productToDelete?.let { product ->
        AlertDialog(
            onDismissRequest = { productToDelete = null },
            title = { Text(AppStrings.tr(isEnglish, "حذف المنتج من المخزون", "Delete Product from Inventory")) },
            text = { Text(AppStrings.tr(isEnglish, "هل أنت متأكد من حذف المنتج '[${product.name}]'؟ سيتم حذف جميع حركات التوريد والصرف المرتبطة به.", "Delete product '[${product.name}]'? All associated stock movements will be removed.")) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteProduct(product)
                        productToDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(AppStrings.tr(isEnglish, "حذف", "Delete")) }
            },
            dismissButton = {
                TextButton(onClick = { productToDelete = null }) { Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel")) }
            }
        )
    }

    warehouseToDelete?.let { wh ->
        AlertDialog(
            onDismissRequest = { warehouseToDelete = null },
            title = { Text(AppStrings.tr(isEnglish, "حذف المخزن", "Delete Warehouse")) },
            text = { Text(AppStrings.tr(isEnglish, "هل تريد حذف المخزن '[${wh.name}]'؟", "Delete warehouse '[${wh.name}]'?")) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteWarehouse(wh)
                        warehouseToDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(AppStrings.tr(isEnglish, "حذف", "Delete")) }
            },
            dismissButton = {
                TextButton(onClick = { warehouseToDelete = null }) { Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel")) }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProductCardItem(
    product: Product,
    displayQty: Double,
    warehouseBadges: List<String>,
    currencySymbol: String,
    decimalFormat: DecimalFormat,
    isEnglish: Boolean,
    onSaleClick: () -> Unit,
    onPurchaseClick: () -> Unit,
    onTransferClick: () -> Unit,
    onAdjustClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val stockBadgeColor = if (displayQty <= 0.0) MoneyExpenseRed else if (displayQty <= product.minAlertQuantity) MoneyGold else MoneyIncomeGreen
    val stockStatusText = if (displayQty <= 0.0) {
        AppStrings.tr(isEnglish, "نفد ❌", "Out ❌")
    } else if (displayQty <= product.minAlertQuantity) {
        AppStrings.tr(isEnglish, "نواقص ⚠️", "Low ⚠️")
    } else {
        AppStrings.tr(isEnglish, "متوفر ✓", "In Stock ✓")
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("product_card_${product.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(product.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (product.category.isNotBlank()) {
                        Text("${AppStrings.tr(isEnglish, "التصنيف:", "Category:")} ${product.category}", fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                    }
                }
                Surface(color = stockBadgeColor.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp)) {
                    Text(
                        stockStatusText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = stockBadgeColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text(AppStrings.tr(isEnglish, "الكمية:", "Qty:"), fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                    Text("${decimalFormat.format(displayQty)} ${product.unit}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = stockBadgeColor)
                }
                Column {
                    Text(AppStrings.tr(isEnglish, "سعر البيع:", "Sell Price:"), fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                    Text("${decimalFormat.format(product.sellingPrice)} $currencySymbol", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MoneyIncomeGreen)
                }
                Column {
                    Text(AppStrings.tr(isEnglish, "التكلفة:", "Cost:"), fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                    Text("${decimalFormat.format(product.costPrice)} $currencySymbol", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (warehouseBadges.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    warehouseBadges.forEach { badge ->
                        Surface(color = PrimaryGreen.copy(alpha = 0.08f), shape = RoundedCornerShape(6.dp)) {
                            Text(badge, fontSize = 10.sp, color = PrimaryGreen, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = onSaleClick,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MoneyIncomeGreen),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.ShoppingCart, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(AppStrings.tr(isEnglish, "بيع", "Sell"), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onPurchaseClick,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = InfoCyan),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.LocalShipping, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(AppStrings.tr(isEnglish, "شراء", "Buy"), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = onTransferClick, shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)) {
                    Icon(Icons.Default.CompareArrows, contentDescription = AppStrings.tr(isEnglish, "تحويل مخزني", "Transfer"), modifier = Modifier.size(14.dp))
                }
                OutlinedButton(onClick = onAdjustClick, shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)) {
                    Icon(Icons.Default.Balance, contentDescription = AppStrings.tr(isEnglish, "جرد", "Adjust"), modifier = Modifier.size(14.dp))
                }
                OutlinedButton(onClick = onHistoryClick, shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)) {
                    Icon(Icons.Default.History, contentDescription = AppStrings.tr(isEnglish, "السجل", "History"), modifier = Modifier.size(14.dp))
                }
                IconButton(onClick = onEditClick, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Edit, contentDescription = AppStrings.tr(isEnglish, "تعديل", "Edit"), modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = onDeleteClick, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = AppStrings.tr(isEnglish, "حذف", "Delete"), tint = MoneyExpenseRed, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

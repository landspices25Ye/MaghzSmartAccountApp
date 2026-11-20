package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import com.example.data.model.InventoryMovement
import com.example.data.model.Product
import com.example.ui.components.inventory.AddEditProductDialog
import com.example.ui.components.inventory.ProductAdjustmentDialog
import com.example.ui.components.inventory.ProductHistoryDialog
import com.example.ui.components.inventory.ProductPurchaseDialog
import com.example.ui.components.inventory.ProductSaleDialog
import com.example.ui.theme.MoneyExpenseRed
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
    val products by viewModel.products.collectAsStateWithLifecycle()
    val movements by viewModel.inventoryMovements.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val cashBoxes by viewModel.cashBoxes.collectAsStateWithLifecycle()
    val defaultCurrency by viewModel.defaultCurrency.collectAsStateWithLifecycle()
    val currencySymbol = defaultCurrency?.symbol?.ifBlank { "ر.س" } ?: "ر.س"

    val totalCostValue by viewModel.totalInventoryCostValue.collectAsStateWithLifecycle()
    val totalSellingValue by viewModel.totalInventorySellingValue.collectAsStateWithLifecycle()
    val lowStockCount by viewModel.lowStockCount.collectAsStateWithLifecycle()

    val decimalFormat = remember { DecimalFormat("#,##0.##") }

    var searchQuery by remember { mutableStateOf("") }
    var selectedStockFilter by remember { mutableStateOf("ALL") } // ALL, AVAILABLE, LOW_STOCK, OUT_OF_STOCK
    var selectedCategoryFilter by remember { mutableStateOf("ALL") }

    var showAddProductDialog by remember { mutableStateOf(false) }
    var productToEdit by remember { mutableStateOf<Product?>(null) }
    var productForSale by remember { mutableStateOf<Product?>(null) }
    var productForPurchase by remember { mutableStateOf<Product?>(null) }
    var productForAdjustment by remember { mutableStateOf<Product?>(null) }
    var productForHistory by remember { mutableStateOf<Product?>(null) }
    var productToDelete by remember { mutableStateOf<Product?>(null) }

    // Categories list
    val categories = remember(products) {
        listOf("ALL") + products.map { it.category }.distinct().filter { it.isNotBlank() }
    }

    // Filtered products list
    val filteredProducts = remember(products, searchQuery, selectedStockFilter, selectedCategoryFilter) {
        products.filter { p ->
            val matchesSearch = searchQuery.isBlank() ||
                    p.name.contains(searchQuery, ignoreCase = true) ||
                    p.sku.contains(searchQuery, ignoreCase = true) ||
                    p.category.contains(searchQuery, ignoreCase = true)

            val matchesCategory = selectedCategoryFilter == "ALL" || p.category == selectedCategoryFilter

            val matchesStock = when (selectedStockFilter) {
                "AVAILABLE" -> p.quantity > p.minAlertQuantity
                "LOW_STOCK" -> p.isLowStock
                "OUT_OF_STOCK" -> p.isOutOfStock
                else -> true
            }

            matchesSearch && matchesCategory && matchesStock
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddProductDialog = true },
                containerColor = PrimaryGreen,
                contentColor = Color.White,
                modifier = Modifier.testTag("add_product_fab")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Add, contentDescription = "إضافة منتج")
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("صنف جديد", fontWeight = FontWeight.Bold)
                }
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Spacer(modifier = Modifier.height(4.dp))

            // 1. KPI Cards (Total Cost, Total Selling Value, Total Items, Low Stock Alert)
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "ملخص وقيمة إجمالي المخزون (Inventory Summary)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = PrimaryGreen.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("قيمة البضاعة بالتكلفة", fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    "${decimalFormat.format(totalCostValue)} $currencySymbol",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PrimaryGreen
                                )
                            }
                        }

                        Surface(
                            color = MoneyIncomeGreen.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("القيمة البيعية المتوقعة", fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    "${decimalFormat.format(totalSellingValue)} $currencySymbol",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MoneyIncomeGreen
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("إجمالي الأصناف", fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    "${products.size} صنف",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Surface(
                            color = if (lowStockCount > 0) MoneyExpenseRed.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("نواقص تحت حد الطلب", fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    if (lowStockCount > 0) "⚠️ $lowStockCount صنف" else "لا توجد نواقص ✓",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (lowStockCount > 0) MoneyExpenseRed else MoneyIncomeGreen
                                )
                            }
                        }
                    }
                }
            }

            // 2. Search & Stock Filter Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("بحث باسم الصنف، الباركود، أو التصنيف...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("inventory_search_bar"),
                shape = RoundedCornerShape(12.dp)
            )

            // Stock Filters Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = selectedStockFilter == "ALL",
                    onClick = { selectedStockFilter = "ALL" },
                    label = { Text("الكل (${products.size})", fontSize = 11.sp) }
                )
                FilterChip(
                    selected = selectedStockFilter == "AVAILABLE",
                    onClick = { selectedStockFilter = "AVAILABLE" },
                    label = { Text("متوفر", fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MoneyIncomeGreen.copy(alpha = 0.2f), selectedLabelColor = MoneyIncomeGreen)
                )
                FilterChip(
                    selected = selectedStockFilter == "LOW_STOCK",
                    onClick = { selectedStockFilter = "LOW_STOCK" },
                    label = { Text("نواقص ⚠️", fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFFFEF3C7), selectedLabelColor = Color(0xFFD97706))
                )
                FilterChip(
                    selected = selectedStockFilter == "OUT_OF_STOCK",
                    onClick = { selectedStockFilter = "OUT_OF_STOCK" },
                    label = { Text("نفد ❌", fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MoneyExpenseRed.copy(alpha = 0.2f), selectedLabelColor = MoneyExpenseRed)
                )
            }

            // Category Chips if > 1
            if (categories.size > 2) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    categories.forEach { cat ->
                        val label = if (cat == "ALL") "جميع التصنيفات" else cat
                        FilterChip(
                            selected = selectedCategoryFilter == cat,
                            onClick = { selectedCategoryFilter = cat },
                            label = { Text(label, fontSize = 10.sp) }
                        )
                    }
                }
            }

            // 3. Products List
            if (filteredProducts.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Inventory2, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.outline)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (products.isEmpty()) "لا توجد منتجات مسجلة بالمخزون بعد. أضف منتجك الأول!" else "لا توجد أصناف تطابق معايير البحث والفلترة.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 80.dp)
                ) {
                    items(filteredProducts, key = { it.id }) { product ->
                        ProductCardItem(
                            product = product,
                            currencySymbol = currencySymbol,
                            decimalFormat = decimalFormat,
                            onSaleClick = { productForSale = product },
                            onPurchaseClick = { productForPurchase = product },
                            onAdjustClick = { productForAdjustment = product },
                            onHistoryClick = { productForHistory = product },
                            onEditClick = { productToEdit = product },
                            onDeleteClick = { productToDelete = product }
                        )
                    }
                }
            }
        }
    }

    // Dialogs
    if (showAddProductDialog) {
        AddEditProductDialog(
            currencySymbol = currencySymbol,
            onDismiss = { showAddProductDialog = false },
            onConfirm = { name, sku, unit, costPrice, sellingPrice, qty, minAlert, cat, note ->
                viewModel.addProduct(name, sku, unit, costPrice, sellingPrice, qty, minAlert, cat, note)
                showAddProductDialog = false
            }
        )
    }

    productToEdit?.let { product ->
        AddEditProductDialog(
            productToEdit = product,
            currencySymbol = currencySymbol,
            onDismiss = { productToEdit = null },
            onConfirm = { name, sku, unit, costPrice, sellingPrice, _, minAlert, cat, note ->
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
            currencySymbol = currencySymbol,
            onDismiss = { productForSale = null },
            onConfirm = { qty, unitPrice, partyId, cashBoxId, isCash, note ->
                viewModel.recordProductSale(product.id, qty, unitPrice, partyId, cashBoxId, isCash, note)
                productForSale = null
            }
        )
    }

    productForPurchase?.let { product ->
        ProductPurchaseDialog(
            product = product,
            parties = parties,
            cashBoxes = cashBoxes,
            currencySymbol = currencySymbol,
            onDismiss = { productForPurchase = null },
            onConfirm = { qty, purchaseCost, partyId, cashBoxId, isCash, note ->
                viewModel.recordProductPurchase(product.id, qty, purchaseCost, partyId, cashBoxId, isCash, note)
                productForPurchase = null
            }
        )
    }

    productForAdjustment?.let { product ->
        ProductAdjustmentDialog(
            product = product,
            onDismiss = { productForAdjustment = null },
            onConfirm = { newPhysicalQty, note ->
                viewModel.adjustProductStock(product.id, newPhysicalQty, note)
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

    productToDelete?.let { product ->
        AlertDialog(
            onDismissRequest = { productToDelete = null },
            title = { Text("حذف المنتج من المخزون") },
            text = { Text("هل أنت تأكد من حذف المنتج '[${product.name}]'؟ سيتم حذف جميع حركات التوريد والصرف المرتبطة به ولن يمكن استعادتها.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteProduct(product)
                        productToDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("حذف")
                }
            },
            dismissButton = {
                TextButton(onClick = { productToDelete = null }) {
                    Text("إلغاء")
                }
            }
        )
    }
}

@Composable
private fun ProductCardItem(
    product: Product,
    currencySymbol: String,
    decimalFormat: DecimalFormat,
    onSaleClick: () -> Unit,
    onPurchaseClick: () -> Unit,
    onAdjustClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val stockBadgeColor = if (product.isOutOfStock) MoneyExpenseRed
    else if (product.isLowStock) Color(0xFFD97706)
    else MoneyIncomeGreen

    val stockStatusText = if (product.isOutOfStock) "نفد من المخزون ❌"
    else if (product.isLowStock) "نواقص (تحت حد الطلب) ⚠️"
    else "متوفر بالمخزون ✓"

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("product_card_${product.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            // Top Header: Name, SKU, Category, Stock Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = product.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (product.sku.isNotBlank()) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    text = product.sku,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }

                    if (product.category.isNotBlank()) {
                        Text(
                            text = "التصنيف: ${product.category}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }

                Surface(
                    color = stockBadgeColor.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = stockStatusText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = stockBadgeColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Pricing & Quantity Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("الكمية المتاحة:", fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                    Text(
                        "${decimalFormat.format(product.quantity)} ${product.unit}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = stockBadgeColor
                    )
                }

                Column {
                    Text("سعر البيع:", fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                    Text(
                        "${decimalFormat.format(product.sellingPrice)} $currencySymbol",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MoneyIncomeGreen
                    )
                }

                Column {
                    Text("التكلفة (متوسط):", fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                    Text(
                        "${decimalFormat.format(product.costPrice)} $currencySymbol",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Column {
                    Text("قيمة الصنف بمخزنك:", fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                    Text(
                        "${decimalFormat.format(product.totalCostValue)} $currencySymbol",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryGreen
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Quick Actions Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = onSaleClick,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MoneyIncomeGreen),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.ShoppingCart, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(2.dp))
                    Text("بيع 🛒", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = onPurchaseClick,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MoneyExpenseRed),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.LocalShipping, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(2.dp))
                    Text("شراء 📦", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onAdjustClick,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Balance, contentDescription = "جرد", modifier = Modifier.size(14.dp))
                }

                OutlinedButton(
                    onClick = onHistoryClick,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.History, contentDescription = "السجل", modifier = Modifier.size(14.dp))
                }

                IconButton(onClick = onEditClick, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Edit, contentDescription = "تعديل", modifier = Modifier.size(16.dp))
                }

                IconButton(onClick = onDeleteClick, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "حذف", tint = Color.Red, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

package com.example.ui.components.inventory

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warehouse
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.InventoryMovement
import com.example.data.model.Product
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseStock
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.localization.displayTitle
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.MoneyGold
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WarehousesOverviewTab(
    warehouses: List<Warehouse>,
    products: List<Product>,
    warehouseStocks: List<WarehouseStock>,
    currencySymbol: String,
    decimalFormat: DecimalFormat,
    onAddWarehouse: () -> Unit,
    onEditWarehouse: (Warehouse) -> Unit,
    onSetDefaultWarehouse: (Long) -> Unit,
    onDeleteWarehouse: (Warehouse) -> Unit,
    onOpenTransfer: () -> Unit,
    onSelectWarehouseProducts: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val isEnglish = LocalIsEnglish.current
    val productMap = remember(products) { products.associateBy { it.id } }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onAddWarehouse,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("add_warehouse_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(AppStrings.tr(isEnglish, "إضافة مخزن", "Add Warehouse"), fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onOpenTransfer,
                    enabled = warehouses.size >= 2 && products.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("open_warehouse_transfer_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(AppStrings.tr(isEnglish, "تحويل مخزني", "Stock Transfer"), fontWeight = FontWeight.Bold)
                }
            }
        }

        if (warehouses.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        AppStrings.tr(isEnglish, "جاري تهيئة المخزن الرئيسي...", "Initializing main warehouse..."),
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        } else {
            items(warehouses, key = { it.id }) { wh ->
                val stocksInWh = warehouseStocks.filter { it.warehouseId == wh.id && it.quantity > 0.0 }
                val totalUnits = stocksInWh.sumOf { it.quantity }
                val totalCostVal = stocksInWh.sumOf { ws ->
                    val cost = productMap[ws.productId]?.costPrice ?: 0.0
                    ws.quantity * cost
                }

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("warehouse_card_${wh.id}"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = if (wh.isDefault) BorderStroke(1.5.dp, PrimaryGreen) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Surface(
                                    color = if (wh.isDefault) PrimaryGreen.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Default.Warehouse,
                                            contentDescription = wh.name,
                                            tint = if (wh.isDefault) PrimaryGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(wh.name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                        if (wh.isDefault) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Surface(
                                                color = PrimaryGreen.copy(alpha = 0.14f),
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = AppStrings.tr(isEnglish, "الافتراضي", "Default"),
                                                    color = PrimaryGreen,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    if (wh.location.isNotBlank() || wh.managerName.isNotBlank()) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (wh.location.isNotBlank()) {
                                                Icon(Icons.Default.LocationOn, contentDescription = null, modifier = Modifier.size(12.dp), tint = MaterialTheme.colorScheme.outline)
                                                Spacer(modifier = Modifier.width(2.dp))
                                                Text(wh.location, fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                                            }
                                            if (wh.location.isNotBlank() && wh.managerName.isNotBlank()) {
                                                Text(" • ", fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                                            }
                                            if (wh.managerName.isNotBlank()) {
                                                Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(12.dp), tint = MaterialTheme.colorScheme.outline)
                                                Spacer(modifier = Modifier.width(2.dp))
                                                Text(wh.managerName, fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                                            }
                                        }
                                    }
                                }
                            }

                            Row {
                                if (!wh.isDefault) {
                                    IconButton(onClick = { onSetDefaultWarehouse(wh.id) }) {
                                        Icon(Icons.Default.Star, contentDescription = AppStrings.tr(isEnglish, "تعيين كافتراضي", "Set as Default"), tint = MoneyGold, modifier = Modifier.size(18.dp))
                                    }
                                }
                                IconButton(onClick = { onEditWarehouse(wh) }) {
                                    Icon(Icons.Default.Edit, contentDescription = AppStrings.tr(isEnglish, "تعديل المخزن", "Edit Warehouse"), modifier = Modifier.size(18.dp))
                                }
                                if (!wh.isDefault) {
                                    IconButton(onClick = { onDeleteWarehouse(wh) }) {
                                        Icon(Icons.Default.Delete, contentDescription = AppStrings.tr(isEnglish, "حذف المخزن", "Delete Warehouse"), tint = MoneyExpenseRed, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text(AppStrings.tr(isEnglish, "الأصناف المتوفرة", "Available Items"), fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                    Text(
                                        AppStrings.tr(
                                            isEnglish,
                                            "${stocksInWh.size} صنف (${decimalFormat.format(totalUnits)} وحدة)",
                                            "${stocksInWh.size} items (${decimalFormat.format(totalUnits)} units)"
                                        ),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            Surface(
                                color = PrimaryGreen.copy(alpha = 0.08f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text(AppStrings.tr(isEnglish, "قيمة المخزون بالتكلفة", "Stock Cost Value"), fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
                                    Text("${decimalFormat.format(totalCostVal)} $currencySymbol", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = PrimaryGreen)
                                }
                            }
                        }

                        if (stocksInWh.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                stocksInWh.take(6).forEach { ws ->
                                    val prod = productMap[ws.productId]
                                    if (prod != null) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = "${prod.name}: ${decimalFormat.format(ws.quantity)} ${prod.unit}",
                                                fontSize = 10.sp,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = { onSelectWarehouseProducts(wh.id) }) {
                                Text(AppStrings.tr(isEnglish, "عرض أصناف هذا المخزن", "View Warehouse Items"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WarehouseMovementsTab(
    movements: List<InventoryMovement>,
    currencySymbol: String,
    decimalFormat: DecimalFormat,
    onOpenTransfer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isEnglish = LocalIsEnglish.current
    val dateFormat = remember(isEnglish) {
        SimpleDateFormat("dd MMM yyyy • hh:mm a", if (isEnglish) Locale.ENGLISH else Locale("ar"))
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = AppStrings.tr(isEnglish, "سجل الحركات والتحويلات (${movements.size})", "Movements & Transfers (${movements.size})"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                OutlinedButton(
                    onClick = onOpenTransfer,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(AppStrings.tr(isEnglish, "تحويل جديد", "New Transfer"), fontSize = 12.sp)
                }
            }
        }

        if (movements.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = AppStrings.tr(isEnglish, "لا توجد حركات مخزنية أو تحويلات مسجلة بعد.", "No warehouse movements or transfers recorded yet."),
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        } else {
            items(movements, key = { it.id }) { mv ->
                val isAdd = mv.type.isPositive
                val badgeColor = if (isAdd) MoneyIncomeGreen else MoneyExpenseRed
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(mv.productName, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Surface(
                                color = badgeColor.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = mv.type.displayTitle(isEnglish),
                                    color = badgeColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${AppStrings.tr(isEnglish, "الكمية", "Qty")}: ${if (isAdd) "+" else "-"}${decimalFormat.format(mv.quantity)}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = badgeColor
                            )
                            if (mv.totalPrice > 0.0) {
                                Text(
                                    text = "${decimalFormat.format(mv.totalPrice)} $currencySymbol",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        val routeInfo = buildList {
                            if (mv.warehouseName.isNotBlank()) {
                                if (!mv.targetWarehouseName.isNullOrBlank()) {
                                    add(
                                        if (isEnglish) "${mv.warehouseName} → ${mv.targetWarehouseName}"
                                        else "${mv.warehouseName} ← ${mv.targetWarehouseName}"
                                    )
                                } else {
                                    add("${AppStrings.tr(isEnglish, "المخزن", "Warehouse")}: ${mv.warehouseName}")
                                }
                            }
                            if (!mv.partyName.isNullOrBlank()) {
                                add("${AppStrings.tr(isEnglish, "الطرف", "Party")}: ${mv.partyName}")
                            }
                            add(dateFormat.format(Date(mv.timestamp)))
                        }.joinToString(" • ")

                        Text(routeInfo, fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                        if (mv.note.isNotBlank()) {
                            Text(mv.note, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

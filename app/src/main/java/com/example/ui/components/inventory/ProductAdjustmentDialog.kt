package com.example.ui.components.inventory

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.model.Product
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseStock
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import java.text.DecimalFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductAdjustmentDialog(
    product: Product,
    warehouses: List<Warehouse> = emptyList(),
    warehouseStocks: List<WarehouseStock> = emptyList(),
    onDismiss: () -> Unit,
    onConfirm: (newPhysicalQuantity: Double, note: String, warehouseId: Long?) -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val decimalFormat = remember { DecimalFormat("#,##0.##") }

    var selectedWarehouseId by remember(warehouses) {
        mutableStateOf(warehouses.firstOrNull { it.isDefault }?.id ?: warehouses.firstOrNull()?.id)
    }
    var warehouseExpanded by remember { mutableStateOf(false) }

    val bookQuantityInSelectedWh by remember(selectedWarehouseId, warehouseStocks, product) {
        derivedStateOf {
            val wId = selectedWarehouseId ?: return@derivedStateOf product.quantity
            val hasRecords = warehouseStocks.any { it.productId == product.id }
            if (hasRecords) {
                warehouseStocks.firstOrNull { it.warehouseId == wId && it.productId == product.id }?.quantity ?: 0.0
            } else {
                val isDef = warehouses.firstOrNull { it.id == wId }?.isDefault == true
                if (isDef) product.quantity else 0.0
            }
        }
    }

    var physicalQtyText by remember(selectedWarehouseId) { mutableStateOf(bookQuantityInSelectedWh.toString()) }
    var note by remember {
        mutableStateOf(AppStrings.tr(isEnglish, "تسوية جرد فعلي للمستودع", "Physical stocktake adjustment"))
    }

    val physicalQty by remember { derivedStateOf { physicalQtyText.toDoubleOrNull() ?: bookQuantityInSelectedWh } }
    val diffQuantity by remember { derivedStateOf { physicalQty - bookQuantityInSelectedWh } }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
                .testTag("product_adjustment_dialog"),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = PrimaryGreen.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Balance,
                                    contentDescription = null,
                                    tint = PrimaryGreen,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Text(
                                text = AppStrings.tr(
                                    isEnglish,
                                    "جرد وتسوية الكمية - [${product.name}]",
                                    "Stock Adjustment - [${product.name}]"
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = AppStrings.tr(
                                    isEnglish,
                                    "الرصيد الدفتري بالمخزن المختار: ${decimalFormat.format(bookQuantityInSelectedWh)} ${product.unit}",
                                    "Book balance in selected warehouse: ${decimalFormat.format(bookQuantityInSelectedWh)} ${product.unit}"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = AppStrings.tr(isEnglish, "إغلاق", "Close"))
                    }
                }

                if (warehouses.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = warehouseExpanded,
                        onExpandedChange = { warehouseExpanded = it }
                    ) {
                        val whName = warehouses.firstOrNull { it.id == selectedWarehouseId }?.name
                            ?: AppStrings.tr(isEnglish, "المخزن الرئيسي", "Main Warehouse")
                        OutlinedTextField(
                            value = whName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(AppStrings.tr(isEnglish, "المخزن المراد جرده", "Warehouse to Count")) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = warehouseExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                            shape = RoundedCornerShape(12.dp)
                        )
                        ExposedDropdownMenu(expanded = warehouseExpanded, onDismissRequest = { warehouseExpanded = false }) {
                            warehouses.forEach { wh ->
                                DropdownMenuItem(
                                    text = { Text(wh.name) },
                                    onClick = {
                                        selectedWarehouseId = wh.id
                                        warehouseExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = physicalQtyText,
                    onValueChange = { physicalQtyText = it },
                    label = {
                        Text(
                            AppStrings.tr(
                                isEnglish,
                                "الكمية الفعلية المعدودة بالنظام الميداني (${product.unit}) *",
                                "Physical Counted Quantity (${product.unit}) *"
                            )
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("physical_qty_input"),
                    shape = RoundedCornerShape(12.dp)
                )

                val diffColor = if (Math.abs(diffQuantity) < 0.001) PrimaryGreen else if (diffQuantity > 0) MoneyIncomeGreen else MoneyExpenseRed
                Surface(
                    color = diffColor.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            AppStrings.tr(isEnglish, "نتيجة الفرق الجردي:", "Count Variance:"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (Math.abs(diffQuantity) < 0.001) {
                                AppStrings.tr(isEnglish, "متطابق 100% (0 ${product.unit}) ✓", "100% Match (0 ${product.unit}) ✓")
                            } else if (diffQuantity > 0) {
                                AppStrings.tr(
                                    isEnglish,
                                    "فائض بمقدار +${decimalFormat.format(diffQuantity)} ${product.unit}",
                                    "Surplus +${decimalFormat.format(diffQuantity)} ${product.unit}"
                                )
                            } else {
                                AppStrings.tr(
                                    isEnglish,
                                    "عجز بمقدار ${decimalFormat.format(diffQuantity)} ${product.unit}",
                                    "Shortage ${decimalFormat.format(diffQuantity)} ${product.unit}"
                                )
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = diffColor
                        )
                    }
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(AppStrings.tr(isEnglish, "سبب التسوية / ملاحظة الجرد", "Adjustment Reason / Note")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel"))
                    }

                    Button(
                        onClick = {
                            onConfirm(physicalQty, note.trim(), selectedWarehouseId)
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1.2f)
                            .testTag("confirm_adjustment_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(AppStrings.tr(isEnglish, "اعتماد الجرد والكمية ⚖️", "Confirm Adjustment ⚖️"), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

package com.example.ui.components.inventory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.Color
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
import com.example.ui.theme.MoneyGold
import com.example.ui.theme.PrimaryGreen
import java.text.DecimalFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WarehouseTransferDialog(
    products: List<Product>,
    warehouses: List<Warehouse>,
    warehouseStocks: List<WarehouseStock>,
    initialProductId: Long? = null,
    onDismiss: () -> Unit,
    onConfirm: (
        productId: Long,
        fromWarehouseId: Long,
        toWarehouseId: Long,
        quantity: Double,
        note: String
    ) -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val decimalFormat = remember { DecimalFormat("#,##0.##") }

    var selectedProduct by remember(products, initialProductId) {
        mutableStateOf(
            products.firstOrNull { it.id == initialProductId } ?: products.firstOrNull()
        )
    }
    var fromWarehouseId by remember(warehouses) {
        mutableStateOf(warehouses.firstOrNull { it.isDefault }?.id ?: warehouses.firstOrNull()?.id)
    }
    var toWarehouseId by remember(warehouses, fromWarehouseId) {
        mutableStateOf(warehouses.firstOrNull { it.id != fromWarehouseId }?.id)
    }
    var quantityText by remember { mutableStateOf("1") }
    var note by remember { mutableStateOf("") }

    var prodExpanded by remember { mutableStateOf(false) }
    var fromExpanded by remember { mutableStateOf(false) }
    var toExpanded by remember { mutableStateOf(false) }

    val availableInSource by remember(selectedProduct, fromWarehouseId, warehouseStocks) {
        derivedStateOf {
            val p = selectedProduct ?: return@derivedStateOf 0.0
            val wId = fromWarehouseId ?: return@derivedStateOf 0.0
            val hasRecords = warehouseStocks.any { it.productId == p.id }
            if (hasRecords) {
                warehouseStocks.firstOrNull { it.warehouseId == wId && it.productId == p.id }?.quantity ?: 0.0
            } else {
                val isDefault = warehouses.firstOrNull { it.id == wId }?.isDefault == true
                if (isDefault) p.quantity else 0.0
            }
        }
    }

    val qty by remember { derivedStateOf { quantityText.toDoubleOrNull() ?: 0.0 } }
    val validTransfer = selectedProduct != null &&
        fromWarehouseId != null &&
        toWarehouseId != null &&
        fromWarehouseId != toWarehouseId &&
        qty > 0.0 &&
        qty <= availableInSource + 1e-6

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("warehouse_transfer_dialog"),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = MoneyGold.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.CompareArrows, contentDescription = null, tint = MoneyGold, modifier = Modifier.size(20.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = AppStrings.tr(isEnglish, "تحويل مخزني بين المستودعات", "Inter-Warehouse Transfer"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = AppStrings.tr(isEnglish, "إغلاق", "Close"))
                    }
                }

                if (warehouses.size < 2 || products.isEmpty()) {
                    Surface(
                        color = MoneyExpenseRed.copy(alpha = 0.1f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (warehouses.size < 2) {
                                AppStrings.tr(isEnglish, "يجب وجود مخزنين على الأقل لإجراء التحويل المخزني.", "At least two warehouses are required for a stock transfer.")
                            } else {
                                AppStrings.tr(isEnglish, "لا توجد أصناف مسجلة للتحويل.", "No products available to transfer.")
                            },
                            color = MoneyExpenseRed,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else {
                    // Product dropdown
                    ExposedDropdownMenuBox(expanded = prodExpanded, onExpandedChange = { prodExpanded = it }) {
                        OutlinedTextField(
                            value = selectedProduct?.name ?: AppStrings.tr(isEnglish, "اختر الصنف", "Select Product"),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(AppStrings.tr(isEnglish, "الصنف المراد نقله", "Product to Transfer")) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = prodExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                            shape = RoundedCornerShape(12.dp)
                        )
                        ExposedDropdownMenu(expanded = prodExpanded, onDismissRequest = { prodExpanded = false }) {
                            products.forEach { prod ->
                                DropdownMenuItem(
                                    text = {
                                        Text("${prod.name} (${AppStrings.tr(isEnglish, "إجمالي", "Total")}: ${decimalFormat.format(prod.quantity)} ${prod.unit})")
                                    },
                                    onClick = {
                                        selectedProduct = prod
                                        prodExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    // Source Warehouse dropdown
                    ExposedDropdownMenuBox(expanded = fromExpanded, onExpandedChange = { fromExpanded = it }) {
                        val name = warehouses.firstOrNull { it.id == fromWarehouseId }?.name ?: AppStrings.tr(isEnglish, "المصدر", "Source")
                        OutlinedTextField(
                            value = "$name (${AppStrings.tr(isEnglish, "المتاح", "Available")}: ${decimalFormat.format(availableInSource)})",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(AppStrings.tr(isEnglish, "من مخزن", "From Warehouse")) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = fromExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                            shape = RoundedCornerShape(12.dp)
                        )
                        ExposedDropdownMenu(expanded = fromExpanded, onDismissRequest = { fromExpanded = false }) {
                            warehouses.forEach { wh ->
                                DropdownMenuItem(
                                    text = { Text(wh.name) },
                                    onClick = {
                                        fromWarehouseId = wh.id
                                        if (toWarehouseId == wh.id) {
                                            toWarehouseId = warehouses.firstOrNull { it.id != wh.id }?.id
                                        }
                                        fromExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    // Target Warehouse dropdown
                    ExposedDropdownMenuBox(expanded = toExpanded, onExpandedChange = { toExpanded = it }) {
                        val name = warehouses.firstOrNull { it.id == toWarehouseId }?.name ?: AppStrings.tr(isEnglish, "الوجهة", "Destination")
                        OutlinedTextField(
                            value = name,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(AppStrings.tr(isEnglish, "إلى مخزن", "To Warehouse")) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = toExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                            shape = RoundedCornerShape(12.dp)
                        )
                        ExposedDropdownMenu(expanded = toExpanded, onDismissRequest = { toExpanded = false }) {
                            warehouses.filter { it.id != fromWarehouseId }.forEach { wh ->
                                DropdownMenuItem(
                                    text = { Text(wh.name) },
                                    onClick = {
                                        toWarehouseId = wh.id
                                        toExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    val defaultUnitLabel = AppStrings.tr(isEnglish, "حبة", "pcs")
                    OutlinedTextField(
                        value = quantityText,
                        onValueChange = { quantityText = it },
                        label = { Text("${AppStrings.tr(isEnglish, "الكمية المحولة", "Transfer Qty")} (${selectedProduct?.unit ?: defaultUnitLabel}) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("transfer_quantity_input"),
                        shape = RoundedCornerShape(12.dp)
                    )

                    if (qty > availableInSource + 1e-6) {
                        Text(
                            text = AppStrings.tr(
                                isEnglish,
                                "⚠️ الكمية المطلوبة تتجاوز الرصيد المتاح بالمخزن المصدر (${decimalFormat.format(availableInSource)})",
                                "⚠️ Requested quantity exceeds available stock in source warehouse (${decimalFormat.format(availableInSource)})"
                            ),
                            fontSize = 11.sp,
                            color = MoneyExpenseRed
                        )
                    }

                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text(AppStrings.tr(isEnglish, "ملاحظة التحويل (اختياري)", "Transfer Note (Optional)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                }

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
                            val prodId = selectedProduct?.id ?: return@Button
                            val fromId = fromWarehouseId ?: return@Button
                            val toId = toWarehouseId ?: return@Button
                            onConfirm(prodId, fromId, toId, qty, note.trim())
                            onDismiss()
                        },
                        enabled = validTransfer,
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen),
                        modifier = Modifier
                            .weight(1.2f)
                            .testTag("confirm_warehouse_transfer_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(AppStrings.tr(isEnglish, "تنفيذ التحويل", "Execute Transfer"), fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        }
    }
}

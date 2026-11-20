package com.example.ui.components.inventory

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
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
import com.example.data.model.CashBox
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.Product
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseStock
import com.example.ui.theme.MoneyIncomeGreen
import java.text.DecimalFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductSaleDialog(
    product: Product,
    parties: List<Party>,
    cashBoxes: List<CashBox>,
    warehouses: List<Warehouse> = emptyList(),
    warehouseStocks: List<WarehouseStock> = emptyList(),
    currencySymbol: String = "ر.س",
    onDismiss: () -> Unit,
    onConfirm: (
        quantity: Double,
        unitPrice: Double,
        partyId: Long?,
        cashBoxId: Long?,
        isCash: Boolean,
        note: String,
        warehouseId: Long?
    ) -> Unit
) {
    val decimalFormat = remember { DecimalFormat("#,##0.##") }

    var quantityText by remember { mutableStateOf("1") }
    var priceText by remember { mutableStateOf(product.sellingPrice.toString()) }
    var isCash by remember { mutableStateOf(true) }

    val customers = remember(parties) { parties.filter { it.type == PartyType.CUSTOMER } }
    var selectedPartyId by remember { mutableStateOf<Long?>(customers.firstOrNull()?.id) }
    var selectedBoxId by remember { mutableStateOf<Long?>(cashBoxes.firstOrNull { it.isDefault }?.id ?: cashBoxes.firstOrNull()?.id) }
    var selectedWarehouseId by remember(warehouses) {
        mutableStateOf(warehouses.firstOrNull { it.isDefault }?.id ?: warehouses.firstOrNull()?.id)
    }
    var note by remember { mutableStateOf("بيع ${product.name}") }

    var partyMenuExpanded by remember { mutableStateOf(false) }
    var boxMenuExpanded by remember { mutableStateOf(false) }
    var warehouseMenuExpanded by remember { mutableStateOf(false) }

    val availableInWh by remember(selectedWarehouseId, warehouseStocks, product) {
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

    val quantity by remember { derivedStateOf { quantityText.toDoubleOrNull() ?: 0.0 } }
    val unitPrice by remember { derivedStateOf { priceText.toDoubleOrNull() ?: 0.0 } }
    val totalInvoiceAmount by remember { derivedStateOf { quantity * unitPrice } }
    val cogsAmount by remember { derivedStateOf { quantity * product.costPrice } }
    val estimatedProfit by remember { derivedStateOf { totalInvoiceAmount - cogsAmount } }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
                .testTag("product_sale_dialog"),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = MoneyIncomeGreen.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.ShoppingCart,
                                    contentDescription = null,
                                    tint = MoneyIncomeGreen,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "تسجيل فاتورة بيع - [${product.name}]",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "المتاح بالمخزن المختار: ${decimalFormat.format(availableInWh)} ${product.unit} (الإجمالي: ${decimalFormat.format(product.quantity)})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق")
                    }
                }

                if (warehouses.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = warehouseMenuExpanded,
                        onExpandedChange = { warehouseMenuExpanded = it }
                    ) {
                        val whName = warehouses.firstOrNull { it.id == selectedWarehouseId }?.name ?: "المخزن الرئيسي"
                        OutlinedTextField(
                            value = whName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("الصرف من مخزن") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = warehouseMenuExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                            shape = RoundedCornerShape(12.dp)
                        )
                        ExposedDropdownMenu(
                            expanded = warehouseMenuExpanded,
                            onDismissRequest = { warehouseMenuExpanded = false }
                        ) {
                            warehouses.forEach { wh ->
                                DropdownMenuItem(
                                    text = { Text(wh.name) },
                                    onClick = {
                                        selectedWarehouseId = wh.id
                                        warehouseMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Payment Type Toggle (نقدي vs آجل)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = isCash,
                        onClick = { isCash = true },
                        label = { Text("بيع نقدي (قبض)", fontWeight = FontWeight.Bold) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = !isCash,
                        onClick = { isCash = false },
                        label = { Text("بيع آجل (على الحساب)", fontWeight = FontWeight.Bold) },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Quantity & Unit Price
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = quantityText,
                        onValueChange = { quantityText = it },
                        label = { Text("الكمية المباعة (${product.unit}) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sale_quantity_input"),
                        shape = RoundedCornerShape(12.dp)
                    )

                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = { Text("سعر البيع للوحدة ($currencySymbol)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sale_price_input"),
                        shape = RoundedCornerShape(12.dp)
                    )
                }

                // Total Invoice Summary Card
                Surface(
                    color = MoneyIncomeGreen.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("إجمالي قيمة الفاتورة:", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "${decimalFormat.format(totalInvoiceAmount)} $currencySymbol",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MoneyIncomeGreen
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("ربح الفاتورة التقديري:", fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                            Text(
                                "+${decimalFormat.format(estimatedProfit)} $currencySymbol",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MoneyIncomeGreen
                            )
                        }
                    }
                }

                // Select Customer (Party)
                if (customers.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = partyMenuExpanded,
                        onExpandedChange = { partyMenuExpanded = it }
                    ) {
                        val partyName = customers.firstOrNull { it.id == selectedPartyId }?.name ?: "بدون تحديد عميل (عميل عام)"
                        OutlinedTextField(
                            value = partyName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(if (!isCash) "العميل (مطلوب للبيع الآجل) *" else "العميل (اختياري)") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = partyMenuExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                            shape = RoundedCornerShape(12.dp)
                        )

                        ExposedDropdownMenu(
                            expanded = partyMenuExpanded,
                            onDismissRequest = { partyMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("بدون تحديد عميل (عميل عام)") },
                                onClick = {
                                    selectedPartyId = null
                                    partyMenuExpanded = false
                                }
                            )
                            customers.forEach { customer ->
                                DropdownMenuItem(
                                    text = { Text("${customer.name} (رصيده: ${decimalFormat.format(customer.balance)} $currencySymbol)") },
                                    onClick = {
                                        selectedPartyId = customer.id
                                        partyMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Select Cash Box (if cash sale)
                if (isCash && cashBoxes.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = boxMenuExpanded,
                        onExpandedChange = { boxMenuExpanded = it }
                    ) {
                        val boxName = cashBoxes.firstOrNull { it.id == selectedBoxId }?.name ?: "الصندوق الرئيسي"
                        OutlinedTextField(
                            value = boxName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("الصندوق / الخزينة المستلمة للبيع النقدي") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = boxMenuExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                            shape = RoundedCornerShape(12.dp)
                        )

                        ExposedDropdownMenu(
                            expanded = boxMenuExpanded,
                            onDismissRequest = { boxMenuExpanded = false }
                        ) {
                            cashBoxes.forEach { box ->
                                DropdownMenuItem(
                                    text = { Text("${box.name} (رصيده: ${decimalFormat.format(box.balance)} $currencySymbol)") },
                                    onClick = {
                                        selectedBoxId = box.id
                                        boxMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Note
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("ملاحظة / البيان") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("إلغاء")
                    }

                    Button(
                        onClick = {
                            if (quantity > 0 && unitPrice > 0) {
                                onConfirm(quantity, unitPrice, selectedPartyId, if (isCash) selectedBoxId else null, isCash, note.trim(), selectedWarehouseId)
                                onDismiss()
                            }
                        },
                        modifier = Modifier
                            .weight(1.2f)
                            .testTag("confirm_sale_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MoneyIncomeGreen),
                        enabled = quantity > 0 && unitPrice > 0 && (isCash || selectedPartyId != null)
                    ) {
                        Text("إتمام البيع 🛒", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

package com.example.ui.components.inventory

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.model.Product
import com.example.data.model.Warehouse
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import java.text.DecimalFormat

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AddEditProductDialog(
    productToEdit: Product? = null,
    warehouses: List<Warehouse> = emptyList(),
    currencySymbol: String = "ر.س",
    onDismiss: () -> Unit,
    onConfirm: (
        name: String,
        sku: String,
        unit: String,
        costPrice: Double,
        sellingPrice: Double,
        quantity: Double,
        minAlertQuantity: Double,
        category: String,
        note: String,
        warehouseId: Long?
    ) -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val decimalFormat = remember { DecimalFormat("#,##0.##") }

    val defaultUnit = AppStrings.tr(isEnglish, "حبة", "Piece")
    val defaultCategory = AppStrings.tr(isEnglish, "عام", "General")

    var name by remember { mutableStateOf(productToEdit?.name ?: "") }
    var sku by remember { mutableStateOf(productToEdit?.sku ?: "") }
    var unit by remember { mutableStateOf(productToEdit?.unit ?: defaultUnit) }
    var costPriceText by remember { mutableStateOf(productToEdit?.costPrice?.toString() ?: "") }
    var sellingPriceText by remember { mutableStateOf(productToEdit?.sellingPrice?.toString() ?: "") }
    var quantityText by remember { mutableStateOf(productToEdit?.quantity?.toString() ?: "10") }
    var minAlertText by remember { mutableStateOf(productToEdit?.minAlertQuantity?.toString() ?: "5") }
    var category by remember { mutableStateOf(productToEdit?.category ?: defaultCategory) }
    var note by remember { mutableStateOf(productToEdit?.note ?: "") }
    var selectedWarehouseId by remember(warehouses) {
        mutableStateOf(warehouses.firstOrNull { it.isDefault }?.id ?: warehouses.firstOrNull()?.id)
    }
    var warehouseExpanded by remember { mutableStateOf(false) }

    val costPrice by remember { derivedStateOf { costPriceText.toDoubleOrNull() ?: 0.0 } }
    val sellingPrice by remember { derivedStateOf { sellingPriceText.toDoubleOrNull() ?: 0.0 } }
    val quantity by remember { derivedStateOf { quantityText.toDoubleOrNull() ?: 0.0 } }
    val minAlertQty by remember { derivedStateOf { minAlertText.toDoubleOrNull() ?: 5.0 } }

    val profitMarginPercent by remember {
        derivedStateOf {
            if (costPrice > 0) ((sellingPrice - costPrice) / costPrice) * 100.0 else 0.0
        }
    }

    val presetUnits = remember(isEnglish) {
        if (isEnglish) listOf("Piece", "Carton", "Kg", "Box", "Pack", "Liter", "Meter", "Set")
        else listOf("حبة", "كرتون", "كيلو", "علبة", "طرد", "لتر", "متر", "طقم")
    }
    val presetCategories = remember(isEnglish) {
        if (isEnglish) listOf("General", "Groceries", "Spices", "Electronics", "Homeware", "Spare Parts")
        else listOf("عام", "مواد غذائية", "توابل وبهارات", "إلكترونيات", "أدوات منزلية", "قطع غيار")
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
                .testTag("add_edit_product_dialog"),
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
                // Dialog Header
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
                                    imageVector = Icons.Default.Inventory2,
                                    contentDescription = null,
                                    tint = PrimaryGreen,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (productToEdit != null) {
                                AppStrings.tr(isEnglish, "تعديل صنف مخزني", "Edit Inventory Item")
                            } else {
                                AppStrings.tr(isEnglish, "إضافة صنف جديد للمخزون", "Add New Product")
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = AppStrings.tr(isEnglish, "إغلاق", "Close"))
                    }
                }

                // Name & SKU
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(AppStrings.tr(isEnglish, "اسم المنتج / الصنف *", "Product Name *")) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_name_input"),
                    shape = RoundedCornerShape(12.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = sku,
                        onValueChange = { sku = it },
                        label = { Text(AppStrings.tr(isEnglish, "رمز كود/باركود (SKU)", "SKU / Barcode")) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("product_sku_input"),
                        shape = RoundedCornerShape(12.dp)
                    )

                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        label = { Text(AppStrings.tr(isEnglish, "الوحدة", "Unit")) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("product_unit_input"),
                        shape = RoundedCornerShape(12.dp)
                    )
                }

                // Preset Units Choice Chips
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    presetUnits.forEach { u ->
                        FilterChip(
                            selected = unit == u,
                            onClick = { unit = u },
                            label = { Text(u, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PrimaryGreen.copy(alpha = 0.2f),
                                selectedLabelColor = PrimaryGreen
                            )
                        )
                    }
                }

                // Cost Price & Selling Price
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = costPriceText,
                        onValueChange = { costPriceText = it },
                        label = { Text(AppStrings.tr(isEnglish, "سعر التكلفة ($currencySymbol) *", "Cost Price ($currencySymbol) *")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("product_cost_price_input"),
                        shape = RoundedCornerShape(12.dp)
                    )

                    OutlinedTextField(
                        value = sellingPriceText,
                        onValueChange = { sellingPriceText = it },
                        label = { Text(AppStrings.tr(isEnglish, "سعر البيع ($currencySymbol) *", "Selling Price ($currencySymbol) *")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("product_selling_price_input"),
                        shape = RoundedCornerShape(12.dp)
                    )
                }

                // Live Profit Margin Card
                if (costPrice > 0 && sellingPrice > 0) {
                    Surface(
                        color = MoneyIncomeGreen.copy(alpha = 0.1f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = AppStrings.tr(isEnglish, "هامش الربح المتوقع للقطعة:", "Estimated Unit Margin:"),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "+${decimalFormat.format(sellingPrice - costPrice)} $currencySymbol (${decimalFormat.format(profitMarginPercent)}%)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MoneyIncomeGreen
                            )
                        }
                    }
                }

                // Initial Quantity & Min Alert Quantity
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = quantityText,
                        onValueChange = { quantityText = it },
                        label = { Text(AppStrings.tr(isEnglish, "الكمية المتوفرة حالياً", "Initial / Available Qty")) },
                        enabled = productToEdit == null, // Quantity updated via sale/purchase or adjustment if editing
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("product_quantity_input"),
                        shape = RoundedCornerShape(12.dp)
                    )

                    OutlinedTextField(
                        value = minAlertText,
                        onValueChange = { minAlertText = it },
                        label = { Text(AppStrings.tr(isEnglish, "حد التنبيه بالنواقص", "Low Stock Alert")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("product_minalert_input"),
                        shape = RoundedCornerShape(12.dp)
                    )
                }

                if (productToEdit == null && warehouses.isNotEmpty()) {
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
                            label = { Text(AppStrings.tr(isEnglish, "المخزن المستلم للرصيد الافتتاحي", "Opening Stock Warehouse")) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = warehouseExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                            shape = RoundedCornerShape(12.dp)
                        )
                        ExposedDropdownMenu(
                            expanded = warehouseExpanded,
                            onDismissRequest = { warehouseExpanded = false }
                        ) {
                            warehouses.forEach { wh ->
                                DropdownMenuItem(
                                    text = {
                                        val defTag = if (wh.isDefault) AppStrings.tr(isEnglish, " (الافتراضي)", " (Default)") else ""
                                        Text("${wh.name}$defTag")
                                    },
                                    onClick = {
                                        selectedWarehouseId = wh.id
                                        warehouseExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Category Selection
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text(AppStrings.tr(isEnglish, "التصنيف", "Category")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    presetCategories.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat, fontSize = 11.sp) }
                        )
                    }
                }

                // Note
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(AppStrings.tr(isEnglish, "ملاحظات / وصف الصنف", "Notes / Description")) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Action Buttons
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
                            if (name.isNotBlank() && sellingPrice > 0) {
                                onConfirm(
                                    name.trim(),
                                    sku.trim(),
                                    unit.trim().ifBlank { defaultUnit },
                                    costPrice,
                                    sellingPrice,
                                    quantity,
                                    minAlertQty,
                                    category.trim().ifBlank { defaultCategory },
                                    note.trim(),
                                    selectedWarehouseId
                                )
                                onDismiss()
                            }
                        },
                        modifier = Modifier
                            .weight(1.2f)
                            .testTag("save_product_button"),
                        shape = RoundedCornerShape(12.dp),
                        enabled = name.isNotBlank() && sellingPrice > 0
                    ) {
                        Text(
                            text = if (productToEdit != null) {
                                AppStrings.tr(isEnglish, "حفظ التعديلات", "Save Changes")
                            } else {
                                AppStrings.tr(isEnglish, "إضافة للمخزون", "Add to Stock")
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

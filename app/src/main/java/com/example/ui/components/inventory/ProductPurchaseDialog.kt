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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocalShipping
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
import com.example.data.model.ReferenceNumberUtils
import com.example.data.model.Warehouse
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.PrimaryGreen
import java.text.DecimalFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductPurchaseDialog(
    product: Product,
    parties: List<Party>,
    cashBoxes: List<CashBox>,
    warehouses: List<Warehouse> = emptyList(),
    currencySymbol: String = "ر.ي",
    onDismiss: () -> Unit,
    onConfirm: (
        quantity: Double,
        purchaseCost: Double,
        partyId: Long?,
        cashBoxId: Long?,
        isCash: Boolean,
        note: String,
        warehouseId: Long?,
        referenceNumber: String
    ) -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val decimalFormat = remember { DecimalFormat("#,##0.##") }

    var quantityText by remember { mutableStateOf("10") }
    var costText by remember { mutableStateOf(product.costPrice.toString()) }
    var isCash by remember { mutableStateOf(true) }

    val suppliers = remember(parties) { parties.filter { it.type == PartyType.SUPPLIER } }
    var selectedPartyId by remember { mutableStateOf<Long?>(suppliers.firstOrNull()?.id) }
    var selectedBoxId by remember { mutableStateOf<Long?>(cashBoxes.firstOrNull { it.isDefault }?.id ?: cashBoxes.firstOrNull()?.id) }
    var selectedWarehouseId by remember(warehouses) {
        mutableStateOf(warehouses.firstOrNull { it.isDefault }?.id ?: warehouses.firstOrNull()?.id)
    }
    var referenceNumber by remember { mutableStateOf("") }
    var note by remember(isEnglish) { mutableStateOf(AppStrings.tr(isEnglish, "توريد شحنة ${product.name}", "Purchase of ${product.name}")) }

    var partyMenuExpanded by remember { mutableStateOf(false) }
    var boxMenuExpanded by remember { mutableStateOf(false) }
    var warehouseMenuExpanded by remember { mutableStateOf(false) }

    val quantity by remember { derivedStateOf { quantityText.toDoubleOrNull() ?: 0.0 } }
    val purchaseCost by remember { derivedStateOf { costText.toDoubleOrNull() ?: 0.0 } }
    val totalBillAmount by remember { derivedStateOf { quantity * purchaseCost } }

    val newQty by remember { derivedStateOf { product.quantity + quantity } }
    val newWeightedCost by remember {
        derivedStateOf {
            val currVal = product.quantity * product.costPrice
            val addedVal = quantity * purchaseCost
            if (newQty > 0) (currVal + addedVal) / newQty else purchaseCost
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
                .testTag("product_purchase_dialog"),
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
                            color = MoneyExpenseRed.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.LocalShipping,
                                    contentDescription = null,
                                    tint = MoneyExpenseRed,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = AppStrings.tr(isEnglish, "تسجيل فاتورة شراء وتوريد - [${product.name}]", "Purchase Invoice - [${product.name}]"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = AppStrings.tr(
                                    isEnglish,
                                    "المخزون الحالي: ${decimalFormat.format(product.quantity)} ${product.unit} (التكلفة: ${decimalFormat.format(product.costPrice)} $currencySymbol)",
                                    "Current stock: ${decimalFormat.format(product.quantity)} ${product.unit} (Cost: ${decimalFormat.format(product.costPrice)} $currencySymbol)"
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
                        expanded = warehouseMenuExpanded,
                        onExpandedChange = { warehouseMenuExpanded = it }
                    ) {
                        val whName = warehouses.firstOrNull { it.id == selectedWarehouseId }?.name
                            ?: AppStrings.tr(isEnglish, "المخزن الرئيسي", "Main Warehouse")
                        OutlinedTextField(
                            value = whName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(AppStrings.tr(isEnglish, "التوريد إلى مخزن", "Receive into Warehouse")) },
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

                // Payment Type Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = isCash,
                        onClick = { isCash = true },
                        label = { Text(AppStrings.tr(isEnglish, "شراء نقدي (دفع)", "Cash Purchase"), fontWeight = FontWeight.Bold) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = !isCash,
                        onClick = { isCash = false },
                        label = { Text(AppStrings.tr(isEnglish, "شراء آجل (دين للمورد)", "Credit Purchase"), fontWeight = FontWeight.Bold) },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Quantity & Unit Purchase Cost
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = quantityText,
                        onValueChange = { quantityText = it },
                        label = { Text("${AppStrings.tr(isEnglish, "الكمية المشتراة", "Qty Purchased")} (${product.unit}) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("purchase_quantity_input"),
                        shape = RoundedCornerShape(12.dp)
                    )

                    OutlinedTextField(
                        value = costText,
                        onValueChange = { costText = it },
                        label = { Text("${AppStrings.tr(isEnglish, "سعر تكلفة الشراء للوحدة", "Unit Cost")} ($currencySymbol)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("purchase_cost_input"),
                        shape = RoundedCornerShape(12.dp)
                    )
                }

                // Total Purchase Bill & New Weighted Cost Preview Card
                Surface(
                    color = MoneyExpenseRed.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(AppStrings.tr(isEnglish, "إجمالي قيمة المشتريات:", "Total Purchase Amount:"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "${decimalFormat.format(totalBillAmount)} $currencySymbol",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MoneyExpenseRed
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(AppStrings.tr(isEnglish, "متوسط التكلفة المرجح الجديد الصنف:", "New Weighted Avg Cost:"), fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                            Text(
                                "${decimalFormat.format(newWeightedCost)} $currencySymbol",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryGreen
                            )
                        }
                    }
                }

                // Select Supplier (Party)
                if (suppliers.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = partyMenuExpanded,
                        onExpandedChange = { partyMenuExpanded = it }
                    ) {
                        val partyName = suppliers.firstOrNull { it.id == selectedPartyId }?.name
                            ?: AppStrings.tr(isEnglish, "بدون تحديد مورد (مورد عام)", "General Supplier")
                        OutlinedTextField(
                            value = partyName,
                            onValueChange = {},
                            readOnly = true,
                            label = {
                                Text(
                                    if (!isCash) AppStrings.tr(isEnglish, "المورد (مطلوب للشراء الآجل) *", "Supplier (Required for Credit) *")
                                    else AppStrings.tr(isEnglish, "المورد (اختياري)", "Supplier (Optional)")
                                )
                            },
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
                                text = { Text(AppStrings.tr(isEnglish, "بدون تحديد مورد (مورد عام)", "General Supplier")) },
                                onClick = {
                                    selectedPartyId = null
                                    partyMenuExpanded = false
                                }
                            )
                            suppliers.forEach { supplier ->
                                val balStr = AppStrings.tr(isEnglish, "رصيد مستحقاته", "Payable")
                                DropdownMenuItem(
                                    text = { Text("${supplier.name} ($balStr: ${decimalFormat.format(supplier.balance)} $currencySymbol)") },
                                    onClick = {
                                        selectedPartyId = supplier.id
                                        partyMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Select Cash Box (if cash purchase)
                if (isCash && cashBoxes.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = boxMenuExpanded,
                        onExpandedChange = { boxMenuExpanded = it }
                    ) {
                        val boxName = cashBoxes.firstOrNull { it.id == selectedBoxId }?.name
                            ?: AppStrings.tr(isEnglish, "الصندوق الرئيسي", "Main Cash Box")
                        OutlinedTextField(
                            value = boxName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(AppStrings.tr(isEnglish, "الصندوق / الخزينة المستخدمة للدفع النقدي", "Paying Cash Box")) },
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
                                val balStr = AppStrings.tr(isEnglish, "رصيده", "Bal")
                                DropdownMenuItem(
                                    text = { Text("${box.name} ($balStr: ${decimalFormat.format(box.balance)} $currencySymbol)") },
                                    onClick = {
                                        selectedBoxId = box.id
                                        boxMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Paper Reference Number
                OutlinedTextField(
                    value = referenceNumber,
                    onValueChange = { referenceNumber = it },
                    label = { Text(AppStrings.referenceLabel(isEnglish)) },
                    placeholder = { Text(AppStrings.referencePlaceholder(isEnglish)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("purchase_reference_number_input"),
                    shape = RoundedCornerShape(12.dp)
                )

                // Note
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(AppStrings.tr(isEnglish, "ملاحظة / البيان", "Note / Description")) },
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
                        Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel"))
                    }

                    Button(
                        onClick = {
                            if (quantity > 0 && purchaseCost > 0) {
                                onConfirm(
                                    quantity,
                                    purchaseCost,
                                    selectedPartyId,
                                    if (isCash) selectedBoxId else null,
                                    isCash,
                                    note.trim(),
                                    selectedWarehouseId,
                                    ReferenceNumberUtils.normalizeReference(referenceNumber)
                                )
                                onDismiss()
                            }
                        },
                        modifier = Modifier
                            .weight(1.2f)
                            .testTag("confirm_purchase_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MoneyExpenseRed),
                        enabled = quantity > 0 && purchaseCost > 0 && (isCash || selectedPartyId != null)
                    ) {
                        Text(AppStrings.tr(isEnglish, "إتمام الشراء والزيادة 📦", "Complete Purchase 📦"), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

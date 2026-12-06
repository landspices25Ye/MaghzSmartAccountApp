package com.example.ui.components.commerce

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableStateListOf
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
import com.example.data.model.InvoiceLineDraft
import com.example.data.model.InvoiceType
import com.example.data.model.InvoiceWithLines
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.PaymentStatus
import com.example.data.model.Product
import com.example.data.model.ReferenceNumberUtils
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseStock
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.localization.displayTitle
import com.example.ui.theme.MoneyDebtBlue
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import java.text.DecimalFormat

private enum class InvoicePayMode(val titleAr: String, val titleEn: String) {
    CASH("نقدي بالكامل", "Full Cash"),
    CREDIT("آجل على الحساب", "On Credit"),
    PARTIAL("دفع جزئي", "Partial Payment")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CreateInvoiceDialog(
    invoiceType: InvoiceType,
    products: List<Product>,
    warehouses: List<Warehouse>,
    warehouseStocks: List<WarehouseStock>,
    parties: List<Party>,
    cashBoxes: List<CashBox>,
    currencySymbol: String = "ر.ي",
    initialInvoice: InvoiceWithLines? = null,
    onDismiss: () -> Unit,
    onConfirm: (
        lines: List<InvoiceLineDraft>,
        warehouseId: Long?,
        partyId: Long?,
        cashBoxId: Long?,
        discount: Double,
        paidAmount: Double?,
        isCash: Boolean,
        note: String,
        referenceNumber: String
    ) -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val isEditMode = initialInvoice != null
    val effectiveType = initialInvoice?.invoice?.type ?: invoiceType
    val isSale = effectiveType == InvoiceType.SALE
    val accentColor = if (isSale) MoneyIncomeGreen else Color(0xFF0284C7)
    val decimalFormat = remember { DecimalFormat("#,##0.##") }

    fun formatInputNum(v: Double): String {
        return if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()
    }

    val relevantParties = remember(parties, isSale) {
        parties.filter { it.type == if (isSale) PartyType.CUSTOMER else PartyType.SUPPLIER }
    }

    val editKey = initialInvoice?.invoice?.id ?: -1L
    var selectedWarehouseId by remember(editKey, warehouses) {
        mutableStateOf(
            initialInvoice?.invoice?.warehouseId
                ?: warehouses.firstOrNull { it.isDefault }?.id
                ?: warehouses.firstOrNull()?.id
        )
    }
    var selectedPartyId by remember(editKey) { mutableStateOf(initialInvoice?.invoice?.partyId) }
    var selectedCashBoxId by remember(editKey, cashBoxes) {
        mutableStateOf(
            initialInvoice?.invoice?.cashBoxId
                ?: cashBoxes.firstOrNull { it.isDefault }?.id
                ?: cashBoxes.firstOrNull()?.id
        )
    }

    var payMode by remember(editKey) {
        mutableStateOf(
            when (initialInvoice?.invoice?.paymentStatus) {
                PaymentStatus.CASH -> InvoicePayMode.CASH
                PaymentStatus.CREDIT -> InvoicePayMode.CREDIT
                PaymentStatus.PARTIAL -> InvoicePayMode.PARTIAL
                null -> InvoicePayMode.CASH
            }
        )
    }
    var discountText by remember(editKey) {
        mutableStateOf(initialInvoice?.invoice?.discount?.let { formatInputNum(it) } ?: "0")
    }
    var paidAmountText by remember(editKey) {
        mutableStateOf(
            if (initialInvoice?.invoice?.paymentStatus == PaymentStatus.PARTIAL) {
                formatInputNum(initialInvoice.invoice.paidAmount)
            } else ""
        )
    }
    var referenceNumber by remember(editKey) { mutableStateOf(initialInvoice?.invoice?.referenceNumber ?: "") }
    var note by remember(editKey) { mutableStateOf(initialInvoice?.invoice?.note ?: "") }

    // Line builder state
    var editingLineIndex by remember(editKey) { mutableStateOf<Int?>(null) }
    var selectedProduct by remember(editKey, products) {
        mutableStateOf(
            initialInvoice?.lines?.firstOrNull()?.let { firstLine ->
                products.firstOrNull { it.id == firstLine.productId }
            } ?: products.firstOrNull()
        )
    }
    var lineQtyText by remember(editKey) { mutableStateOf("1") }
    var linePriceText by remember(editKey) {
        mutableStateOf(
            selectedProduct?.let {
                if (isSale) it.sellingPrice.toString() else it.costPrice.toString()
            } ?: ""
        )
    }

    val addedLines = remember(editKey) {
        mutableStateListOf<InvoiceLineDraft>().apply {
            initialInvoice?.lines?.forEach { line ->
                add(
                    InvoiceLineDraft(
                        productId = line.productId,
                        productName = line.productName,
                        unit = line.unit,
                        quantity = line.quantity,
                        unitPrice = line.unitPrice
                    )
                )
            }
        }
    }

    var warehouseExpanded by remember { mutableStateOf(false) }
    var productExpanded by remember { mutableStateOf(false) }
    var partyExpanded by remember { mutableStateOf(false) }
    var boxExpanded by remember { mutableStateOf(false) }

    fun getStockInSelectedWarehouse(product: Product): Double {
        val wId = selectedWarehouseId ?: return product.quantity
        val hasWarehouseRecords = warehouseStocks.any { it.productId == product.id }
        return if (hasWarehouseRecords) {
            warehouseStocks.firstOrNull { it.warehouseId == wId && it.productId == product.id }?.quantity ?: 0.0
        } else {
            val isDefaultWh = warehouses.firstOrNull { it.id == wId }?.isDefault == true
            if (isDefaultWh) product.quantity else 0.0
        }
    }

    val draftQty by remember { derivedStateOf { lineQtyText.toDoubleOrNull() ?: 0.0 } }
    val draftPrice by remember { derivedStateOf { linePriceText.toDoubleOrNull() ?: 0.0 } }

    // If user hasn't clicked "Add line" yet, include current valid line seamlessly on submit
    val effectiveLines by remember {
        derivedStateOf {
            if (addedLines.isNotEmpty()) {
                addedLines.toList()
            } else {
                val p = selectedProduct
                if (p != null && draftQty > 0 && draftPrice > 0) {
                    listOf(InvoiceLineDraft(p.id, p.name, p.unit, draftQty, draftPrice))
                } else emptyList()
            }
        }
    }

    val subtotal by remember { derivedStateOf { effectiveLines.sumOf { it.lineTotal } } }
    val discount by remember { derivedStateOf { (discountText.toDoubleOrNull() ?: 0.0).coerceIn(0.0, subtotal) } }
    val netTotal by remember { derivedStateOf { (subtotal - discount).coerceAtLeast(0.0) } }
    val paidValue by remember {
        derivedStateOf {
            when (payMode) {
                InvoicePayMode.CASH -> netTotal
                InvoicePayMode.CREDIT -> 0.0
                InvoicePayMode.PARTIAL -> (paidAmountText.toDoubleOrNull() ?: 0.0).coerceIn(0.0, netTotal)
            }
        }
    }
    val remainingValue by remember { derivedStateOf { (netTotal - paidValue).coerceAtLeast(0.0) } }

    val estimatedCogs by remember {
        derivedStateOf {
            effectiveLines.sumOf { line ->
                val cost = products.firstOrNull { it.id == line.productId }?.costPrice ?: 0.0
                cost * line.quantity
            }
        }
    }

    val requiresParty = payMode != InvoicePayMode.CASH
    val canSubmit = effectiveLines.isNotEmpty() &&
        (!requiresParty || selectedPartyId != null) &&
        (paidValue <= 0.0 || selectedCashBoxId != null)

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .testTag("create_invoice_dialog"),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = accentColor.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isSale) Icons.Default.Receipt else Icons.Default.LocalShipping,
                                    contentDescription = invoiceType.displayTitle(isEnglish),
                                    tint = accentColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            val invNum = initialInvoice?.invoice?.invoiceNumber.orEmpty()
                            Text(
                                text = when {
                                    isEditMode && isSale -> AppStrings.tr(isEnglish, "تعديل فاتورة مبيعات ($invNum)", "Edit Sales Invoice ($invNum)")
                                    isEditMode && !isSale -> AppStrings.tr(isEnglish, "تعديل فاتورة مشتريات ($invNum)", "Edit Purchase Invoice ($invNum)")
                                    isSale -> AppStrings.tr(isEnglish, "إنشاء فاتورة مبيعات جديدة", "Create New Sales Invoice")
                                    else -> AppStrings.tr(isEnglish, "إنشاء فاتورة مشتريات وتوريد", "Create New Purchase Invoice")
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isEditMode) {
                                    AppStrings.tr(isEnglish, "تحديث البنود وإعادة احتساب المخزون والقيود تلقائياً", "Update items • Auto stock & ledger recalculation")
                                } else {
                                    AppStrings.tr(isEnglish, "متعددة الأصناف • قيود آلية وتحديث المخزن", "Multi-item • Auto ledger & stock update")
                                },
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = AppStrings.tr(isEnglish, "إغلاق", "Close"))
                    }
                }

                // Warehouse Selector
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
                            label = {
                                Text(
                                    if (isSale) AppStrings.tr(isEnglish, "الصرف من مخزن", "Issue from Warehouse")
                                    else AppStrings.tr(isEnglish, "التوريد إلى مخزن", "Receive into Warehouse")
                                )
                            },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = warehouseExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .testTag("invoice_warehouse_dropdown"),
                            shape = RoundedCornerShape(12.dp)
                        )
                        ExposedDropdownMenu(
                            expanded = warehouseExpanded,
                            onDismissRequest = { warehouseExpanded = false }
                        ) {
                            warehouses.forEach { wh ->
                                val defStr = AppStrings.tr(isEnglish, " (الافتراضي)", " (Default)")
                                DropdownMenuItem(
                                    text = { Text("${wh.name}${if (wh.isDefault) defStr else ""}") },
                                    onClick = {
                                        selectedWarehouseId = wh.id
                                        warehouseExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Line Item Builder Section
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = AppStrings.tr(isEnglish, "إضافة أصناف الفاتورة (${addedLines.size} مضاف)", "Invoice Items (${addedLines.size} added)"),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )

                        if (products.isEmpty()) {
                            Text(
                                text = AppStrings.tr(
                                    isEnglish,
                                    "لا توجد أصناف مخزنية مسجلة بعد. أضف أصنافاً من تبويب المخازن أو عبر المساعد الذكي.",
                                    "No products registered yet. Add items in Stock tab or via AI Assistant."
                                ),
                                fontSize = 12.sp,
                                color = MoneyExpenseRed
                            )
                        } else {
                            ExposedDropdownMenuBox(
                                expanded = productExpanded,
                                onExpandedChange = { productExpanded = it }
                            ) {
                                val currentProd = selectedProduct
                                val stockLabel = currentProd?.let {
                                    " (${AppStrings.tr(isEnglish, "متاح بالمخزن", "In Stock")}: ${decimalFormat.format(getStockInSelectedWarehouse(it))} ${it.unit})"
                                } ?: ""
                                OutlinedTextField(
                                    value = (currentProd?.name ?: AppStrings.tr(isEnglish, "اختر صنفاً", "Select product")) + stockLabel,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text(AppStrings.tr(isEnglish, "الصنف", "Product")) },
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = productExpanded) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                        .testTag("invoice_product_dropdown"),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                ExposedDropdownMenu(
                                    expanded = productExpanded,
                                    onDismissRequest = { productExpanded = false }
                                ) {
                                    products.forEach { prod ->
                                        val qtyInWh = getStockInSelectedWarehouse(prod)
                                        val availLabel = AppStrings.tr(isEnglish, "متاح", "Avail")
                                        DropdownMenuItem(
                                            text = {
                                                Text("${prod.name} • $availLabel: ${decimalFormat.format(qtyInWh)} ${prod.unit} • ${decimalFormat.format(if (isSale) prod.sellingPrice else prod.costPrice)} $currencySymbol")
                                            },
                                            onClick = {
                                                selectedProduct = prod
                                                linePriceText = (if (isSale) prod.sellingPrice else prod.costPrice).toString()
                                                productExpanded = false
                                            }
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val defaultUnit = AppStrings.tr(isEnglish, "حبة", "pcs")
                                OutlinedTextField(
                                    value = lineQtyText,
                                    onValueChange = { lineQtyText = it },
                                    label = { Text("${AppStrings.tr(isEnglish, "الكمية", "Qty")} (${selectedProduct?.unit ?: defaultUnit})") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("invoice_line_qty_input"),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                OutlinedTextField(
                                    value = linePriceText,
                                    onValueChange = { linePriceText = it },
                                    label = {
                                        Text(
                                            if (isSale) AppStrings.tr(isEnglish, "سعر البيع", "Unit Price")
                                            else AppStrings.tr(isEnglish, "تكلفة الوحدة", "Unit Cost")
                                        )
                                    },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("invoice_line_price_input"),
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    val p = selectedProduct ?: return@OutlinedButton
                                    if (draftQty > 0 && draftPrice >= 0) {
                                        val newDraft = InvoiceLineDraft(
                                            productId = p.id,
                                            productName = p.name,
                                            unit = p.unit,
                                            quantity = draftQty,
                                            unitPrice = draftPrice
                                        )
                                        val editIdx = editingLineIndex
                                        if (editIdx != null && editIdx in addedLines.indices) {
                                            addedLines[editIdx] = newDraft
                                            editingLineIndex = null
                                        } else {
                                            addedLines.add(newDraft)
                                        }
                                        lineQtyText = "1"
                                        linePriceText = (if (isSale) p.sellingPrice else p.costPrice).toString()
                                    }
                                },
                                enabled = selectedProduct != null && draftQty > 0 && draftPrice >= 0,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("add_invoice_line_btn"),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (editingLineIndex != null) Icons.Default.Check else Icons.Default.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (editingLineIndex != null) {
                                        AppStrings.tr(isEnglish, "حفظ تعديل البند", "Save Item Changes")
                                    } else {
                                        AppStrings.tr(isEnglish, "إضافة البند للقائمة", "Add Item to List")
                                    },
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        // Added lines list
                        if (addedLines.isNotEmpty()) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            addedLines.forEachIndexed { index, line ->
                                val isEditingThis = editingLineIndex == index
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (isEditingThis) accentColor.copy(alpha = 0.12f)
                                            else MaterialTheme.colorScheme.surface,
                                            RoundedCornerShape(8.dp)
                                        )
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(line.productName, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        Text(
                                            text = "${decimalFormat.format(line.quantity)} ${line.unit} × ${decimalFormat.format(line.unitPrice)} = ${decimalFormat.format(line.lineTotal)} $currencySymbol",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.outline
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                products.firstOrNull { it.id == line.productId }?.let { matchedProd ->
                                                    selectedProduct = matchedProd
                                                }
                                                lineQtyText = formatInputNum(line.quantity)
                                                linePriceText = formatInputNum(line.unitPrice)
                                                editingLineIndex = index
                                            },
                                            modifier = Modifier
                                                .size(34.dp)
                                                .testTag("edit_invoice_line_btn_$index")
                                        ) {
                                            Icon(
                                                Icons.Default.Edit,
                                                contentDescription = AppStrings.tr(isEnglish, "تعديل البند", "Edit item"),
                                                tint = accentColor,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                if (editingLineIndex == index) {
                                                    editingLineIndex = null
                                                } else if ((editingLineIndex ?: -1) > index) {
                                                    editingLineIndex = editingLineIndex!! - 1
                                                }
                                                addedLines.removeAt(index)
                                            },
                                            modifier = Modifier
                                                .size(34.dp)
                                                .testTag("remove_invoice_line_btn_$index")
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = AppStrings.tr(isEnglish, "إزالة البند", "Remove item"),
                                                tint = MoneyExpenseRed,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Payment Mode
                Text(AppStrings.tr(isEnglish, "طريقة السداد:", "Payment Method:"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    InvoicePayMode.entries.forEach { mode ->
                        FilterChip(
                            selected = payMode == mode,
                            onClick = { payMode = mode },
                            label = { Text(if (isEnglish) mode.titleEn else mode.titleAr, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                        )
                    }
                }

                // Discount & Partial Paid Amount
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = discountText,
                        onValueChange = { discountText = it },
                        label = { Text("${AppStrings.tr(isEnglish, "الخصم", "Discount")} ($currencySymbol)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("invoice_discount_input"),
                        shape = RoundedCornerShape(12.dp)
                    )
                    if (payMode == InvoicePayMode.PARTIAL) {
                        OutlinedTextField(
                            value = paidAmountText,
                            onValueChange = { paidAmountText = it },
                            label = { Text("${AppStrings.tr(isEnglish, "المدفوع الآن", "Paid Now")} ($currencySymbol)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("invoice_paid_amount_input"),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }

                // Party Dropdown
                ExposedDropdownMenuBox(
                    expanded = partyExpanded,
                    onExpandedChange = { partyExpanded = it }
                ) {
                    val partyLabel = if (isSale) {
                        if (requiresParty) AppStrings.tr(isEnglish, "العميل (مطلوب للآجل/الجزئي) *", "Customer (Required for Credit/Partial) *")
                        else AppStrings.tr(isEnglish, "العميل (اختياري)", "Customer (Optional)")
                    } else {
                        if (requiresParty) AppStrings.tr(isEnglish, "المورد (مطلوب للآجل/الجزئي) *", "Supplier (Required for Credit/Partial) *")
                        else AppStrings.tr(isEnglish, "المورد (اختياري)", "Supplier (Optional)")
                    }
                    val selectedName = relevantParties.firstOrNull { it.id == selectedPartyId }?.name
                        ?: if (isSale) AppStrings.tr(isEnglish, "عميل نقدي عام", "Walk-in Cash Customer") else AppStrings.tr(isEnglish, "مورد عام", "General Supplier")

                    OutlinedTextField(
                        value = selectedName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(partyLabel) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = partyExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .testTag("invoice_party_dropdown"),
                        shape = RoundedCornerShape(12.dp)
                    )
                    ExposedDropdownMenu(
                        expanded = partyExpanded,
                        onDismissRequest = { partyExpanded = false }
                    ) {
                        if (!requiresParty) {
                            DropdownMenuItem(
                                text = { Text(if (isSale) AppStrings.tr(isEnglish, "عميل نقدي عام", "Walk-in Cash Customer") else AppStrings.tr(isEnglish, "مورد عام", "General Supplier")) },
                                onClick = {
                                    selectedPartyId = null
                                    partyExpanded = false
                                }
                            )
                        }
                        relevantParties.forEach { p ->
                            val balStr = AppStrings.tr(isEnglish, "رصيده", "Bal")
                            DropdownMenuItem(
                                text = { Text("${p.name} ($balStr: ${decimalFormat.format(p.balance)} $currencySymbol)") },
                                onClick = {
                                    selectedPartyId = p.id
                                    partyExpanded = false
                                }
                            )
                        }
                    }
                }

                // CashBox Dropdown (if paidValue > 0)
                if (paidValue > 0 && cashBoxes.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = boxExpanded,
                        onExpandedChange = { boxExpanded = it }
                    ) {
                        val boxName = cashBoxes.firstOrNull { it.id == selectedCashBoxId }?.name
                            ?: AppStrings.tr(isEnglish, "الصندوق الرئيسي", "Main Cash Box")
                        OutlinedTextField(
                            value = boxName,
                            onValueChange = {},
                            readOnly = true,
                            label = {
                                Text(
                                    if (isSale) AppStrings.tr(isEnglish, "الصندوق المستلم للنقدية", "Receiving Cash Box")
                                    else AppStrings.tr(isEnglish, "الصندوق الدافع للنقدية", "Paying Cash Box")
                                )
                            },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = boxExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                            shape = RoundedCornerShape(12.dp)
                        )
                        ExposedDropdownMenu(
                            expanded = boxExpanded,
                            onDismissRequest = { boxExpanded = false }
                        ) {
                            cashBoxes.forEach { box ->
                                DropdownMenuItem(
                                    text = { Text("${box.name} (${decimalFormat.format(box.balance)} $currencySymbol)") },
                                    onClick = {
                                        selectedCashBoxId = box.id
                                        boxExpanded = false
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
                    supportingText = { Text(AppStrings.referenceHelper(isEnglish), fontSize = 10.sp) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("invoice_reference_number_input"),
                    shape = RoundedCornerShape(12.dp)
                )

                // Note
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(AppStrings.tr(isEnglish, "ملاحظات الفاتورة", "Invoice Notes")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                // Summary Preview Card
                Surface(
                    color = accentColor.copy(alpha = 0.1f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SummaryRow(
                            AppStrings.tr(isEnglish, "عدد البنود:", "Items Count:"),
                            AppStrings.tr(isEnglish, "${effectiveLines.size} بند", "${effectiveLines.size} items"),
                            accentColor
                        )
                        SummaryRow(
                            AppStrings.tr(isEnglish, "الإجمالي الصافي:", "Net Total:"),
                            "${decimalFormat.format(netTotal)} $currencySymbol",
                            accentColor,
                            bold = true
                        )
                        if (payMode == InvoicePayMode.PARTIAL) {
                            SummaryRow(
                                AppStrings.tr(isEnglish, "المدفوع / المتبقي آجل:", "Paid / Credit Bal.:"),
                                "${decimalFormat.format(paidValue)} / ${decimalFormat.format(remainingValue)} $currencySymbol",
                                MoneyDebtBlue
                            )
                        }
                        if (isSale && effectiveLines.isNotEmpty()) {
                            val profit = netTotal - estimatedCogs
                            SummaryRow(
                                AppStrings.tr(isEnglish, "الربح التقديري (بعد التكلفة):", "Est. Profit (After COGS):"),
                                "${decimalFormat.format(profit)} $currencySymbol",
                                PrimaryGreen
                            )
                        }
                    }
                }

                if (requiresParty && selectedPartyId == null) {
                    Text(
                        text = if (isSale) {
                            AppStrings.tr(isEnglish, "⚠️ يرجى اختيار العميل لتسجيل المبيعات الآجلة أو الجزئية", "⚠️ Select a customer for credit or partial sales")
                        } else {
                            AppStrings.tr(isEnglish, "⚠️ يرجى اختيار المورد لتسجيل المشتريات الآجلة أو الجزئية", "⚠️ Select a supplier for credit or partial purchases")
                        },
                        fontSize = 11.sp,
                        color = MoneyExpenseRed
                    )
                }

                // Buttons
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
                            if (canSubmit) {
                                val submittedLines = run {
                                    val editIdx = editingLineIndex
                                    val editProd = selectedProduct
                                    if (editIdx != null && editIdx in effectiveLines.indices && editProd != null && draftQty > 0 && draftPrice >= 0) {
                                        effectiveLines.toMutableList().apply {
                                            this[editIdx] = InvoiceLineDraft(
                                                productId = editProd.id,
                                                productName = editProd.name,
                                                unit = editProd.unit,
                                                quantity = draftQty,
                                                unitPrice = draftPrice
                                            )
                                        }
                                    } else {
                                        effectiveLines
                                    }
                                }
                                onConfirm(
                                    submittedLines,
                                    selectedWarehouseId,
                                    selectedPartyId,
                                    if (paidValue > 0) selectedCashBoxId else null,
                                    discount,
                                    if (payMode == InvoicePayMode.PARTIAL) paidValue else null,
                                    payMode == InvoicePayMode.CASH,
                                    note.trim(),
                                    ReferenceNumberUtils.normalizeReference(referenceNumber)
                                )
                                onDismiss()
                            }
                        },
                        enabled = canSubmit,
                        colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                        modifier = Modifier
                            .weight(1.3f)
                            .testTag("submit_invoice_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = when {
                                isEditMode -> AppStrings.tr(isEnglish, "حفظ تعديلات الفاتورة", "Save Invoice Changes")
                                isSale -> AppStrings.tr(isEnglish, "اعتماد فاتورة البيع", "Post Sales Invoice")
                                else -> AppStrings.tr(isEnglish, "اعتماد فاتورة الشراء", "Post Purchase Invoice")
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryRow(
    label: String,
    value: String,
    valueColor: Color,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            fontSize = if (bold) 14.sp else 12.sp,
            fontWeight = if (bold) FontWeight.Black else FontWeight.Bold,
            color = valueColor
        )
    }
}

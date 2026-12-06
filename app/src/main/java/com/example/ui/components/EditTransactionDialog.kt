package com.example.ui.components

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AppCurrency
import com.example.data.model.CashBox
import com.example.data.model.ExpenseCategory
import com.example.data.model.InvoiceType
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.ReferenceNumberUtils
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.localization.displayTitle
import com.example.ui.theme.PrimaryGreen
import com.example.ui.viewmodel.AccountingViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditTransactionDialog(
    transaction: TransactionRecord,
    cashBoxes: List<CashBox>,
    parties: List<Party>,
    categories: List<ExpenseCategory> = emptyList(),
    currencies: List<AppCurrency> = emptyList(),
    defaultCurrencySymbol: String = "ر.ي",
    onDismiss: () -> Unit,
    onConfirm: (updatedTransaction: TransactionRecord) -> Unit
) {
    val context = LocalContext.current
    val isEnglish = LocalIsEnglish.current
    val isInvoiceLinked = transaction.invoiceId != null

    var selectedType by remember(transaction.id) { mutableStateOf(transaction.type) }
    var amountText by remember(transaction.id) {
        mutableStateOf(
            if (transaction.amount % 1.0 == 0.0) transaction.amount.toLong().toString()
            else transaction.amount.toString()
        )
    }
    var description by remember(transaction.id) { mutableStateOf(transaction.description) }
    var referenceNumber by remember(transaction.id) { mutableStateOf(transaction.referenceNumber) }
    var selectedCategory by remember(transaction.id) {
        mutableStateOf(
            transaction.category.ifBlank {
                if (transaction.type == TransactionType.EXPENSE) {
                    categories.firstOrNull()?.name ?: AppStrings.tr(isEnglish, "نثرية ومصروفات عامة", "General Expenses")
                } else ""
            }
        )
    }
    var selectedCurrency by remember(transaction.id) {
        mutableStateOf(transaction.currency.ifBlank { defaultCurrencySymbol })
    }
    var selectedTimestamp by remember(transaction.id) { mutableLongStateOf(transaction.timestamp) }

    var selectedBoxId by remember(transaction.id) {
        mutableStateOf(transaction.cashBoxId ?: cashBoxes.firstOrNull { it.isDefault }?.id ?: cashBoxes.firstOrNull()?.id)
    }
    var targetBoxId by remember(transaction.id) {
        mutableStateOf(transaction.targetCashBoxId ?: cashBoxes.firstOrNull { it.id != selectedBoxId }?.id)
    }
    var selectedPartyId by remember(transaction.id) { mutableStateOf(transaction.partyId) }

    var boxExpanded by remember { mutableStateOf(false) }
    var targetBoxExpanded by remember { mutableStateOf(false) }
    var partyExpanded by remember { mutableStateOf(false) }
    var categoryExpanded by remember { mutableStateOf(false) }
    var currencyExpanded by remember { mutableStateOf(false) }

    val dateFormatter = remember { SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH) }
    val timeFormatter = remember(isEnglish) {
        SimpleDateFormat("hh:mm a", if (isEnglish) Locale.ENGLISH else Locale.forLanguageTag("ar"))
    }

    val relevantParties = remember(selectedType, parties) {
        when (selectedType) {
            TransactionType.CUSTOMER_RECEIPT, TransactionType.CUSTOMER_NEW_DEBIT, TransactionType.PRODUCT_SALE ->
                parties.filter { it.type == PartyType.CUSTOMER }
            TransactionType.SUPPLIER_PAYMENT, TransactionType.SUPPLIER_NEW_CREDIT, TransactionType.PRODUCT_PURCHASE ->
                parties.filter { it.type == PartyType.SUPPLIER }
            else -> parties
        }
    }

    val needsParty = selectedType in listOf(
        TransactionType.CUSTOMER_RECEIPT,
        TransactionType.SUPPLIER_PAYMENT,
        TransactionType.CUSTOMER_NEW_DEBIT,
        TransactionType.SUPPLIER_NEW_CREDIT,
        TransactionType.SETTLEMENT
    )
    val needsCashBox = selectedType !in listOf(
        TransactionType.CUSTOMER_NEW_DEBIT,
        TransactionType.SUPPLIER_NEW_CREDIT
    )

    val parsedAmount = amountText.toDoubleOrNull() ?: 0.0
    val validationError = remember(isInvoiceLinked, selectedType, parsedAmount, selectedPartyId, selectedBoxId, targetBoxId, isEnglish) {
        when {
            isInvoiceLinked -> null
            parsedAmount <= 0.0 -> AppStrings.tr(isEnglish, "يرجى إدخال مبلغ صحيح أكبر من صفر", "Please enter a valid amount greater than zero")
            selectedType in listOf(
                TransactionType.CUSTOMER_RECEIPT,
                TransactionType.SUPPLIER_PAYMENT,
                TransactionType.CUSTOMER_NEW_DEBIT,
                TransactionType.SUPPLIER_NEW_CREDIT
            ) && selectedPartyId == null -> AppStrings.tr(isEnglish, "يرجى اختيار الطرف (العميل أو المورد) المرتبط بالعملية", "Please select the linked customer or supplier")
            selectedType == TransactionType.TRANSFER && (selectedBoxId == null || targetBoxId == null) ->
                AppStrings.tr(isEnglish, "يرجى اختيار الصندوق المصدر والصندوق الهدف للتحويل", "Please select source and target cash boxes")
            selectedType == TransactionType.TRANSFER && selectedBoxId == targetBoxId ->
                AppStrings.tr(isEnglish, "الصندوق المصدر والهدف متطابقان", "Source and target cash boxes cannot be the same")
            else -> null
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Edit, contentDescription = null, tint = PrimaryGreen, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = AppStrings.tr(isEnglish, "تعديل العملية #${transaction.id}", "Edit Transaction #${transaction.id}"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = AppStrings.tr(isEnglish, "تحديث البيانات مع إعادة موازنة الأرصدة والقيود تلقائياً", "Updates entry and automatically rebalances ledgers"),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isInvoiceLinked) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = AppStrings.tr(
                                    isEnglish,
                                    "هذا السند مرتبط بفاتورة مخزنية (#${transaction.invoiceId})؛ لذا يُسمح بتعديل التاريخ والبيان ورقم المرجع والتصنيف والعملة فقط حفاظاً على تطابق المخزون والفاتورة.",
                                    "Linked to inventory invoice (#${transaction.invoiceId}): only date, paper reference #, notes, category, and currency can be edited."
                                ),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }

                if (!isInvoiceLinked) {
                    Text(AppStrings.tr(isEnglish, "نوع العملية:", "Transaction Type:"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    val editableTypes = listOf(
                        TransactionType.CUSTOMER_RECEIPT,
                        TransactionType.SUPPLIER_PAYMENT,
                        TransactionType.CUSTOMER_NEW_DEBIT,
                        TransactionType.SUPPLIER_NEW_CREDIT,
                        TransactionType.EXPENSE,
                        TransactionType.INCOME,
                        TransactionType.TRANSFER,
                        TransactionType.SETTLEMENT
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        editableTypes.forEach { t ->
                            FilterChip(
                                selected = selectedType == t,
                                onClick = {
                                    selectedType = t
                                    if (t in listOf(TransactionType.CUSTOMER_RECEIPT, TransactionType.CUSTOMER_NEW_DEBIT)) {
                                        if (parties.firstOrNull { it.id == selectedPartyId }?.type != PartyType.CUSTOMER) {
                                            selectedPartyId = parties.firstOrNull { it.type == PartyType.CUSTOMER }?.id
                                        }
                                    } else if (t in listOf(TransactionType.SUPPLIER_PAYMENT, TransactionType.SUPPLIER_NEW_CREDIT)) {
                                        if (parties.firstOrNull { it.id == selectedPartyId }?.type != PartyType.SUPPLIER) {
                                            selectedPartyId = parties.firstOrNull { it.type == PartyType.SUPPLIER }?.id
                                        }
                                    }
                                },
                                label = { Text(t.displayTitle(isEnglish), fontSize = 11.sp) }
                            )
                        }
                    }
                }

                // Amount & Currency
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { if (!isInvoiceLinked) amountText = it },
                        enabled = !isInvoiceLinked,
                        label = { Text(AppStrings.tr(isEnglish, "المبلغ", "Amount")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("edit_transaction_amount_input"),
                        singleLine = true
                    )

                    ExposedDropdownMenuBox(
                        expanded = currencyExpanded,
                        onExpandedChange = { currencyExpanded = !currencyExpanded },
                        modifier = Modifier.weight(0.75f)
                    ) {
                        OutlinedTextField(
                            value = selectedCurrency,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(AppStrings.tr(isEnglish, "العملة", "Currency")) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = currencyExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable, true)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = currencyExpanded,
                            onDismissRequest = { currencyExpanded = false }
                        ) {
                            if (currencies.isNotEmpty()) {
                                currencies.forEach { c ->
                                    DropdownMenuItem(
                                        text = { Text("${c.name} (${c.symbol})") },
                                        onClick = {
                                            selectedCurrency = c.symbol
                                            currencyExpanded = false
                                        }
                                    )
                                }
                            } else {
                                listOf("ر.ي", "ر.س", "$", "ج.م", "د.إ", "د.ك").forEach { sym ->
                                    DropdownMenuItem(
                                        text = { Text(sym) },
                                        onClick = {
                                            selectedCurrency = sym
                                            currencyExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Paper Reference Number (Editable even when linked to invoice)
                OutlinedTextField(
                    value = referenceNumber,
                    onValueChange = { referenceNumber = it },
                    label = { Text(AppStrings.referenceLabel(isEnglish)) },
                    placeholder = { Text(AppStrings.referencePlaceholder(isEnglish)) },
                    supportingText = { Text(AppStrings.referenceHelper(isEnglish), fontSize = 10.sp) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_reference_number_input")
                )

                // Date & Time Pickers
                Text(AppStrings.tr(isEnglish, "التاريخ والوقت:", "Date & Time:"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val cal = Calendar.getInstance().apply { timeInMillis = selectedTimestamp }
                            DatePickerDialog(
                                context,
                                { _, year, month, dayOfMonth ->
                                    val updatedCal = Calendar.getInstance().apply {
                                        timeInMillis = selectedTimestamp
                                        set(Calendar.YEAR, year)
                                        set(Calendar.MONTH, month)
                                        set(Calendar.DAY_OF_MONTH, dayOfMonth)
                                    }
                                    selectedTimestamp = updatedCal.timeInMillis
                                },
                                cal.get(Calendar.YEAR),
                                cal.get(Calendar.MONTH),
                                cal.get(Calendar.DAY_OF_MONTH)
                            ).show()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("edit_transaction_date_btn"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(dateFormatter.format(Date(selectedTimestamp)), fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            val cal = Calendar.getInstance().apply { timeInMillis = selectedTimestamp }
                            TimePickerDialog(
                                context,
                                { _, hourOfDay, minute ->
                                    val updatedCal = Calendar.getInstance().apply {
                                        timeInMillis = selectedTimestamp
                                        set(Calendar.HOUR_OF_DAY, hourOfDay)
                                        set(Calendar.MINUTE, minute)
                                    }
                                    selectedTimestamp = updatedCal.timeInMillis
                                },
                                cal.get(Calendar.HOUR_OF_DAY),
                                cal.get(Calendar.MINUTE),
                                false
                            ).show()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("edit_transaction_time_btn"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.AccessTime, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(timeFormatter.format(Date(selectedTimestamp)), fontSize = 12.sp)
                    }
                }

                // Category dropdown / input
                if (selectedType == TransactionType.EXPENSE && categories.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = categoryExpanded,
                        onExpandedChange = { categoryExpanded = !categoryExpanded }
                    ) {
                        OutlinedTextField(
                            value = selectedCategory,
                            onValueChange = { selectedCategory = it },
                            readOnly = true,
                            label = { Text(AppStrings.tr(isEnglish, "بند المصروف / التصنيف", "Expense Category")) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable, true)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = categoryExpanded,
                            onDismissRequest = { categoryExpanded = false }
                        ) {
                            categories.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(cat.name) },
                                    onClick = {
                                        selectedCategory = cat.name
                                        categoryExpanded = false
                                    }
                                )
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = selectedCategory,
                        onValueChange = { selectedCategory = it },
                        label = { Text(AppStrings.tr(isEnglish, "التصنيف (اختياري)", "Category (Optional)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Party selection
                if (!isInvoiceLinked && needsParty) {
                    val partyLabel = when (selectedType) {
                        TransactionType.CUSTOMER_RECEIPT, TransactionType.CUSTOMER_NEW_DEBIT -> AppStrings.tr(isEnglish, "العميل (المدين)", "Customer (Debtor)")
                        TransactionType.SUPPLIER_PAYMENT, TransactionType.SUPPLIER_NEW_CREDIT -> AppStrings.tr(isEnglish, "المورد (الدائن)", "Supplier (Creditor)")
                        else -> AppStrings.tr(isEnglish, "الطرف المعني (عميل / مورد)", "Party (Customer / Supplier)")
                    }
                    val currentPartyName = relevantParties.firstOrNull { it.id == selectedPartyId }?.name
                        ?: parties.firstOrNull { it.id == selectedPartyId }?.name
                        ?: AppStrings.tr(isEnglish, "اختر الطرف...", "Select party...")

                    ExposedDropdownMenuBox(
                        expanded = partyExpanded,
                        onExpandedChange = { partyExpanded = !partyExpanded }
                    ) {
                        OutlinedTextField(
                            value = currentPartyName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(partyLabel) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = partyExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable, true)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = partyExpanded,
                            onDismissRequest = { partyExpanded = false }
                        ) {
                            relevantParties.forEach { party ->
                                DropdownMenuItem(
                                    text = { Text(party.name) },
                                    onClick = {
                                        selectedPartyId = party.id
                                        partyExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Cash Box Selection
                if (!isInvoiceLinked && needsCashBox) {
                    val currentBox = cashBoxes.firstOrNull { it.id == selectedBoxId }
                        ?: cashBoxes.firstOrNull { it.isDefault }
                        ?: cashBoxes.firstOrNull()
                    val currentBoxName = currentBox?.name ?: AppStrings.tr(isEnglish, "الصندوق الرئيسي", "Main Cash Box")

                    ExposedDropdownMenuBox(
                        expanded = boxExpanded,
                        onExpandedChange = { boxExpanded = !boxExpanded }
                    ) {
                        OutlinedTextField(
                            value = currentBoxName,
                            onValueChange = {},
                            readOnly = true,
                            label = {
                                Text(
                                    if (selectedType == TransactionType.TRANSFER) {
                                        AppStrings.tr(isEnglish, "الصندوق المصدر (المُحوّل منه)", "Source Cash Box")
                                    } else {
                                        AppStrings.tr(isEnglish, "الصندوق / الخزينة", "Cash Box / Treasury")
                                    }
                                )
                            },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = boxExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable, true)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = boxExpanded,
                            onDismissRequest = { boxExpanded = false }
                        ) {
                            cashBoxes.forEach { box ->
                                DropdownMenuItem(
                                    text = { Text("${box.name} (${box.balance} $selectedCurrency)") },
                                    onClick = {
                                        selectedBoxId = box.id
                                        boxExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Target Cash Box for TRANSFER
                if (!isInvoiceLinked && selectedType == TransactionType.TRANSFER) {
                    val targetBox = cashBoxes.firstOrNull { it.id == targetBoxId }
                    ExposedDropdownMenuBox(
                        expanded = targetBoxExpanded,
                        onExpandedChange = { targetBoxExpanded = !targetBoxExpanded }
                    ) {
                        OutlinedTextField(
                            value = targetBox?.name ?: AppStrings.tr(isEnglish, "اختر الصندوق الهدف...", "Select target cash box..."),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(AppStrings.tr(isEnglish, "الصندوق الهدف (المُحوّل إليه)", "Target Cash Box")) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = targetBoxExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable, true)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = targetBoxExpanded,
                            onDismissRequest = { targetBoxExpanded = false }
                        ) {
                            cashBoxes.filter { it.id != selectedBoxId }.forEach { box ->
                                DropdownMenuItem(
                                    text = { Text("${box.name} (${box.balance} $selectedCurrency)") },
                                    onClick = {
                                        targetBoxId = box.id
                                        targetBoxExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Description
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(AppStrings.tr(isEnglish, "البيان والملاحظات", "Description & Notes")) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_transaction_description_input"),
                    maxLines = 3
                )

                if (validationError != null) {
                    Text(
                        text = validationError,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val normalizedRef = ReferenceNumberUtils.normalizeReference(referenceNumber)
                    val finalRecord = if (isInvoiceLinked) {
                        transaction.copy(
                            description = description.trim(),
                            timestamp = selectedTimestamp,
                            category = selectedCategory.trim(),
                            currency = selectedCurrency,
                            referenceNumber = normalizedRef
                        )
                    } else {
                        transaction.copy(
                            type = selectedType,
                            amount = parsedAmount,
                            cashBoxId = if (needsCashBox) selectedBoxId else null,
                            targetCashBoxId = if (selectedType == TransactionType.TRANSFER) targetBoxId else null,
                            partyId = if (needsParty) selectedPartyId else null,
                            description = description.trim(),
                            category = selectedCategory.trim(),
                            currency = selectedCurrency,
                            referenceNumber = normalizedRef,
                            timestamp = selectedTimestamp
                        )
                    }
                    onConfirm(finalRecord)
                },
                enabled = validationError == null,
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen),
                modifier = Modifier.testTag("confirm_edit_transaction_btn")
            ) {
                Text(AppStrings.tr(isEnglish, "حفظ التعديلات", "Save Changes"))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel"))
            }
        }
    )
}

@Composable
fun EditTransactionDialog(
    viewModel: AccountingViewModel,
    transaction: TransactionRecord,
    onDismiss: () -> Unit
) {
    val cashBoxes by viewModel.cashBoxes.collectAsStateWithLifecycle()
    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val categories by viewModel.expenseCategories.collectAsStateWithLifecycle()
    val currencies by viewModel.currencies.collectAsStateWithLifecycle()
    val defaultCurrency by viewModel.defaultCurrency.collectAsStateWithLifecycle()
    val salesInvoices by viewModel.salesInvoices.collectAsStateWithLifecycle()
    val purchaseInvoices by viewModel.purchaseInvoices.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val warehouses by viewModel.warehouses.collectAsStateWithLifecycle()
    val warehouseStocks by viewModel.warehouseStocks.collectAsStateWithLifecycle()

    val linkedInvoice = remember(transaction.invoiceId, salesInvoices, purchaseInvoices) {
        val invId = transaction.invoiceId ?: return@remember null
        salesInvoices.firstOrNull { it.invoice.id == invId }
            ?: purchaseInvoices.firstOrNull { it.invoice.id == invId }
    }

    val currencySymbol = defaultCurrency?.symbol?.ifBlank { "ر.ي" } ?: "ر.ي"

    if (linkedInvoice != null &&
        (linkedInvoice.invoice.type == InvoiceType.SALE || linkedInvoice.invoice.type == InvoiceType.PURCHASE)
    ) {
        com.example.ui.components.commerce.CreateInvoiceDialog(
            invoiceType = linkedInvoice.invoice.type,
            products = products,
            warehouses = warehouses,
            warehouseStocks = warehouseStocks,
            parties = parties,
            cashBoxes = cashBoxes,
            currencySymbol = currencySymbol,
            initialInvoice = linkedInvoice,
            onDismiss = onDismiss,
            onConfirm = { lines, warehouseId, partyId, cashBoxId, discount, paidAmount, isCash, note, ref ->
                viewModel.updateInvoice(
                    invoiceId = linkedInvoice.invoice.id,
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
            }
        )
        return
    }

    EditTransactionDialog(
        transaction = transaction,
        cashBoxes = cashBoxes,
        parties = parties,
        categories = categories,
        currencies = currencies,
        defaultCurrencySymbol = currencySymbol,
        onDismiss = onDismiss,
        onConfirm = { updated ->
            viewModel.updateTransaction(transaction, updated) { success ->
                if (success) onDismiss()
            }
        }
    )
}

package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.PartyType
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish

@Composable
fun AddPartyDialog(
    initialType: PartyType = PartyType.CUSTOMER,
    currencySymbol: String = "",
    onDismiss: () -> Unit,
    onConfirm: (name: String, type: PartyType, phone: String, initialBalance: Double, notes: String) -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val effectiveCurrency = currencySymbol.ifBlank { AppStrings.tr(isEnglish, "ر.س", "SAR") }
    var name by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf(initialType) }
    var phone by remember { mutableStateOf("") }
    var initialBalanceText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (selectedType == PartyType.CUSTOMER) {
                    AppStrings.tr(isEnglish, "إضافة عميل جديد (مدين)", "Add New Customer (Debtor)")
                } else {
                    AppStrings.tr(isEnglish, "إضافة مورد جديد (دائن)", "Add New Supplier (Creditor)")
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedType == PartyType.CUSTOMER,
                        onClick = { selectedType = PartyType.CUSTOMER },
                        label = { Text(AppStrings.tr(isEnglish, "عميل (ما لي عنده)", "Customer (Receivable)")) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = selectedType == PartyType.SUPPLIER,
                        onClick = { selectedType = PartyType.SUPPLIER },
                        label = { Text(AppStrings.tr(isEnglish, "مورد (ما علي له)", "Supplier (Payable)")) },
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(AppStrings.tr(isEnglish, "الاسم الكامل", "Full Name")) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("party_name_input"),
                    singleLine = true
                )

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(AppStrings.tr(isEnglish, "رقم الهاتف (اختياري)", "Phone Number (Optional)")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = initialBalanceText,
                    onValueChange = { initialBalanceText = it },
                    label = {
                        Text(
                            if (selectedType == PartyType.CUSTOMER) {
                                AppStrings.tr(isEnglish, "رصيد دين سابق عليه ($effectiveCurrency)", "Opening Balance Receivable ($effectiveCurrency)")
                            } else {
                                AppStrings.tr(isEnglish, "رصيد دين سابق له ($effectiveCurrency)", "Opening Balance Payable ($effectiveCurrency)")
                            }
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(AppStrings.tr(isEnglish, "ملاحظات", "Notes")) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        val initBal = initialBalanceText.toDoubleOrNull() ?: 0.0
                        onConfirm(name.trim(), selectedType, phone.trim(), initBal, notes.trim())
                    }
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("confirm_party_btn")
            ) {
                Text(AppStrings.tr(isEnglish, "حفظ", "Save"))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel"))
            }
        }
    )
}

package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish

@Composable
fun EditPartyDialog(
    party: Party,
    onDismiss: () -> Unit,
    onConfirm: (newName: String, newPhone: String, newNotes: String, adjustedBalance: Double?) -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val isCustomer = party.type == PartyType.CUSTOMER
    var name by remember { mutableStateOf(party.name) }
    var phone by remember { mutableStateOf(party.phone) }
    var notes by remember { mutableStateOf(party.notes) }
    var balanceText by remember { mutableStateOf(party.balance.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isCustomer) {
                    AppStrings.tr(isEnglish, "تعديل بيانات العميل", "Edit Customer Details")
                } else {
                    AppStrings.tr(isEnglish, "تعديل بيانات المورد", "Edit Supplier Details")
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = {
                        Text(
                            if (isCustomer) AppStrings.tr(isEnglish, "اسم العميل", "Customer Name")
                            else AppStrings.tr(isEnglish, "اسم المورد / الشركة", "Supplier / Company Name")
                        )
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_party_name_input")
                )

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(AppStrings.tr(isEnglish, "رقم الهاتف / الجوال", "Phone / Mobile Number")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = balanceText,
                    onValueChange = { balanceText = it },
                    label = {
                        Text(
                            if (isCustomer) AppStrings.tr(isEnglish, "الرصيد الحالي (ما لك عنده)", "Current Balance (Receivable)")
                            else AppStrings.tr(isEnglish, "الرصيد الحالي (ما عليك له)", "Current Balance (Payable)")
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(AppStrings.tr(isEnglish, "ملاحظات إضافية", "Additional Notes")) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(AppStrings.tr(isEnglish, "مثال: عميل جملة، تسديد شهري...", "e.g., Wholesale client, monthly billing..."))
                    }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        val parsedBal = balanceText.toDoubleOrNull()
                        onConfirm(name.trim(), phone.trim(), notes.trim(), parsedBal)
                    }
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("edit_party_confirm_btn")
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

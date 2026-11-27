package com.example.ui.components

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import com.example.data.model.CashBox
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

@Composable
fun ReconcileCashBoxDialog(
    cashBox: CashBox,
    currencySymbol: String = "",
    onDismiss: () -> Unit,
    onConfirm: (physicalBalance: Double, note: String) -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val resolvedSymbol = currencySymbol.ifBlank { AppStrings.tr(isEnglish, "ر.س", "SAR") }
    val decimalFormat = remember { DecimalFormat("#,##0.##", DecimalFormatSymbols(Locale.ENGLISH)) }
    var physicalBalanceText by remember { mutableStateOf(cashBox.balance.toString()) }
    var note by remember(isEnglish) {
        mutableStateOf(AppStrings.tr(isEnglish, "تسوية جرد فعلي للنقدية", "Physical cash count reconciliation"))
    }

    val physicalBalance by remember {
        derivedStateOf { physicalBalanceText.toDoubleOrNull() ?: cashBox.balance }
    }

    val difference by remember {
        derivedStateOf { physicalBalance - cashBox.balance }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.AccountBalanceWallet,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = AppStrings.tr(isEnglish, "جرد وتسوية رصيد الصندوق", "Cash Box Audit & Reconciliation"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = AppStrings.tr(isEnglish, "الصندوق: ${cashBox.name}", "Cash Box: ${cashBox.name}"),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )

                // Book Balance display
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(10.dp),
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
                            text = AppStrings.tr(isEnglish, "الرصيد الدفتري المسجل:", "Recorded Book Balance:"),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "${decimalFormat.format(cashBox.balance)} $resolvedSymbol",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Physical Count Input
                OutlinedTextField(
                    value = physicalBalanceText,
                    onValueChange = { physicalBalanceText = it },
                    label = { Text(AppStrings.tr(isEnglish, "الرصيد الفعلي بعد العد والجرد", "Actual Counted Balance")) },
                    placeholder = { Text(AppStrings.tr(isEnglish, "أدخل المبلغ الفعلي الموجود...", "Enter actual cash amount counted...")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reconcile_physical_balance_input")
                )

                // Real-time difference analysis
                val diffColor = when {
                    Math.abs(difference) < 0.001 -> Color(0xFF10B981)
                    difference > 0 -> Color(0xFF059669)
                    else -> Color(0xFFDC2626)
                }

                val diffMessage = when {
                    Math.abs(difference) < 0.001 -> AppStrings.tr(
                        isEnglish,
                        "الرصيد مطابق تماماً للجرد الدفتري (لا يوجد عجز أو فائض) ✓",
                        "Balance matches book records exactly (no surplus or deficit) ✓"
                    )
                    difference > 0 -> AppStrings.tr(
                        isEnglish,
                        "يوجد فائض نقدي قدره +${decimalFormat.format(difference)} $resolvedSymbol (سيُقيد كإيراد تسوية جرد)",
                        "Cash surplus of +${decimalFormat.format(difference)} $resolvedSymbol (will be booked as reconciliation income)"
                    )
                    else -> AppStrings.tr(
                        isEnglish,
                        "يوجد عجز نقدي قدره ${decimalFormat.format(difference)} $resolvedSymbol (سيُقيد كمصروف تسوية عجز)",
                        "Cash deficit of ${decimalFormat.format(difference)} $resolvedSymbol (will be booked as deficit adjustment expense)"
                    )
                }

                Surface(
                    color = diffColor.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (Math.abs(difference) < 0.001) Icons.Default.CheckCircle else Icons.Default.Warning,
                            contentDescription = null,
                            tint = diffColor,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = diffMessage,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = diffColor
                        )
                    }
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(AppStrings.tr(isEnglish, "ملاحظة / سبب التسوية", "Reconciliation Note / Reason")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(physicalBalance, note.trim())
                },
                modifier = Modifier.testTag("confirm_reconcile_button")
            ) {
                Text(
                    AppStrings.tr(isEnglish, "اعتماد التسوية وترحيل القيد", "Confirm & Post Adjustment"),
                    fontWeight = FontWeight.Bold
                )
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
fun ReconcileCashBoxDialog(
    cashBoxes: List<CashBox>,
    defaultCurrencySymbol: String = "",
    onDismiss: () -> Unit,
    onConfirm: (boxId: Long, physicalBalance: Double, note: String) -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    var selectedBoxId by remember { mutableStateOf(cashBoxes.firstOrNull { it.isDefault }?.id ?: cashBoxes.firstOrNull()?.id ?: 0L) }
    val selectedBox = cashBoxes.firstOrNull { it.id == selectedBoxId } ?: cashBoxes.firstOrNull()

    if (selectedBox == null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(AppStrings.tr(isEnglish, "تسوية الصناديق", "Cash Box Reconciliation")) },
            text = { Text(AppStrings.tr(isEnglish, "لا توجد أي صناديق أو خزائن مسجلة بعد.", "No cash boxes or accounts recorded yet.")) },
            confirmButton = { Button(onClick = onDismiss) { Text(AppStrings.tr(isEnglish, "حسناً", "OK")) } }
        )
        return
    }

    ReconcileCashBoxDialog(
        cashBox = selectedBox,
        currencySymbol = defaultCurrencySymbol,
        onDismiss = onDismiss,
        onConfirm = { physicalBal, note ->
            onConfirm(selectedBox.id, physicalBal, note)
        }
    )
}

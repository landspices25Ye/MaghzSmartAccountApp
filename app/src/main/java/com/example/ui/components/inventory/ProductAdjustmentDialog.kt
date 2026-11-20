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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.model.Product
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import java.text.DecimalFormat

@Composable
fun ProductAdjustmentDialog(
    product: Product,
    onDismiss: () -> Unit,
    onConfirm: (newPhysicalQuantity: Double, note: String) -> Unit
) {
    val decimalFormat = remember { DecimalFormat("#,##0.##") }

    var physicalQtyText by remember { mutableStateOf(product.quantity.toString()) }
    var note by remember { mutableStateOf("تسوية جرد فعلي للمستودع") }

    val physicalQty by remember { derivedStateOf { physicalQtyText.toDoubleOrNull() ?: product.quantity } }
    val diffQuantity by remember { derivedStateOf { physicalQty - product.quantity } }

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
                // Header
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
                        Column {
                            Text(
                                text = "جرد وتسوية الكمية - [${product.name}]",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "الكمية الدفترية المسجلة: ${decimalFormat.format(product.quantity)} ${product.unit}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق")
                    }
                }

                // New Physical Quantity Input
                OutlinedTextField(
                    value = physicalQtyText,
                    onValueChange = { physicalQtyText = it },
                    label = { Text("الكمية الفعلية المعدودة بالنظام الميداني (${product.unit}) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("physical_qty_input"),
                    shape = RoundedCornerShape(12.dp)
                )

                // Variance Card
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
                        Text("نتيجة الفرق الجردي:", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (Math.abs(diffQuantity) < 0.001) "متطابق 100% (0 ${product.unit}) ✓"
                            else if (diffQuantity > 0) "فائض بمقدار +${decimalFormat.format(diffQuantity)} ${product.unit}"
                            else "عجز بمقدار ${decimalFormat.format(diffQuantity)} ${product.unit}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = diffColor
                        )
                    }
                }

                // Note
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("سبب التسوية / ملاحظة الجرد") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(modifier = Modifier.height(6.dp))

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
                            onConfirm(physicalQty, note.trim())
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1.2f)
                            .testTag("confirm_adjustment_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("اعتماد الجرد والكمية ⚖️", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

package com.example.ui.components.inventory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.model.InventoryMovement
import com.example.data.model.InventoryMovementType
import com.example.data.model.Product
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.localization.displayTitle
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProductHistoryDialog(
    product: Product,
    movements: List<InventoryMovement>,
    currencySymbol: String = "ر.س",
    onDismiss: () -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val decimalFormat = remember { DecimalFormat("#,##0.##") }
    val dateFormat = remember(isEnglish) {
        SimpleDateFormat("yyyy/MM/dd HH:mm", if (isEnglish) Locale.ENGLISH else Locale("ar"))
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.85f)
                .testTag("product_history_dialog"),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween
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
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    tint = PrimaryGreen,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Text(
                                text = AppStrings.tr(isEnglish, "سجل حركات الصنف - [${product.name}]", "Stock History - [${product.name}]"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = AppStrings.tr(isEnglish, "إجمالي الحركات المسجلة: ${movements.size}", "Total recorded movements: ${movements.size}"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = AppStrings.tr(isEnglish, "إغلاق", "Close"))
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Movements List
                if (movements.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = AppStrings.tr(isEnglish, "لا توجد حركات مخزنية مسجلة لهذا الصنف بعد.", "No inventory movements recorded for this product yet."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 8.dp)
                    ) {
                        items(movements, key = { it.id }) { mv ->
                            val isAdd = mv.type.isPositive
                            val typeColor = if (isAdd) MoneyIncomeGreen else MoneyExpenseRed

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            color = typeColor.copy(alpha = 0.15f),
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = mv.type.displayTitle(isEnglish),
                                                color = typeColor,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }

                                        Text(
                                            text = dateFormat.format(Date(mv.timestamp)),
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.outline
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${AppStrings.tr(isEnglish, "الكمية", "Qty")}: ${if (isAdd) "+" else "-"}${decimalFormat.format(mv.quantity)} ${product.unit}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = typeColor
                                        )

                                        Text(
                                            text = "${AppStrings.tr(isEnglish, "الإجمالي", "Total")}: ${decimalFormat.format(mv.totalPrice)} $currencySymbol",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    }

                                    if (!mv.partyName.isNullOrBlank() || mv.warehouseName.isNotBlank() || !mv.targetWarehouseName.isNullOrBlank() || mv.note.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        val details = mutableListOf<String>()
                                        if (mv.warehouseName.isNotBlank()) {
                                            if (!mv.targetWarehouseName.isNullOrBlank()) {
                                                details.add(
                                                    if (isEnglish) "${mv.warehouseName} → ${mv.targetWarehouseName}"
                                                    else "${mv.warehouseName} ← ${mv.targetWarehouseName}"
                                                )
                                            } else {
                                                details.add("${AppStrings.tr(isEnglish, "المخزن", "Warehouse")}: ${mv.warehouseName}")
                                            }
                                        }
                                        if (!mv.partyName.isNullOrBlank()) {
                                            details.add("${AppStrings.tr(isEnglish, "الجهة", "Party")}: ${mv.partyName}")
                                        }
                                        if (mv.note.isNotBlank()) details.add(mv.note)
                                        Text(
                                            text = details.joinToString(" • "),
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(AppStrings.tr(isEnglish, "إغلاق", "Close"))
                }
            }
        }
    }
}

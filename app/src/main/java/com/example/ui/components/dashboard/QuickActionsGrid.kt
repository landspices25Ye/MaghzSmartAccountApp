package com.example.ui.components.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.TransactionType
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.theme.BrandAiIndigo
import com.example.ui.theme.InfoCyan
import com.example.ui.theme.MoneyDebtBlue
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.MoneyGold
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen

@Composable
fun QuickActionsGrid(
    onActionClick: (TransactionType) -> Unit,
    onSaleInvoiceClick: () -> Unit = {},
    onPurchaseInvoiceClick: () -> Unit = {},
    onWarehouseTransferClick: () -> Unit = {},
    onTransferClick: () -> Unit,
    onVoiceClick: () -> Unit,
    onReconcileClick: () -> Unit = {},
    onAuditClick: () -> Unit = {},
    onBatchCommandsClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isEnglish = LocalIsEnglish.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = AppStrings.tr(isEnglish, "إجراءات سريعة فورية", "Quick Actions"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActionTile(
                title = AppStrings.tr(isEnglish, "فاتورة مبيعات", "Sale Invoice"),
                icon = Icons.Default.Receipt,
                color = MoneyIncomeGreen,
                onClick = onSaleInvoiceClick,
                tag = "quick_action_sale_invoice",
                modifier = Modifier.weight(1f)
            )

            ActionTile(
                title = AppStrings.tr(isEnglish, "فاتورة مشتريات", "Purchase Inv."),
                icon = Icons.Default.LocalShipping,
                color = InfoCyan,
                onClick = onPurchaseInvoiceClick,
                tag = "quick_action_purchase_invoice",
                modifier = Modifier.weight(1f)
            )

            ActionTile(
                title = AppStrings.tr(isEnglish, "تحويل مخزني", "Stock Transfer"),
                icon = Icons.AutoMirrored.Filled.CompareArrows,
                color = PrimaryGreen,
                onClick = onWarehouseTransferClick,
                tag = "quick_action_warehouse_transfer",
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActionTile(
                title = AppStrings.tr(isEnglish, "قبض عميل", "Receipt"),
                icon = Icons.AutoMirrored.Filled.TrendingUp,
                color = MoneyIncomeGreen,
                onClick = { onActionClick(TransactionType.CUSTOMER_RECEIPT) },
                tag = "quick_action_customer_receipt",
                modifier = Modifier.weight(1f)
            )

            ActionTile(
                title = AppStrings.tr(isEnglish, "دفع مورد", "Payment"),
                icon = Icons.AutoMirrored.Filled.TrendingDown,
                color = MoneyExpenseRed,
                onClick = { onActionClick(TransactionType.SUPPLIER_PAYMENT) },
                tag = "quick_action_supplier_payment",
                modifier = Modifier.weight(1f)
            )

            ActionTile(
                title = AppStrings.tr(isEnglish, "تسجيل مصروف", "Expense"),
                icon = Icons.Default.Payments,
                color = Color(0xFFE11D48),
                onClick = { onActionClick(TransactionType.EXPENSE) },
                tag = "quick_action_expense",
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActionTile(
                title = AppStrings.tr(isEnglish, "دين عميل", "Customer Debt"),
                icon = Icons.AutoMirrored.Filled.TrendingUp,
                color = MoneyDebtBlue,
                onClick = { onActionClick(TransactionType.CUSTOMER_NEW_DEBIT) },
                tag = "quick_action_new_debit",
                modifier = Modifier.weight(1f)
            )

            ActionTile(
                title = AppStrings.tr(isEnglish, "تحويل صناديق", "Cash Transfer"),
                icon = Icons.Default.SwapHoriz,
                color = MoneyGold,
                onClick = onTransferClick,
                tag = "quick_action_transfer",
                modifier = Modifier.weight(1f)
            )

            ActionTile(
                title = AppStrings.tr(isEnglish, "تسجيل صوتي", "Voice Entry"),
                icon = Icons.Default.Mic,
                color = PrimaryGreen,
                onClick = onVoiceClick,
                tag = "quick_action_voice",
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActionTile(
                title = AppStrings.tr(isEnglish, "تسوية وجرد صندوق", "Reconcile Box"),
                icon = Icons.Default.AccountBalanceWallet,
                color = Color(0xFF0D9488),
                onClick = onReconcileClick,
                tag = "quick_action_reconcile",
                modifier = Modifier.weight(1f)
            )

            ActionTile(
                title = AppStrings.tr(isEnglish, "تدقيق مالي ذكي", "Smart Audit"),
                icon = Icons.Default.AutoAwesome,
                color = BrandAiIndigo,
                onClick = onAuditClick,
                tag = "quick_action_audit",
                modifier = Modifier.weight(1f)
            )

            ActionTile(
                title = AppStrings.tr(isEnglish, "حزمة أوامر ⚡", "Batch Entry ⚡"),
                icon = Icons.AutoMirrored.Filled.PlaylistAddCheck,
                color = MoneyGold,
                onClick = onBatchCommandsClick,
                tag = "quick_action_batch_commands",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ActionTile(
    title: String,
    icon: ImageVector,
    color: Color,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .testTag(tag),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 13.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(color.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = color,
                    modifier = Modifier.size(21.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = title,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

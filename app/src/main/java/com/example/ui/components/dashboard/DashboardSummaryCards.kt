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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.theme.BrandAiCyan
import com.example.ui.theme.BrandDeepEmerald
import com.example.ui.theme.BrandMidnightNavy
import com.example.ui.theme.InfoCyan
import com.example.ui.theme.MoneyDebtBlue
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.MoneyGold
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import com.example.ui.viewmodel.FinancialSummary
import java.text.DecimalFormat

@Composable
fun DashboardSummaryCards(
    summary: FinancialSummary,
    totalSalesRevenue: Double = 0.0,
    totalSalesGrossProfit: Double = 0.0,
    totalPurchasesAmount: Double = 0.0,
    totalInventoryCostValue: Double = 0.0,
    warehousesCount: Int = 1,
    productsCount: Int = 0,
    onNavigateToCashBoxes: () -> Unit,
    onNavigateToParties: () -> Unit,
    onNavigateToSales: () -> Unit = {},
    onNavigateToPurchases: () -> Unit = {},
    onNavigateToWarehouses: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isEnglish = LocalIsEnglish.current
    val formatter = remember { DecimalFormat("#,##0.##") }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Executive Net Worth Showcase Card
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .testTag("dashboard_net_worth_card"),
            shape = RoundedCornerShape(22.dp),
            color = BrandMidnightNavy,
            border = BorderStroke(1.dp, BrandAiCyan.copy(alpha = 0.2f)),
            shadowElevation = 4.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                BrandMidnightNavy,
                                Color(0xFF0E233A),
                                BrandDeepEmerald.copy(alpha = 0.85f)
                            )
                        )
                    )
                    .drawBehind {
                        drawCircle(
                            color = BrandAiCyan.copy(alpha = 0.08f),
                            radius = size.height * 0.8f,
                            center = Offset(size.width * 0.92f, size.height * 0.15f)
                        )
                    }
                    .padding(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Payments,
                                    contentDescription = null,
                                    tint = BrandAiCyan,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = AppStrings.tr(isEnglish, "صافي الثروة ورأس المال", "Net Worth & Equity"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                        }

                        Surface(
                            color = if (summary.netWorth >= 0) {
                                MoneyIncomeGreen.copy(alpha = 0.22f)
                            } else {
                                MoneyExpenseRed.copy(alpha = 0.24f)
                            },
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(
                                0.8.dp,
                                if (summary.netWorth >= 0) MoneyIncomeGreen.copy(alpha = 0.5f) else MoneyExpenseRed.copy(alpha = 0.5f)
                            )
                        ) {
                            Text(
                                text = if (summary.netWorth >= 0) AppStrings.tr(isEnglish, "إيجابي", "Positive") else AppStrings.tr(isEnglish, "عجز", "Deficit"),
                                color = if (summary.netWorth >= 0) Color(0xFF6EE7B7) else Color(0xFFFCA5A5),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(
                        text = "${formatter.format(summary.netWorth)} ${summary.currencySymbol}",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )

                    // Inline Frosted Mini-Breakdown Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        NetWorthMiniMetric(
                            label = AppStrings.tr(isEnglish, "النقدية", "Cash"),
                            value = "${formatter.format(summary.totalCash)} ${summary.currencySymbol}",
                            valueColor = Color(0xFF6EE7B7),
                            modifier = Modifier.weight(1f)
                        )
                        NetWorthMiniMetric(
                            label = AppStrings.tr(isEnglish, "عند العملاء", "Receivables"),
                            value = "+${formatter.format(summary.owedToMe)}",
                            valueColor = BrandAiCyan,
                            modifier = Modifier.weight(1f)
                        )
                        NetWorthMiniMetric(
                            label = AppStrings.tr(isEnglish, "للموردين", "Payables"),
                            value = "-${formatter.format(summary.owedByMe)}",
                            valueColor = Color(0xFFFCA5A5),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Row of Cash in hand & Receivables
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SummaryItemCard(
                title = AppStrings.tr(isEnglish, "النقدية بالصناديق", "Cash in Boxes"),
                amount = summary.totalCash,
                currencySymbol = summary.currencySymbol,
                icon = Icons.Default.AccountBalanceWallet,
                color = MoneyIncomeGreen,
                onClick = onNavigateToCashBoxes,
                tag = "dashboard_total_cash_card",
                modifier = Modifier.weight(1f)
            )

            SummaryItemCard(
                title = AppStrings.tr(isEnglish, "ما لي عند العملاء", "Receivables"),
                amount = summary.owedToMe,
                currencySymbol = summary.currencySymbol,
                icon = Icons.AutoMirrored.Filled.TrendingUp,
                color = MoneyDebtBlue,
                onClick = onNavigateToParties,
                tag = "dashboard_owed_to_me_card",
                modifier = Modifier.weight(1f)
            )
        }

        // Row of Payables & Total Assets
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SummaryItemCard(
                title = AppStrings.tr(isEnglish, "ما علي للموردين", "Payables"),
                amount = summary.owedByMe,
                currencySymbol = summary.currencySymbol,
                icon = Icons.AutoMirrored.Filled.TrendingDown,
                color = MoneyExpenseRed,
                onClick = onNavigateToParties,
                tag = "dashboard_owed_by_me_card",
                modifier = Modifier.weight(1f)
            )

            val totalAssets = summary.totalCash + summary.owedToMe
            SummaryItemCard(
                title = AppStrings.tr(isEnglish, "إجمالي الأصول", "Total Assets"),
                amount = totalAssets,
                currencySymbol = summary.currencySymbol,
                icon = Icons.Default.Payments,
                color = MoneyGold,
                onClick = onNavigateToCashBoxes,
                tag = "dashboard_total_assets_card",
                modifier = Modifier.weight(1f)
            )
        }

        // Row of Sales & Purchases KPIs
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SummaryItemCard(
                title = AppStrings.tr(
                    isEnglish,
                    "إجمالي المبيعات (ربح: ${formatter.format(totalSalesGrossProfit)})",
                    "Total Sales (Profit: ${formatter.format(totalSalesGrossProfit)})"
                ),
                amount = totalSalesRevenue,
                currencySymbol = summary.currencySymbol,
                icon = Icons.Default.ShoppingBag,
                color = PrimaryGreen,
                onClick = onNavigateToSales,
                tag = "dashboard_sales_kpi_card",
                modifier = Modifier.weight(1f)
            )

            SummaryItemCard(
                title = AppStrings.tr(isEnglish, "إجمالي المشتريات", "Total Purchases"),
                amount = totalPurchasesAmount,
                currencySymbol = summary.currencySymbol,
                icon = Icons.Default.LocalShipping,
                color = InfoCyan,
                onClick = onNavigateToPurchases,
                tag = "dashboard_purchases_kpi_card",
                modifier = Modifier.weight(1f)
            )
        }

        // Warehouses & Stock Valuation Card
        SummaryItemCard(
            title = AppStrings.tr(
                isEnglish,
                "المخازن ($warehousesCount مخزن • $productsCount صنف)",
                "Warehouses ($warehousesCount sites • $productsCount items)"
            ),
            amount = totalInventoryCostValue,
            currencySymbol = summary.currencySymbol,
            icon = Icons.Default.Inventory2,
            color = PrimaryGreen,
            onClick = onNavigateToWarehouses,
            tag = "dashboard_warehouses_kpi_card",
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun NetWorthMiniMetric(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            fontSize = 10.sp,
            color = Color.White.copy(alpha = 0.68f),
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SummaryItemCard(
    title: String,
    amount: Double,
    currencySymbol: String,
    icon: ImageVector,
    color: Color,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier
) {
    val isEnglish = LocalIsEnglish.current
    val formatter = remember { DecimalFormat("#,##0.##") }

    Card(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable { onClick() }
            .testTag(tag),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(color.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = color,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Icon(
                    imageVector = if (isEnglish) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = AppStrings.tr(isEnglish, "عرض", "View"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "${formatter.format(amount)} $currencySymbol",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

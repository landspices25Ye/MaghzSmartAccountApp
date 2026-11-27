package com.example.ui.components.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ai.ChatReportEngine
import com.example.ai.ChatReportKind
import com.example.ai.ChatReportPayload
import com.example.data.model.CashBox
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.TransactionRecord
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.components.RechartsCashBoxesAnalyticsWebView
import com.example.ui.components.RechartsChartMode
import com.example.ui.components.RechartsComparisonAnalyticsWebView
import com.example.ui.components.RechartsDebtsAnalyticsWebView
import com.example.ui.theme.MoneyDebtBlue
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import com.example.ui.theme.SecondaryTeal
import java.text.DecimalFormat

private enum class AnalyticsDomainTab {
    CASH_BOXES,
    DEBTS,
    VISUAL_SERIES
}

@Composable
fun AiChatRechartsInlineSection(
    payload: ChatReportPayload,
    initiallyExpanded: Boolean = true,
    chartHeight: Dp = 245.dp,
    modifier: Modifier = Modifier
) {
    val isEnglish = LocalIsEnglish.current
    val hasCashBoxes = payload.cashBoxAnalytics.isNotEmpty()
    val hasDebts = payload.debtAnalytics.isNotEmpty() || payload.totalReceivables > 0.0 || payload.totalPayables > 0.0
    val hasVisualSeries = payload.visualSeries.isNotEmpty()
    if (!hasCashBoxes && !hasDebts && !hasVisualSeries) return

    val tabCount = listOf(hasCashBoxes, hasDebts, hasVisualSeries).count { it }
    val defaultDomain = remember(payload.kind, hasCashBoxes, hasDebts, hasVisualSeries) {
        when (payload.kind) {
            ChatReportKind.PARTIES_TRIAL_BALANCE, ChatReportKind.PARTY_STATEMENT ->
                if (hasDebts) AnalyticsDomainTab.DEBTS else if (hasVisualSeries) AnalyticsDomainTab.VISUAL_SERIES else AnalyticsDomainTab.CASH_BOXES
            ChatReportKind.INVENTORY_MOVEMENTS,
            ChatReportKind.PRODUCT_PARTY_MOVEMENTS,
            ChatReportKind.SALES_PURCHASES_DETAILED,
            ChatReportKind.INVENTORY_VALUATION,
            ChatReportKind.PROFIT_AND_LOSS,
            ChatReportKind.EXPENSE_ANALYSIS,
            ChatReportKind.VOUCHERS_REPORT ->
                if (hasVisualSeries) AnalyticsDomainTab.VISUAL_SERIES else if (hasCashBoxes) AnalyticsDomainTab.CASH_BOXES else AnalyticsDomainTab.DEBTS
            else ->
                if (hasCashBoxes) AnalyticsDomainTab.CASH_BOXES else if (hasDebts) AnalyticsDomainTab.DEBTS else AnalyticsDomainTab.VISUAL_SERIES
        }
    }

    var expanded by remember(payload.generatedAtMillis, payload.title) { mutableStateOf(initiallyExpanded) }
    var selectedDomain by remember(payload.generatedAtMillis, payload.title) { mutableStateOf(defaultDomain) }
    var chartMode by remember(payload.generatedAtMillis, payload.title) { mutableStateOf(RechartsChartMode.BAR) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("chat_recharts_inline_section"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(0.8.dp, PrimaryGreen.copy(alpha = 0.25f))
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("recharts_inline_toggle_btn"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Insights,
                        contentDescription = null,
                        tint = PrimaryGreen,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = AppStrings.tr(isEnglish, "التحليلات المرئية (Recharts)", "Visual Analytics"),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) {
                            AppStrings.tr(isEnglish, "إخفاء الرسم البياني", "Hide Chart")
                        } else {
                            AppStrings.tr(isEnglish, "عرض الرسم البياني", "Show Chart")
                        },
                        tint = PrimaryGreen
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Domain & Mode Chips
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (tabCount > 1) {
                            if (hasCashBoxes) {
                                FilterChip(
                                    selected = selectedDomain == AnalyticsDomainTab.CASH_BOXES,
                                    onClick = { selectedDomain = AnalyticsDomainTab.CASH_BOXES },
                                    label = { Text(AppStrings.tr(isEnglish, "الصناديق", "Cash Boxes"), fontSize = 10.sp) },
                                    leadingIcon = {
                                        Icon(Icons.Default.AccountBalance, contentDescription = null, modifier = Modifier.size(14.dp))
                                    },
                                    modifier = Modifier.heightIn(min = 40.dp).testTag("recharts_domain_cashbox_chip"),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = PrimaryGreen.copy(alpha = 0.16f),
                                        selectedLabelColor = PrimaryGreen
                                    )
                                )
                            }
                            if (hasDebts) {
                                FilterChip(
                                    selected = selectedDomain == AnalyticsDomainTab.DEBTS,
                                    onClick = { selectedDomain = AnalyticsDomainTab.DEBTS },
                                    label = { Text(AppStrings.tr(isEnglish, "الديون", "Debts"), fontSize = 10.sp) },
                                    leadingIcon = {
                                        Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(14.dp))
                                    },
                                    modifier = Modifier.heightIn(min = 40.dp).testTag("recharts_domain_debt_chip"),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MoneyDebtBlue.copy(alpha = 0.16f),
                                        selectedLabelColor = MoneyDebtBlue
                                    )
                                )
                            }
                            if (hasVisualSeries) {
                                FilterChip(
                                    selected = selectedDomain == AnalyticsDomainTab.VISUAL_SERIES,
                                    onClick = { selectedDomain = AnalyticsDomainTab.VISUAL_SERIES },
                                    label = { Text(AppStrings.tr(isEnglish, "الأصناف/الأداء", "Breakdown"), fontSize = 10.sp) },
                                    leadingIcon = {
                                        Icon(Icons.Default.Insights, contentDescription = null, modifier = Modifier.size(14.dp))
                                    },
                                    modifier = Modifier.heightIn(min = 40.dp).testTag("recharts_domain_series_chip"),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = SecondaryTeal.copy(alpha = 0.16f),
                                        selectedLabelColor = SecondaryTeal
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        FilterChip(
                            selected = chartMode == RechartsChartMode.BAR,
                            onClick = { chartMode = RechartsChartMode.BAR },
                            label = { Text(AppStrings.tr(isEnglish, "أعمدة", "Bar"), fontSize = 10.sp) },
                            leadingIcon = {
                                Icon(Icons.Default.BarChart, contentDescription = null, modifier = Modifier.size(14.dp))
                            },
                            modifier = Modifier.heightIn(min = 40.dp).testTag("recharts_mode_bar_chip")
                        )
                        FilterChip(
                            selected = chartMode == RechartsChartMode.DONUT,
                            onClick = { chartMode = RechartsChartMode.DONUT },
                            label = { Text(AppStrings.tr(isEnglish, "دائري", "Donut"), fontSize = 10.sp) },
                            leadingIcon = {
                                Icon(Icons.Default.PieChart, contentDescription = null, modifier = Modifier.size(14.dp))
                            },
                            modifier = Modifier.heightIn(min = 40.dp).testTag("recharts_mode_donut_chip")
                        )
                    }

                    when {
                        selectedDomain == AnalyticsDomainTab.VISUAL_SERIES && hasVisualSeries -> {
                            RechartsComparisonAnalyticsWebView(
                                title = payload.visualSeriesTitle ?: payload.title,
                                points = payload.visualSeries,
                                primaryLabel = payload.visualPrimaryLabel,
                                secondaryLabel = payload.visualSecondaryLabel,
                                unitLabel = payload.visualUnitLabel.ifBlank { payload.currencySymbol },
                                mode = chartMode,
                                height = chartHeight
                            )
                        }
                        selectedDomain == AnalyticsDomainTab.CASH_BOXES && hasCashBoxes -> {
                            RechartsCashBoxesAnalyticsWebView(
                                points = payload.cashBoxAnalytics,
                                currencySymbol = payload.currencySymbol,
                                mode = chartMode,
                                height = chartHeight
                            )
                        }
                        hasDebts -> {
                            RechartsDebtsAnalyticsWebView(
                                points = payload.debtAnalytics,
                                totalReceivables = payload.totalReceivables,
                                totalPayables = payload.totalPayables,
                                currencySymbol = payload.currencySymbol,
                                mode = chartMode,
                                height = chartHeight
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AiChatVisualAnalyticsDialog(
    cashBoxes: List<CashBox>,
    parties: List<Party>,
    transactions: List<TransactionRecord>,
    currencySymbol: String,
    onRequestReportPrompt: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val fmt = remember { DecimalFormat("#,##0.##") }
    var selectedDomain by remember { mutableStateOf(AnalyticsDomainTab.CASH_BOXES) }
    var chartMode by remember { mutableStateOf(RechartsChartMode.BAR) }

    val cashBoxPoints = remember(cashBoxes, transactions, isEnglish) {
        ChatReportEngine.buildCashBoxAnalyticsPoints(cashBoxes, transactions)
    }
    val debtPoints = remember(parties, transactions, isEnglish) {
        ChatReportEngine.buildDebtAnalyticsPoints(parties, transactions, limit = 12, isEnglish = isEnglish)
    }

    val totalCash = remember(cashBoxes) { cashBoxes.sumOf { it.balance } }
    val totalReceivables = remember(parties) {
        parties.filter { it.type == PartyType.CUSTOMER && it.balance > 0 }.sumOf { it.balance }
    }
    val totalPayables = remember(parties) {
        parties.filter { it.type == PartyType.SUPPLIER && it.balance > 0 }.sumOf { it.balance }
    }
    val netPosition = totalCash + totalReceivables - totalPayables

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("ai_visual_analytics_dialog"),
            topBar = {
                Surface(color = PrimaryGreen, shadowElevation = 4.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Insights,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = AppStrings.tr(isEnglish, "تحليلات الصناديق والديون (Recharts)", "Cash Boxes & Debts Analytics"),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = AppStrings.tr(isEnglish, "رؤية تفاعلية فورية للسيولة والذمم من بياناتك الفعلية", "Live interactive view of liquidity & receivables from your ledger"),
                                    color = Color.White.copy(alpha = 0.88f),
                                    fontSize = 11.sp
                                )
                            }
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("close_ai_visual_analytics_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = AppStrings.tr(isEnglish, "إغلاق التحليلات", "Close Analytics"),
                                tint = Color.White
                            )
                        }
                    }
                }
            },
            bottomBar = {
                Surface(tonalElevation = 3.dp, shadowElevation = 6.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                onDismiss()
                                onRequestReportPrompt(AppStrings.tr(isEnglish, "تقرير الصناديق والسيولة النقدية", "Cash Boxes & Liquidity Report"))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("request_cashbox_report_from_analytics_btn"),
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.AccountBalance, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(AppStrings.tr(isEnglish, "تقرير الصناديق", "Cash Boxes Report"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onRequestReportPrompt(AppStrings.tr(isEnglish, "تقرير الديون والأرصدة", "Receivables & Payables Report"))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("request_debts_report_from_analytics_btn"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp), tint = SecondaryTeal)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(AppStrings.tr(isEnglish, "تقرير الديون", "Debts Report"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        ) { paddingValues ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = 12.dp),
                contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // KPI 2x2 Summary
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AnalyticsKpiBox(
                                label = AppStrings.tr(isEnglish, "سيولة الصناديق", "Cash Liquidity"),
                                value = "${fmt.format(totalCash)} $currencySymbol",
                                subtitle = AppStrings.tr(isEnglish, "${cashBoxes.size} صندوق", "${cashBoxes.size} boxes"),
                                accent = PrimaryGreen,
                                modifier = Modifier.weight(1f)
                            )
                            AnalyticsKpiBox(
                                label = AppStrings.tr(isEnglish, "صافي المركز المالي", "Net Financial Position"),
                                value = "${fmt.format(netPosition)} $currencySymbol",
                                subtitle = AppStrings.tr(isEnglish, "نقدية + لنا - علينا", "Cash + Recv - Pay"),
                                accent = if (netPosition >= 0) MoneyIncomeGreen else MoneyExpenseRed,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AnalyticsKpiBox(
                                label = AppStrings.tr(isEnglish, "لنا عند العملاء", "Customer Receivables"),
                                value = "${fmt.format(totalReceivables)} $currencySymbol",
                                subtitle = AppStrings.tr(
                                    isEnglish,
                                    "${parties.count { it.type == PartyType.CUSTOMER && it.balance > 0 }} عملاء",
                                    "${parties.count { it.type == PartyType.CUSTOMER && it.balance > 0 }} customers"
                                ),
                                accent = MoneyIncomeGreen,
                                modifier = Modifier.weight(1f)
                            )
                            AnalyticsKpiBox(
                                label = AppStrings.tr(isEnglish, "علينا للموردين", "Supplier Payables"),
                                value = "${fmt.format(totalPayables)} $currencySymbol",
                                subtitle = AppStrings.tr(
                                    isEnglish,
                                    "${parties.count { it.type == PartyType.SUPPLIER && it.balance > 0 }} موردين",
                                    "${parties.count { it.type == PartyType.SUPPLIER && it.balance > 0 }} suppliers"
                                ),
                                accent = MoneyExpenseRed,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Domain & Chart Mode Selectors
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = selectedDomain == AnalyticsDomainTab.CASH_BOXES,
                                onClick = { selectedDomain = AnalyticsDomainTab.CASH_BOXES },
                                label = { Text(AppStrings.tr(isEnglish, "الصناديق والسيولة (${cashBoxPoints.size})", "Cash Boxes (${cashBoxPoints.size})"), fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                                leadingIcon = { Icon(Icons.Default.AccountBalance, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("analytics_tab_cashboxes")
                            )
                            FilterChip(
                                selected = selectedDomain == AnalyticsDomainTab.DEBTS,
                                onClick = { selectedDomain = AnalyticsDomainTab.DEBTS },
                                label = { Text(AppStrings.tr(isEnglish, "الديون والذمم (${debtPoints.size})", "Debts (${debtPoints.size})"), fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("analytics_tab_debts")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = chartMode == RechartsChartMode.BAR,
                                onClick = { chartMode = RechartsChartMode.BAR },
                                label = { Text(AppStrings.tr(isEnglish, "مخطط أعمدة مقارنة", "Bar Comparison"), fontSize = 11.sp) },
                                leadingIcon = { Icon(Icons.Default.BarChart, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("analytics_mode_bar")
                            )
                            FilterChip(
                                selected = chartMode == RechartsChartMode.DONUT,
                                onClick = { chartMode = RechartsChartMode.DONUT },
                                label = { Text(AppStrings.tr(isEnglish, "توزيع نسبي دائري", "Donut Breakdown"), fontSize = 11.sp) },
                                leadingIcon = { Icon(Icons.Default.PieChart, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("analytics_mode_donut")
                            )
                        }
                    }
                }

                // Recharts Canvas Card
                item {
                    if (selectedDomain == AnalyticsDomainTab.CASH_BOXES) {
                        RechartsCashBoxesAnalyticsWebView(
                            points = cashBoxPoints,
                            currencySymbol = currencySymbol,
                            mode = chartMode,
                            height = 275.dp
                        )
                    } else {
                        RechartsDebtsAnalyticsWebView(
                            points = debtPoints,
                            totalReceivables = totalReceivables,
                            totalPayables = totalPayables,
                            currencySymbol = currencySymbol,
                            mode = chartMode,
                            height = 275.dp
                        )
                    }
                }

                // Detailed Breakdown Rows
                if (selectedDomain == AnalyticsDomainTab.CASH_BOXES) {
                    item {
                        Text(
                            text = AppStrings.tr(isEnglish, "تفاصيل أرصدة وتدفقات الصناديق", "Cash Box Balances & Flows"),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryGreen
                        )
                    }
                    items(cashBoxPoints) { cb ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = cb.name + if (cb.isDefault) AppStrings.tr(isEnglish, " (رئيسي)", " (Default)") else "",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        text = AppStrings.tr(
                                            isEnglish,
                                            "وارد: +${fmt.format(cb.inflow)} • صادر: -${fmt.format(cb.outflow)}",
                                            "In: +${fmt.format(cb.inflow)} • Out: -${fmt.format(cb.outflow)}"
                                        ),
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "${fmt.format(cb.balance)} $currencySymbol",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = if (cb.balance >= 0) PrimaryGreen else MoneyExpenseRed
                                )
                            }
                        }
                    }
                } else {
                    item {
                        Text(
                            text = AppStrings.tr(isEnglish, "أبرز الذمم والأرصدة المفتوحة", "Top Open Receivables & Payables"),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MoneyDebtBlue
                        )
                    }
                    if (debtPoints.isEmpty()) {
                        item {
                            Text(
                                text = AppStrings.tr(isEnglish, "لا توجد ديون أو التزامات مفتوحة حالياً.", "No open receivables or payables."),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        items(debtPoints) { d ->
                            val toneColor = if (d.isReceivable) MoneyIncomeGreen else MoneyExpenseRed
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${d.name} (${d.partyRole})",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = if (d.isReceivable) AppStrings.tr(isEnglish, "لنا عند الطرف", "Owes Us") else AppStrings.tr(isEnglish, "التزام علينا للطرف", "We Owe"),
                                            fontSize = 11.sp,
                                            color = toneColor
                                        )
                                    }
                                    Text(
                                        text = "${fmt.format(d.netBalance)} $currencySymbol",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = toneColor
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalyticsKpiBox(
    label: String,
    value: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.08f),
        border = BorderStroke(0.8.dp, accent.copy(alpha = 0.25f))
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

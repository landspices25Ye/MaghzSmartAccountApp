package com.example.ui.components.reports

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import android.app.Activity
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AccountCategory
import com.example.data.model.TrialBalanceRow
import com.example.ui.viewmodel.AccountingViewModel
import java.text.DecimalFormat

@Composable
fun FinancialStatementsView(
    viewModel: AccountingViewModel,
    currencySymbol: String = "ر.س",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? Activity

    val trialBalance by viewModel.trialBalance.collectAsStateWithLifecycle()
    val financialSummary by viewModel.financialStatementSummary.collectAsStateWithLifecycle()
    val auditReport by viewModel.auditReport.collectAsStateWithLifecycle()
    val isAuditing by viewModel.isAuditing.collectAsStateWithLifecycle()
    val journalEntriesWithLines by viewModel.journalEntriesWithLines.collectAsStateWithLifecycle()

    val decimalFormat = remember { DecimalFormat("#,##0.##") }
    val jDateFormat = remember { java.text.SimpleDateFormat("yy/MM/dd HH:mm", java.util.Locale.ENGLISH) }

    LaunchedEffect(Unit) {
        viewModel.refreshFinancialStatements()
    }

    val totalDebit = remember(trialBalance) { trialBalance.sumOf { it.totalDebit } }
    val totalCredit = remember(trialBalance) { trialBalance.sumOf { it.totalCredit } }
    val isBalanced = remember(totalDebit, totalCredit) { Math.abs(totalDebit - totalCredit) < 0.01 }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 80.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Executive Financial Summary Cards (قائمة الدخل والميزانية التقديرية)
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "القوائم المالية والمركز المالي (P&L)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        OutlinedButton(
                            onClick = { viewModel.refreshFinancialStatements() },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("تحديث", fontSize = 11.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (financialSummary != null) {
                        val summ = financialSummary!!
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            KpiTile(
                                title = "إجمالي الأصول",
                                value = "${decimalFormat.format(summ.totalAssets)} $currencySymbol",
                                color = Color(0xFF10B981),
                                modifier = Modifier.weight(1f)
                            )
                            KpiTile(
                                title = "الخصوم والالتزامات",
                                value = "${decimalFormat.format(summ.totalLiabilities)} $currencySymbol",
                                color = Color(0xFFEF4444),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            KpiTile(
                                title = "رأس المال العامل",
                                value = "${decimalFormat.format(summ.workingCapital)} $currencySymbol",
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            KpiTile(
                                title = "صافي الربح التشغيلي",
                                value = "${decimalFormat.format(summ.netProfit)} $currencySymbol",
                                color = if (summ.netProfit >= 0) Color(0xFF10B981) else Color(0xFFEF4444),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            KpiTile(
                                title = "إجمالي الإيرادات",
                                value = "${decimalFormat.format(summ.totalRevenue)} $currencySymbol",
                                color = Color(0xFF059669),
                                modifier = Modifier.weight(1f)
                            )
                            KpiTile(
                                title = "المصروفات التشغيلية",
                                value = "${decimalFormat.format(summ.totalExpenses)} $currencySymbol",
                                color = Color(0xFFDC2626),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // 2. Automated Financial Audit Tool Trigger
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Psychology,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "مدقق الذكاء الاصطناعي والمطابقة (Audit Engine)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "فحص تلقائي للصناديق المكشوفة، تكرار العمليات، وتوازن القيود",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Button(
                        onClick = { viewModel.runComprehensiveAudit() },
                        enabled = !isAuditing,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        if (isAuditing) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("جاري الفحص المالي...")
                        } else {
                            Text("تشغيل التدقيق المالي الشامل الآن 🔍", fontWeight = FontWeight.Bold)
                        }
                    }

                    auditReport?.let { report ->
                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (report.isBalanced) Icons.Default.CheckCircle else Icons.Default.Warning,
                                contentDescription = null,
                                tint = if (report.isBalanced) Color(0xFF10B981) else Color(0xFFF59E0B),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (report.isBalanced) "دفتر اليومية متوازن (${decimalFormat.format(report.totalDebit)} $currencySymbol)" else "يوجد فارق غير متوازن قدره ${decimalFormat.format(report.debitCreditDifference)} $currencySymbol",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (report.anomalies.isEmpty()) {
                            Text(
                                text = "🎉 ممتاز! لا توجد أي أخطاء أو شذوذ حسابي أو صناديق مكشوفة.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF10B981),
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        } else {
                            Text(
                                text = "⚠️ تم اكتشاف (${report.anomalies.size}) ملاحظة محاسبية:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFEF4444),
                                modifier = Modifier.padding(top = 6.dp)
                            )

                            Column(modifier = Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                report.anomalies.forEach { anomaly ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surface,
                                        shape = RoundedCornerShape(8.dp),
                                        tonalElevation = 1.dp,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(8.dp)) {
                                            Text(
                                                text = "• ${anomaly.title} [${anomaly.severity.titleAr}]",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFFDC2626)
                                            )
                                            Text(
                                                text = anomaly.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontSize = 11.sp
                                            )
                                            if (anomaly.suggestedFix.isNotBlank()) {
                                                Text(
                                                    text = "💡 الحل: ${anomaly.suggestedFix}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontSize = 10.sp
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
        }

        // 3. Trial Balance Section (ميزان المراجعة العام)
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "ميزان المراجعة العام (General Trial Balance)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "تجميع كافة حسابات الأصول والخصوم والمصروفات والإيرادات",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isBalanced) Color(0xFF10B981).copy(alpha = 0.15f) else Color(0xFFEF4444).copy(alpha = 0.15f))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = if (isBalanced) "متوازن 100% ✓" else "غير متوازن ⚠",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isBalanced) Color(0xFF059669) else Color(0xFFDC2626)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // High-density Emerald Header & Zebra-Striped Trial Balance Table
                    val tbScroll = rememberScrollState()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .horizontalScroll(tbScroll)
                    ) {
                        Row(
                            modifier = Modifier.background(
                                Brush.horizontalGradient(
                                    listOf(com.example.ui.theme.PrimaryGreen, Color(0xFF147A4B))
                                )
                            ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("#", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(34.dp).padding(vertical = 8.dp))
                            Text("اسم الحساب", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(150.dp).padding(horizontal = 6.dp, vertical = 8.dp))
                            Text("التصنيف", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(108.dp).padding(horizontal = 6.dp, vertical = 8.dp))
                            Text("مجموع مدين", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(96.dp).padding(horizontal = 6.dp, vertical = 8.dp))
                            Text("مجموع دائن", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(96.dp).padding(horizontal = 6.dp, vertical = 8.dp))
                            Text("صافي الرصيد", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(114.dp).padding(horizontal = 6.dp, vertical = 8.dp))
                        }

                        if (trialBalance.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .width(598.dp)
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "لا توجد حركات مسجلة لتوليد ميزان المراجعة بعد.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            trialBalance.forEachIndexed { idx, row ->
                                val bg = if (idx % 2 == 0) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)
                                val netText = when {
                                    row.netDebit > 0 -> "${decimalFormat.format(row.netDebit)} مدين"
                                    row.netCredit > 0 -> "${decimalFormat.format(row.netCredit)} دائن"
                                    else -> "0.00"
                                }
                                Row(
                                    modifier = Modifier.background(bg),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${idx + 1}", fontSize = 11.sp, color = MaterialTheme.colorScheme.outline, textAlign = TextAlign.Center, modifier = Modifier.width(34.dp).padding(vertical = 7.dp))
                                    Text(row.accountName, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(150.dp).padding(horizontal = 6.dp, vertical = 7.dp))
                                    Text(row.category.titleAr, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(108.dp).padding(horizontal = 6.dp, vertical = 7.dp))
                                    Text(if (row.totalDebit > 0) decimalFormat.format(row.totalDebit) else "-", fontSize = 11.sp, color = Color(0xFF10B981), textAlign = TextAlign.End, modifier = Modifier.width(96.dp).padding(horizontal = 6.dp, vertical = 7.dp))
                                    Text(if (row.totalCredit > 0) decimalFormat.format(row.totalCredit) else "-", fontSize = 11.sp, color = Color(0xFFEF4444), textAlign = TextAlign.End, modifier = Modifier.width(96.dp).padding(horizontal = 6.dp, vertical = 7.dp))
                                    Text(
                                        text = netText,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (row.netDebit > 0) Color(0xFF10B981) else if (row.netCredit > 0) Color(0xFFEF4444) else MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.width(114.dp).padding(horizontal = 6.dp, vertical = 7.dp)
                                    )
                                }
                                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            }

                            Row(
                                modifier = Modifier.background(com.example.ui.theme.PrimaryGreen.copy(alpha = 0.12f)),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "الإجمالي المتطابق (${trialBalance.size} حساب):",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = com.example.ui.theme.PrimaryGreen,
                                    modifier = Modifier.width(292.dp).padding(horizontal = 8.dp, vertical = 8.dp)
                                )
                                Text(decimalFormat.format(totalDebit), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF10B981), textAlign = TextAlign.End, modifier = Modifier.width(96.dp).padding(horizontal = 6.dp, vertical = 8.dp))
                                Text(decimalFormat.format(totalCredit), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFEF4444), textAlign = TextAlign.End, modifier = Modifier.width(96.dp).padding(horizontal = 6.dp, vertical = 8.dp))
                                Text(
                                    text = if (isBalanced) "متوازن 0.00 ✓" else decimalFormat.format(Math.abs(totalDebit - totalCredit)),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isBalanced) Color(0xFF10B981) else Color(0xFFEF4444),
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.width(114.dp).padding(horizontal = 6.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }

                    if (trialBalance.isNotEmpty()) {

                        Spacer(modifier = Modifier.height(14.dp))

                        // Export Buttons for Trial Balance & Statements
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    val file = com.example.export.ExcelExportHelper.exportGeneralTrialBalanceToExcel(
                                        context = context,
                                        trialBalance = trialBalance,
                                        summary = financialSummary,
                                        currencySymbol = currencySymbol
                                    )
                                    if (file != null) {
                                        com.example.export.ExcelExportHelper.shareFile(context, file)
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669))
                            ) {
                                Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("تصدير إكسل (CSV)", fontSize = 11.sp)
                            }

                            OutlinedButton(
                                onClick = {
                                    if (activity != null) {
                                        com.example.export.PdfExportHelper.printGeneralTrialBalancePdf(
                                            activity = activity,
                                            trialBalance = trialBalance,
                                            summary = financialSummary,
                                            currencySymbol = currencySymbol
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("طباعة PDF رسمي", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        // 4. High-Density Double-Entry Journal Entries Ledger Table
        if (journalEntriesWithLines.isNotEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "سجل قيود اليومية المزدوجة (${journalEntriesWithLines.size} قيد)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = com.example.ui.theme.PrimaryGreen
                        )
                        Text(
                            text = "عرض تفصيلي مضغوط لكل قيد محاسبي وطرفيه المدين والدائن",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        val jScroll = rememberScrollState()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .horizontalScroll(jScroll)
                        ) {
                            Row(
                                modifier = Modifier.background(
                                    Brush.horizontalGradient(
                                        listOf(com.example.ui.theme.PrimaryGreen, Color(0xFF147A4B))
                                    )
                                ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("رقم القيد", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(86.dp).padding(horizontal = 6.dp, vertical = 8.dp))
                                Text("التاريخ", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(104.dp).padding(horizontal = 6.dp, vertical = 8.dp))
                                Text("الحساب المدين", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(124.dp).padding(horizontal = 6.dp, vertical = 8.dp))
                                Text("الحساب الدائن", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(124.dp).padding(horizontal = 6.dp, vertical = 8.dp))
                                Text("البيان", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(156.dp).padding(horizontal = 6.dp, vertical = 8.dp))
                                Text("المبلغ", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(90.dp).padding(horizontal = 6.dp, vertical = 8.dp))
                                Text("التوازن", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(62.dp).padding(horizontal = 4.dp, vertical = 8.dp))
                            }

                            journalEntriesWithLines.forEachIndexed { idx, jwl ->
                                val bg = if (idx % 2 == 0) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)
                                val debitAccs = jwl.lines.filter { it.debit > 0 }.joinToString("، ") { it.accountName }.ifBlank { "-" }
                                val creditAccs = jwl.lines.filter { it.credit > 0 }.joinToString("، ") { it.accountName }.ifBlank { "-" }
                                val jCurr = jwl.entry.currency.ifBlank { currencySymbol }

                                Row(
                                    modifier = Modifier.background(bg),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(jwl.entry.entryNumber, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = com.example.ui.theme.PrimaryGreen, maxLines = 1, modifier = Modifier.width(86.dp).padding(horizontal = 6.dp, vertical = 7.dp))
                                    Text(jDateFormat.format(java.util.Date(jwl.entry.timestamp)), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.width(104.dp).padding(horizontal = 6.dp, vertical = 7.dp))
                                    Text(debitAccs, fontSize = 11.sp, color = Color(0xFF10B981), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(124.dp).padding(horizontal = 6.dp, vertical = 7.dp))
                                    Text(creditAccs, fontSize = 11.sp, color = Color(0xFFEF4444), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(124.dp).padding(horizontal = 6.dp, vertical = 7.dp))
                                    Text(jwl.entry.description, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(156.dp).padding(horizontal = 6.dp, vertical = 7.dp))
                                    Text("${decimalFormat.format(jwl.totalDebit)} $jCurr", fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(90.dp).padding(horizontal = 6.dp, vertical = 7.dp))
                                    Text(
                                        text = if (jwl.isBalanced) "متزن ✓" else "فارق!",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (jwl.isBalanced) Color(0xFF10B981) else Color(0xFFEF4444),
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.width(62.dp).padding(horizontal = 4.dp, vertical = 7.dp)
                                    )
                                }
                                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun KpiTile(
    title: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        tonalElevation = 1.dp,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(text = title, fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = color
            )
        }
    }
}

@Composable
fun TrialBalanceItemRow(
    row: TrialBalanceRow,
    decimalFormat: DecimalFormat,
    currencySymbol: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(2f)) {
            Text(text = row.accountName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            Text(
                text = row.category.titleAr,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }

        Text(
            text = if (row.totalDebit > 0) decimalFormat.format(row.totalDebit) else "-",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1.1f)
        )

        Text(
            text = if (row.totalCredit > 0) decimalFormat.format(row.totalCredit) else "-",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1.1f)
        )

        val netText = if (row.netDebit > 0) "${decimalFormat.format(row.netDebit)} (مدين)" else if (row.netCredit > 0) "${decimalFormat.format(row.netCredit)} (دائن)" else "0.00"
        Text(
            text = netText,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = if (row.netDebit > 0) Color(0xFF10B981) else if (row.netCredit > 0) Color(0xFFEF4444) else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1.2f)
        )
    }
}

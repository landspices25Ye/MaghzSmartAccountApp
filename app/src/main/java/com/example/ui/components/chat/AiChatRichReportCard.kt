package com.example.ui.components.chat

import android.app.Activity
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ai.ChatReportKind
import com.example.ai.ChatReportPayload
import com.example.ai.ChatReportTableRow
import com.example.ai.ReportMetricTone
import com.example.export.ExcelExportHelper
import com.example.export.PdfExportHelper
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.theme.MoneyDebtBlue
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.MoneyGold
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import com.example.ui.theme.SecondaryTeal
import java.util.Locale

@Composable
fun AiChatRichReportCard(
    payload: ChatReportPayload,
    onOpenTransactionById: ((Long) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isEnglish = LocalIsEnglish.current
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    var showFullModal by remember(payload.generatedAtMillis, payload.title) { mutableStateOf(false) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("chat_rich_report_card"),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 1. Gradient Header Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(PrimaryGreen, SecondaryTeal)
                        )
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                color = Color.White.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.size(30.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = reportKindIcon(payload.kind),
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = payload.title,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = payload.subtitle,
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = Color.White.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DateRange,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = payload.dateRangeLabel,
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Surface(
                            color = Color.White.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Verified,
                                    contentDescription = null,
                                    tint = Color(0xFFA6F2C0),
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = AppStrings.tr(isEnglish, "بيانات فعلية 100%", "100% Live Data"),
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 2. KPI 2-Column Grid
                if (payload.kpis.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        payload.kpis.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                pair.forEach { kpi ->
                                    val toneColor = toneToColor(kpi.tone)
                                    Surface(
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp),
                                        color = toneColor.copy(alpha = 0.08f),
                                        border = BorderStroke(0.5.dp, toneColor.copy(alpha = 0.25f))
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = kpi.label,
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = kpi.value,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = toneColor,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            kpi.subtitle?.takeIf { it.isNotBlank() }?.let { sub ->
                                                Text(
                                                    text = sub,
                                                    fontSize = 9.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                                if (pair.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                // 3. Highlights / Alerts
                if (payload.highlights.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                        border = BorderStroke(0.5.dp, PrimaryGreen.copy(alpha = 0.25f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            payload.highlights.take(4).forEach { h ->
                                Text(
                                    text = h,
                                    fontSize = 10.5.sp,
                                    lineHeight = 15.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                // 3.5 Interactive Recharts Visual Analytics
                if (payload.cashBoxAnalytics.isNotEmpty() || payload.debtAnalytics.isNotEmpty() || payload.visualSeries.isNotEmpty()) {
                    val autoExpand = payload.kind in listOf(
                        ChatReportKind.CASHBOX_STATEMENT,
                        ChatReportKind.PARTIES_TRIAL_BALANCE,
                        ChatReportKind.PARTY_STATEMENT,
                        ChatReportKind.EXECUTIVE_DAILY,
                        ChatReportKind.PERIOD_SUMMARY,
                        ChatReportKind.INVENTORY_MOVEMENTS,
                        ChatReportKind.PRODUCT_PARTY_MOVEMENTS,
                        ChatReportKind.SALES_PURCHASES_DETAILED,
                        ChatReportKind.INVENTORY_VALUATION,
                        ChatReportKind.VOUCHERS_REPORT
                    )
                    AiChatRechartsInlineSection(
                        payload = payload,
                        initiallyExpanded = autoExpand,
                        chartHeight = 235.dp
                    )
                }

                // 4. Breakdown Share & Budget Bars
                if (payload.breakdown.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            text = payload.breakdownTitle ?: AppStrings.tr(isEnglish, "التفصيل التحليلي", "Analytical Breakdown"),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryGreen
                        )
                        payload.breakdown.take(5).forEach { item ->
                            val barColor = if (item.isWarning) MoneyExpenseRed else PrimaryGreen
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${item.label} (${item.count})",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.amountFormatted} (${String.format(Locale.ENGLISH, "%.0f", item.sharePercent)}%)",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = barColor
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { (item.sharePercent / 100.0).toFloat().coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    color = barColor,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                                if (!item.budgetLimitFormatted.isNullOrBlank() && item.budgetUsagePercent != null) {
                                    Text(
                                        text = AppStrings.tr(
                                            isEnglish,
                                            "الميزانية: ${item.budgetLimitFormatted} (مستهلك ${String.format(Locale.ENGLISH, "%.0f", item.budgetUsagePercent)}%)",
                                            "Budget: ${item.budgetLimitFormatted} (${String.format(Locale.ENGLISH, "%.0f", item.budgetUsagePercent)}% used)"
                                        ),
                                        fontSize = 9.sp,
                                        color = if (item.isWarning) MoneyExpenseRed else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. Compact Horizontal-Scrollable Table Preview (First 6 rows)
                if (payload.columns.isNotEmpty() && payload.rows.isNotEmpty()) {
                    val previewRows = remember(payload.rows) { payload.rows.take(6) }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = AppStrings.tr(
                                    isEnglish,
                                    "معاينة الجدول (${previewRows.size} من ${payload.totalRowCount})",
                                    "Table Preview (${previewRows.size} of ${payload.totalRowCount})"
                                ),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryGreen
                            )
                            Text(
                                text = AppStrings.tr(isEnglish, "اسحب أفقياً ←", "Scroll →"),
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            val scrollState = rememberScrollState()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(scrollState)
                            ) {
                                // Header row
                                Row(
                                    modifier = Modifier
                                        .background(PrimaryGreen.copy(alpha = 0.12f))
                                        .padding(vertical = 6.dp, horizontal = 6.dp)
                                ) {
                                    payload.columns.forEachIndexed { idx, col ->
                                        Text(
                                            text = col,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PrimaryGreen,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.width(columnWidthFor(idx, payload.columns.size))
                                        )
                                    }
                                }

                                previewRows.forEachIndexed { rIdx, row ->
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                    val rowBg = if (rIdx % 2 == 1) {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)
                                    } else {
                                        Color.Transparent
                                    }
                                    Row(
                                        modifier = Modifier
                                            .background(rowBg)
                                            .let { m ->
                                                val txId = row.transactionId
                                                if (txId != null && onOpenTransactionById != null) {
                                                    m.clickable { onOpenTransactionById(txId) }
                                                } else m
                                            }
                                            .padding(vertical = 6.dp, horizontal = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        row.cells.forEachIndexed { cIdx, cell ->
                                            val cellColor = if (cIdx == row.cells.lastIndex && row.tone != ReportMetricTone.PRIMARY) {
                                                toneToColor(row.tone)
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            }
                                            Text(
                                                text = cell,
                                                fontSize = 10.sp,
                                                color = cellColor,
                                                fontWeight = if (cIdx == 0 || cIdx == row.cells.lastIndex) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.width(columnWidthFor(cIdx, payload.columns.size))
                                            )
                                        }
                                    }
                                }

                                if (payload.totalsRow.isNotEmpty()) {
                                    HorizontalDivider(color = PrimaryGreen.copy(alpha = 0.4f))
                                    Row(
                                        modifier = Modifier
                                            .background(PrimaryGreen.copy(alpha = 0.1f))
                                            .padding(vertical = 6.dp, horizontal = 6.dp)
                                    ) {
                                        payload.totalsRow.forEachIndexed { cIdx, cell ->
                                            Text(
                                                text = cell,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PrimaryGreen,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.width(columnWidthFor(cIdx, payload.columns.size))
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 6. Action Buttons Row
                Button(
                    onClick = { showFullModal = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("open_full_chat_report_btn"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen)
                ) {
                    Icon(
                        imageVector = Icons.Default.Fullscreen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = AppStrings.tr(
                            isEnglish,
                            "عرض التقرير الكامل (${payload.totalRowCount})",
                            "View Full Report (${payload.totalRowCount})"
                        ),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val activity = context as? Activity
                            if (activity != null) {
                                PdfExportHelper.printStructuredChatReport(activity, payload, isEnglish = isEnglish)
                            } else {
                                Toast.makeText(
                                    context,
                                    AppStrings.tr(isEnglish, "تعذر فتح نافذة الطباعة من هذا السياق", "Unable to open print preview"),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("export_chat_report_pdf_btn"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(15.dp), tint = PrimaryGreen)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("PDF", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = {
                            val file = ExcelExportHelper.exportStructuredChatReportToExcel(context, payload, isEnglish = isEnglish)
                            if (file != null) {
                                ExcelExportHelper.shareFile(context, file)
                            } else {
                                Toast.makeText(
                                    context,
                                    AppStrings.tr(isEnglish, "تعذر إنشاء ملف Excel", "Failed to create Excel file"),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("export_chat_report_excel_btn"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(15.dp), tint = SecondaryTeal)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Excel", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(formatPayloadAsPlainText(payload)))
                            Toast.makeText(
                                context,
                                AppStrings.tr(isEnglish, "تم نسخ التقرير بصيغة نصية منظمة", "Report copied as formatted text"),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("copy_chat_report_btn"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(AppStrings.tr(isEnglish, "نسخ", "Copy"), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showFullModal) {
        FullScreenChatReportModal(
            payload = payload,
            onOpenTransactionById = onOpenTransactionById,
            onDismiss = { showFullModal = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FullScreenChatReportModal(
    payload: ChatReportPayload,
    onOpenTransactionById: ((Long) -> Unit)?,
    onDismiss: () -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }

    val filteredRows = remember(payload.rows, searchQuery) {
        val q = searchQuery.trim()
        if (q.isBlank()) payload.rows
        else payload.rows.filter { row ->
            row.cells.any { cell -> cell.contains(q, ignoreCase = true) }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("full_chat_report_modal"),
            topBar = {
                Surface(
                    color = PrimaryGreen,
                    shadowElevation = 4.dp
                ) {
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
                                imageVector = reportKindIcon(payload.kind),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = payload.title,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = AppStrings.tr(
                                        isEnglish,
                                        "${payload.dateRangeLabel} • ${payload.totalRowCount} سجل",
                                        "${payload.dateRangeLabel} • ${payload.totalRowCount} records"
                                    ),
                                    color = Color.White.copy(alpha = 0.88f),
                                    fontSize = 11.sp
                                )
                            }
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("close_full_chat_report_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = AppStrings.tr(isEnglish, "إغلاق التقرير", "Close Report"),
                                tint = Color.White
                            )
                        }
                    }
                }
            },
            bottomBar = {
                Surface(
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val activity = context as? Activity
                                if (activity != null) {
                                    PdfExportHelper.printStructuredChatReport(activity, payload, isEnglish = isEnglish)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(AppStrings.tr(isEnglish, "طباعة PDF", "Print PDF"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = {
                                val file = ExcelExportHelper.exportStructuredChatReportToExcel(context, payload, isEnglish = isEnglish)
                                if (file != null) {
                                    ExcelExportHelper.shareFile(context, file)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(16.dp), tint = SecondaryTeal)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(AppStrings.tr(isEnglish, "تصدير Excel", "Export Excel"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, formatPayloadAsPlainText(payload))
                                }
                                context.startActivity(Intent.createChooser(sendIntent, AppStrings.tr(isEnglish, "مشاركة التقرير", "Share Report")))
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = AppStrings.tr(isEnglish, "مشاركة نص التقرير", "Share Report Text"), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        ) { paddingValues ->
            val tableScrollState = rememberScrollState()

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = 12.dp),
                contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Active Filter Chips
                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ReportFilterPill(AppStrings.tr(isEnglish, "الفترة: ${payload.dateRangeLabel}", "Period: ${payload.dateRangeLabel}"))
                        payload.productName?.let { ReportFilterPill(AppStrings.tr(isEnglish, "الصنف: $it", "Item: $it")) }
                        payload.partyName?.let { ReportFilterPill(AppStrings.tr(isEnglish, "الطرف: $it", "Party: $it")) }
                        payload.cashBoxName?.let { ReportFilterPill(AppStrings.tr(isEnglish, "الصندوق: $it", "Box: $it")) }
                        payload.warehouseName?.let { ReportFilterPill(AppStrings.tr(isEnglish, "المخزن: $it", "Warehouse: $it")) }
                        payload.categoryFilter?.let { ReportFilterPill(AppStrings.tr(isEnglish, "التصنيف: $it", "Category: $it")) }
                        payload.minAmount?.let { ReportFilterPill(AppStrings.tr(isEnglish, "الحد الأدنى: $it", "Min: $it")) }
                        payload.maxAmount?.let { ReportFilterPill(AppStrings.tr(isEnglish, "الحد الأعلى: $it", "Max: $it")) }
                    }
                }

                // KPIs
                if (payload.kpis.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            payload.kpis.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    pair.forEach { kpi ->
                                        val toneColor = toneToColor(kpi.tone)
                                        Surface(
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(12.dp),
                                            color = toneColor.copy(alpha = 0.08f),
                                            border = BorderStroke(1.dp, toneColor.copy(alpha = 0.25f))
                                        ) {
                                            Column(modifier = Modifier.padding(10.dp)) {
                                                Text(kpi.label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text(kpi.value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = toneColor)
                                                kpi.subtitle?.let {
                                                    Text(it, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }
                                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                // Highlights
                if (payload.highlights.isNotEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                payload.highlights.forEach { h ->
                                    Text(h, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                }

                // Visual Recharts Analytics inside Full-Screen Modal
                if (payload.cashBoxAnalytics.isNotEmpty() || payload.debtAnalytics.isNotEmpty() || payload.visualSeries.isNotEmpty()) {
                    item {
                        AiChatRechartsInlineSection(
                            payload = payload,
                            initiallyExpanded = true,
                            chartHeight = 270.dp
                        )
                    }
                }

                // Search input
                if (payload.rows.isNotEmpty()) {
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = {
                                Text(
                                    AppStrings.tr(
                                        isEnglish,
                                        "ابحث داخل جدول التقرير (الاسم، البيان، المرجع، المبلغ...)",
                                        "Search report table (name, notes, ref #, amount...)"
                                    ),
                                    fontSize = 12.sp
                                )
                            },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotBlank()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = AppStrings.tr(isEnglish, "مسح البحث", "Clear Search"))
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chat_report_search_input")
                        )
                    }
                }

                // Table Header
                if (payload.columns.isNotEmpty()) {
                    item {
                        Column {
                            Text(
                                text = AppStrings.tr(
                                    isEnglish,
                                    "الجدول التفصيلي (${filteredRows.size} صف)",
                                    "Detailed Table (${filteredRows.size} rows)"
                                ),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryGreen,
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                            Surface(
                                shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp),
                                color = PrimaryGreen
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(tableScrollState)
                                        .padding(vertical = 8.dp, horizontal = 8.dp)
                                ) {
                                    payload.columns.forEachIndexed { idx, col ->
                                        Text(
                                            text = col,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.width(columnWidthFor(idx, payload.columns.size, wide = true))
                                        )
                                    }
                                    if (onOpenTransactionById != null && payload.rows.any { it.transactionId != null }) {
                                        Text(
                                            text = AppStrings.tr(isEnglish, "عرض", "Open"),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            modifier = Modifier.width(44.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    itemsIndexed(filteredRows) { index, row ->
                        FullReportTableRowItem(
                            row = row,
                            index = index,
                            columnCount = payload.columns.size,
                            scrollState = tableScrollState,
                            onOpenTransactionById = onOpenTransactionById
                        )
                    }

                    if (payload.totalsRow.isNotEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp),
                                color = PrimaryGreen.copy(alpha = 0.14f)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(tableScrollState)
                                        .padding(vertical = 9.dp, horizontal = 8.dp)
                                ) {
                                    payload.totalsRow.forEachIndexed { cIdx, cell ->
                                        Text(
                                            text = cell,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PrimaryGreen,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.width(columnWidthFor(cIdx, payload.columns.size, wide = true))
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

@Composable
private fun FullReportTableRowItem(
    row: ChatReportTableRow,
    index: Int,
    columnCount: Int,
    scrollState: androidx.compose.foundation.ScrollState,
    onOpenTransactionById: ((Long) -> Unit)?
) {
    val bg = when {
        row.tone == ReportMetricTone.WARNING -> MoneyGold.copy(alpha = 0.12f)
        index % 2 == 1 -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        else -> MaterialTheme.colorScheme.surface
    }
    val txId = row.transactionId
    val canOpen = txId != null && onOpenTransactionById != null

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(bg)
                .let { m -> if (canOpen) m.clickable { onOpenTransactionById!!.invoke(txId!!) } else m }
                .horizontalScroll(scrollState)
                .padding(vertical = 8.dp, horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            row.cells.forEachIndexed { cIdx, cell ->
                val color = if (cIdx == row.cells.lastIndex && row.tone != ReportMetricTone.PRIMARY) {
                    toneToColor(row.tone)
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
                Text(
                    text = cell,
                    fontSize = 11.sp,
                    color = color,
                    fontWeight = if (cIdx == 0 || cIdx == row.cells.lastIndex) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(columnWidthFor(cIdx, columnCount, wide = true))
                )
            }
            if (canOpen) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = "Open entry",
                    tint = PrimaryGreen,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    }
}

@Composable
private fun ReportFilterPill(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = PrimaryGreen.copy(alpha = 0.1f),
        border = BorderStroke(0.5.dp, PrimaryGreen.copy(alpha = 0.3f))
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = PrimaryGreen,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

private fun columnWidthFor(index: Int, totalColumns: Int, wide: Boolean = false): androidx.compose.ui.unit.Dp {
    val scale = if (wide) 1.15f else 1.0f
    val base = when {
        index == 0 -> 34f
        totalColumns <= 4 -> 115f
        index == 1 -> 95f
        else -> 88f
    }
    return (base * scale).dp
}

private fun toneToColor(tone: ReportMetricTone): Color {
    return when (tone) {
        ReportMetricTone.INCOME -> MoneyIncomeGreen
        ReportMetricTone.EXPENSE -> MoneyExpenseRed
        ReportMetricTone.WARNING -> MoneyGold
        ReportMetricTone.INFO -> MoneyDebtBlue
        ReportMetricTone.PRIMARY -> PrimaryGreen
    }
}

private fun reportKindIcon(kind: ChatReportKind): ImageVector {
    return when (kind) {
        ChatReportKind.EXECUTIVE_DAILY, ChatReportKind.PERIOD_SUMMARY -> Icons.Default.Assessment
        ChatReportKind.PARTY_STATEMENT, ChatReportKind.PARTIES_TRIAL_BALANCE -> Icons.AutoMirrored.Filled.ReceiptLong
        ChatReportKind.CASHBOX_STATEMENT -> Icons.Default.AccountBalance
        ChatReportKind.EXPENSE_ANALYSIS -> Icons.Default.Payments
        ChatReportKind.PROFIT_AND_LOSS -> Icons.AutoMirrored.Filled.TrendingUp
        ChatReportKind.SALES_PURCHASES_DETAILED -> Icons.Default.ShoppingBag
        ChatReportKind.INVENTORY_VALUATION -> Icons.Default.Inventory2
        ChatReportKind.INVENTORY_MOVEMENTS -> Icons.AutoMirrored.Filled.CompareArrows
        ChatReportKind.PRODUCT_PARTY_MOVEMENTS -> Icons.Default.SyncAlt
        ChatReportKind.TRIAL_BALANCE_AUDIT -> Icons.Default.Verified
        ChatReportKind.VOUCHERS_REPORT -> Icons.AutoMirrored.Filled.ReceiptLong
        ChatReportKind.SMART_ANALYTICS -> Icons.Default.Analytics
        ChatReportKind.CUSTOM_LEDGER -> Icons.Default.Analytics
    }
}

private fun formatPayloadAsPlainText(payload: ChatReportPayload): String {
    return buildString {
        append("📊 ").append(payload.title).append('\n')
        append("🗓️ ").append(payload.dateRangeLabel).append('\n')
        if (payload.kpis.isNotEmpty()) {
            append('\n')
            payload.kpis.forEach { kpi ->
                append("• ").append(kpi.label).append(": ").append(kpi.value).append('\n')
            }
        }
        if (payload.highlights.isNotEmpty()) {
            append('\n')
            payload.highlights.forEach { h -> append(h).append('\n') }
        }
        if (payload.columns.isNotEmpty() && payload.rows.isNotEmpty()) {
            append('\n').append(payload.columns.joinToString(" | ")).append('\n')
            payload.rows.forEach { r -> append(r.cells.joinToString(" | ")).append('\n') }
            if (payload.totalsRow.isNotEmpty()) {
                append(payload.totalsRow.joinToString(" | ")).append('\n')
            }
        }
    }.trim()
}

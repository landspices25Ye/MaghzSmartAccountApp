package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAddCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import com.example.domain.BatchCommandItem
import com.example.domain.BatchCommandStatus
import com.example.domain.BatchCommandsEngine
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.components.batch.BatchItemInspectorCard
import com.example.ui.components.batch.BatchPreviewFilter
import com.example.ui.components.batch.BatchPreviewSummaryHeader
import com.example.ui.components.batch.BatchReportSummaryTab
import com.example.ui.components.batch.InternalVerificationConflictDialog
import com.example.ui.theme.PrimaryGreen
import com.example.ui.viewmodel.AccountingViewModel
import java.text.DecimalFormat

@Composable
fun BatchCommandsDialog(
    viewModel: AccountingViewModel,
    onDismiss: () -> Unit
) {
    val batchItems by viewModel.batchItems.collectAsStateWithLifecycle()
    val isExecuting by viewModel.isBatchExecuting.collectAsStateWithLifecycle()
    val isAnalyzing by viewModel.isBatchAnalyzing.collectAsStateWithLifecycle()
    val analysisProgress by viewModel.batchAnalysisProgress.collectAsStateWithLifecycle()
    val coverageInfo by viewModel.batchCoverageInfo.collectAsStateWithLifecycle()
    val directivesSummary by viewModel.batchDirectivesSummary.collectAsStateWithLifecycle()
    val verificationReport by viewModel.batchVerificationReport.collectAsStateWithLifecycle()
    val progress by viewModel.batchProgress.collectAsStateWithLifecycle()
    val batchSummary by viewModel.batchSummary.collectAsStateWithLifecycle()
    val atomicMode by viewModel.batchAtomicMode.collectAsStateWithLifecycle()
    val conflictAlert by viewModel.conflictAlertDialog.collectAsStateWithLifecycle()
    val conflictToast by viewModel.conflictToastMessage.collectAsStateWithLifecycle()
    val isEnglish = LocalIsEnglish.current
    val defaultCurrency by viewModel.defaultCurrency.collectAsStateWithLifecycle()
    val currencySymbol = defaultCurrency?.symbol?.ifBlank { AppStrings.tr(isEnglish, "ر.ي", "YER") }
        ?: AppStrings.tr(isEnglish, "ر.ي", "YER")

    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val decimalFormat = remember { DecimalFormat("#,##0.##") }

    LaunchedEffect(conflictToast) {
        conflictToast?.let { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            viewModel.clearConflictToast()
        }
    }

    var rawInputText by remember(isEnglish) {
        mutableStateOf(
            if (isEnglish) {
                """
                In Main Warehouse on credit:
                Purchased 10 Arabic Specialty Coffee at 50 from supplier Coffee Co
                Sold 4 Arabic Specialty Coffee to customer Khaled at 85
                Spent 85 YER fuel expense from Main Cash Box
                """.trimIndent()
            } else {
                """
                في المخزن الرئيسي بالآجل:
                اشتريت 10 قهوة عربية مختصة بسعر 50 من المورد شركة البن
                بعت 4 قهوة عربية مختصة للعميل خالد بسعر 85
                صرفت 85 ريال بنزين للسيارة من الصندوق الرئيسي
                """.trimIndent()
            }
        )
    }

    var selectedTabIndex by remember { mutableIntStateOf(0) }
    var activeFilter by remember { mutableStateOf(BatchPreviewFilter.ALL) }

    LaunchedEffect(batchItems.size) {
        if (batchItems.isNotEmpty() && selectedTabIndex == 0) {
            selectedTabIndex = 1
        }
    }

    LaunchedEffect(batchSummary, isExecuting) {
        if (batchSummary != null && !isExecuting) {
            selectedTabIndex = 2
        }
    }

    Dialog(
        onDismissRequest = {
            if (!isExecuting && !isAnalyzing) {
                viewModel.clearBatchState()
                onDismiss()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.92f)
                .testTag("batch_commands_dialog"),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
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
                            shape = CircleShape,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.ElectricBolt,
                                    contentDescription = null,
                                    tint = PrimaryGreen,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Text(
                                text = AppStrings.tr(isEnglish, "معالج الدفعات الذكي والسياقي", "Smart Contextual Batch Processor"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = AppStrings.tr(
                                    isEnglish,
                                    "تقسيم ذكي للحزم الكبيرة، كشف نواقص المخزون، وعزل وتصحيح الأسطر",
                                    "Smart splitting, stock shortfall checks, and inline review & repair"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            if (!isExecuting && !isAnalyzing) {
                                viewModel.clearBatchState()
                                onDismiss()
                            }
                        },
                        enabled = !isExecuting && !isAnalyzing
                    ) {
                        Icon(Icons.Default.Close, contentDescription = AppStrings.tr(isEnglish, "إغلاق", "Close"))
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Navigation Tabs
                TabRow(
                    selectedTabIndex = selectedTabIndex,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                    modifier = Modifier.clip(RoundedCornerShape(12.dp))
                ) {
                    Tab(
                        selected = selectedTabIndex == 0,
                        onClick = { if (!isExecuting) selectedTabIndex = 0 },
                        text = { Text(AppStrings.tr(isEnglish, "1. الإدخال", "1. Input"), fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    )
                    Tab(
                        selected = selectedTabIndex == 1,
                        onClick = { selectedTabIndex = 1 },
                        text = { Text(AppStrings.tr(isEnglish, "2. المعاينة (${batchItems.size})", "2. Preview (${batchItems.size})"), fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    )
                    Tab(
                        selected = selectedTabIndex == 2,
                        onClick = { selectedTabIndex = 2 },
                        enabled = batchSummary != null,
                        text = { Text(AppStrings.tr(isEnglish, "3. التقرير", "3. Report"), fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                when (selectedTabIndex) {
                    0 -> BatchInputTab(
                        rawInputText = rawInputText,
                        isAnalyzing = isAnalyzing,
                        analysisProgress = analysisProgress,
                        onInputChanged = { rawInputText = it },
                        onPresetSelected = { preset ->
                            rawInputText = preset.commands.joinToString("\n")
                        },
                        onAnalyzeClick = {
                            activeFilter = BatchPreviewFilter.ALL
                            viewModel.parseBatchCommands(rawInputText)
                        },
                        onCancelAnalyzeClick = {
                            viewModel.cancelBatchAnalysis()
                        }
                    )

                    1 -> BatchPreviewTab(
                        items = batchItems,
                        directivesSummary = directivesSummary,
                        coverageInfo = coverageInfo,
                        verificationReport = verificationReport,
                        activeFilter = activeFilter,
                        isExecuting = isExecuting,
                        progress = progress,
                        atomicMode = atomicMode,
                        currencySymbol = currencySymbol,
                        decimalFormat = decimalFormat,
                        onFilterChanged = { activeFilter = it },
                        onAtomicModeChanged = { viewModel.setBatchAtomicMode(it) },
                        onSelectAll = { viewModel.selectAllBatchItems(it) },
                        onToggleItem = { viewModel.toggleBatchCommandItem(it) },
                        onToggleBypassItem = { viewModel.bypassBatchItem(it) },
                        onDeleteItem = { viewModel.removeBatchCommandItem(it) },
                        onSaveItemEdit = { id, newText -> viewModel.updateBatchItemText(id, newText) },
                        onExecuteBatch = { viewModel.executeBatchCommands(retryFailedOnly = false) },
                        onExecuteValidOnly = { viewModel.executeValidAndReturnConflicts() },
                        onBypassAndExecuteAll = { viewModel.bypassAllAndExecuteBatch() },
                        onRetryFailed = { viewModel.retryFailedBatchCommands() },
                        onCancelExecution = { viewModel.cancelBatchExecution() },
                        onBackToInput = { selectedTabIndex = 0 },
                        onOpenConflictDetails = { viewModel.showConflictAlertForCurrentBatch() },
                        onApplyQuickAutoFix = { viewModel.applyConflictAutoFix() }
                    )

                    2 -> BatchReportSummaryTab(
                        summary = batchSummary,
                        currentItems = batchItems,
                        isExecuting = isExecuting,
                        currencySymbol = currencySymbol,
                        decimalFormat = decimalFormat,
                        onRetryFailed = {
                            selectedTabIndex = 1
                            viewModel.retryFailedBatchCommands()
                        },
                        onEditFailedInPreview = {
                            activeFilter = BatchPreviewFilter.NEEDS_REVIEW
                            selectedTabIndex = 1
                        },
                        onDone = {
                            viewModel.clearBatchState()
                            onDismiss()
                        },
                        onCopyReport = { report ->
                            clipboardManager.setText(AnnotatedString(report))
                            viewModel.clearBatchState()
                            onDismiss()
                        },
                        onEditReviewItem = { id, newText -> viewModel.updateBatchItemText(id, newText) },
                        onBypassReviewItem = { id -> viewModel.bypassBatchItem(id) },
                        onDeleteReviewItem = { id -> viewModel.removeBatchCommandItem(id) },
                        onExecuteReviewedItems = { viewModel.retryFailedBatchCommands() }
                    )
                }
            }
        }
    }

    conflictAlert?.let { alert ->
        InternalVerificationConflictDialog(
            event = alert,
            onApplyAutoFix = {
                activeFilter = BatchPreviewFilter.ALL
                selectedTabIndex = 1
                viewModel.applyConflictAutoFix()
            },
            onInspectAndEdit = {
                activeFilter = if (alert.items.any { it.hasAnyWarning }) BatchPreviewFilter.WARNINGS else BatchPreviewFilter.ALL
                selectedTabIndex = 1
                viewModel.openConflictBatchInInspector()
            },
            onExecuteValidOnly = { viewModel.executeValidFromConflictAlert() },
            onBypassAndExecuteAll = { viewModel.bypassAndExecuteFromConflictAlert() },
            onDismiss = { viewModel.dismissConflictAlertDialog() }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BatchInputTab(
    rawInputText: String,
    isAnalyzing: Boolean,
    analysisProgress: String?,
    onInputChanged: (String) -> Unit,
    onPresetSelected: (com.example.domain.BatchPresetTemplate) -> Unit,
    onAnalyzeClick: () -> Unit,
    onCancelAnalyzeClick: () -> Unit = {}
) {
    val isEnglish = LocalIsEnglish.current
    val lineCount = remember(rawInputText) {
        BatchCommandsEngine.splitBatchText(rawInputText).size
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = AppStrings.tr(isEnglish, "قوالب أوامر وتوجيهات سريعة:", "Quick Command Templates & Directives:"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    color = if (lineCount >= 12) PrimaryGreen.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = if (lineCount >= 12) {
                            AppStrings.tr(isEnglish, "$lineCount سطر • تقسيم ذكي مؤمّن", "$lineCount lines • Smart Split Ready")
                        } else {
                            AppStrings.tr(isEnglish, "$lineCount سطر", "$lineCount lines")
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (lineCount >= 12) PrimaryGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                BatchCommandsEngine.PRESET_TEMPLATES.forEach { preset ->
                    AssistChip(
                        onClick = { onPresetSelected(preset) },
                        label = { Text(preset.title, fontSize = 11.sp) },
                        leadingIcon = {
                            Icon(Icons.Default.ListAlt, contentDescription = null, modifier = Modifier.size(14.dp))
                        },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        ),
                        enabled = !isAnalyzing
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Quick context directive insertion helpers
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val quickDirectives = remember(isEnglish) {
                    if (isEnglish) {
                        listOf(
                            "In Main Warehouse:" to "Warehouse ...",
                            "Use Petty Cash Box for all:" to "Set Cash Box",
                            "For customer Khaled on credit:" to "Customer + Credit",
                            "Split amounts 50/50 between Mohammed and Ali" to "Split 50/50"
                        )
                    } else {
                        listOf(
                            "في المخزن الرئيسي:" to "في مخزن ...",
                            "اجعل جميع العمليات من صندوق العهدة:" to "تحديد صندوق",
                            "للعميل خالد بالآجل:" to "عميل + آجل",
                            "اقسم المبالغ مناصفة بين محمد وعلي" to "تقسيم مناصفة"
                        )
                    }
                }
                quickDirectives.forEach { (directiveText, chipLabel) ->
                    AssistChip(
                        onClick = {
                            val updated = if (rawInputText.isBlank()) directiveText else "$directiveText\n$rawInputText"
                            onInputChanged(updated)
                        },
                        label = { Text("+ $chipLabel", fontSize = 10.sp) },
                        enabled = !isAnalyzing
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = rawInputText,
                onValueChange = onInputChanged,
                enabled = !isAnalyzing,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("batch_commands_input_field"),
                placeholder = {
                    Text(
                        AppStrings.tr(
                            isEnglish,
                            "Example batch with context:\nIn Jeddah Warehouse for Khaled on credit:\nSold 5 Arabic Coffee at 85\nSold 3 Cardamom at 60\nRef 104...",
                            "مثال للدفعات الكبيرة والسياقية:\nفي مخزن جدة للعميل خالد بالآجل:\nبعت 5 قهوة عربية بسعر 85\nبعت 3 هيل فاخر بسعر 60\nواخصم له 50 ريال..."
                        ).let {
                            if (isEnglish) "Example batch with context:\nIn Jeddah Warehouse for Khaled on credit:\nSold 5 Arabic Coffee at 85\nSold 3 Cardamom at 60\nRef 104..."
                            else "مثال للدفعات الكبيرة والسياقية:\nفي مخزن جدة للعميل خالد بالآجل:\nبعت 5 قهوة عربية بسعر 85\nبعت 3 هيل فاخر بسعر 60\nواخصم له 50 ريال..."
                        },
                        color = MaterialTheme.colorScheme.outline
                    )
                },
                shape = RoundedCornerShape(12.dp)
            )

            if (isAnalyzing) {
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = PrimaryGreen.copy(alpha = 0.12f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = PrimaryGreen)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = analysisProgress ?: AppStrings.tr(isEnglish, "جاري التحليل الذكي وتوريث السياق...", "Analyzing & inheriting context..."),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryGreen
                            )
                            Text(
                                text = AppStrings.tr(
                                    isEnglish,
                                    "التحقق من تغطية كافة الأسطر وفحص المخزون والأرصدة قبل الاعتماد",
                                    "Checking line coverage, stock levels, and balances before confirmation"
                                ),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isAnalyzing) {
                OutlinedButton(
                    onClick = onCancelAnalyzeClick,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("cancel_batch_analysis_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel"), fontWeight = FontWeight.Bold)
                }
            }
            Button(
                onClick = onAnalyzeClick,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("analyze_batch_button"),
                shape = RoundedCornerShape(12.dp),
                enabled = rawInputText.isNotBlank() && !isAnalyzing
            ) {
                if (isAnalyzing) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(AppStrings.tr(isEnglish, "جاري المعالجة الذكية...", "Processing..."), fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Default.PlaylistAddCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(AppStrings.tr(isEnglish, "تحليل وفحص الحزمة ثم المعاينة 🧠🔍", "Analyze, Verify & Preview 🧠🔍"), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun BatchPreviewTab(
    items: List<BatchCommandItem>,
    directivesSummary: String?,
    coverageInfo: String?,
    verificationReport: com.example.domain.BatchVerificationReport?,
    activeFilter: BatchPreviewFilter,
    isExecuting: Boolean,
    progress: Pair<Int, Int>,
    atomicMode: Boolean,
    currencySymbol: String,
    decimalFormat: DecimalFormat,
    onFilterChanged: (BatchPreviewFilter) -> Unit,
    onAtomicModeChanged: (Boolean) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onToggleItem: (String) -> Unit,
    onToggleBypassItem: (String) -> Unit,
    onDeleteItem: (String) -> Unit,
    onSaveItemEdit: (String, String) -> Unit,
    onExecuteBatch: () -> Unit,
    onExecuteValidOnly: () -> Unit,
    onBypassAndExecuteAll: () -> Unit,
    onRetryFailed: () -> Unit,
    onCancelExecution: () -> Unit,
    onBackToInput: () -> Unit,
    onOpenConflictDetails: () -> Unit = {},
    onApplyQuickAutoFix: () -> Unit = {}
) {
    val isEnglish = LocalIsEnglish.current
    var searchQuery by remember { mutableStateOf("") }
    val selectedCount = items.count { it.isSelected }
    val failedSelectedCount = items.count { it.isSelected && it.status == BatchCommandStatus.FAILED }
    val pendingSelectedCount = items.count { it.isSelected && it.status == BatchCommandStatus.PENDING }
    val criticalSelectedCount = items.count { it.isSelected && it.hasBlockingWarning }
    val bypassableCriticalSelectedCount = items.count { it.isSelected && it.hasBypassableCriticalWarning }
    val validExecutableCount = items.count { it.isSelected && !it.hasBlockingWarning && it.status != BatchCommandStatus.SUCCESS }
    val hasSucceededItems = items.any { it.status == BatchCommandStatus.SUCCESS }

    val displayedItems = remember(items, activeFilter, searchQuery) {
        val filterMatched = when (activeFilter) {
            BatchPreviewFilter.ALL -> items
            BatchPreviewFilter.WARNINGS -> items.filter { it.hasAnyWarning }
            BatchPreviewFilter.FAILED -> items.filter { it.status == BatchCommandStatus.FAILED }
            BatchPreviewFilter.NEEDS_REVIEW -> items.filter { it.needsPostExecutionReview }
        }
        val query = searchQuery.trim().lowercase()
        if (query.isBlank()) filterMatched
        else filterMatched.filter { item ->
            item.rawText.lowercase().contains(query) ||
                item.parsedIntent?.partyName?.lowercase()?.contains(query) == true ||
                item.parsedIntent?.warehouseName?.lowercase()?.contains(query) == true ||
                item.parsedIntent?.productItems?.any { it.productName.lowercase().contains(query) } == true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BatchPreviewSummaryHeader(
                items = items,
                coverageInfo = coverageInfo,
                directivesSummary = directivesSummary,
                verificationReport = verificationReport,
                activeFilter = activeFilter,
                isExecuting = isExecuting,
                currencySymbol = currencySymbol,
                decimalFormat = decimalFormat,
                onFilterChanged = onFilterChanged,
                onSelectAll = onSelectAll,
                onOpenConflictDetails = onOpenConflictDetails,
                onApplyQuickAutoFix = onApplyQuickAutoFix,
                atomicMode = atomicMode,
                onAtomicModeChanged = onAtomicModeChanged,
                searchQuery = searchQuery,
                onSearchQueryChanged = { searchQuery = it }
            )

            Spacer(modifier = Modifier.height(8.dp))

            if (isExecuting) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = PrimaryGreen.copy(alpha = 0.1f))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = AppStrings.tr(isEnglish, "جاري تنفيذ وترحيل العمليات بالوكيل المحاسبي...", "Executing and posting batch commands..."),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryGreen
                            )
                            Text(
                                text = "${progress.first} / ${progress.second}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryGreen
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        val progressFraction = if (progress.second > 0) progress.first.toFloat() / progress.second.toFloat() else 0f
                        LinearProgressIndicator(
                            progress = { progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = PrimaryGreen
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                items(displayedItems, key = { it.id }) { item ->
                    BatchItemInspectorCard(
                        item = item,
                        currencySymbol = currencySymbol,
                        decimalFormat = decimalFormat,
                        isExecuting = isExecuting,
                        onToggle = { onToggleItem(item.id) },
                        onDelete = { onDeleteItem(item.id) },
                        onSaveEdit = { newText -> onSaveItemEdit(item.id, newText) },
                        onToggleBypass = { onToggleBypassItem(item.id) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isExecuting) {
                OutlinedButton(
                    onClick = onCancelExecution,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("cancel_batch_execution_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = AppStrings.tr(isEnglish, "إيقاف التنفيذ بأمان (${progress.first}/${progress.second})", "Stop Execution Safely (${progress.first}/${progress.second})"),
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                OutlinedButton(
                    onClick = onBackToInput,
                    modifier = Modifier.height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(AppStrings.tr(isEnglish, "تعديل النص", "Edit Text"), fontSize = 12.sp)
                }

                if (criticalSelectedCount > 0) {
                    if (validExecutableCount > 0) {
                        Button(
                            onClick = onExecuteValidOnly,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("execute_valid_skip_conflicts_button"),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Text(
                                text = AppStrings.tr(
                                    isEnglish,
                                    "تنفيذ السليمة ($validExecutableCount) وإرجاع الباقي",
                                    "Run Valid ($validExecutableCount) & Hold Rest"
                                ),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        }
                    }
                    if (bypassableCriticalSelectedCount > 0) {
                        OutlinedButton(
                            onClick = onBypassAndExecuteAll,
                            modifier = Modifier
                                .weight(if (validExecutableCount > 0) 0.72f else 1f)
                                .height(48.dp)
                                .testTag("bypass_and_execute_all_button"),
                            shape = RoundedCornerShape(12.dp),
                            enabled = selectedCount > 0,
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Text(
                                text = if (validExecutableCount > 0) AppStrings.tr(isEnglish, "تجاوز الكل", "Bypass All")
                                else AppStrings.tr(isEnglish, "تجاوز وتنفيذ ($bypassableCriticalSelectedCount)", "Bypass & Run ($bypassableCriticalSelectedCount)"),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    } else if (validExecutableCount == 0) {
                        OutlinedButton(
                            onClick = onOpenConflictDetails,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("review_mandatory_errors_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text(
                                text = AppStrings.tr(isEnglish, "مراجعة الأخطاء الإلزامية ($criticalSelectedCount)", "Fix Mandatory Errors ($criticalSelectedCount)"),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }
                    }
                } else if (failedSelectedCount > 0 || (hasSucceededItems && pendingSelectedCount > 0)) {
                    val retryTotalCount = failedSelectedCount + pendingSelectedCount
                    Button(
                        onClick = onRetryFailed,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("retry_failed_preview_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (failedSelectedCount > 0) AppStrings.tr(isEnglish, "تنفيذ / إعادة محاولة ($retryTotalCount)", "Run / Retry ($retryTotalCount)")
                            else AppStrings.tr(isEnglish, "تنفيذ المعدّل ($pendingSelectedCount)", "Run Edited ($pendingSelectedCount)"),
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else if (hasSucceededItems && pendingSelectedCount == 0 && failedSelectedCount == 0) {
                    Button(
                        onClick = {},
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("batch_already_executed_button"),
                        shape = RoundedCornerShape(12.dp),
                        enabled = false
                    ) {
                        Text(AppStrings.tr(isEnglish, "تم تنفيذ الحزمة بالكامل ✓", "All Batch Items Executed ✓"), fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = onExecuteBatch,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("execute_batch_button"),
                        shape = RoundedCornerShape(12.dp),
                        enabled = selectedCount > 0
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(AppStrings.tr(isEnglish, "اعتماد وتنفيذ ($selectedCount) ⚡", "Confirm & Execute ($selectedCount) ⚡"), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

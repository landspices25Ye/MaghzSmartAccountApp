package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AiChatSessionEntity
import com.example.data.model.TransactionRecord
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.components.AiMemoryDialog
import com.example.ui.components.AiSettingsDialog
import com.example.ui.components.BatchCommandsDialog
import com.example.ui.components.EditTransactionDialog
import com.example.ui.components.TransactionDetailsDialog
import com.example.ui.components.VoiceTransactionDialog
import com.example.ui.components.chat.AiChatHeader
import com.example.ui.components.chat.AiChatInputBar
import com.example.ui.components.chat.AiChatMessageBubble
import com.example.ui.components.chat.AiChatSessionsSheet
import com.example.ui.components.chat.AiChatVisualAnalyticsDialog
import com.example.ui.components.chat.AiQuickPromptsRow
import com.example.ui.theme.InfoCyan
import com.example.ui.theme.MoneyGold
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import com.example.ui.viewmodel.AccountingViewModel

@Composable
fun AiChatScreen(viewModel: AccountingViewModel) {
    val isEnglish = LocalIsEnglish.current
    val messages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val chatSessions by viewModel.chatSessions.collectAsStateWithLifecycle()
    val activeSessionId by viewModel.activeChatSessionId.collectAsStateWithLifecycle()
    val activeSession by viewModel.activeChatSession.collectAsStateWithLifecycle()
    val isThinking by viewModel.isAiThinking.collectAsStateWithLifecycle()
    val selectedModel by viewModel.aiPreferences.selectedModel.collectAsStateWithLifecycle()
    val activeMemoriesCount by viewModel.activeMemoriesCount.collectAsStateWithLifecycle()

    val parties by viewModel.parties.collectAsStateWithLifecycle()
    val cashBoxes by viewModel.cashBoxes.collectAsStateWithLifecycle()
    val transactions by viewModel.transactions.collectAsStateWithLifecycle()
    val expenseCategories by viewModel.expenseCategories.collectAsStateWithLifecycle()
    val currencies by viewModel.currencies.collectAsStateWithLifecycle()
    val chatBatchSnapshots by viewModel.chatBatchSnapshots.collectAsStateWithLifecycle()
    val defaultCurrency by viewModel.defaultCurrency.collectAsStateWithLifecycle()
    val fallbackCurrency = AppStrings.tr(isEnglish, "ر.ي", "YER")
    val currencySymbol = defaultCurrency?.symbol?.ifBlank { fallbackCurrency } ?: fallbackCurrency
    val context = androidx.compose.ui.platform.LocalContext.current

    var inputText by remember { mutableStateOf("") }
    var showQuickPrompts by remember(activeSessionId) { mutableStateOf(messages.size <= 1) }
    var showSessionsSheet by remember { mutableStateOf(false) }
    var showAiSettings by remember { mutableStateOf(false) }
    var showMemoryDialog by remember { mutableStateOf(false) }
    var showClearChatDialog by remember { mutableStateOf(false) }
    var showVoiceDialog by remember { mutableStateOf(false) }
    var showMicPermissionDialog by remember { mutableStateOf(false) }
    var showBatchDialog by remember { mutableStateOf(false) }
    var showVisualAnalyticsDialog by remember { mutableStateOf(false) }
    var selectedTransactionForDetails by remember { mutableStateOf<TransactionRecord?>(null) }
    var transactionToEdit by remember { mutableStateOf<TransactionRecord?>(null) }

    val listState = rememberLazyListState()

    val otherRecentSessions = remember(chatSessions, activeSessionId) {
        chatSessions.filter { it.id != activeSessionId }.take(3)
    }

    LaunchedEffect(activeSessionId, messages.size) {
        if (messages.size <= 1) {
            showQuickPrompts = true
        } else if (messages.any { it.isUser } && messages.size > 2) {
            showQuickPrompts = false
        }
    }

    LaunchedEffect(activeSessionId, messages.size, isThinking) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AiChatHeader(
                sessionTitle = activeSession?.title ?: AppStrings.tr(isEnglish, "محادثة جديدة", "New Chat"),
                isPinned = activeSession?.isPinned == true,
                sessionsCount = chatSessions.size,
                selectedModel = selectedModel,
                activeMemoriesCount = activeMemoriesCount,
                onNewChat = { viewModel.startNewChatSession() },
                onOpenHistory = { showSessionsSheet = true },
                onOpenSettings = { showAiSettings = true },
                onOpenMemory = { showMemoryDialog = true },
                onClearChat = { showClearChatDialog = true },
                onOpenBatchCommands = {
                    viewModel.clearBatchState()
                    showBatchDialog = true
                },
                onOpenVisualAnalytics = { showVisualAnalyticsDialog = true }
            )
        },
        bottomBar = {
            Column(modifier = Modifier.imePadding()) {
                AnimatedVisibility(
                    visible = showQuickPrompts,
                    enter = expandVertically(),
                    exit = shrinkVertically()
                ) {
                    AiQuickPromptsRow(
                        onPromptSelected = { prompt ->
                            when {
                                prompt.contains("تحليلات الصناديق والديون") ||
                                    prompt.contains("Cash & Debt Charts", ignoreCase = true) -> {
                                    showVisualAnalyticsDialog = true
                                }
                                prompt.contains("حزمة أوامر") ||
                                    prompt.contains("Batch Commands", ignoreCase = true) -> {
                                    viewModel.clearBatchState()
                                    showBatchDialog = true
                                }
                                else -> {
                                    viewModel.sendAiMessage(prompt)
                                    showQuickPrompts = false
                                }
                            }
                        }
                    )
                }
                AiChatInputBar(
                    inputText = inputText,
                    onInputTextChanged = { inputText = it },
                    onSendMessage = {
                        val textToSend = inputText.trim()
                        inputText = ""
                        viewModel.sendAiMessage(textToSend)
                        showQuickPrompts = false
                    },
                    onVoiceClick = {
                        if (com.example.ui.components.hasMicrophonePermission(context)) {
                            showVoiceDialog = true
                        } else {
                            showMicPermissionDialog = true
                        }
                    },
                    isThinking = isThinking,
                    showQuickPrompts = showQuickPrompts,
                    onToggleQuickPrompts = { showQuickPrompts = !showQuickPrompts }
                )
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 6.dp, bottom = 12.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    AiChatMessageBubble(
                        message = msg,
                        parties = parties,
                        cashBoxes = cashBoxes,
                        transactions = transactions,
                        defaultCurrencySymbol = currencySymbol,
                        batchItemsSnapshot = chatBatchSnapshots[msg.id],
                        onOpenBatchInspector = { items ->
                            viewModel.loadBatchItemsIntoInspector(items)
                            showBatchDialog = true
                        },
                        onOpenTransactionById = { txId ->
                            transactions.firstOrNull { it.id == txId }?.let { tx ->
                                selectedTransactionForDetails = tx
                            }
                        }
                    )
                }

                // Quick workspace shortcuts & recent sessions resume panel when chat is newly opened
                if (messages.size <= 1 && !isThinking) {
                    item(key = "new_chat_workspace_panel") {
                        AiNewChatWorkspacePanel(
                            recentSessions = otherRecentSessions,
                            onSendPrompt = { prompt ->
                                viewModel.sendAiMessage(prompt)
                                showQuickPrompts = false
                            },
                            onOpenAnalytics = { showVisualAnalyticsDialog = true },
                            onOpenBatch = {
                                viewModel.clearBatchState()
                                showBatchDialog = true
                            },
                            onResumeSession = { sid -> viewModel.switchChatSession(sid) },
                            onOpenAllHistory = { showSessionsSheet = true }
                        )
                    }
                }

                if (isThinking) {
                    item {
                        com.example.ui.components.chat.AiThinkingIndicator()
                    }
                }
            }
        }
    }

    if (showSessionsSheet) {
        AiChatSessionsSheet(
            sessions = chatSessions,
            activeSessionId = activeSessionId,
            onSelectSession = { sid -> viewModel.switchChatSession(sid) },
            onNewChat = { viewModel.startNewChatSession() },
            onRenameSession = { sid, title -> viewModel.renameChatSession(sid, title) },
            onTogglePinSession = { sid -> viewModel.togglePinChatSession(sid) },
            onDeleteSession = { sid -> viewModel.deleteChatSession(sid) },
            onDismiss = { showSessionsSheet = false }
        )
    }

    if (showClearChatDialog) {
        AlertDialog(
            onDismissRequest = { showClearChatDialog = false },
            title = { Text(AppStrings.tr(isEnglish, "مسح المحادثة", "Clear Chat")) },
            text = {
                Text(
                    AppStrings.tr(
                        isEnglish,
                        "هل تريد مسح جميع رسائل الجلسة الحالية وإعادة ضبطها؟ (لن تتأثر الذاكرة أو المحادثات السابقة الأخرى).",
                        "Clear all messages in the current session and reset it? (Saved memory and other chats won't be affected.)"
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearChatDialog = false
                        viewModel.clearChatHistory()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(AppStrings.tr(isEnglish, "مسح", "Clear"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearChatDialog = false }) {
                    Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel"))
                }
            }
        )
    }

    if (showAiSettings) {
        AiSettingsDialog(
            viewModel = viewModel,
            onDismiss = { showAiSettings = false }
        )
    }

    if (showMemoryDialog) {
        AiMemoryDialog(
            viewModel = viewModel,
            onDismiss = { showMemoryDialog = false }
        )
    }

    if (showVoiceDialog) {
        VoiceTransactionDialog(
            viewModel = viewModel,
            onDismiss = { showVoiceDialog = false }
        )
    }

    if (showMicPermissionDialog) {
        com.example.ui.components.MicrophonePermissionDialog(
            onDismiss = { showMicPermissionDialog = false },
            onPermissionGranted = { showVoiceDialog = true }
        )
    }

    if (showBatchDialog) {
        BatchCommandsDialog(
            viewModel = viewModel,
            onDismiss = { showBatchDialog = false }
        )
    }

    if (showVisualAnalyticsDialog) {
        AiChatVisualAnalyticsDialog(
            cashBoxes = cashBoxes,
            parties = parties,
            transactions = transactions,
            currencySymbol = currencySymbol,
            onRequestReportPrompt = { prompt ->
                viewModel.sendAiMessage(prompt)
            },
            onDismiss = { showVisualAnalyticsDialog = false }
        )
    }

    selectedTransactionForDetails?.let { tx ->
        TransactionDetailsDialog(
            transaction = tx,
            party = tx.partyId?.let { pid -> parties.firstOrNull { it.id == pid } },
            cashBox = tx.cashBoxId?.let { bid -> cashBoxes.firstOrNull { it.id == bid } },
            currencySymbol = currencySymbol,
            onEdit = {
                selectedTransactionForDetails = null
                transactionToEdit = tx
            },
            onDelete = {
                viewModel.deleteTransaction(tx)
                selectedTransactionForDetails = null
            },
            onDismiss = { selectedTransactionForDetails = null }
        )
    }

    transactionToEdit?.let { oldTx ->
        EditTransactionDialog(
            transaction = oldTx,
            cashBoxes = cashBoxes,
            parties = parties,
            categories = expenseCategories,
            currencies = currencies,
            defaultCurrencySymbol = currencySymbol,
            onDismiss = { transactionToEdit = null },
            onConfirm = { updatedTx ->
                viewModel.updateTransaction(oldTx, updatedTx) { success ->
                    if (success) {
                        transactionToEdit = null
                    }
                }
            }
        )
    }
}

@Composable
private fun AiNewChatWorkspacePanel(
    recentSessions: List<AiChatSessionEntity>,
    onSendPrompt: (String) -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenBatch: () -> Unit,
    onResumeSession: (String) -> Unit,
    onOpenAllHistory: () -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Quick Capabilities Grid
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = AppStrings.tr(isEnglish, "إجراءات وتحليلات فورية", "Instant Actions & Analytics"),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WorkspaceShortcutTile(
                        title = AppStrings.tr(isEnglish, "التقرير المالي الشامل", "Full Financial Report"),
                        subtitle = AppStrings.tr(isEnglish, "الصناديق والديون والأرباح", "Cash boxes, debts & profit"),
                        icon = Icons.Default.Assessment,
                        accent = PrimaryGreen,
                        onClick = {
                            onSendPrompt(
                                AppStrings.tr(
                                    isEnglish,
                                    "أعطني التقرير المالي الشامل التفصيلي",
                                    "Give me a detailed full financial report"
                                )
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                    WorkspaceShortcutTile(
                        title = AppStrings.tr(isEnglish, "جرد المخزون وحركته", "Stock & Movements"),
                        subtitle = AppStrings.tr(isEnglish, "الأصناف والمخازن والنواقص", "Items, warehouses & alerts"),
                        icon = Icons.Default.Inventory2,
                        accent = InfoCyan,
                        onClick = {
                            onSendPrompt(
                                AppStrings.tr(
                                    isEnglish,
                                    "تقرير المخزون وحركة الأصناف التفصيلي",
                                    "Detailed inventory and stock movement report"
                                )
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WorkspaceShortcutTile(
                        title = AppStrings.tr(isEnglish, "الرسوم البيانية", "Visual Charts"),
                        subtitle = AppStrings.tr(isEnglish, "تحليلات مرئية فورية", "Instant visual analytics"),
                        icon = Icons.Default.Insights,
                        accent = MoneyIncomeGreen,
                        onClick = onOpenAnalytics,
                        modifier = Modifier.weight(1f)
                    )
                    WorkspaceShortcutTile(
                        title = AppStrings.tr(isEnglish, "حزمة أوامر متعددة", "Batch Commands"),
                        subtitle = AppStrings.tr(isEnglish, "تنفيذ عدة عمليات دفعة واحدة", "Run multiple entries at once"),
                        icon = Icons.Default.ElectricBolt,
                        accent = MoneyGold,
                        onClick = onOpenBatch,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Quick Resume Recent Sessions (if previous sessions exist)
        if (recentSessions.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("quick_resume_sessions_card")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.History,
                                contentDescription = null,
                                tint = PrimaryGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = AppStrings.tr(isEnglish, "الرجوع إلى الدردشات السابقة", "Resume Recent Chats"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        TextButton(
                            onClick = onOpenAllHistory,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(AppStrings.tr(isEnglish, "عرض الكل", "View All"), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    recentSessions.forEach { session ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onResumeSession(session.id) }
                                .testTag("quick_resume_session_${session.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (session.isPinned) Icons.Default.PushPin else Icons.Default.ChatBubbleOutline,
                                    contentDescription = null,
                                    tint = if (session.isPinned) MoneyGold else PrimaryGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = session.title,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (session.lastMessagePreview.isNotBlank()) {
                                        Text(
                                            text = session.lastMessagePreview,
                                            fontSize = 10.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    color = PrimaryGreen.copy(alpha = 0.1f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "${session.messageCount}",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PrimaryGreen,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = AppStrings.tr(isEnglish, "فتح", "Open"),
                                    tint = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceShortcutTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = accent.copy(alpha = 0.12f),
                shape = RoundedCornerShape(9.dp),
                modifier = Modifier.size(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 9.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

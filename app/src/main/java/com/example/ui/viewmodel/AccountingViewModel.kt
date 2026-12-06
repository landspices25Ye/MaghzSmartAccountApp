package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AccountingAssistant
import com.example.data.local.AppDatabase
import com.example.data.model.AiChatMessageEntity
import com.example.data.model.AiChatSessionEntity
import com.example.data.model.AiMemoryFact
import com.example.data.model.AppCurrency
import com.example.data.model.CashBox
import com.example.data.model.ExpenseCategory
import com.example.data.model.InvoiceLineDraft
import com.example.data.model.InvoiceType
import com.example.data.model.InvoiceWithLines
import com.example.data.model.MemoryCategory
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseStock
import com.example.data.repository.AccountingRepository
import com.example.localization.displayTitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DecimalFormat
import java.util.concurrent.atomic.AtomicBoolean

enum class ConflictAlertSource {
    BATCH_ANALYZER,
    CHAT_OR_VOICE
}

data class BatchConflictAlertEvent(
    val id: String = java.util.UUID.randomUUID().toString(),
    val source: ConflictAlertSource,
    val report: com.example.domain.BatchVerificationReport,
    val items: List<com.example.domain.BatchCommandItem>,
    val originalInputText: String? = null,
    val autoFixProposal: com.example.domain.BatchAutoFixProposal? = null
)

data class ChatReportAction(
    val reportType: String, // "DAILY", "PARTY", "CASH", "CUSTOM", or ChatReportKind name
    val reportTitle: String,
    val partyId: Long? = null,
    val partyName: String? = null,
    val cashBoxId: Long? = null,
    val cashBoxName: String? = null,
    val totalIn: Double = 0.0,
    val totalOut: Double = 0.0,
    val netBalance: Double = 0.0,
    val count: Int = 0,
    val payload: com.example.ai.ChatReportPayload? = null
) {
    fun toActionTypeString(): String {
        if (payload != null) {
            return com.example.ai.ChatReportPayload.ACTION_PREFIX + payload.toJsonString()
        }
        return "REPORT|$reportType|$reportTitle|${partyId ?: 0}|${partyName ?: ""}|${cashBoxId ?: 0}|${cashBoxName ?: ""}|$totalIn|$totalOut|$netBalance|$count"
    }

    companion object {
        fun fromActionTypeString(actionType: String?): ChatReportAction? {
            if (actionType == null) return null
            if (actionType.startsWith(com.example.ai.ChatReportPayload.ACTION_PREFIX)) {
                val json = actionType.removePrefix(com.example.ai.ChatReportPayload.ACTION_PREFIX)
                val parsed = com.example.ai.ChatReportPayload.fromJsonString(json) ?: return null
                return ChatReportAction(
                    reportType = parsed.kind.name,
                    reportTitle = parsed.title,
                    partyId = parsed.partyId,
                    partyName = parsed.partyName,
                    cashBoxId = parsed.cashBoxId,
                    cashBoxName = parsed.cashBoxName,
                    totalIn = parsed.totalIn,
                    totalOut = parsed.totalOut,
                    netBalance = parsed.netBalance,
                    count = parsed.totalRowCount,
                    payload = parsed
                )
            }
            if (!actionType.startsWith("REPORT|")) return null
            return try {
                val parts = actionType.split("|")
                if (parts.size >= 11) {
                    ChatReportAction(
                        reportType = parts[1],
                        reportTitle = parts[2],
                        partyId = parts[3].toLongOrNull()?.takeIf { it > 0 },
                        partyName = parts[4].ifBlank { null },
                        cashBoxId = parts[5].toLongOrNull()?.takeIf { it > 0 },
                        cashBoxName = parts[6].ifBlank { null },
                        totalIn = parts[7].toDoubleOrNull() ?: 0.0,
                        totalOut = parts[8].toDoubleOrNull() ?: 0.0,
                        netBalance = parts[9].toDoubleOrNull() ?: 0.0,
                        count = parts[10].toIntOrNull() ?: 0
                    )
                } else null
            } catch (e: Exception) {
                null
            }
        }
    }
}

data class ChatMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val text: String,
    val isUser: Boolean,
    val timestamp: Long = System.currentTimeMillis(),
    val isSuccess: Boolean = true,
    val actionType: String? = null,
    val learnedMemoryText: String? = null,
    val reportAction: ChatReportAction? = null
)

fun AiChatMessageEntity.toChatMessage(): ChatMessage = ChatMessage(
    id = id,
    text = text,
    isUser = isUser,
    timestamp = timestamp,
    isSuccess = isSuccess,
    actionType = actionType,
    learnedMemoryText = learnedMemoryText,
    reportAction = ChatReportAction.fromActionTypeString(actionType)
)

data class FinancialSummary(
    val totalCash: Double = 0.0,
    val owedToMe: Double = 0.0,      // ما لي عند العملاء
    val owedByMe: Double = 0.0,      // ما علي للموردين
    val netWorth: Double = 0.0,      // صافي الثروة
    val currencySymbol: String = "ر.ي"
)

data class FinancialHealth(
    val score: Int = 100, // 0 - 100
    val status: String = "ممتاز",
    val message: String = "الوضع المالي متزن ومطمئن",
    val assetsRatio: Float = 1.0f
)

data class CashRunway(
    val dailyExpense: Double = 0.0,
    val runwayDays: Int = 90,
    val totalMonthlyExpense: Double = 0.0,
    val statusText: String = "سيولة كافية ومستقرة"
)

class AccountingViewModel(application: Application) : AndroidViewModel(application) {

    val repository: AccountingRepository
    val aiPreferences: com.example.ai.AiPreferencesManager
    val themePreferences: com.example.ui.theme.ThemePreferences
    val themeMode: StateFlow<com.example.ui.theme.AppThemeMode>
    val languagePreferences: com.example.localization.LanguagePreferences
    val appLanguage: StateFlow<com.example.localization.AppLanguage>
    val companyProfilePreferences: com.example.data.local.CompanyProfilePreferences
    val companyProfile: StateFlow<com.example.data.local.CompanyProfile>
    private val geminiService: com.example.ai.GeminiAccountingService
    private val assistant: AccountingAssistant
    val commandPreprocessor: com.example.ai.CommandPreprocessor

    val cashBoxes: StateFlow<List<CashBox>>
    val parties: StateFlow<List<Party>>
    val transactions: StateFlow<List<TransactionRecord>>
    val recentTransactions: StateFlow<List<TransactionRecord>>
    val reportTemplates: StateFlow<List<com.example.data.model.ReportTemplate>>
    val currencies: StateFlow<List<AppCurrency>>
    val expenseCategories: StateFlow<List<ExpenseCategory>>
    val aiMemories: StateFlow<List<AiMemoryFact>>
    val activeMemoriesCount: StateFlow<Int>
    val journalEntries: StateFlow<List<com.example.data.model.JournalEntry>>
    val products: StateFlow<List<com.example.data.model.Product>>
    val inventoryMovements: StateFlow<List<com.example.data.model.InventoryMovement>>
    val warehouses: StateFlow<List<Warehouse>>
    val warehouseStocks: StateFlow<List<WarehouseStock>>
    val invoicesWithLines: StateFlow<List<InvoiceWithLines>>
    val salesInvoices: StateFlow<List<InvoiceWithLines>>
    val purchaseInvoices: StateFlow<List<InvoiceWithLines>>
    val totalSalesRevenue: StateFlow<Double>
    val totalPurchasesAmount: StateFlow<Double>
    val totalSalesGrossProfit: StateFlow<Double>
    val totalInventoryCostValue: StateFlow<Double>
    val totalInventorySellingValue: StateFlow<Double>
    val lowStockCount: StateFlow<Int>

    val defaultCurrency: StateFlow<AppCurrency?>
    val defaultCashBox: StateFlow<CashBox?>
    val defaultWarehouse: StateFlow<Warehouse?>

    val chatSessions: StateFlow<List<AiChatSessionEntity>>
    private val _activeChatSessionId = MutableStateFlow("")
    val activeChatSessionId: StateFlow<String> = _activeChatSessionId.asStateFlow()
    val activeChatSession: StateFlow<AiChatSessionEntity?>
    val chatMessages: StateFlow<List<ChatMessage>>

    private val _isAiThinking = MutableStateFlow(false)
    val isAiThinking: StateFlow<Boolean> = _isAiThinking.asStateFlow()

    private val _operationFeedback = MutableStateFlow<String?>(null)
    val operationFeedback: StateFlow<String?> = _operationFeedback.asStateFlow()

    private val _trialBalance = MutableStateFlow<List<com.example.data.model.TrialBalanceRow>>(emptyList())
    val trialBalance: StateFlow<List<com.example.data.model.TrialBalanceRow>> = _trialBalance.asStateFlow()

    private val _financialStatementSummary = MutableStateFlow<com.example.data.model.FinancialStatementSummary?>(null)
    val financialStatementSummary: StateFlow<com.example.data.model.FinancialStatementSummary?> = _financialStatementSummary.asStateFlow()

    private val _journalEntriesWithLines = MutableStateFlow<List<com.example.data.model.JournalEntryWithLines>>(emptyList())
    val journalEntriesWithLines: StateFlow<List<com.example.data.model.JournalEntryWithLines>> = _journalEntriesWithLines.asStateFlow()

    private val _auditReport = MutableStateFlow<com.example.domain.AuditReportResult?>(null)
    val auditReport: StateFlow<com.example.domain.AuditReportResult?> = _auditReport.asStateFlow()

    private val _isAuditing = MutableStateFlow(false)
    val isAuditing: StateFlow<Boolean> = _isAuditing.asStateFlow()

    private val _batchItems = MutableStateFlow<List<com.example.domain.BatchCommandItem>>(emptyList())
    val batchItems: StateFlow<List<com.example.domain.BatchCommandItem>> = _batchItems.asStateFlow()

    private val _isBatchAnalyzing = MutableStateFlow(false)
    val isBatchAnalyzing: StateFlow<Boolean> = _isBatchAnalyzing.asStateFlow()

    private val _batchDirectivesSummary = MutableStateFlow<String?>(null)
    val batchDirectivesSummary: StateFlow<String?> = _batchDirectivesSummary.asStateFlow()

    private val _batchAnalysisProgress = MutableStateFlow<String?>(null)
    val batchAnalysisProgress: StateFlow<String?> = _batchAnalysisProgress.asStateFlow()

    private val _batchCoverageInfo = MutableStateFlow<String?>(null)
    val batchCoverageInfo: StateFlow<String?> = _batchCoverageInfo.asStateFlow()

    private val _isBatchExecuting = MutableStateFlow(false)
    val isBatchExecuting: StateFlow<Boolean> = _isBatchExecuting.asStateFlow()

    private val _batchProgress = MutableStateFlow(Pair(0, 0))
    val batchProgress: StateFlow<Pair<Int, Int>> = _batchProgress.asStateFlow()

    private val _batchSummary = MutableStateFlow<com.example.domain.BatchExecutionSummary?>(null)
    val batchSummary: StateFlow<com.example.domain.BatchExecutionSummary?> = _batchSummary.asStateFlow()

    private val _chatBatchSnapshots = MutableStateFlow<Map<String, List<com.example.domain.BatchCommandItem>>>(emptyMap())
    val chatBatchSnapshots: StateFlow<Map<String, List<com.example.domain.BatchCommandItem>>> = _chatBatchSnapshots.asStateFlow()

    private val _batchVerificationReport = MutableStateFlow<com.example.domain.BatchVerificationReport?>(null)
    val batchVerificationReport: StateFlow<com.example.domain.BatchVerificationReport?> = _batchVerificationReport.asStateFlow()

    private val _batchAtomicMode = MutableStateFlow(false)
    val batchAtomicMode: StateFlow<Boolean> = _batchAtomicMode.asStateFlow()

    private var batchAnalysisJob: Job? = null
    private var batchExecutionJob: Job? = null
    private val batchExecutionCancelRequested = AtomicBoolean(false)

    private val _conflictAlertDialog = MutableStateFlow<BatchConflictAlertEvent?>(null)
    val conflictAlertDialog: StateFlow<BatchConflictAlertEvent?> = _conflictAlertDialog.asStateFlow()

    private val _conflictToastMessage = MutableStateFlow<String?>(null)
    val conflictToastMessage: StateFlow<String?> = _conflictToastMessage.asStateFlow()

    private val _openBatchInspectorSignal = MutableStateFlow(0)
    val openBatchInspectorSignal: StateFlow<Int> = _openBatchInspectorSignal.asStateFlow()

    val driveSyncStatus: StateFlow<com.example.data.backup.DriveSyncStatusSnapshot> =
        com.example.data.backup.DriveSyncStatusMonitor.status

    init {
        val database = AppDatabase.getInstance(application)
        repository = AccountingRepository(database)
        aiPreferences = com.example.ai.AiPreferencesManager.getInstance(application)
        themePreferences = com.example.ui.theme.ThemePreferences(application)
        themeMode = themePreferences.themeMode
        languagePreferences = com.example.localization.LanguagePreferences(application)
        appLanguage = languagePreferences.language
        companyProfilePreferences = com.example.data.local.CompanyProfilePreferences(application)
        companyProfile = companyProfilePreferences.profileFlow
        geminiService = com.example.ai.GeminiAccountingService(aiPreferences)
        assistant = AccountingAssistant(geminiService)
        commandPreprocessor = com.example.ai.CommandPreprocessor(aiPreferences)

        cashBoxes = repository.allCashBoxes.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

        parties = repository.allParties.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

        transactions = repository.allTransactions.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

        recentTransactions = repository.recentTransactions.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

        reportTemplates = repository.allReportTemplates.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

        currencies = repository.allCurrencies.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

        expenseCategories = repository.allExpenseCategories.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

        aiMemories = repository.allAiMemories.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

        activeMemoriesCount = repository.activeAiMemoriesCount.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            0
        )

        journalEntries = repository.allJournalEntries.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

        products = repository.allProducts.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

        inventoryMovements = repository.allInventoryMovements.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

        warehouses = repository.allWarehouses.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

        warehouseStocks = repository.allWarehouseStocks.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

        invoicesWithLines = repository.allInvoicesWithLines.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

        salesInvoices = invoicesWithLines.map { list ->
            list.filter { it.invoice.type == InvoiceType.SALE || it.invoice.type == InvoiceType.SALE_RETURN }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

        purchaseInvoices = invoicesWithLines.map { list ->
            list.filter { it.invoice.type == InvoiceType.PURCHASE || it.invoice.type == InvoiceType.PURCHASE_RETURN }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

        totalSalesRevenue = salesInvoices.map { list ->
            list.filter { it.invoice.type == InvoiceType.SALE }.sumOf { it.invoice.totalAmount }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

        totalPurchasesAmount = purchaseInvoices.map { list ->
            list.filter { it.invoice.type == InvoiceType.PURCHASE }.sumOf { it.invoice.totalAmount }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

        totalSalesGrossProfit = salesInvoices.map { list ->
            list.filter { it.invoice.type == InvoiceType.SALE }.sumOf { it.invoice.estimatedProfit }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

        totalInventoryCostValue = products.map { list ->
            list.sumOf { it.totalCostValue }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

        totalInventorySellingValue = products.map { list ->
            list.sumOf { it.totalSellingValue }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

        lowStockCount = products.map { list ->
            list.count { it.isLowStock || it.isOutOfStock }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

        _activeChatSessionId.value = aiPreferences.getActiveChatSessionId()

        chatSessions = repository.allChatSessions.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

        activeChatSession = combine(chatSessions, _activeChatSessionId) { sessions, activeId ->
            sessions.firstOrNull { it.id == activeId } ?: sessions.firstOrNull()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

        @OptIn(ExperimentalCoroutinesApi::class)
        chatMessages = combine(_activeChatSessionId, appLanguage) { sid, lang ->
            sid to com.example.localization.LanguagePreferences.isEnglishActive(lang, application)
        }.flatMapLatest { (sid, isEn) ->
            val welcomeText = if (isEn) {
                AccountingRepository.DEFAULT_CHAT_WELCOME_MESSAGE_EN
            } else {
                AccountingRepository.DEFAULT_CHAT_WELCOME_MESSAGE
            }
            if (sid.isBlank()) {
                flowOf(
                    listOf(
                        ChatMessage(
                            text = welcomeText,
                            isUser = false
                        )
                    )
                )
            } else {
                repository.getMessagesForSessionFlow(sid).map { list ->
                    if (list.isEmpty()) {
                        listOf(
                            ChatMessage(
                                text = welcomeText,
                                isUser = false
                            )
                        )
                    } else {
                        list.map { it.toChatMessage() }
                    }
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

        defaultCurrency = currencies.map { list ->
            list.firstOrNull { it.isDefault } ?: list.firstOrNull()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

        defaultCashBox = cashBoxes.map { list ->
            list.firstOrNull { it.isDefault } ?: list.firstOrNull()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

        defaultWarehouse = warehouses.map { list ->
            list.firstOrNull { it.isDefault } ?: list.firstOrNull()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

        viewModelScope.launch {
            repository.ensureDefaultCashBox()
            repository.ensureDefaultWarehouse()
            repository.ensureDefaultCurrencies()
            repository.ensureDefaultExpenseCategories()

            val activeSession = repository.ensureActiveChatSession(_activeChatSessionId.value.ifBlank { null })
            _activeChatSessionId.value = activeSession.id
            aiPreferences.setActiveChatSessionId(activeSession.id)

            refreshFinancialStatements()
            com.example.data.backup.DriveSyncStatusMonitor.startObserving(application)
            com.example.data.backup.LocalDatabaseBackupManager.checkAndTriggerAutoBackup(application, repository)
            com.example.data.backup.BackupScheduler(application).rescheduleIfEnabled()
        }

        viewModelScope.launch {
            com.example.data.backup.DriveSyncStatusMonitor.reconnectSignal.collect { tick ->
                if (tick > 0L) {
                    val isEn = com.example.localization.LanguagePreferences.isEnglishActive(
                        appLanguage.value,
                        application
                    )
                    com.example.data.backup.GoogleDriveBackupManager.syncPendingBackupIfOnline(
                        context = application,
                        repository = repository,
                        isEnglish = isEn
                    )
                }
            }
        }
    }

    fun refreshDriveSyncStatus() {
        com.example.data.backup.DriveSyncStatusMonitor.refresh(getApplication())
    }

    fun refreshFinancialStatements() {
        viewModelScope.launch {
            _trialBalance.value = repository.getTrialBalance()
            _financialStatementSummary.value = repository.getFinancialSummary()
            _journalEntriesWithLines.value = repository.getJournalEntriesWithLines()
        }
    }

    fun runComprehensiveAudit() {
        viewModelScope.launch {
            _isAuditing.value = true
            try {
                _auditReport.value = repository.runAudit()
            } finally {
                _isAuditing.value = false
            }
        }
    }

    fun clearAuditReport() {
        _auditReport.value = null
    }

    fun reconcileCashBox(cashBoxId: Long, physicalBalance: Double, note: String = "تسوية جرد فعلي") {
        viewModelScope.launch {
            val tx = repository.reconcileCashBox(cashBoxId, physicalBalance, note)
            if (tx != null) {
                _operationFeedback.value = "تمت تسوية رصيد الصندوق بنجاح وتوليد قيد التسوية"
                refreshFinancialStatements()
                com.example.data.backup.LocalDatabaseBackupManager.checkAndTriggerAutoBackup(getApplication(), repository)
            } else {
                _operationFeedback.value = "رصيد الصندوق مطابق للجرد الفعلي ولا يحتاج لتسوية"
            }
        }
    }

    val summary: StateFlow<FinancialSummary> = combine(cashBoxes, parties, defaultCurrency) { boxes, partyList, defCurr ->
        val totalCash = boxes.sumOf { it.balance }
        val owedToMe = partyList.filter { it.type == PartyType.CUSTOMER && it.balance > 0 }.sumOf { it.balance }
        val owedByMe = partyList.filter { it.type == PartyType.SUPPLIER && it.balance > 0 }.sumOf { it.balance }
        val net = totalCash + owedToMe - owedByMe
        val symbol = defCurr?.symbol?.ifBlank { "ر.ي" } ?: "ر.ي"
        FinancialSummary(
            totalCash = totalCash,
            owedToMe = owedToMe,
            owedByMe = owedByMe,
            netWorth = net,
            currencySymbol = symbol
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FinancialSummary())

    private fun isEnglish(): Boolean =
        com.example.localization.LanguagePreferences.isEnglishActive(appLanguage.value, getApplication())

    fun setAppLanguage(lang: com.example.localization.AppLanguage) {
        languagePreferences.setLanguage(lang)
        val isEn = com.example.localization.LanguagePreferences.isEnglishActive(lang, getApplication())
        _operationFeedback.value = if (isEn) {
            "Language updated: ${lang.labelEn}"
        } else {
            "تم تغيير لغة التطبيق إلى: ${lang.labelAr}"
        }
    }

    val financialHealth: StateFlow<FinancialHealth> = combine(summary, transactions, appLanguage) { summ, _, lang ->
        val isEn = com.example.localization.LanguagePreferences.isEnglishActive(lang, getApplication())
        val assets = summ.totalCash + summ.owedToMe
        val liabilities = summ.owedByMe
        val total = assets + liabilities
        val ratio = if (total > 0) (assets / total).toFloat().coerceIn(0f, 1f) else 1f

        val score = when {
            liabilities <= 0 && summ.totalCash >= 0 -> 100
            summ.totalCash >= liabilities * 2 -> 95
            summ.totalCash >= liabilities -> 85
            summ.netWorth > 0 -> (60 + (ratio * 30)).toInt().coerceIn(60, 84)
            else -> (ratio * 50).toInt().coerceIn(10, 59)
        }

        val status = when {
            score >= 90 -> if (isEn) "Excellent" else "ممتاز جداً"
            score >= 75 -> if (isEn) "Good & Stable" else "جيد ومستقر"
            score >= 60 -> if (isEn) "Moderate" else "متوسط ومقبول"
            else -> if (isEn) "Needs Attention" else "يحتاج عناية ومتابعة"
        }

        val message = when {
            score >= 90 -> if (isEn) "Strong cash liquidity; supplier payables are fully covered with healthy surplus." else "سيولة قوية وديون الموردين مغطاة بالكامل وفائض مالي صحي."
            score >= 75 -> if (isEn) "Safe financial position. Continue collecting customer receivables regularly." else "المركز المالي آمن، يوصى بالاستمرار في تحصيل مستحقات العملاء بانتظام."
            score >= 60 -> if (isEn) "Liabilities are close to available cash; avoid non-essential expenses." else "الالتزامات قريبة من السيولة المتاحة، تجنب المصروفات غير الضرورية."
            else -> if (isEn) "Alert: Supplier payables exceed available cash. Accelerate collections." else "تنبيه: ديون الموردين تفوق السيولة المتوفرة. يجب تسريع التحصيل وإدارة النقد."
        }

        FinancialHealth(score = score, status = status, message = message, assetsRatio = ratio)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FinancialHealth())

    val cashRunway: StateFlow<CashRunway> = combine(summary, transactions, appLanguage) { summ, txList, lang ->
        val isEn = com.example.localization.LanguagePreferences.isEnglishActive(lang, getApplication())
        val thirtyDaysAgo = System.currentTimeMillis() - (30L * 24 * 60 * 60 * 1000)
        val recentExpenses = txList.filter { it.type == TransactionType.EXPENSE && it.timestamp >= thirtyDaysAgo }
        val totalExpenseLast30Days = recentExpenses.sumOf { it.amount }
        val dailyExpense = if (totalExpenseLast30Days > 0) totalExpenseLast30Days / 30.0 else 0.0

        val days = if (dailyExpense > 0) {
            (summ.totalCash / dailyExpense).toInt().coerceAtLeast(0)
        } else {
            if (summ.totalCash > 0) 999 else 0
        }

        val statusText = when {
            days >= 90 -> if (isEn) "High Financial Safety (3+ months)" else "أمان مالي مرتفع (أكثر من 3 أشهر)"
            days in 30..89 -> if (isEn) "Acceptable Coverage (1 - 3 months)" else "تغطية مقبولة (1 - 3 أشهر)"
            days in 1..29 -> if (isEn) "Critical Coverage (under 1 month)" else "تغطية حرجة (أقل من شهر)"
            else -> if (isEn) "No recent expenses recorded" else "لا توجد مصروفات مسجلة مؤخراً"
        }

        CashRunway(
            dailyExpense = dailyExpense,
            runwayDays = days,
            totalMonthlyExpense = totalExpenseLast30Days,
            statusText = statusText
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CashRunway())

    val smartFinancialTip: StateFlow<String> = combine(summary, financialHealth, cashRunway, appLanguage) { summ, health, runway, lang ->
        val isEn = com.example.localization.LanguagePreferences.isEnglishActive(lang, getApplication())
        when {
            summ.owedByMe > summ.totalCash && summ.owedByMe > 0 ->
                if (isEn) "⚠️ Cash Flow Alert: Supplier payables exceed current cash. Collect customer receivables (${DecimalFormat("#,##0").format(summ.owedToMe)} ${summ.currencySymbol}) to settle safely."
                else "⚠️ تنبيه تدفق نقدي: إجمالي ما عليك للموردين يفوق النقدية الحالية. بادر بتحصيل ديون العملاء البالغة (${DecimalFormat("#,##0").format(summ.owedToMe)} ${summ.currencySymbol}) لسداد الموردين بأمان."
            summ.owedToMe > summ.totalCash * 1.5 && summ.owedToMe > 0 ->
                if (isEn) "💡 Growth Tip: Significant customer receivables are pending. Schedule friendly reminders to boost cash liquidity."
                else "💡 نصيحة نمو: لديك مبالغ مستحقة كبيرة عند العملاء. جدول تذكيرات لطيفة لتحصيلها وتعزيز السيولة في الصناديق."
            runway.runwayDays in 1..25 ->
                if (isEn) "⏳ Safety Alert: Available cash covers expenses for ~${runway.runwayDays} days based on your daily spend rate."
                else "⏳ تنبيه أمان: السيولة المتوفرة تغطي النفقات لحوالي ${runway.runwayDays} يوماً فقط بناءً على معدل صرفك اليومي."
            health.score >= 90 ->
                if (isEn) "🌟 Great Performance: Cash fully covers liabilities. Consider allocating surplus toward inventory or growth."
                else "🌟 أداء ممتاز: نقدك يغطي التزاماتك بالكامل. يمكنك تخصيص جزء من الفائض للاستثمار أو التوسع التجاري."
            else ->
                if (isEn) "✅ Financial Tip: Record every transaction promptly by voice or text to keep statements and net worth accurate."
                else "✅ نصيحة مالية: حافظ على تسجيل كل عملية فور حدوثها بالصوت أو النص لضمان دقة كشوفات الحساب وصافي الثروة."
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "سجل عملياتك بانتظام للحصول على تحليلات دقيقة")

    fun getWhatsAppReminderMessage(party: Party, currencySymbol: String): String {
        val amountStr = java.text.DecimalFormat("#,##0.##").format(party.balance)
        return if (isEnglish()) {
            if (party.type == PartyType.CUSTOMER) {
                "Hello ${party.name},\nThis is a friendly reminder regarding your outstanding account balance of $amountStr $currencySymbol.\nThank you for your continued business."
            } else {
                "Hello ${party.name},\nRegarding our account with you, our records show a payable balance of $amountStr $currencySymbol.\nPlease confirm and coordinate the next payment. Best regards."
            }
        } else {
            if (party.type == PartyType.CUSTOMER) {
                "السلام عليكم ورحمة الله أخي الكريم ${party.name}،\nنود تذكيركم برصيد الحساب المستحق وقدره $amountStr $currencySymbol.\nشاكرين ومقدرين حسن تعاونكم الدائم معنا."
            } else {
                "السلام عليكم ورحمة الله أخي الكريم ${party.name}،\nبخصوص حسابنا لديكم، مسجل لدينا رصيد مستحق لكم قدره $amountStr $currencySymbol.\nنرجو التكرم بمطابقة الرصيد وترتيب دفعة السداد القادمة. مع خالص التقدير."
            }
        }
    }

    fun clearFeedback() {
        _operationFeedback.value = null
    }

    // AI Chat & Voice Processor with Full Multi-Turn Memory & Active Fact Injection
    suspend fun transcribeAudioFile(file: java.io.File, mimeType: String = "audio/mp4"): String? {
        return try {
            if (!file.exists() || file.length() <= 0) return null
            val bytes = file.readBytes()
            geminiService.transcribeAudioBytes(bytes, mimeType)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private suspend fun ensureCurrentSessionId(): String {
        val current = _activeChatSessionId.value
        if (current.isNotBlank() && repository.getChatSessionById(current) != null) {
            return current
        }
        val active = repository.ensureActiveChatSession(current.ifBlank { null })
        _activeChatSessionId.value = active.id
        aiPreferences.setActiveChatSessionId(active.id)
        return active.id
    }

    private suspend fun loadCompactConversationHistory(sessionId: String, limit: Int = 12): List<Pair<String, Boolean>> {
        return repository.getRecentAiChatMessagesForSession(sessionId, limit).reversed().map { msg ->
            val compactText = if (!msg.isUser && (msg.actionType == "BATCH_EXECUTION" || msg.actionType == "BATCH_SUMMARY" || msg.text.length > 350)) {
                val summaryLines = msg.text.lines().filter { it.isNotBlank() }.take(3).joinToString(" | ")
                if (summaryLines.length > 240) summaryLines.take(240) + "..." else summaryLines
            } else {
                msg.text
            }
            Pair(compactText, msg.isUser)
        }
    }

    suspend fun assistantProcessSpeech(spokenText: String): com.example.ai.AssistantResult {
        val sessionId = ensureCurrentSessionId()
        val activeMems = repository.getActiveAiMemoriesList()
        val historyTurns = loadCompactConversationHistory(sessionId, 12)

        val userEntity = AiChatMessageEntity(
            sessionId = sessionId,
            text = "🎙️ $spokenText",
            isUser = true
        )
        repository.saveAiChatMessage(userEntity)

        val enMode = isEnglish()
        val result = assistant.processUserSpeechOrText(
            input = spokenText,
            repository = repository,
            existingParties = parties.value,
            existingBoxes = cashBoxes.value,
            existingCategories = expenseCategories.value,
            existingCurrencies = currencies.value,
            activeMemories = activeMems,
            conversationHistory = historyTurns,
            existingProducts = products.value,
            existingWarehouses = warehouses.value,
            existingWarehouseStocks = warehouseStocks.value,
            isEnglish = enMode
        )

        val aiEntity = AiChatMessageEntity(
            sessionId = sessionId,
            text = result.reply,
            isUser = false,
            isSuccess = result.isSuccess,
            actionType = result.actionType,
            relatedTransactionId = result.executedTransaction?.id,
            learnedMemoryText = result.learnedMemory?.fact
        )
        repository.saveAiChatMessage(aiEntity)
        if (result.batchItems.isNotEmpty()) {
            _chatBatchSnapshots.value = _chatBatchSnapshots.value + (aiEntity.id to result.batchItems)
        }
        emitVerificationConflictAlertsIfAny(
            source = ConflictAlertSource.CHAT_OR_VOICE,
            report = result.verificationReport,
            items = result.batchItems,
            originalInput = spokenText
        )

        if (result.executedTransaction != null || (result.isSuccess && result.actionType in listOf("WAREHOUSE_TRANSFER", "ADJUST_STOCK", "SALE_INVOICE", "PURCHASE_INVOICE", "MANAGE_ENTITY", "BATCH_SUMMARY", "BATCH_EXECUTION"))) {
            refreshFinancialStatements()
            if (result.executedTransaction != null) {
                _operationFeedback.value = if (enMode) {
                    "Transaction recorded by voice; balances and inventory updated"
                } else {
                    "تم تسجيل العملية صوتياً وتحديث الأرصدة والمخزون"
                }
            } else {
                val successBatchCount = result.batchItems.count { it.status == com.example.domain.BatchCommandStatus.SUCCESS }
                _operationFeedback.value = if (successBatchCount > 0) {
                    if (enMode) "⚡ Executed $successBatchCount actions via voice" else "⚡ تم تنفيذ $successBatchCount عملية عبر المساعد الصوتي"
                } else {
                    if (enMode) "Voice command executed successfully" else "تم تنفيذ الأمر الصوتي بنجاح"
                }
            }
            com.example.data.backup.LocalDatabaseBackupManager.checkAndTriggerAutoBackup(getApplication(), repository)
        }
        return result
    }

    fun processVoiceCommand(spokenText: String) {
        if (spokenText.isBlank()) return
        val trimmed = spokenText.trim()
        viewModelScope.launch {
            _isAiThinking.value = true
            val sessionId = ensureCurrentSessionId()
            try {
                val activeMems = repository.getActiveAiMemoriesList()
                val historyTurns = loadCompactConversationHistory(sessionId, 12)

                val userEntity = AiChatMessageEntity(
                    sessionId = sessionId,
                    text = "🎙️ $trimmed",
                    isUser = true
                )
                repository.saveAiChatMessage(userEntity)

                val enMode = isEnglish()
                val result = assistant.processUserSpeechOrText(
                    input = trimmed,
                    repository = repository,
                    existingParties = parties.value,
                    existingBoxes = cashBoxes.value,
                    existingCategories = expenseCategories.value,
                    existingCurrencies = currencies.value,
                    activeMemories = activeMems,
                    conversationHistory = historyTurns,
                    existingProducts = products.value,
                    existingWarehouses = warehouses.value,
                    existingWarehouseStocks = warehouseStocks.value,
                    isEnglish = enMode
                )

                val aiEntity = AiChatMessageEntity(
                    sessionId = sessionId,
                    text = result.reply,
                    isUser = false,
                    isSuccess = result.isSuccess,
                    actionType = result.actionType,
                    relatedTransactionId = result.executedTransaction?.id,
                    learnedMemoryText = result.learnedMemory?.fact
                )
                repository.saveAiChatMessage(aiEntity)
                if (result.batchItems.isNotEmpty()) {
                    _chatBatchSnapshots.value = _chatBatchSnapshots.value + (aiEntity.id to result.batchItems)
                }
                emitVerificationConflictAlertsIfAny(
                    source = ConflictAlertSource.CHAT_OR_VOICE,
                    report = result.verificationReport,
                    items = result.batchItems,
                    originalInput = trimmed
                )

                if (result.executedTransaction != null) {
                    refreshFinancialStatements()
                    _operationFeedback.value = if (enMode) {
                        "Transaction recorded by voice; balances and inventory updated"
                    } else {
                        "تم تسجيل العملية صوتياً وتحديث الأرصدة والمخزون"
                    }
                    com.example.data.backup.LocalDatabaseBackupManager.checkAndTriggerAutoBackup(getApplication(), repository)
                } else if (result.isSuccess && result.actionType in listOf("MANAGE_ENTITY", "WAREHOUSE_TRANSFER", "ADJUST_STOCK", "SALE_INVOICE", "PURCHASE_INVOICE", "BATCH_SUMMARY", "BATCH_EXECUTION")) {
                    refreshFinancialStatements()
                    val successBatchCount = result.batchItems.count { it.status == com.example.domain.BatchCommandStatus.SUCCESS }
                    _operationFeedback.value = if (successBatchCount > 0) {
                        if (enMode) "⚡ Executed $successBatchCount actions via voice" else "⚡ تم تنفيذ $successBatchCount عملية عبر المساعد الصوتي"
                    } else {
                        if (enMode) "Voice command executed successfully" else "تم تنفيذ الأمر الصوتي بنجاح"
                    }
                    com.example.data.backup.LocalDatabaseBackupManager.checkAndTriggerAutoBackup(getApplication(), repository)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                repository.saveAiChatMessage(
                    AiChatMessageEntity(
                        sessionId = sessionId,
                        text = if (isEnglish()) "Sorry, error processing voice command: ${e.localizedMessage}" else "عذراً، حدث خطأ أثناء تنفيذ الأمر الصوتي: ${e.localizedMessage}",
                        isUser = false,
                        isSuccess = false,
                        actionType = "ERROR"
                    )
                )
            } finally {
                _isAiThinking.value = false
            }
        }
    }

    suspend fun testGeminiConnection(apiKey: String, model: String): Result<String> {
        return geminiService.testConnection(apiKey, model)
    }

    fun sendAiMessage(userText: String) {
        if (userText.isBlank()) return
        val trimmed = userText.trim()

        viewModelScope.launch {
            _isAiThinking.value = true
            val sessionId = ensureCurrentSessionId()

            try {
                val activeMems = repository.getActiveAiMemoriesList()
                val historyTurns = loadCompactConversationHistory(sessionId, 12)

                val userEntity = AiChatMessageEntity(
                    sessionId = sessionId,
                    text = trimmed,
                    isUser = true
                )
                repository.saveAiChatMessage(userEntity)

                val enMode = isEnglish()
                val result = assistant.processUserSpeechOrText(
                    input = trimmed,
                    repository = repository,
                    existingParties = parties.value,
                    existingBoxes = cashBoxes.value,
                    existingCategories = expenseCategories.value,
                    existingCurrencies = currencies.value,
                    activeMemories = activeMems,
                    conversationHistory = historyTurns,
                    existingProducts = products.value,
                    existingWarehouses = warehouses.value,
                    existingWarehouseStocks = warehouseStocks.value,
                    isEnglish = enMode
                )

                val aiEntity = AiChatMessageEntity(
                    sessionId = sessionId,
                    text = result.reply,
                    isUser = false,
                    isSuccess = result.isSuccess,
                    actionType = result.actionType,
                    relatedTransactionId = result.executedTransaction?.id,
                    learnedMemoryText = result.learnedMemory?.fact
                )
                repository.saveAiChatMessage(aiEntity)
                if (result.batchItems.isNotEmpty()) {
                    _chatBatchSnapshots.value = _chatBatchSnapshots.value + (aiEntity.id to result.batchItems)
                }
                emitVerificationConflictAlertsIfAny(
                    source = ConflictAlertSource.CHAT_OR_VOICE,
                    report = result.verificationReport,
                    items = result.batchItems,
                    originalInput = trimmed
                )

                if (result.executedTransaction != null) {
                    refreshFinancialStatements()
                    _operationFeedback.value = if (enMode) {
                        "Transaction recorded; balances and inventory updated"
                    } else {
                        "تم تسجيل العملية وتحديث الرصيد والمخزون بنجاح"
                    }
                    com.example.data.backup.LocalDatabaseBackupManager.checkAndTriggerAutoBackup(getApplication(), repository)
                } else if (result.isSuccess && result.actionType in listOf("MANAGE_ENTITY", "WAREHOUSE_TRANSFER", "ADJUST_STOCK", "SALE_INVOICE", "PURCHASE_INVOICE", "BATCH_SUMMARY", "BATCH_EXECUTION")) {
                    refreshFinancialStatements()
                    val successBatchCount = result.batchItems.count { it.status == com.example.domain.BatchCommandStatus.SUCCESS }
                    if (successBatchCount > 0) {
                        _operationFeedback.value = if (enMode) {
                            "⚡ Executed $successBatchCount actions; balances & stock updated"
                        } else {
                            "⚡ تم تنفيذ $successBatchCount عملية وتحديث الأرصدة والمخزون"
                        }
                    }
                    com.example.data.backup.LocalDatabaseBackupManager.checkAndTriggerAutoBackup(getApplication(), repository)
                }
            } catch (e: Exception) {
                repository.saveAiChatMessage(
                    AiChatMessageEntity(
                        sessionId = sessionId,
                        text = if (isEnglish()) "Sorry, error processing message: ${e.localizedMessage}" else "عذراً، حدث خطأ أثناء المعالجة: ${e.localizedMessage}",
                        isUser = false,
                        isSuccess = false,
                        actionType = "ERROR"
                    )
                )
            } finally {
                _isAiThinking.value = false
            }
        }
    }

    // AI Memory Management
    fun addAiMemory(key: String, fact: String, category: MemoryCategory = MemoryCategory.GENERAL) {
        viewModelScope.launch {
            val memory = AiMemoryFact(
                key = key.trim(),
                fact = fact.trim(),
                category = category,
                isAutoLearned = false,
                isActive = true
            )
            repository.addAiMemory(memory)
            _operationFeedback.value = "🧠 تمت إضافة التوجيه إلى ذاكرة المحاسب بنجاح"
        }
    }

    fun updateAiMemory(
        memory: AiMemoryFact,
        newKey: String,
        newFact: String,
        newCategory: MemoryCategory,
        isActive: Boolean
    ) {
        viewModelScope.launch {
            val updated = memory.copy(
                key = newKey.trim(),
                fact = newFact.trim(),
                category = newCategory,
                isActive = isActive
            )
            repository.updateAiMemory(updated)
            _operationFeedback.value = "🧠 تم تحديث المعلومة في الذاكرة"
        }
    }

    fun toggleAiMemoryActive(memoryId: Long, isActive: Boolean) {
        viewModelScope.launch {
            repository.toggleAiMemoryActive(memoryId, isActive)
        }
    }

    fun deleteAiMemory(memory: AiMemoryFact) {
        viewModelScope.launch {
            repository.deleteAiMemory(memory)
            _operationFeedback.value = "تم حذف المعلومة من ذاكرة المحاسب"
        }
    }

    fun clearAllAiMemories() {
        viewModelScope.launch {
            repository.clearAllAiMemories()
            _operationFeedback.value = "تمت إعادة ضبط ذاكرة المحاسب بالكامل"
        }
    }

    fun startNewChatSession() {
        viewModelScope.launch {
            assistant.resetSessionContext()
            val newSession = repository.createChatSession()
            _activeChatSessionId.value = newSession.id
            aiPreferences.setActiveChatSessionId(newSession.id)
            _operationFeedback.value = "تم فتح محادثة جديدة"
        }
    }

    fun switchChatSession(sessionId: String) {
        if (sessionId == _activeChatSessionId.value) return
        viewModelScope.launch {
            assistant.resetSessionContext()
            if (repository.getChatSessionById(sessionId) != null) {
                _activeChatSessionId.value = sessionId
                aiPreferences.setActiveChatSessionId(sessionId)
            }
        }
    }

    fun renameChatSession(sessionId: String, newTitle: String) {
        viewModelScope.launch {
            repository.renameChatSession(sessionId, newTitle)
            _operationFeedback.value = "تم تحديث عنوان المحادثة"
        }
    }

    fun togglePinChatSession(sessionId: String) {
        viewModelScope.launch {
            repository.togglePinChatSession(sessionId)
        }
    }

    fun deleteChatSession(sessionId: String) {
        viewModelScope.launch {
            val wasActive = sessionId == _activeChatSessionId.value
            repository.deleteChatSession(sessionId)
            if (wasActive) {
                assistant.resetSessionContext()
                val next = repository.ensureActiveChatSession(null)
                _activeChatSessionId.value = next.id
                aiPreferences.setActiveChatSessionId(next.id)
            }
            _operationFeedback.value = "تم حذف المحادثة"
        }
    }

    fun clearChatHistory() {
        viewModelScope.launch {
            assistant.resetSessionContext()
            val sessionId = ensureCurrentSessionId()
            repository.clearChatSessionMessages(sessionId)
            _operationFeedback.value = "تم مسح سجل المحادثة وإعادة ضبط سياق الجلسة"
        }
    }

    // Direct Form Actions
    fun recordDirectTransaction(
        type: TransactionType,
        amount: Double,
        cashBoxId: Long?,
        partyId: Long?,
        description: String,
        targetCashBoxId: Long? = null,
        category: String = "",
        currency: String = "",
        referenceNumber: String = ""
    ) {
        viewModelScope.launch {
            val defBox = defaultCashBox.value
            val effectiveBoxId = cashBoxId ?: defBox?.id
            val defCurr = defaultCurrency.value?.symbol ?: "ر.ي"
            val effectiveCurrency = currency.ifBlank { defCurr }
            val normRef = com.example.data.model.ReferenceNumberUtils.normalizeReference(referenceNumber)

            val tx = TransactionRecord(
                type = type,
                amount = amount,
                cashBoxId = effectiveBoxId,
                targetCashBoxId = targetCashBoxId,
                partyId = partyId,
                category = category,
                currency = effectiveCurrency,
                description = description.ifBlank { type.titleAr },
                referenceNumber = normRef,
                timestamp = System.currentTimeMillis()
            )
            repository.recordTransaction(tx)
            refreshFinancialStatements()
            _operationFeedback.value = if (isEnglish()) {
                "${type.displayTitle(true)} recorded successfully"
            } else {
                "تم تسجيل عملية ${type.titleAr} بنجاح"
            }
            com.example.data.backup.LocalDatabaseBackupManager.checkAndTriggerAutoBackup(getApplication(), repository)
        }
    }

    // Cash Boxes Operations
    fun addCashBox(name: String, initialBalance: Double, note: String, isDefault: Boolean = false) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        viewModelScope.launch {
            val effectiveCurrency = defaultCurrency.value?.symbol?.ifBlank { "ر.ي" } ?: "ر.ي"
            val box = CashBox(
                name = cleanName,
                // Start at 0.0 when posting an opening INCOME voucher so applyBalanceChanges doesn't double-count
                balance = if (initialBalance > 0.0) 0.0 else initialBalance,
                isDefault = isDefault,
                note = note.trim()
            )
            val boxId = repository.addCashBox(box)
            if (initialBalance > 0.0) {
                val tx = TransactionRecord(
                    type = TransactionType.INCOME,
                    amount = initialBalance,
                    cashBoxId = boxId,
                    currency = effectiveCurrency,
                    description = "رصيد افتتاحي للصندوق",
                    timestamp = System.currentTimeMillis()
                )
                repository.recordTransaction(tx)
            }
            refreshFinancialStatements()
            com.example.data.backup.LocalDatabaseBackupManager.checkAndTriggerAutoBackup(getApplication(), repository)
            _operationFeedback.value = "تمت إضافة الخزينة/الصندوق بنجاح"
        }
    }

    fun updateCashBox(
        box: CashBox,
        newName: String,
        newNote: String,
        isDefault: Boolean,
        adjustedBalance: Double? = null
    ) {
        val cleanName = newName.trim()
        if (cleanName.isBlank()) return
        viewModelScope.launch {
            val updated = box.copy(
                name = cleanName,
                note = newNote.trim(),
                isDefault = isDefault
            )
            repository.updateCashBox(updated)

            if (adjustedBalance != null && adjustedBalance != box.balance) {
                repository.setCashBoxBalance(box.id, adjustedBalance)
            }
            refreshFinancialStatements()
            _operationFeedback.value = "تم تعديل بيانات الصندوق بنجاح"
        }
    }

    fun setDefaultCashBox(boxId: Long) {
        viewModelScope.launch {
            repository.setDefaultCashBox(boxId)
            _operationFeedback.value = "تم تعيين الصندوق كصندوق افتراضي"
        }
    }

    fun transferBetweenBoxes(fromBoxId: Long, toBoxId: Long, amount: Double, note: String) {
        if (amount <= 0.0 || fromBoxId <= 0L || toBoxId <= 0L || fromBoxId == toBoxId) {
            _operationFeedback.value = if (isEnglish()) {
                "Please select two distinct cash boxes and a valid amount"
            } else {
                "يرجى اختيار صندوقين مختلفين ومبلغ تحويل أكبر من صفر"
            }
            return
        }
        viewModelScope.launch {
            val effectiveCurrency = defaultCurrency.value?.symbol?.ifBlank { "ر.ي" } ?: "ر.ي"
            val tx = TransactionRecord(
                type = TransactionType.TRANSFER,
                amount = amount,
                cashBoxId = fromBoxId,
                targetCashBoxId = toBoxId,
                currency = effectiveCurrency,
                description = if (note.isNotBlank()) note.trim() else "تحويل بين الصناديق",
                timestamp = System.currentTimeMillis()
            )
            repository.recordTransaction(tx)
            refreshFinancialStatements()
            com.example.data.backup.LocalDatabaseBackupManager.checkAndTriggerAutoBackup(getApplication(), repository)
            _operationFeedback.value = "تم تحويل المبلغ بنجاح"
        }
    }

    fun deleteCashBox(box: CashBox) {
        viewModelScope.launch {
            if (box.isDefault) {
                _operationFeedback.value = "لا يمكن حذف الصندوق الرئيسي الافتراضي"
                return@launch
            }
            repository.deleteCashBox(box)
            refreshFinancialStatements()
            _operationFeedback.value = "تم حذف الصندوق"
        }
    }

    // Parties Operations
    fun addParty(name: String, type: PartyType, phone: String, initialBalance: Double, notes: String) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        viewModelScope.launch {
            val effectiveCurrency = defaultCurrency.value?.symbol?.ifBlank { "ر.ي" } ?: "ر.ي"
            val party = Party(
                name = cleanName,
                type = type,
                phone = phone.trim(),
                balance = if (initialBalance > 0) 0.0 else initialBalance,
                notes = notes.trim()
            )
            val partyId = repository.addParty(party)
            if (initialBalance > 0) {
                val txType = if (type == PartyType.CUSTOMER) TransactionType.CUSTOMER_NEW_DEBIT else TransactionType.SUPPLIER_NEW_CREDIT
                val tx = TransactionRecord(
                    type = txType,
                    amount = initialBalance,
                    partyId = partyId,
                    currency = effectiveCurrency,
                    description = "رصيد افتتاحي سابق",
                    timestamp = System.currentTimeMillis()
                )
                repository.recordTransaction(tx)
            }
            refreshFinancialStatements()
            com.example.data.backup.LocalDatabaseBackupManager.checkAndTriggerAutoBackup(getApplication(), repository)
            _operationFeedback.value = "تمت إضافة ${if (type == PartyType.CUSTOMER) "العميل" else "المورد"} بنجاح"
        }
    }

    fun updateParty(
        party: Party,
        newName: String,
        newPhone: String,
        newNotes: String,
        adjustedBalance: Double? = null
    ) {
        val cleanName = newName.trim()
        if (cleanName.isBlank()) return
        viewModelScope.launch {
            val updated = party.copy(
                name = cleanName,
                phone = newPhone.trim(),
                notes = newNotes.trim()
            )
            repository.updateParty(updated)

            if (adjustedBalance != null && adjustedBalance != party.balance) {
                repository.setPartyBalance(party.id, adjustedBalance)
            }
            refreshFinancialStatements()
            _operationFeedback.value = "تم تعديل بيانات ${if (party.type == PartyType.CUSTOMER) "العميل" else "المورد"} بنجاح"
        }
    }

    fun deleteParty(party: Party) {
        viewModelScope.launch {
            repository.deleteParty(party)
            refreshFinancialStatements()
            _operationFeedback.value = "تم حذف الطرف بنجاح"
        }
    }

    // Currencies Operations
    fun addCurrency(code: String, name: String, symbol: String, isDefault: Boolean) {
        viewModelScope.launch {
            val currency = AppCurrency(
                code = code.trim().uppercase(),
                name = name.trim(),
                symbol = symbol.trim(),
                isDefault = isDefault
            )
            repository.addCurrency(currency)
            _operationFeedback.value = "تمت إضافة العملة بنجاح"
        }
    }

    fun updateCurrency(currency: AppCurrency, code: String, name: String, symbol: String, isDefault: Boolean) {
        viewModelScope.launch {
            val updated = currency.copy(
                code = code.trim().uppercase(),
                name = name.trim(),
                symbol = symbol.trim(),
                isDefault = isDefault
            )
            repository.updateCurrency(updated)
            _operationFeedback.value = "تم تعديل بيانات العملة"
        }
    }

    fun setDefaultCurrency(currencyId: Long) {
        viewModelScope.launch {
            repository.setDefaultCurrency(currencyId)
            _operationFeedback.value = "تم تعيين العملة الافتراضية بنجاح"
        }
    }

    fun deleteCurrency(currency: AppCurrency) {
        viewModelScope.launch {
            repository.deleteCurrency(currency)
            _operationFeedback.value = "تم حذف العملة"
        }
    }

    // Expense Categories Operations
    fun addExpenseCategory(
        name: String,
        iconTag: String = "receipt",
        note: String = "",
        monthlyBudget: Double = 0.0,
        alertThresholdPercent: Int = 80
    ) {
        viewModelScope.launch {
            val cat = ExpenseCategory(
                name = name.trim(),
                iconTag = iconTag,
                note = note.trim(),
                monthlyBudget = monthlyBudget.coerceAtLeast(0.0),
                alertThresholdPercent = alertThresholdPercent.coerceIn(50, 100)
            )
            repository.addExpenseCategory(cat)
            _operationFeedback.value = "تمت إضافة بند المصروف بنجاح"
        }
    }

    fun updateExpenseCategory(category: ExpenseCategory, newName: String, newNote: String, iconTag: String) {
        viewModelScope.launch {
            val updated = category.copy(
                name = newName.trim(),
                note = newNote.trim(),
                iconTag = iconTag
            )
            repository.updateExpenseCategory(updated)
            _operationFeedback.value = "تم تعديل بند المصروف بنجاح"
        }
    }

    fun updateCategoryBudget(category: ExpenseCategory, monthlyBudget: Double, alertThresholdPercent: Int = 80) {
        viewModelScope.launch {
            val updated = category.copy(
                monthlyBudget = monthlyBudget.coerceAtLeast(0.0),
                alertThresholdPercent = alertThresholdPercent.coerceIn(50, 100)
            )
            repository.updateExpenseCategory(updated)
            _operationFeedback.value = "تم تحديث الميزانية التقديرية لبند (${category.name})"
        }
    }

    fun deleteExpenseCategory(category: ExpenseCategory) {
        viewModelScope.launch {
            repository.deleteExpenseCategory(category)
            _operationFeedback.value = "تم حذف بند المصروف"
        }
    }

    // Transaction & Report Templates
    fun updateTransaction(oldTx: TransactionRecord, updatedTx: TransactionRecord, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val result = repository.updateTransaction(oldTx, updatedTx)
            result.onSuccess {
                refreshFinancialStatements()
                _operationFeedback.value = if (oldTx.invoiceId != null) {
                    "تم تحديث بيانات وتاريخ السند المرتبط بالفاتورة بنجاح"
                } else {
                    "تم تعديل العملية وتحديث الأرصدة والقيود بنجاح"
                }
                com.example.data.backup.LocalDatabaseBackupManager.checkAndTriggerAutoBackup(getApplication(), repository)
                onComplete(true)
            }.onFailure { err ->
                _operationFeedback.value = err.message ?: "تعذر تعديل العملية، يرجى التحقق من المدخلات"
                onComplete(false)
            }
        }
    }

    fun deleteTransaction(tx: TransactionRecord) {
        viewModelScope.launch {
            repository.deleteTransaction(tx)
            refreshFinancialStatements()
            _operationFeedback.value = "تم حذف العملية وإرجاع الأرصدة لسابقها"
            com.example.data.backup.LocalDatabaseBackupManager.checkAndTriggerAutoBackup(getApplication(), repository)
        }
    }

    fun saveReportTemplate(template: com.example.data.model.ReportTemplate) {
        viewModelScope.launch {
            repository.saveReportTemplate(template)
            _operationFeedback.value = "تم حفظ نموذج التقرير بنجاح"
        }
    }

    fun deleteReportTemplate(template: com.example.data.model.ReportTemplate) {
        viewModelScope.launch {
            repository.deleteReportTemplate(template)
            _operationFeedback.value = "تم حذف نموذج التقرير"
        }
    }

    fun setThemeMode(mode: com.example.ui.theme.AppThemeMode) {
        themePreferences.setThemeMode(mode)
        _operationFeedback.value = "تم تغيير مظهر التطبيق إلى: ${mode.title}"
    }

    fun saveCompanyProfile(profile: com.example.data.local.CompanyProfile) {
        companyProfilePreferences.saveProfile(profile)
        _operationFeedback.value = "تم حفظ بيانات الشركة والشعار وتطبيقها على التقارير"
    }

    fun updateCompanyLogo(uri: android.net.Uri): String? {
        return companyProfilePreferences.saveLogoFromUri(uri)
    }

    fun generateCompanyLogo(companyName: String, primaryColorArgb: Int, styleIndex: Int = 0): String? {
        return companyProfilePreferences.saveGeneratedLogo(companyName, primaryColorArgb, styleIndex)
    }

    fun removeCompanyLogo() {
        companyProfilePreferences.removeLogo()
    }

    fun isUsingDefaultCompanyLogo(): Boolean = companyProfilePreferences.isUsingDefaultBundledLogo()

    fun restoreDefaultCompanyLogo() {
        companyProfilePreferences.restoreDefaultLogo()
    }

    // ==================== BATCH COMMANDS PIPELINE ====================
    fun setBatchAtomicMode(enabled: Boolean) {
        _batchAtomicMode.value = enabled
    }

    fun cancelBatchAnalysis() {
        batchAnalysisJob?.cancel()
        batchAnalysisJob = null
        _batchAnalysisProgress.value = null
        _isBatchAnalyzing.value = false
        _operationFeedback.value = if (isEnglish()) "Batch analysis cancelled" else "تم إلغاء تحليل الحزمة"
    }

    fun cancelBatchExecution() {
        if (!_isBatchExecuting.value) return
        batchExecutionCancelRequested.set(true)
        _operationFeedback.value = if (isEnglish()) {
            "Stopping batch execution after current step..."
        } else {
            "جاري إيقاف تنفيذ الحزمة بأمان بعد الخطوة الحالية..."
        }
    }

    fun parseBatchCommands(rawText: String) {
        if (rawText.isBlank()) return
        if (_isBatchExecuting.value) return
        batchAnalysisJob?.cancel()
        batchAnalysisJob = viewModelScope.launch {
            _isBatchAnalyzing.value = true
            _batchDirectivesSummary.value = null
            _batchAnalysisProgress.value = "جاري تجهيز الأوامر وتقسيم الحزم..."
            _batchCoverageInfo.value = null
            try {
                val defaultCurr = defaultCurrency.value?.symbol?.ifBlank { "ر.ي" } ?: "ر.ي"
                val defaultBox = defaultCashBox.value?.name ?: "الصندوق الرئيسي"
                val defaultWh = defaultWarehouse.value?.name ?: "المخزن الرئيسي"
                val categories = expenseCategories.value.map { it.name }
                val partyList = parties.value
                val boxList = cashBoxes.value
                val productList = products.value
                val warehouseList = warehouses.value
                val stockList = warehouseStocks.value

                val preprocessed = commandPreprocessor.processPrompt(
                    userPrompt = rawText,
                    existingParties = partyList.map { it.name },
                    existingCashBoxes = boxList.map { it.name },
                    availableExpenseCategories = categories,
                    defaultCashBoxName = defaultBox,
                    defaultCurrencySymbol = defaultCurr,
                    existingProducts = productList.map { it.name },
                    existingWarehouses = warehouseList.map { it.name },
                    defaultWarehouseName = defaultWh,
                    initialSessionContext = assistant.sessionContext,
                    activeMemories = aiMemories.value,
                    onProgress = { _, _, stageLabel ->
                        _batchAnalysisProgress.value = stageLabel
                    }
                )

                _batchDirectivesSummary.value = preprocessed.userIntentSummary
                _batchCoverageInfo.value = buildString {
                    append("تغطية الأسطر: ${preprocessed.coveredSourceLines}/${preprocessed.totalSourceLines}")
                    if (preprocessed.chunksProcessed > 1) {
                        append(" • ${preprocessed.chunksProcessed} حزم ذكية")
                    }
                    if (preprocessed.recoveredLinesCount > 0) {
                        append(" • استكمال محلي: ${preprocessed.recoveredLinesCount}")
                    }
                }

                val (verifiedItems, verificationReport) = com.example.domain.BatchCommandsEngine.buildAndVerifyBatchItemsFromPreprocessed(
                    preprocessed = preprocessed,
                    defaultCurrencySymbol = defaultCurr,
                    defaultCashBoxName = defaultBox,
                    availableCategories = categories,
                    products = productList,
                    warehouses = warehouseList,
                    warehouseStocks = stockList,
                    cashBoxes = boxList,
                    parties = partyList
                )
                _batchItems.value = verifiedItems
                _batchVerificationReport.value = verificationReport
                _batchSummary.value = null
                emitVerificationConflictAlertsIfAny(
                    source = ConflictAlertSource.BATCH_ANALYZER,
                    report = verificationReport,
                    items = verifiedItems,
                    originalInput = rawText
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                e.printStackTrace()
                val defaultCurr = defaultCurrency.value?.symbol?.ifBlank { "ر.ي" } ?: "ر.ي"
                val defaultBox = defaultCashBox.value?.name ?: "الصندوق الرئيسي"
                val categories = expenseCategories.value.map { it.name }
                val fallbackLines = com.example.domain.BatchCommandsEngine.splitBatchText(rawText)
                val parsed = com.example.domain.BatchCommandsEngine.parseBatchItems(
                    commands = fallbackLines,
                    defaultCurrencySymbol = defaultCurr,
                    defaultCashBoxName = defaultBox,
                    availableCategories = categories,
                    parties = parties.value,
                    cashBoxes = cashBoxes.value,
                    availableProducts = products.value.map { it.name },
                    availableWarehouses = warehouses.value.map { it.name }
                )
                val (reanalyzed, report) = computeReanalyzedBatch(parsed)
                _batchItems.value = reanalyzed
                _batchVerificationReport.value = report
                _batchCoverageInfo.value = "تغطية محلية طارئة: ${parsed.size} سطر"
                emitVerificationConflictAlertsIfAny(
                    source = ConflictAlertSource.BATCH_ANALYZER,
                    report = report,
                    items = reanalyzed,
                    originalInput = rawText
                )
            } finally {
                _batchAnalysisProgress.value = null
                _isBatchAnalyzing.value = false
            }
        }
    }

    private fun computeReanalyzedBatchSync(
        updatedList: List<com.example.domain.BatchCommandItem>
    ): Pair<List<com.example.domain.BatchCommandItem>, com.example.domain.BatchVerificationReport> {
        val defaultCurr = defaultCurrency.value?.symbol?.ifBlank { "ر.ي" } ?: "ر.ي"
        val currentProducts = products.value
        val currentWarehouses = warehouses.value
        val currentStocks = warehouseStocks.value
        val currentBoxes = cashBoxes.value
        val currentParties = parties.value

        val analyzed = com.example.domain.BatchConflictAnalyzer.analyze(
            items = updatedList,
            products = currentProducts,
            warehouses = currentWarehouses,
            warehouseStocks = currentStocks,
            cashBoxes = currentBoxes,
            parties = currentParties,
            defaultCurrencySymbol = defaultCurr
        )
        return com.example.domain.BatchInternalVerifier.verifyCompiledBatch(
            items = analyzed,
            products = currentProducts,
            warehouses = currentWarehouses,
            warehouseStocks = currentStocks,
            cashBoxes = currentBoxes,
            parties = currentParties
        )
    }

    private suspend fun computeReanalyzedBatch(
        updatedList: List<com.example.domain.BatchCommandItem>
    ): Pair<List<com.example.domain.BatchCommandItem>, com.example.domain.BatchVerificationReport> =
        withContext(Dispatchers.Default) {
            computeReanalyzedBatchSync(updatedList)
        }

    private fun applyReanalyzedBatchAsync(updatedList: List<com.example.domain.BatchCommandItem>) {
        // Optimistic immediate update so checkboxes/edits respond instantaneously
        _batchItems.value = updatedList
        viewModelScope.launch {
            val (verified, report) = computeReanalyzedBatch(updatedList)
            _batchVerificationReport.value = report
            _batchItems.value = verified
        }
    }

    fun toggleBatchCommandItem(id: String) {
        if (_isBatchExecuting.value) return
        val toggled = _batchItems.value.map {
            if (it.id == id && it.status != com.example.domain.BatchCommandStatus.SUCCESS) {
                it.copy(isSelected = !it.isSelected)
            } else it
        }
        applyReanalyzedBatchAsync(toggled)
    }

    fun selectAllBatchItems(selected: Boolean) {
        if (_isBatchExecuting.value) return
        val updated = _batchItems.value.map {
            if (it.status == com.example.domain.BatchCommandStatus.SUCCESS) it
            else it.copy(isSelected = selected)
        }
        applyReanalyzedBatchAsync(updated)
    }

    fun removeBatchCommandItem(id: String) {
        if (_isBatchExecuting.value) return
        val filtered = _batchItems.value.filter { it.id != id }
        applyReanalyzedBatchAsync(filtered)
    }

    fun bypassBatchItem(id: String) {
        if (_isBatchExecuting.value) return
        val target = _batchItems.value.firstOrNull { it.id == id } ?: return
        if (target.hasNonBypassableCriticalWarning) {
            _operationFeedback.value = if (isEnglish()) {
                "Mandatory data/schema error cannot be bypassed — please edit the line."
            } else {
                "🚫 هذا الخطأ هيكلي/إلزامي ولا يمكن تجاوزه — يرجى تعديل السطر."
            }
            return
        }
        val updated = _batchItems.value.map { item ->
            if (item.id == id) {
                item.copy(
                    isBypassed = !item.isBypassed,
                    isSelected = true,
                    isLeftUnexecutedForReview = false,
                    status = if (item.status == com.example.domain.BatchCommandStatus.FAILED) {
                        com.example.domain.BatchCommandStatus.PENDING
                    } else item.status,
                    executionMessage = null
                )
            } else item
        }
        applyReanalyzedBatchAsync(updated)
    }

    fun bypassAllAndExecuteBatch(
        onComplete: (com.example.domain.BatchExecutionSummary) -> Unit = {}
    ) {
        if (_isBatchExecuting.value) return
        viewModelScope.launch {
            val currentItems = _batchItems.value
            val hasSucceeded = currentItems.any { it.status == com.example.domain.BatchCommandStatus.SUCCESS }
            var skippedHardCount = 0
            val updated = currentItems.map { item ->
                if (item.isSelected && item.hasCriticalWarning) {
                    if (item.hasNonBypassableCriticalWarning) {
                        skippedHardCount++
                        item
                    } else {
                        item.copy(
                            isBypassed = true,
                            isLeftUnexecutedForReview = false,
                            status = if (item.status == com.example.domain.BatchCommandStatus.FAILED) {
                                com.example.domain.BatchCommandStatus.PENDING
                            } else item.status,
                            executionMessage = null
                        )
                    }
                } else item
            }
            val (reanalyzed, report) = computeReanalyzedBatch(updated)
            _batchVerificationReport.value = report
            _batchItems.value = reanalyzed
            _conflictAlertDialog.value = null
            if (skippedHardCount > 0) {
                _operationFeedback.value = if (isEnglish()) {
                    "$skippedHardCount item(s) have mandatory errors that must be edited first."
                } else {
                    "⚠️ يوجد $skippedHardCount أمر بأخطاء إلزامية لا تقبل التجاوز وتحتاج تعديلاً."
                }
            }
            executeBatchCommands(
                retryFailedOnly = hasSucceeded,
                skipConflictingForReview = false,
                onComplete = onComplete
            )
        }
    }

    fun executeValidAndReturnConflicts(
        onComplete: (com.example.domain.BatchExecutionSummary) -> Unit = {}
    ) {
        if (_isBatchExecuting.value) return
        val hasSucceeded = _batchItems.value.any { it.status == com.example.domain.BatchCommandStatus.SUCCESS }
        _conflictAlertDialog.value = null
        executeBatchCommands(
            retryFailedOnly = hasSucceeded,
            skipConflictingForReview = true,
            onComplete = onComplete
        )
    }

    fun updateBatchItemText(id: String, newText: String) {
        val trimmed = newText.trim()
        if (trimmed.isBlank() || _isBatchExecuting.value) return
        viewModelScope.launch {
            val defaultCurr = defaultCurrency.value?.symbol?.ifBlank { "ر.ي" } ?: "ر.ي"
            val defaultBox = defaultCashBox.value?.name ?: "الصندوق الرئيسي"
            val defaultWh = warehouses.value.firstOrNull { it.isDefault }?.name ?: "المخزن الرئيسي"
            val categories = expenseCategories.value.map { it.name }
            val currentMemories = aiMemories.value
            val prodNames = products.value.map { it.name }
            val whNames = warehouses.value.map { it.name }
            val partyNames = parties.value.map { it.name }
            val boxNames = cashBoxes.value.map { it.name }
            val sessionSnapshot = assistant.sessionContext

            val updated = withContext(Dispatchers.Default) {
                val expanded = com.example.ai.SessionContextResolver.expandContextualReferences(
                    trimmed,
                    sessionSnapshot
                )
                val baseReparsed = com.example.ai.LocalAccountingNLP.parse(
                    input = expanded,
                    defaultCurrencySymbol = defaultCurr,
                    defaultCashBoxName = defaultBox,
                    availableCategories = categories,
                    activeMemories = currentMemories,
                    availableProducts = prodNames,
                    availableWarehouses = whNames,
                    defaultWarehouseName = defaultWh,
                    availableParties = partyNames,
                    availableCashBoxes = boxNames
                )
                val reparsed = com.example.ai.SessionContextResolver.applyContextFallback(
                    intent = baseReparsed,
                    rawInput = expanded,
                    context = sessionSnapshot
                )
                _batchItems.value.map { item ->
                    if (item.id == id) {
                        item.copy(
                            rawText = trimmed,
                            parsedIntent = reparsed,
                            isEdited = true,
                            isBypassed = false,
                            isLeftUnexecutedForReview = false,
                            wasCompiledByAi = false,
                            status = if (item.status == com.example.domain.BatchCommandStatus.FAILED) {
                                com.example.domain.BatchCommandStatus.PENDING
                            } else item.status,
                            executionMessage = null
                        )
                    } else item
                }
            }
            val (verified, report) = computeReanalyzedBatch(updated)
            _batchVerificationReport.value = report
            _batchItems.value = verified
        }
    }

    fun executeBatchCommands(
        retryFailedOnly: Boolean = false,
        skipConflictingForReview: Boolean = false,
        onComplete: (com.example.domain.BatchExecutionSummary) -> Unit = {}
    ) {
        if (_isBatchExecuting.value) return
        val items = _batchItems.value
        val targetCount = items.count {
            it.isSelected &&
                it.status != com.example.domain.BatchCommandStatus.SUCCESS && (
                !retryFailedOnly ||
                    it.status == com.example.domain.BatchCommandStatus.FAILED ||
                    it.status == com.example.domain.BatchCommandStatus.PENDING ||
                    it.isLeftUnexecutedForReview
                )
        }
        if (targetCount == 0) return

        batchExecutionCancelRequested.set(false)
        batchExecutionJob = viewModelScope.launch {
            _isBatchExecuting.value = true
            _batchProgress.value = Pair(0, targetCount)
            try {
                val currSymbol = defaultCurrency.value?.symbol?.ifBlank { "ر.ي" } ?: "ر.ي"
                val enMode = isEnglish()
                val useAtomicMode = _batchAtomicMode.value && !skipConflictingForReview
                val summary = com.example.domain.BatchCommandsEngine.executeBatch(
                    items = items,
                    assistant = assistant,
                    repository = repository,
                    parties = parties.value,
                    cashBoxes = cashBoxes.value,
                    expenseCategories = expenseCategories.value,
                    currencies = currencies.value,
                    currencySymbol = currSymbol,
                    retryFailedOnly = retryFailedOnly,
                    enforceInternalVerification = true,
                    leaveConflictingUnexecutedForReview = skipConflictingForReview,
                    isEnglish = enMode,
                    atomicMode = useAtomicMode,
                    shouldCancel = { batchExecutionCancelRequested.get() },
                    onProgress = { current, total, updatedItem ->
                        _batchProgress.value = Pair(current, total)
                        _batchItems.value = _batchItems.value.map {
                            if (it.id == updatedItem.id) updatedItem else it
                        }
                    }
                )
                _batchItems.value = summary.executedItemResults
                _batchSummary.value = summary
                val reviewCount = summary.returnedForReviewItems.size
                _operationFeedback.value = when {
                    summary.rolledBackOnFailure -> if (enMode) {
                        "🛡️ Atomic rollback applied: zero partial writes committed."
                    } else {
                        "🛡️ تم التراجع الذري الكامل عن الحزمة لحماية توازن الحسابات"
                    }
                    summary.wasCancelled -> if (enMode) {
                        "⏹️ Batch stopped: ${summary.successfulCount} succeeded before stop."
                    } else {
                        "⏹️ تم إيقاف الحزمة: نُفذ ${summary.successfulCount} أمر قبل الإيقاف"
                    }
                    reviewCount == 0 -> "⚡ تم تنفيذ الحزمة بنجاح (${summary.successfulCount}/${summary.totalCommands})"
                    else -> "⚡ تم تنفيذ ${summary.successfulCount} أمر وإرجاع $reviewCount أمر بلا تنفيذ للمراجعة"
                }
                if (!summary.rolledBackOnFailure && summary.successfulCount > 0) {
                    com.example.data.backup.LocalDatabaseBackupManager.checkAndTriggerAutoBackup(getApplication(), repository)
                }
                refreshFinancialStatements()
                onComplete(summary)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _operationFeedback.value = "حدث خطأ أثناء تنفيذ الحزمة: ${e.localizedMessage}"
            } finally {
                batchExecutionCancelRequested.set(false)
                _isBatchExecuting.value = false
            }
        }
    }

    fun retryFailedBatchCommands(onComplete: (com.example.domain.BatchExecutionSummary) -> Unit = {}) {
        executeBatchCommands(retryFailedOnly = true, skipConflictingForReview = false, onComplete = onComplete)
    }

    fun clearBatchState() {
        batchAnalysisJob?.cancel()
        batchAnalysisJob = null
        batchExecutionCancelRequested.set(true)
        batchExecutionJob?.cancel()
        batchExecutionJob = null
        _batchItems.value = emptyList()
        _batchSummary.value = null
        _batchProgress.value = Pair(0, 0)
        _isBatchExecuting.value = false
        _isBatchAnalyzing.value = false
        _batchDirectivesSummary.value = null
        _batchAnalysisProgress.value = null
        _batchCoverageInfo.value = null
        _batchVerificationReport.value = null
        if (_conflictAlertDialog.value?.source == ConflictAlertSource.BATCH_ANALYZER) {
            _conflictAlertDialog.value = null
        }
    }

    fun loadBatchItemsIntoInspector(items: List<com.example.domain.BatchCommandItem>) {
        if (items.isEmpty()) return
        batchAnalysisJob?.cancel()
        _isBatchExecuting.value = false
        _isBatchAnalyzing.value = false
        _batchAnalysisProgress.value = null
        _batchSummary.value = null
        _batchProgress.value = Pair(0, 0)
        _batchDirectivesSummary.value = null
        _batchCoverageInfo.value = "منقول من المحادثة • ${items.size} أمر"
        applyReanalyzedBatchAsync(items)
    }

    private fun emitVerificationConflictAlertsIfAny(
        source: ConflictAlertSource,
        report: com.example.domain.BatchVerificationReport?,
        items: List<com.example.domain.BatchCommandItem>,
        originalInput: String? = null
    ) {
        if (report == null) return
        val hasCriticalInterConflicts = report.interCommandConflicts.any {
            it.severity == com.example.domain.ConflictSeverity.CRITICAL ||
                it.code in setOf("PARTY_ROLE_CONFLICT", "LOGICAL_ORDER_CONFLICT", "ENTITY_DELETED_BEFORE_USE")
        }
        val hasBlocking = report.hasBlockingConflicts
        if (!hasCriticalInterConflicts && !hasBlocking) return

        val toastText = when {
            hasCriticalInterConflicts ->
                "🛡️ تنبيه التحقق الداخلي: تم اكتشاف ${report.interCommandConflicts.size} تعارض منطقي بين العمليات — راجع أو تجاوز"
            else ->
                "⛔ تنبيه التحقق الداخلي: ${report.blockedCount} أمر متعارض يحتاج مراجعة أو تجاوز"
        }
        _conflictToastMessage.value = toastText
        _conflictAlertDialog.value = BatchConflictAlertEvent(
            source = source,
            report = report,
            items = items,
            originalInputText = originalInput,
            autoFixProposal = com.example.domain.BatchInternalVerifier.suggestAutoFixForBatch(items)
        )
    }

    fun clearConflictToast() {
        _conflictToastMessage.value = null
    }

    fun dismissConflictAlertDialog() {
        _conflictAlertDialog.value = null
    }

    fun showConflictAlertForCurrentBatch() {
        val report = _batchVerificationReport.value ?: return
        val items = _batchItems.value
        if (items.isEmpty()) return
        _conflictAlertDialog.value = BatchConflictAlertEvent(
            source = ConflictAlertSource.BATCH_ANALYZER,
            report = report,
            items = items,
            autoFixProposal = com.example.domain.BatchInternalVerifier.suggestAutoFixForBatch(items)
        )
    }

    fun applyConflictAutoFix(): Boolean {
        val alert = _conflictAlertDialog.value
        val sourceItems = alert?.items?.takeIf { it.isNotEmpty() } ?: _batchItems.value
        val proposal = alert?.autoFixProposal ?: com.example.domain.BatchInternalVerifier.suggestAutoFixForBatch(sourceItems)
            ?: return false

        val cleanedFixed = proposal.fixedItems.map { item ->
            if (item.status == com.example.domain.BatchCommandStatus.FAILED || item.isLeftUnexecutedForReview) {
                item.copy(
                    status = com.example.domain.BatchCommandStatus.PENDING,
                    isLeftUnexecutedForReview = false,
                    executionMessage = null
                )
            } else item
        }

        _isBatchExecuting.value = false
        _isBatchAnalyzing.value = false
        _batchSummary.value = null
        _batchProgress.value = Pair(0, 0)
        val (reanalyzed, updatedReport) = computeReanalyzedBatchSync(cleanedFixed)
        _batchItems.value = reanalyzed
        _batchVerificationReport.value = updatedReport
        _conflictAlertDialog.value = null

        if (alert?.source == ConflictAlertSource.CHAT_OR_VOICE) {
            _batchCoverageInfo.value = "تم تطبيق الإصلاح التلقائي • ${cleanedFixed.count { it.isSelected }} أمر محدد"
            _openBatchInspectorSignal.value = _openBatchInspectorSignal.value + 1
        }
        _conflictToastMessage.value = "✨ تم تطبيق التصحيح التلقائي: ${proposal.appliedFixesSummary.joinToString(" • ")}"
        return true
    }

    fun openConflictBatchInInspector() {
        val alert = _conflictAlertDialog.value ?: return
        if (alert.items.isNotEmpty()) {
            loadBatchItemsIntoInspector(alert.items)
        }
        _conflictAlertDialog.value = null
        if (alert.source == ConflictAlertSource.CHAT_OR_VOICE) {
            _openBatchInspectorSignal.value = _openBatchInspectorSignal.value + 1
        }
    }

    fun bypassAndExecuteFromConflictAlert() {
        val alert = _conflictAlertDialog.value ?: return
        if (alert.items.isNotEmpty() && alert.source == ConflictAlertSource.CHAT_OR_VOICE) {
            loadBatchItemsIntoInspector(alert.items)
            _openBatchInspectorSignal.value = _openBatchInspectorSignal.value + 1
        }
        _conflictAlertDialog.value = null
        bypassAllAndExecuteBatch()
    }

    fun executeValidFromConflictAlert() {
        val alert = _conflictAlertDialog.value ?: return
        if (alert.items.isNotEmpty() && alert.source == ConflictAlertSource.CHAT_OR_VOICE) {
            loadBatchItemsIntoInspector(alert.items)
            _openBatchInspectorSignal.value = _openBatchInspectorSignal.value + 1
        }
        _conflictAlertDialog.value = null
        executeValidAndReturnConflicts()
    }

    // ==================== WAREHOUSES, INVOICES & INVENTORY ACTIONS ====================
    fun addWarehouse(
        name: String,
        location: String = "",
        managerName: String = "",
        note: String = "",
        isDefault: Boolean = false
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val warehouse = Warehouse(
                name = name.trim(),
                location = location.trim(),
                managerName = managerName.trim(),
                isDefault = isDefault,
                note = note.trim()
            )
            repository.addWarehouse(warehouse)
            _operationFeedback.value = "🏪 تم إضافة المخزن [${warehouse.name}] بنجاح"
        }
    }

    fun updateWarehouse(
        warehouse: Warehouse,
        name: String,
        location: String,
        managerName: String,
        note: String,
        isDefault: Boolean
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val updated = warehouse.copy(
                name = name.trim(),
                location = location.trim(),
                managerName = managerName.trim(),
                note = note.trim(),
                isDefault = isDefault
            )
            repository.updateWarehouse(updated)
            _operationFeedback.value = "✏️ تم تحديث بيانات المخزن [${updated.name}]"
        }
    }

    fun setDefaultWarehouse(warehouseId: Long) {
        viewModelScope.launch {
            repository.setDefaultWarehouse(warehouseId)
            _operationFeedback.value = "⭐ تم تعيين المخزن الافتراضي بنجاح"
        }
    }

    fun deleteWarehouse(warehouse: Warehouse) {
        viewModelScope.launch {
            if (warehouse.isDefault) {
                _operationFeedback.value = "⚠️ لا يمكن حذف المخزن الافتراضي الرئيسي"
                return@launch
            }
            repository.deleteWarehouse(warehouse)
            _operationFeedback.value = "🗑️ تم حذف المخزن [${warehouse.name}]"
        }
    }

    fun transferWarehouseStock(
        productId: Long,
        fromWarehouseId: Long,
        toWarehouseId: Long,
        quantity: Double,
        note: String = ""
    ) {
        viewModelScope.launch {
            try {
                repository.transferStockBetweenWarehouses(
                    productId = productId,
                    fromWarehouseId = fromWarehouseId,
                    toWarehouseId = toWarehouseId,
                    quantity = quantity,
                    note = note
                )
                _operationFeedback.value = "🔄 تم تحويل الكمية بين المخزنين وتسجيل حركة التحويل"
            } catch (e: Exception) {
                _operationFeedback.value = "⚠️ تعذر التحويل المخزني: ${e.localizedMessage}"
            }
        }
    }

    fun createSaleInvoice(
        lines: List<InvoiceLineDraft>,
        warehouseId: Long?,
        partyId: Long?,
        cashBoxId: Long?,
        discount: Double = 0.0,
        paidAmount: Double? = null,
        isCash: Boolean = true,
        note: String = "",
        referenceNumber: String = ""
    ) {
        viewModelScope.launch {
            try {
                val created = repository.recordSaleInvoice(
                    lines = lines,
                    warehouseId = warehouseId,
                    partyId = partyId,
                    cashBoxId = cashBoxId,
                    discount = discount,
                    paidAmount = paidAmount,
                    isCash = isCash,
                    note = note,
                    referenceNumber = com.example.data.model.ReferenceNumberUtils.normalizeReference(referenceNumber)
                )
                refreshFinancialStatements()
                com.example.data.backup.LocalDatabaseBackupManager.checkAndTriggerAutoBackup(getApplication(), repository)
                _operationFeedback.value = if (isEnglish()) {
                    "🧾 Sales invoice #${created.invoice.invoiceNumber} created; stock & ledger updated"
                } else {
                    "🧾 تم إصدار فاتورة المبيعات رقم ${created.invoice.invoiceNumber} وتحديث المخزون والقيود"
                }
            } catch (e: Exception) {
                _operationFeedback.value = if (isEnglish()) {
                    "⚠️ Failed to create sales invoice: ${e.localizedMessage}"
                } else {
                    "⚠️ تعذر إصدار فاتورة المبيعات: ${e.localizedMessage}"
                }
            }
        }
    }

    fun createPurchaseInvoice(
        lines: List<InvoiceLineDraft>,
        warehouseId: Long?,
        partyId: Long?,
        cashBoxId: Long?,
        discount: Double = 0.0,
        paidAmount: Double? = null,
        isCash: Boolean = true,
        note: String = "",
        referenceNumber: String = ""
    ) {
        viewModelScope.launch {
            try {
                val created = repository.recordPurchaseInvoice(
                    lines = lines,
                    warehouseId = warehouseId,
                    partyId = partyId,
                    cashBoxId = cashBoxId,
                    discount = discount,
                    paidAmount = paidAmount,
                    isCash = isCash,
                    note = note,
                    referenceNumber = com.example.data.model.ReferenceNumberUtils.normalizeReference(referenceNumber)
                )
                refreshFinancialStatements()
                com.example.data.backup.LocalDatabaseBackupManager.checkAndTriggerAutoBackup(getApplication(), repository)
                _operationFeedback.value = if (isEnglish()) {
                    "📦 Purchase invoice #${created.invoice.invoiceNumber} posted; stock received"
                } else {
                    "📦 تم اعتماد فاتورة المشتريات رقم ${created.invoice.invoiceNumber} وتوريد البضاعة للمخزن"
                }
            } catch (e: Exception) {
                _operationFeedback.value = if (isEnglish()) {
                    "⚠️ Failed to post purchase invoice: ${e.localizedMessage}"
                } else {
                    "⚠️ تعذر اعتماد فاتورة المشتريات: ${e.localizedMessage}"
                }
            }
        }
    }

    fun updateInvoice(
        invoiceId: Long,
        lines: List<InvoiceLineDraft>,
        warehouseId: Long?,
        partyId: Long?,
        cashBoxId: Long?,
        discount: Double = 0.0,
        paidAmount: Double? = null,
        isCash: Boolean = true,
        note: String = "",
        referenceNumber: String = "",
        timestamp: Long? = null,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = repository.updateInvoice(
                invoiceId = invoiceId,
                lines = lines,
                warehouseId = warehouseId,
                partyId = partyId,
                cashBoxId = cashBoxId,
                discount = discount,
                paidAmount = paidAmount,
                isCash = isCash,
                note = note,
                referenceNumber = com.example.data.model.ReferenceNumberUtils.normalizeReference(referenceNumber),
                timestamp = timestamp
            )
            if (result.isSuccess) {
                val updated = result.getOrThrow().invoice
                refreshFinancialStatements()
                com.example.data.backup.LocalDatabaseBackupManager.checkAndTriggerAutoBackup(getApplication(), repository)
                _operationFeedback.value = if (isEnglish()) {
                    "✏️ Invoice #${updated.invoiceNumber} updated; stock, balances & ledger recalculated"
                } else {
                    "✏️ تم تعديل الفاتورة رقم ${updated.invoiceNumber} وإعادة احتساب المخزون والأرصدة والقيود"
                }
                onComplete(true)
            } else {
                val msg = result.exceptionOrNull()?.localizedMessage ?: ""
                _operationFeedback.value = if (isEnglish()) {
                    "⚠️ Failed to update invoice: $msg"
                } else {
                    "⚠️ تعذر تعديل الفاتورة: $msg"
                }
                onComplete(false)
            }
        }
    }

    fun deleteInvoice(invoiceId: Long) {
        viewModelScope.launch {
            try {
                repository.deleteInvoice(invoiceId)
                refreshFinancialStatements()
                com.example.data.backup.LocalDatabaseBackupManager.checkAndTriggerAutoBackup(getApplication(), repository)
                _operationFeedback.value = "🗑️ تم حذف الفاتورة وإرجاع المخزون والأرصدة والقيود لسابقها"
            } catch (e: Exception) {
                _operationFeedback.value = "⚠️ تعذر حذف الفاتورة: ${e.localizedMessage}"
            }
        }
    }

    fun addProduct(
        name: String,
        sku: String,
        unit: String,
        costPrice: Double,
        sellingPrice: Double,
        quantity: Double,
        minAlertQuantity: Double,
        category: String,
        note: String,
        warehouseId: Long? = null
    ) {
        viewModelScope.launch {
            val product = com.example.data.model.Product(
                name = name.trim(),
                sku = sku.trim(),
                unit = unit.trim().ifBlank { "حبة" },
                costPrice = costPrice,
                sellingPrice = sellingPrice,
                quantity = quantity,
                minAlertQuantity = minAlertQuantity,
                category = category.trim().ifBlank { "عام" },
                note = note.trim()
            )
            repository.addProduct(product, warehouseId = warehouseId)
            _operationFeedback.value = "📦 تم إضافة المنتج [${product.name}] بنجاح إلى المخزون"
        }
    }

    fun updateProduct(
        product: com.example.data.model.Product,
        name: String,
        sku: String,
        unit: String,
        costPrice: Double,
        sellingPrice: Double,
        minAlertQuantity: Double,
        category: String,
        note: String
    ) {
        viewModelScope.launch {
            val updated = product.copy(
                name = name.trim(),
                sku = sku.trim(),
                unit = unit.trim().ifBlank { "حبة" },
                costPrice = costPrice,
                sellingPrice = sellingPrice,
                minAlertQuantity = minAlertQuantity,
                category = category.trim().ifBlank { "عام" },
                note = note.trim()
            )
            repository.updateProduct(updated)
            _operationFeedback.value = "✏️ تم تحديث بيانات المنتج [${updated.name}]"
        }
    }

    fun deleteProduct(product: com.example.data.model.Product) {
        viewModelScope.launch {
            repository.deleteProduct(product)
            _operationFeedback.value = "🗑️ تم حذف المنتج [${product.name}] وسجل حركاته"
        }
    }

    fun recordProductSale(
        productId: Long,
        quantity: Double,
        unitPrice: Double,
        partyId: Long?,
        cashBoxId: Long?,
        isCash: Boolean,
        note: String,
        warehouseId: Long? = null,
        referenceNumber: String = ""
    ) {
        viewModelScope.launch {
            try {
                val (product, _) = repository.recordProductSale(
                    productId = productId,
                    quantity = quantity,
                    unitPrice = unitPrice,
                    partyId = partyId,
                    cashBoxId = cashBoxId,
                    isCash = isCash,
                    note = note,
                    warehouseId = warehouseId,
                    referenceNumber = com.example.data.model.ReferenceNumberUtils.normalizeReference(referenceNumber)
                )
                refreshFinancialStatements()
                com.example.data.backup.LocalDatabaseBackupManager.checkAndTriggerAutoBackup(getApplication(), repository)
                _operationFeedback.value = if (isEnglish()) {
                    "🛒 Sold $quantity ${product.unit} of [${product.name}]; stock & cash updated"
                } else {
                    "🛒 تم إصدار فاتورة بيع ${quantity} ${product.unit} من [${product.name}] وتحديث المخزن والخزينة"
                }
            } catch (e: Exception) {
                _operationFeedback.value = if (isEnglish()) {
                    "⚠️ Failed to record sale: ${e.localizedMessage}"
                } else {
                    "⚠️ فشل تسجيل المبيعات: ${e.localizedMessage}"
                }
            }
        }
    }

    fun recordProductPurchase(
        productId: Long,
        quantity: Double,
        purchaseCost: Double,
        partyId: Long?,
        cashBoxId: Long?,
        isCash: Boolean,
        note: String,
        warehouseId: Long? = null,
        referenceNumber: String = ""
    ) {
        viewModelScope.launch {
            try {
                val (product, _) = repository.recordProductPurchase(
                    productId = productId,
                    quantity = quantity,
                    purchaseCost = purchaseCost,
                    partyId = partyId,
                    cashBoxId = cashBoxId,
                    isCash = isCash,
                    note = note,
                    warehouseId = warehouseId,
                    referenceNumber = com.example.data.model.ReferenceNumberUtils.normalizeReference(referenceNumber)
                )
                refreshFinancialStatements()
                com.example.data.backup.LocalDatabaseBackupManager.checkAndTriggerAutoBackup(getApplication(), repository)
                _operationFeedback.value = if (isEnglish()) {
                    "📦 Purchased $quantity ${product.unit} of [${product.name}]; average cost updated"
                } else {
                    "📦 تم توريد وشراء ${quantity} ${product.unit} من [${product.name}] وإعادة احتساب متوسط التكلفة"
                }
            } catch (e: Exception) {
                _operationFeedback.value = if (isEnglish()) {
                    "⚠️ Failed to record purchase: ${e.localizedMessage}"
                } else {
                    "⚠️ فشل تسجيل المشتريات: ${e.localizedMessage}"
                }
            }
        }
    }

    fun adjustProductStock(
        productId: Long,
        newPhysicalQuantity: Double,
        note: String,
        warehouseId: Long? = null
    ) {
        viewModelScope.launch {
            try {
                val updated = repository.adjustProductStock(productId, newPhysicalQuantity, note, warehouseId)
                if (updated != null) {
                    _operationFeedback.value = "⚖️ تم اعتماد الجرد الفعلي للمنتج [${updated.name}] (إجمالي المخزون: ${updated.quantity} ${updated.unit})"
                }
            } catch (e: Exception) {
                _operationFeedback.value = "⚠️ فشل تسوية المخزون: ${e.localizedMessage}"
            }
        }
    }
}

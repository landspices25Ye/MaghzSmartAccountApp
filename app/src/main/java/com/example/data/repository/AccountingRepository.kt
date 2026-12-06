package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.model.AppCurrency
import com.example.data.model.CashBox
import com.example.data.model.ExpenseCategory
import com.example.data.model.InventoryMovement
import com.example.data.model.InventoryMovementType
import com.example.data.model.Invoice
import com.example.data.model.InvoiceLineDraft
import com.example.data.model.InvoiceLineItem
import com.example.data.model.InvoiceType
import com.example.data.model.InvoiceWithLines
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.PaymentStatus
import com.example.data.model.Product
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseStock
import kotlinx.coroutines.flow.Flow
import kotlin.math.abs
import kotlin.math.max

class AccountingRepository(val database: AppDatabase) {
    private val cashBoxDao = database.cashBoxDao()
    private val partyDao = database.partyDao()
    private val transactionDao = database.transactionDao()
    private val reportTemplateDao = database.reportTemplateDao()
    private val currencyDao = database.currencyDao()
    private val expenseCategoryDao = database.expenseCategoryDao()
    private val aiMemoryDao = database.aiMemoryDao()
    private val aiChatSessionDao = database.aiChatSessionDao()
    private val aiChatMessageDao = database.aiChatMessageDao()
    private val journalEntryDao = database.journalEntryDao()
    private val productDao = database.productDao()
    private val inventoryMovementDao = database.inventoryMovementDao()
    private val warehouseDao = database.warehouseDao()
    private val warehouseStockDao = database.warehouseStockDao()
    private val invoiceDao = database.invoiceDao()

    // Flows
    val allCashBoxes: Flow<List<CashBox>> = cashBoxDao.getAllCashBoxesFlow()
    val allParties: Flow<List<Party>> = partyDao.getAllPartiesFlow()
    val allTransactions: Flow<List<TransactionRecord>> = transactionDao.getAllTransactionsFlow()
    val recentTransactions: Flow<List<TransactionRecord>> = transactionDao.getRecentTransactionsFlow(20)
    val allReportTemplates: Flow<List<com.example.data.model.ReportTemplate>> = reportTemplateDao.getAllTemplatesFlow()
    val allCurrencies: Flow<List<AppCurrency>> = currencyDao.getAllCurrenciesFlow()
    val allExpenseCategories: Flow<List<ExpenseCategory>> = expenseCategoryDao.getAllCategoriesFlow()
    val allAiMemories: Flow<List<com.example.data.model.AiMemoryFact>> = aiMemoryDao.getAllMemoriesFlow()
    val allChatSessions: Flow<List<com.example.data.model.AiChatSessionEntity>> = aiChatSessionDao.getAllSessionsFlow()
    val allAiChatMessages: Flow<List<com.example.data.model.AiChatMessageEntity>> = aiChatMessageDao.getAllMessagesFlow()
    val activeAiMemoriesCount: Flow<Int> = aiMemoryDao.getActiveCountFlow()
    val allJournalEntries: Flow<List<com.example.data.model.JournalEntry>> = journalEntryDao.getAllJournalEntriesFlow()
    val allProducts: Flow<List<Product>> = productDao.getAllProductsFlow()
    val allInventoryMovements: Flow<List<InventoryMovement>> = inventoryMovementDao.getAllMovementsFlow()
    val allWarehouses: Flow<List<Warehouse>> = warehouseDao.getAllWarehousesFlow()
    val allWarehouseStocks: Flow<List<WarehouseStock>> = warehouseStockDao.getAllStocksFlow()
    val allInvoicesWithLines: Flow<List<InvoiceWithLines>> = invoiceDao.getAllInvoicesWithLinesFlow()

    // AI Memories
    suspend fun getAllAiMemoriesList(): List<com.example.data.model.AiMemoryFact> = aiMemoryDao.getAllMemories()
    suspend fun getActiveAiMemoriesList(): List<com.example.data.model.AiMemoryFact> = aiMemoryDao.getActiveMemories()
    suspend fun addAiMemory(memory: com.example.data.model.AiMemoryFact): Long = aiMemoryDao.insert(memory)
    suspend fun updateAiMemory(memory: com.example.data.model.AiMemoryFact) = aiMemoryDao.update(memory)
    suspend fun deleteAiMemory(memory: com.example.data.model.AiMemoryFact) = aiMemoryDao.delete(memory)
    suspend fun deleteAiMemoryById(id: Long) = aiMemoryDao.deleteById(id)
    suspend fun toggleAiMemoryActive(id: Long, isActive: Boolean) = aiMemoryDao.setActiveStatus(id, isActive)
    suspend fun clearAllAiMemories() = aiMemoryDao.clearAll()

    // AI Chat Sessions & Messages
    fun getMessagesForSessionFlow(sessionId: String): Flow<List<com.example.data.model.AiChatMessageEntity>> =
        aiChatMessageDao.getMessagesForSessionFlow(sessionId)

    suspend fun getAllChatSessionsList(): List<com.example.data.model.AiChatSessionEntity> =
        aiChatSessionDao.getAllSessions()

    suspend fun getChatSessionById(sessionId: String): com.example.data.model.AiChatSessionEntity? =
        aiChatSessionDao.getSessionById(sessionId)

    suspend fun createChatSession(
        title: String = "محادثة جديدة",
        welcomeMessage: String? = DEFAULT_CHAT_WELCOME_MESSAGE
    ): com.example.data.model.AiChatSessionEntity {
        val now = System.currentTimeMillis()
        val sessionId = java.util.UUID.randomUUID().toString()
        val preview = welcomeMessage?.lineSequence()?.firstOrNull { it.isNotBlank() }?.take(80) ?: ""
        val session = com.example.data.model.AiChatSessionEntity(
            id = sessionId,
            title = title,
            lastMessagePreview = preview,
            messageCount = if (welcomeMessage != null) 1 else 0,
            createdAt = now,
            updatedAt = now
        )
        database.withTransaction {
            aiChatSessionDao.insert(session)
            if (welcomeMessage != null) {
                aiChatMessageDao.insert(
                    com.example.data.model.AiChatMessageEntity(
                        sessionId = sessionId,
                        text = welcomeMessage,
                        isUser = false,
                        timestamp = now
                    )
                )
            }
        }
        return session
    }

    suspend fun ensureActiveChatSession(preferredSessionId: String? = null): com.example.data.model.AiChatSessionEntity {
        if (!preferredSessionId.isNullOrBlank()) {
            aiChatSessionDao.getSessionById(preferredSessionId)?.let { return it }
        }
        aiChatSessionDao.getAllSessions().firstOrNull()?.let { return it }

        val existingMessages = aiChatMessageDao.getAllMessages()
        if (existingMessages.isNotEmpty()) {
            val firstSid = existingMessages.first().sessionId.ifBlank { "legacy_default" }
            val firstUser = existingMessages.firstOrNull { it.isUser }?.text
                ?.removePrefix("🎙️ ")?.trim()?.replace(Regex("\\s+"), " ")
            val derivedTitle = if (!firstUser.isNullOrBlank()) {
                if (firstUser.length > 36) firstUser.take(36) + "..." else firstUser
            } else {
                "المحادثة السابقة"
            }
            val latest = existingMessages.maxByOrNull { it.timestamp }
            val recovered = com.example.data.model.AiChatSessionEntity(
                id = firstSid,
                title = derivedTitle,
                lastMessagePreview = latest?.text?.lineSequence()?.firstOrNull { it.isNotBlank() }?.take(80) ?: "",
                messageCount = existingMessages.size,
                createdAt = existingMessages.minOf { it.timestamp },
                updatedAt = latest?.timestamp ?: System.currentTimeMillis()
            )
            aiChatSessionDao.insert(recovered)
            return recovered
        }

        return createChatSession()
    }

    suspend fun renameChatSession(sessionId: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        val existing = aiChatSessionDao.getSessionById(sessionId) ?: return
        aiChatSessionDao.update(existing.copy(title = clean))
    }

    suspend fun togglePinChatSession(sessionId: String) {
        val existing = aiChatSessionDao.getSessionById(sessionId) ?: return
        aiChatSessionDao.update(existing.copy(isPinned = !existing.isPinned))
    }

    suspend fun deleteChatSession(sessionId: String) {
        database.withTransaction {
            aiChatMessageDao.deleteMessagesForSession(sessionId)
            aiChatSessionDao.deleteById(sessionId)
        }
    }

    suspend fun clearChatSessionMessages(
        sessionId: String,
        welcomeMessage: String = "تم بدء جلسة محادثة جديدة! يمكنك سؤالي أو إعطائي أي عملية أو قاعدة محاسبية وسأتذكرها فوراً."
    ) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            aiChatMessageDao.deleteMessagesForSession(sessionId)
            aiChatMessageDao.insert(
                com.example.data.model.AiChatMessageEntity(
                    sessionId = sessionId,
                    text = welcomeMessage,
                    isUser = false,
                    timestamp = now
                )
            )
            val session = aiChatSessionDao.getSessionById(sessionId)
            if (session != null) {
                aiChatSessionDao.update(
                    session.copy(
                        title = "محادثة جديدة",
                        lastMessagePreview = welcomeMessage.take(80),
                        messageCount = 1,
                        updatedAt = now
                    )
                )
            }
        }
    }

    suspend fun getAllAiChatMessagesList(): List<com.example.data.model.AiChatMessageEntity> = aiChatMessageDao.getAllMessages()
    suspend fun getRecentAiChatMessages(limit: Int = 20): List<com.example.data.model.AiChatMessageEntity> = aiChatMessageDao.getRecentMessages(limit)
    suspend fun getRecentAiChatMessagesForSession(sessionId: String, limit: Int = 20): List<com.example.data.model.AiChatMessageEntity> =
        aiChatMessageDao.getRecentMessagesForSession(sessionId, limit)

    suspend fun saveAiChatMessage(message: com.example.data.model.AiChatMessageEntity) {
        database.withTransaction {
            val existingSession = aiChatSessionDao.getSessionById(message.sessionId)
            val baseSession = existingSession ?: com.example.data.model.AiChatSessionEntity(
                id = message.sessionId,
                title = "محادثة جديدة",
                createdAt = message.timestamp,
                updatedAt = message.timestamp
            ).also { aiChatSessionDao.insert(it) }

            aiChatMessageDao.insert(message)

            val count = aiChatMessageDao.getMessageCountForSession(message.sessionId)
            val preview = message.text.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(80) ?: baseSession.lastMessagePreview
            val cleanUserTitle = if (message.isUser && (baseSession.title == "محادثة جديدة" || baseSession.title == "المحادثة السابقة")) {
                val clean = message.text.removePrefix("🎙️ ").trim().replace(Regex("\\s+"), " ")
                if (clean.isNotBlank()) {
                    if (clean.length > 36) clean.take(36) + "..." else clean
                } else baseSession.title
            } else {
                baseSession.title
            }

            aiChatSessionDao.update(
                baseSession.copy(
                    title = cleanUserTitle,
                    lastMessagePreview = preview,
                    messageCount = count,
                    updatedAt = maxOf(baseSession.updatedAt, message.timestamp)
                )
            )
        }
    }

    suspend fun clearAllAiChatMessages() = aiChatMessageDao.clearAll()
    suspend fun deleteAiChatMessage(id: String) = aiChatMessageDao.deleteById(id)

    companion object {
        const val DEFAULT_CHAT_WELCOME_MESSAGE =
            "مرحباً بك! أنا محاسبك المالي ومستشارك الذكي 🤖\nأفهم حديثك المالي بالنص أو الصوت وأسجل المبيعات والمشتريات والمخازن تلقائياً:\n• 'بعت 5 قهوة عربية للعميل خالد نقداً'\n• 'اشتريت 10 هيل بسعر 80 للمخزن الرئيسي'\n• 'حول 4 قهوة من المخزن الرئيسي إلى مخزن جدة'\n• 'استلمت 500 من العميل محمد'\nوسأتولى الفوترة وتحديث المخزون والقيود المزدوجة!"

        const val DEFAULT_CHAT_WELCOME_MESSAGE_EN =
            "Welcome! I'm your Smart AI Accountant 🤖\nI understand your financial commands via text or voice and automatically record sales, purchases, vouchers, and inventory:\n• 'Sold 5 Arabic Coffee to Khalid cash ref INV-102'\n• 'Bought 10 Cardamom at 80 for Main Warehouse'\n• 'Received 500 from customer Mohammed ref RV-45'\n• 'Show receipt and payment vouchers report'\nI handle invoicing, stock updates, and double-entry ledgers automatically!"
    }

    // Currencies
    suspend fun getAllCurrenciesList(): List<AppCurrency> = currencyDao.getAllCurrencies()

    suspend fun ensureDefaultCurrencies(): AppCurrency {
        val existing = currencyDao.getDefaultCurrency() ?: currencyDao.getAllCurrencies().firstOrNull()
        if (existing != null) return existing

        val defaultCurrencies = listOf(
            AppCurrency(code = "YER", name = "ريال يمني", symbol = "ر.ي", isDefault = true),
            AppCurrency(code = "SAR", name = "ريال سعودي", symbol = "ر.س", isDefault = false),
            AppCurrency(code = "USD", name = "دولار أمريكي", symbol = "$", isDefault = false),
            AppCurrency(code = "EGP", name = "جنيه مصري", symbol = "ج.م", isDefault = false),
            AppCurrency(code = "AED", name = "درهم إماراتي", symbol = "د.إ", isDefault = false),
            AppCurrency(code = "KWD", name = "دينار كويتي", symbol = "د.ك", isDefault = false),
            AppCurrency(code = "QAR", name = "ريال قطري", symbol = "ر.ق", isDefault = false),
            AppCurrency(code = "OMR", name = "ريال عماني", symbol = "ر.ع", isDefault = false),
            AppCurrency(code = "EUR", name = "يورو", symbol = "€", isDefault = false)
        )
        defaultCurrencies.forEach { currencyDao.insert(it) }
        return defaultCurrencies.first { it.isDefault }
    }

    suspend fun addCurrency(currency: AppCurrency): Long = database.withTransaction {
        if (currency.isDefault) {
            currencyDao.clearDefaultFlags()
        }
        currencyDao.insert(currency)
    }

    suspend fun updateCurrency(currency: AppCurrency) = database.withTransaction {
        if (currency.isDefault) {
            currencyDao.clearDefaultFlags()
        }
        currencyDao.update(currency)
    }

    suspend fun setDefaultCurrency(currencyId: Long) {
        database.withTransaction {
            currencyDao.clearDefaultFlags()
            currencyDao.setDefault(currencyId)
        }
    }

    suspend fun deleteCurrency(currency: AppCurrency) = database.withTransaction {
        currencyDao.delete(currency)
        val remaining = currencyDao.getAllCurrencies()
        if (remaining.isNotEmpty() && remaining.none { it.isDefault }) {
            currencyDao.setDefault(remaining.first().id)
        }
    }

    // Expense Categories
    suspend fun getAllExpenseCategoriesList(): List<ExpenseCategory> = expenseCategoryDao.getAllCategories()

    suspend fun ensureDefaultExpenseCategories(): List<ExpenseCategory> {
        val existing = expenseCategoryDao.getAllCategories()
        if (existing.isNotEmpty()) return existing

        val defaultCategories = listOf(
            ExpenseCategory(name = "إيجار", iconTag = "home", note = "إيجار محلات وسكن ومستودعات"),
            ExpenseCategory(name = "فواتير ومرافق", iconTag = "bolt", note = "كهرباء ومياه وإنترنت وهاتف"),
            ExpenseCategory(name = "رواتب وأجور", iconTag = "badge", note = "رواتب العمال والموظفين والحوافز"),
            ExpenseCategory(name = "نقل ومواصلات وبنزين", iconTag = "car", note = "وقود ومواصلات وشحن بضائع وتاكسي"),
            ExpenseCategory(name = "صيانة وتشغيل", iconTag = "build", note = "صيانة أجهزة ومعدات ومرافق"),
            ExpenseCategory(name = "ضيافة وبوفيه ومأكولات", iconTag = "coffee", note = "شاي وقهوة وضيافة عملاء ووجبات"),
            ExpenseCategory(name = "بضاعة ومشتريات", iconTag = "shopping", note = "مشتريات بضاعة ومواد خام ومستلزمات"),
            ExpenseCategory(name = "تسويق وإعلانات", iconTag = "campaign", note = "دعاية وإعلان وحملات تسويقية"),
            ExpenseCategory(name = "نثرية ومصروفات عامة", iconTag = "receipt", note = "مصروفات عامة ومتنوعة", isDefault = true)
        )
        defaultCategories.forEach { expenseCategoryDao.insert(it) }
        return expenseCategoryDao.getAllCategories()
    }

    suspend fun addExpenseCategory(category: ExpenseCategory): Long = expenseCategoryDao.insert(category)
    suspend fun updateExpenseCategory(category: ExpenseCategory) = expenseCategoryDao.update(category)
    suspend fun deleteExpenseCategory(category: ExpenseCategory) = expenseCategoryDao.delete(category)

    // Report Templates
    suspend fun saveReportTemplate(template: com.example.data.model.ReportTemplate): Long =
        reportTemplateDao.insert(template)

    suspend fun deleteReportTemplate(template: com.example.data.model.ReportTemplate) =
        reportTemplateDao.delete(template)

    fun getPartiesByType(type: PartyType): Flow<List<Party>> = partyDao.getPartiesByTypeFlow(type)
    fun getTransactionsByParty(partyId: Long): Flow<List<TransactionRecord>> = transactionDao.getTransactionsByPartyFlow(partyId)
    fun getTransactionsByCashBox(cashBoxId: Long): Flow<List<TransactionRecord>> = transactionDao.getTransactionsByCashBoxFlow(cashBoxId)

    suspend fun getCashBoxById(id: Long): CashBox? = cashBoxDao.getCashBoxById(id)
    suspend fun getPartyById(id: Long): Party? = partyDao.getPartyById(id)

    suspend fun getAllCashBoxesList(): List<CashBox> = cashBoxDao.getAllCashBoxes()
    suspend fun getAllPartiesList(): List<Party> = partyDao.getAllParties()
    suspend fun getAllTransactionsList(): List<TransactionRecord> = transactionDao.getAllTransactionsList()

    suspend fun ensureDefaultCashBox(): CashBox {
        val existing = cashBoxDao.getDefaultCashBox() ?: cashBoxDao.getAllCashBoxes().firstOrNull()
        if (existing != null) return existing
        val newBox = CashBox(
            name = "الصندوق الرئيسي",
            balance = 0.0,
            isDefault = true,
            note = "الصندوق النقدي الأساسي"
        )
        val id = cashBoxDao.insert(newBox)
        return newBox.copy(id = id)
    }

    suspend fun addCashBox(cashBox: CashBox): Long = database.withTransaction {
        if (cashBox.isDefault) {
            cashBoxDao.clearDefaultFlags()
        }
        cashBoxDao.insert(cashBox)
    }

    suspend fun updateCashBox(cashBox: CashBox) = database.withTransaction {
        if (cashBox.isDefault) {
            cashBoxDao.clearDefaultFlags()
        }
        cashBoxDao.update(cashBox)
    }

    suspend fun setDefaultCashBox(boxId: Long) {
        database.withTransaction {
            cashBoxDao.clearDefaultFlags()
            cashBoxDao.setDefault(boxId)
        }
    }

    suspend fun setCashBoxBalance(boxId: Long, newBalance: Double) {
        cashBoxDao.setBalance(boxId, newBalance)
    }

    suspend fun deleteCashBox(cashBox: CashBox) = database.withTransaction {
        cashBoxDao.delete(cashBox)
        val remaining = cashBoxDao.getAllCashBoxes()
        if (remaining.isNotEmpty() && remaining.none { it.isDefault }) {
            cashBoxDao.setDefault(remaining.first().id)
        }
    }

    suspend fun addParty(party: Party): Long = partyDao.insert(party)
    suspend fun updateParty(party: Party) = partyDao.update(party)
    suspend fun setPartyBalance(partyId: Long, newBalance: Double) {
        partyDao.setBalance(partyId, newBalance)
    }
    suspend fun deleteParty(party: Party) = partyDao.delete(party)

    suspend fun findOrCreateParty(name: String, type: PartyType, phone: String = ""): Party {
        val cleanName = name.trim()
        val existing = partyDao.getPartyByName(cleanName)
            ?: com.example.ai.AccountingTaxonomy.findStrictEntityMatch(
                cleanName,
                partyDao.getAllParties(),
                relaxAlPrefix = true
            ) { it.name }
        if (existing != null) return existing
        val newParty = Party(
            name = cleanName,
            type = type,
            phone = phone,
            balance = 0.0
        )
        val id = partyDao.insert(newParty)
        return newParty.copy(id = id)
    }

    suspend fun findOrCreateCashBox(name: String): CashBox {
        val cleanName = name.trim()
        val existing = cashBoxDao.getCashBoxByName(cleanName)
            ?: com.example.ai.AccountingTaxonomy.findStrictEntityMatch(
                cleanName,
                cashBoxDao.getAllCashBoxes(),
                relaxAlPrefix = true
            ) { it.name }
        if (existing != null) return existing
        val newBox = CashBox(
            name = cleanName,
            balance = 0.0,
            isDefault = false
        )
        val id = cashBoxDao.insert(newBox)
        return newBox.copy(id = id)
    }

    // Direct Transaction Queries for Reports & AI Agent
    suspend fun getTransactionsBetween(startTime: Long, endTime: Long): List<TransactionRecord> = transactionDao.getTransactionsBetween(startTime, endTime)
    suspend fun getTransactionsForParty(partyId: Long): List<TransactionRecord> = transactionDao.getTransactionsForParty(partyId)
    suspend fun getTransactionsForCashBox(cashBoxId: Long): List<TransactionRecord> = transactionDao.getTransactionsForCashBox(cashBoxId)

    // Journal Entry Queries
    suspend fun getAllJournalEntries(): List<com.example.data.model.JournalEntry> = journalEntryDao.getAllJournalEntriesList()
    suspend fun getAllJournalLines(): List<com.example.data.model.JournalLineItem> = journalEntryDao.getAllLineItemsList()
    suspend fun getLinesForJournalEntry(entryId: Long): List<com.example.data.model.JournalLineItem> = journalEntryDao.getLinesForEntry(entryId)
    suspend fun getJournalEntriesWithLines(): List<com.example.data.model.JournalEntryWithLines> {
        val entries = journalEntryDao.getAllJournalEntriesList()
        val allLines = journalEntryDao.getAllLineItemsList().groupBy { it.journalEntryId }
        return entries.map { entry ->
            com.example.data.model.JournalEntryWithLines(
                entry = entry,
                lines = allLines[entry.id] ?: emptyList()
            )
        }
    }

    suspend fun getTrialBalance(): List<com.example.data.model.TrialBalanceRow> {
        val allLines = journalEntryDao.getAllLineItemsList()
        return com.example.domain.DoubleEntryEngine.computeTrialBalance(allLines)
    }

    suspend fun getFinancialSummary(): com.example.data.model.FinancialStatementSummary {
        val allLines = journalEntryDao.getAllLineItemsList()
        return com.example.domain.DoubleEntryEngine.computeFinancialSummary(allLines)
    }

    suspend fun runAudit(): com.example.domain.AuditReportResult {
        val cashBoxes = cashBoxDao.getAllCashBoxes()
        val parties = partyDao.getAllParties()
        val transactions = transactionDao.getAllTransactionsList()
        val journalEntries = journalEntryDao.getAllJournalEntriesList()
        val allLines = journalEntryDao.getAllLineItemsList()
        val products = productDao.getAllProducts()
        val warehouses = warehouseDao.getAllWarehouses()
        val stocks = warehouseStockDao.getAllStocks()
        return com.example.domain.AccountingAuditEngine.runComprehensiveAudit(
            cashBoxes = cashBoxes,
            parties = parties,
            transactions = transactions,
            journalEntries = journalEntries,
            allLineItems = allLines,
            products = products,
            warehouses = warehouses,
            warehouseStocks = stocks
        )
    }

    suspend fun reconcileCashBox(
        cashBoxId: Long,
        actualPhysicalBalance: Double,
        note: String = "تسوية جرد فعلي",
        timestamp: Long = System.currentTimeMillis()
    ): TransactionRecord? = database.withTransaction {
        val cashBox = cashBoxDao.getCashBoxById(cashBoxId) ?: return@withTransaction null
        val diff = actualPhysicalBalance - cashBox.balance
        if (abs(diff) < 0.001) return@withTransaction null

        val defaultCurrency = currencyDao.getDefaultCurrency()?.symbol?.ifBlank { "ر.ي" } ?: "ر.ي"
        val cleanNote = note.trim().ifBlank { "تسوية جرد فعلي" }
        val record = TransactionRecord(
            type = TransactionType.SETTLEMENT,
            amount = abs(diff),
            cashBoxId = cashBoxId,
            description = "$cleanNote: فارق ${if (diff > 0) "فائض" else "عجز"} بقيمة ${String.format(java.util.Locale.ENGLISH, "%.2f", abs(diff))}",
            currency = defaultCurrency,
            timestamp = timestamp
        )
        val id = recordTransactionInternal(record)
        cashBoxDao.setBalance(cashBoxId, actualPhysicalBalance)
        record.copy(id = id)
    }

    /**
     * Records a financial transaction and applies balance adjustments + generates balanced double-entry voucher atomically.
     */
    suspend fun recordTransaction(transaction: TransactionRecord): Long {
        return database.withTransaction {
            recordTransactionInternal(transaction)
        }
    }

    private suspend fun recordTransactionInternal(transaction: TransactionRecord): Long {
        val txId = transactionDao.insert(transaction)
        val savedTx = transaction.copy(id = txId)
        applyBalanceChanges(savedTx, isRevert = false)

        val cashBox = savedTx.cashBoxId?.let { cashBoxDao.getCashBoxById(it) }
        val targetBox = savedTx.targetCashBoxId?.let { cashBoxDao.getCashBoxById(it) }
        val party = savedTx.partyId?.let { partyDao.getPartyById(it) }

        val (jEntry, lines) = com.example.domain.DoubleEntryEngine.createJournalEntryForTransaction(
            transaction = savedTx,
            cashBoxName = cashBox?.name ?: "الصندوق الرئيسي",
            targetCashBoxName = targetBox?.name,
            partyName = party?.name,
            partyType = party?.type,
            currencySymbol = savedTx.currency.ifBlank { "ر.ي" }
        )

        val jEntryId = journalEntryDao.insertEntry(jEntry)
        val updatedLines = lines.map { it.copy(journalEntryId = jEntryId) }
        journalEntryDao.insertLineItems(updatedLines)

        return txId
    }

    /**
     * Atomically updates an existing financial transaction:
     * - For invoice-linked transactions: preserves structural amounts/accounts/stock while updating metadata (description, timestamp, category, currency) across transaction, invoice, and journal entry.
     * - For standalone transactions: reverts previous balance effects, validates & persists updated fields, applies new balance effects, and regenerates a balanced double-entry journal voucher.
     */
    suspend fun updateTransaction(
        oldTransaction: TransactionRecord,
        updatedTransaction: TransactionRecord
    ): Result<TransactionRecord> {
        return database.withTransaction {
            val existing = transactionDao.getTransactionById(oldTransaction.id)
                ?: return@withTransaction Result.failure(IllegalArgumentException("العملية غير موجودة أو تم حذفها مسبقاً"))

            val linkedInvoice = existing.invoiceId?.let { invoiceDao.getInvoiceWithLinesById(it) }
                ?: invoiceDao.getInvoiceByTransactionId(existing.id)?.let { invoiceDao.getInvoiceWithLinesById(it.id) }

            if (linkedInvoice != null) {
                val mergedDesc = updatedTransaction.description.trim().ifBlank { existing.description }
                val mergedCurrency = updatedTransaction.currency.ifBlank { existing.currency.ifBlank { "ر.ي" } }
                val mergedRef = com.example.data.model.ReferenceNumberUtils.normalizeReference(updatedTransaction.referenceNumber)
                val merged = existing.copy(
                    description = mergedDesc,
                    referenceNumber = mergedRef,
                    timestamp = updatedTransaction.timestamp,
                    category = updatedTransaction.category.trim(),
                    currency = mergedCurrency
                )
                transactionDao.update(merged)
                invoiceDao.updateInvoiceMetadata(linkedInvoice.invoice.id, mergedDesc, merged.timestamp, mergedRef)
                journalEntryDao.getEntryBySourceTransaction(existing.id)?.let { entry ->
                    journalEntryDao.updateEntryMetadata(
                        entryId = entry.id,
                        description = mergedDesc.ifBlank { entry.description },
                        timestamp = merged.timestamp,
                        currency = mergedCurrency
                    )
                }
                return@withTransaction Result.success(merged)
            }

            if (updatedTransaction.amount <= 0.0) {
                return@withTransaction Result.failure(IllegalArgumentException("يجب أن يكون المبلغ أكبر من صفر"))
            }

            if (updatedTransaction.type in listOf(
                    TransactionType.CUSTOMER_RECEIPT,
                    TransactionType.SUPPLIER_PAYMENT,
                    TransactionType.CUSTOMER_NEW_DEBIT,
                    TransactionType.SUPPLIER_NEW_CREDIT
                ) && updatedTransaction.partyId == null
            ) {
                return@withTransaction Result.failure(IllegalArgumentException("يرجى اختيار العميل أو المورد المرتبط بهذه العملية"))
            }

            if (updatedTransaction.type == TransactionType.TRANSFER) {
                if (updatedTransaction.cashBoxId == null || updatedTransaction.targetCashBoxId == null) {
                    return@withTransaction Result.failure(IllegalArgumentException("يرجى تحديد الصندوق المصدر والصندوق الهدف للتحويل"))
                }
                if (updatedTransaction.cashBoxId == updatedTransaction.targetCashBoxId) {
                    return@withTransaction Result.failure(IllegalArgumentException("لا يمكن التحويل من الصندوق إلى نفسه"))
                }
            }

            val resolvedCashBoxId = when (updatedTransaction.type) {
                TransactionType.CUSTOMER_NEW_DEBIT, TransactionType.SUPPLIER_NEW_CREDIT -> null
                TransactionType.CUSTOMER_RECEIPT,
                TransactionType.SUPPLIER_PAYMENT,
                TransactionType.EXPENSE,
                TransactionType.INCOME,
                TransactionType.TRANSFER,
                TransactionType.SETTLEMENT -> updatedTransaction.cashBoxId ?: ensureDefaultCashBox().id
                else -> updatedTransaction.cashBoxId
            }

            val resolvedTargetBoxId = if (updatedTransaction.type == TransactionType.TRANSFER) {
                updatedTransaction.targetCashBoxId
            } else null

            val resolvedPartyId = when (updatedTransaction.type) {
                TransactionType.EXPENSE, TransactionType.INCOME, TransactionType.TRANSFER -> null
                else -> updatedTransaction.partyId
            }

            // 1. Revert old balances completely before applying updated record
            applyBalanceChanges(existing, isRevert = true)

            // 2. Persist sanitized updated record preserving primary key id
            val sanitized = existing.copy(
                type = updatedTransaction.type,
                amount = updatedTransaction.amount,
                cashBoxId = resolvedCashBoxId,
                targetCashBoxId = resolvedTargetBoxId,
                partyId = resolvedPartyId,
                description = updatedTransaction.description.trim(),
                referenceNumber = com.example.data.model.ReferenceNumberUtils.normalizeReference(updatedTransaction.referenceNumber),
                category = if (updatedTransaction.type == TransactionType.EXPENSE) updatedTransaction.category.trim() else updatedTransaction.category.trim(),
                currency = updatedTransaction.currency.ifBlank { existing.currency.ifBlank { "ر.ي" } },
                timestamp = updatedTransaction.timestamp
            )
            transactionDao.update(sanitized)

            // 3. Apply new balance changes
            applyBalanceChanges(sanitized, isRevert = false)

            // 4. Rebuild balanced double-entry journal voucher
            journalEntryDao.deleteEntryBySourceTransactionId(existing.id)
            val cashBox = sanitized.cashBoxId?.let { cashBoxDao.getCashBoxById(it) }
            val targetBox = sanitized.targetCashBoxId?.let { cashBoxDao.getCashBoxById(it) }
            val party = sanitized.partyId?.let { partyDao.getPartyById(it) }

            val (jEntry, lines) = com.example.domain.DoubleEntryEngine.createJournalEntryForTransaction(
                transaction = sanitized,
                cashBoxName = cashBox?.name ?: "الصندوق الرئيسي",
                targetCashBoxName = targetBox?.name,
                partyName = party?.name,
                partyType = party?.type,
                currencySymbol = sanitized.currency.ifBlank { "ر.ي" }
            )
            val jEntryId = journalEntryDao.insertEntry(jEntry)
            journalEntryDao.insertLineItems(lines.map { it.copy(journalEntryId = jEntryId) })

            Result.success(sanitized)
        }
    }

    suspend fun deleteTransaction(transaction: TransactionRecord) {
        database.withTransaction {
            val linkedInvoice = transaction.invoiceId?.let { invoiceDao.getInvoiceWithLinesById(it) }
                ?: invoiceDao.getInvoiceByTransactionId(transaction.id)?.let { invoiceDao.getInvoiceWithLinesById(it.id) }

            if (linkedInvoice != null) {
                revertAndDeleteInvoiceInternal(linkedInvoice, transaction)
                return@withTransaction
            }

            // Also revert any standalone legacy InventoryMovements tied to this transaction
            val movements = inventoryMovementDao.getMovementsByTransactionId(transaction.id)
            if (movements.isNotEmpty()) {
                val defaultWh = ensureDefaultWarehouseInternal()
                movements.forEach { mv ->
                    val whId = mv.warehouseId ?: defaultWh.id
                    val revertDelta = if (mv.type.isPositive) -mv.quantity else mv.quantity
                    adjustWarehouseStockInternal(whId, mv.productId, revertDelta)
                }
                inventoryMovementDao.deleteForTransaction(transaction.id)
            }

            transactionDao.delete(transaction)
            journalEntryDao.deleteEntryBySourceTransactionId(transaction.id)
            applyBalanceChanges(transaction, isRevert = true)
        }
    }

    private suspend fun revertAndDeleteInvoiceInternal(
        invoiceWithLines: InvoiceWithLines,
        tx: TransactionRecord?
    ) {
        val invoice = invoiceWithLines.invoice
        val lines = invoiceWithLines.lines

        // Revert stock quantities in the invoice's warehouse
        val addBackToStock = invoice.type == InvoiceType.SALE || invoice.type == InvoiceType.PURCHASE_RETURN
        for (line in lines) {
            val delta = if (addBackToStock) line.quantity else -line.quantity
            adjustWarehouseStockInternal(invoice.warehouseId, line.productId, delta)
        }

        // Revert cashBox & party balances
        val cashMultiplier = when (invoice.type) {
            InvoiceType.SALE, InvoiceType.PURCHASE_RETURN -> -1.0
            InvoiceType.PURCHASE, InvoiceType.SALE_RETURN -> 1.0
        }
        if (invoice.paidAmount > 0.001) {
            invoice.cashBoxId?.let { cashBoxDao.updateBalance(it, invoice.paidAmount * cashMultiplier) }
        }
        if (invoice.remainingAmount > 0.001) {
            invoice.partyId?.let { partyDao.updateBalance(it, -invoice.remainingAmount) }
        }

        // Delete movements, invoice lines, invoice, journal entry + lines, and transaction
        inventoryMovementDao.deleteForInvoice(invoice.id)
        tx?.let { inventoryMovementDao.deleteForTransaction(it.id) }
        invoiceDao.deleteInvoiceWithLines(invoice.id)
        tx?.let {
            journalEntryDao.deleteEntryBySourceTransactionId(it.id)
            transactionDao.delete(it)
        } ?: invoice.transactionId?.let { txId ->
            journalEntryDao.deleteEntryBySourceTransactionId(txId)
            transactionDao.getTransactionById(txId)?.let { transactionDao.delete(it) }
        }
    }

    suspend fun deleteInvoice(invoiceId: Long) {
        database.withTransaction {
            val invoiceWithLines = invoiceDao.getInvoiceWithLinesById(invoiceId) ?: return@withTransaction
            val tx = invoiceWithLines.invoice.transactionId?.let { transactionDao.getTransactionById(it) }
            revertAndDeleteInvoiceInternal(invoiceWithLines, tx)
        }
    }

    private suspend fun applyBalanceChanges(tx: TransactionRecord, isRevert: Boolean) {
        val multiplier = if (isRevert) -1.0 else 1.0
        val amount = tx.amount * multiplier

        when (tx.type) {
            TransactionType.CUSTOMER_RECEIPT -> {
                tx.cashBoxId?.let { cashBoxDao.updateBalance(it, amount) }
                tx.partyId?.let { partyDao.updateBalance(it, -amount) }
            }
            TransactionType.SUPPLIER_PAYMENT -> {
                tx.cashBoxId?.let { cashBoxDao.updateBalance(it, -amount) }
                tx.partyId?.let { partyDao.updateBalance(it, -amount) }
            }
            TransactionType.CUSTOMER_NEW_DEBIT -> {
                tx.partyId?.let { partyDao.updateBalance(it, amount) }
                tx.cashBoxId?.let { cashBoxDao.updateBalance(it, -amount) }
            }
            TransactionType.SUPPLIER_NEW_CREDIT -> {
                tx.partyId?.let { partyDao.updateBalance(it, amount) }
            }
            TransactionType.EXPENSE -> {
                tx.cashBoxId?.let { cashBoxDao.updateBalance(it, -amount) }
            }
            TransactionType.INCOME -> {
                tx.cashBoxId?.let { cashBoxDao.updateBalance(it, amount) }
            }
            TransactionType.TRANSFER -> {
                tx.cashBoxId?.let { cashBoxDao.updateBalance(it, -amount) }
                tx.targetCashBoxId?.let { cashBoxDao.updateBalance(it, amount) }
            }
            TransactionType.SETTLEMENT -> {
                tx.partyId?.let { partyDao.updateBalance(it, -amount) }
                tx.cashBoxId?.let {
                    val cashDelta = if (tx.partyId == null && com.example.domain.DoubleEntryEngine.isDeficitSettlement(tx)) {
                        -abs(tx.amount) * multiplier
                    } else {
                        amount
                    }
                    cashBoxDao.updateBalance(it, cashDelta)
                }
            }
            TransactionType.PRODUCT_SALE -> {
                if (tx.cashBoxId != null) {
                    cashBoxDao.updateBalance(tx.cashBoxId, amount)
                } else {
                    tx.partyId?.let { partyDao.updateBalance(it, amount) }
                }
            }
            TransactionType.PRODUCT_PURCHASE -> {
                if (tx.cashBoxId != null) {
                    cashBoxDao.updateBalance(tx.cashBoxId, -amount)
                } else {
                    tx.partyId?.let { partyDao.updateBalance(it, amount) }
                }
            }
        }
    }

    // ==================== MULTI-WAREHOUSE METHODS ====================
    suspend fun getAllWarehousesList(): List<Warehouse> = warehouseDao.getAllWarehouses()
    suspend fun getAllWarehouseStocksList(): List<WarehouseStock> = warehouseStockDao.getAllStocks()
    suspend fun getWarehouseById(id: Long): Warehouse? = warehouseDao.getWarehouseById(id)

    private suspend fun ensureDefaultWarehouseInternal(): Warehouse {
        val existing = warehouseDao.getDefaultWarehouse() ?: warehouseDao.getAllWarehouses().firstOrNull()
        if (existing != null) return existing
        val defaultWh = Warehouse(
            name = "المخزن الرئيسي",
            location = "المقر الرئيسي",
            isDefault = true,
            note = "المستودع الافتراضي الأساسي"
        )
        val id = warehouseDao.insert(defaultWh)
        return defaultWh.copy(id = id)
    }

    suspend fun ensureDefaultWarehouse(): Warehouse = ensureDefaultWarehouseInternal()

    suspend fun findOrCreateWarehouse(name: String): Warehouse {
        val cleanName = name.trim()
        val allWh = warehouseDao.getAllWarehouses()
        val existing = warehouseDao.getWarehouseByName(cleanName)
            ?: com.example.ai.AccountingTaxonomy.findStrictEntityMatch(
                cleanName,
                allWh,
                relaxAlPrefix = true
            ) { it.name }
        if (existing != null) return existing
        val hasAny = allWh.isNotEmpty()
        val newWh = Warehouse(
            name = cleanName,
            isDefault = !hasAny
        )
        val id = warehouseDao.insert(newWh)
        return newWh.copy(id = id)
    }

    suspend fun addWarehouse(warehouse: Warehouse): Long = database.withTransaction {
        if (warehouse.isDefault) {
            warehouseDao.clearDefaultFlags()
        }
        warehouseDao.insert(warehouse)
    }

    suspend fun updateWarehouse(warehouse: Warehouse) = database.withTransaction {
        if (warehouse.isDefault) {
            warehouseDao.clearDefaultFlags()
        }
        warehouseDao.update(warehouse)
    }

    suspend fun setDefaultWarehouse(warehouseId: Long) = database.withTransaction {
        warehouseDao.clearDefaultFlags()
        warehouseDao.setDefault(warehouseId)
    }

    suspend fun deleteWarehouse(warehouse: Warehouse) = database.withTransaction {
        val affectedStocks = warehouseStockDao.getStocksForWarehouse(warehouse.id)
        warehouseStockDao.deleteForWarehouse(warehouse.id)
        warehouseDao.delete(warehouse)
        affectedStocks.forEach { syncProductTotalQuantityInternal(it.productId) }
        val remaining = warehouseDao.getAllWarehouses()
        if (remaining.isNotEmpty() && remaining.none { it.isDefault }) {
            warehouseDao.setDefault(remaining.first().id)
        }
    }

    private suspend fun ensureProductStockMigratedInternal(productId: Long, fallbackWarehouseId: Long) {
        val existingStocks = warehouseStockDao.getStocksForProduct(productId)
        if (existingStocks.isEmpty()) {
            val product = productDao.getProductById(productId)
            if (product != null && abs(product.quantity) > 0.0001) {
                warehouseStockDao.upsert(
                    WarehouseStock(
                        warehouseId = fallbackWarehouseId,
                        productId = productId,
                        quantity = product.quantity
                    )
                )
            }
        }
    }

    private suspend fun adjustWarehouseStockInternal(
        warehouseId: Long,
        productId: Long,
        delta: Double,
        timestamp: Long = System.currentTimeMillis()
    ): WarehouseStock {
        val defaultWh = ensureDefaultWarehouseInternal()
        ensureProductStockMigratedInternal(productId, defaultWh.id)
        val existing = warehouseStockDao.getStock(warehouseId, productId)
        val newQty = (existing?.quantity ?: 0.0) + delta
        val updated = (existing ?: WarehouseStock(warehouseId = warehouseId, productId = productId)).copy(
            quantity = newQty,
            updatedAt = timestamp
        )
        val id = warehouseStockDao.upsert(updated)
        syncProductTotalQuantityInternal(productId)
        return if (updated.id == 0L) updated.copy(id = id) else updated
    }

    private suspend fun syncProductTotalQuantityInternal(productId: Long) {
        val total = warehouseStockDao.getTotalQuantityForProduct(productId)
        productDao.updateQuantity(productId, total)
    }

    suspend fun transferStockBetweenWarehouses(
        productId: Long,
        fromWarehouseId: Long,
        toWarehouseId: Long,
        quantity: Double,
        note: String = "",
        timestamp: Long = System.currentTimeMillis()
    ): Pair<WarehouseStock, WarehouseStock> = database.withTransaction {
        require(quantity > 0.0) { "الكمية المحولة يجب أن تكون أكبر من صفر" }
        require(fromWarehouseId != toWarehouseId) { "يجب اختيار مخزن مصدر مختلف عن المخزن المستلم" }

        val product = productDao.getProductById(productId)
            ?: throw IllegalArgumentException("الصنف غير موجود")
        val fromWh = warehouseDao.getWarehouseById(fromWarehouseId)
            ?: throw IllegalArgumentException("المخزن المصدر غير موجود")
        val toWh = warehouseDao.getWarehouseById(toWarehouseId)
            ?: throw IllegalArgumentException("المخزن المستلم غير موجود")

        val outStock = adjustWarehouseStockInternal(fromWarehouseId, productId, -quantity, timestamp)
        val inStock = adjustWarehouseStockInternal(toWarehouseId, productId, quantity, timestamp)

        val transferNote = note.ifBlank {
            "تحويل ${quantity} ${product.unit} من [${fromWh.name}] إلى [${toWh.name}]"
        }

        inventoryMovementDao.insert(
            InventoryMovement(
                productId = product.id,
                productName = product.name,
                type = InventoryMovementType.TRANSFER_OUT,
                quantity = quantity,
                unitPrice = product.costPrice,
                costPriceAtTime = product.costPrice,
                warehouseId = fromWh.id,
                warehouseName = fromWh.name,
                targetWarehouseId = toWh.id,
                targetWarehouseName = toWh.name,
                note = transferNote,
                timestamp = timestamp
            )
        )
        inventoryMovementDao.insert(
            InventoryMovement(
                productId = product.id,
                productName = product.name,
                type = InventoryMovementType.TRANSFER_IN,
                quantity = quantity,
                unitPrice = product.costPrice,
                costPriceAtTime = product.costPrice,
                warehouseId = toWh.id,
                warehouseName = toWh.name,
                targetWarehouseId = fromWh.id,
                targetWarehouseName = fromWh.name,
                note = transferNote,
                timestamp = timestamp
            )
        )

        Pair(outStock, inStock)
    }

    // ==================== INVENTORY METHODS ====================
    suspend fun getAllProductsList(): List<Product> = productDao.getAllProducts()
    suspend fun getAllInvoicesList(): List<Invoice> = invoiceDao.getAllInvoices()
    suspend fun getAllInvoiceLinesList(): List<InvoiceLineItem> = invoiceDao.getAllInvoiceLines()
    suspend fun getAllMovementsList(): List<InventoryMovement> = inventoryMovementDao.getAllMovements()

    suspend fun getProductById(id: Long): Product? = productDao.getProductById(id)

    suspend fun addProduct(
        product: Product,
        warehouseId: Long? = null,
        timestamp: Long = product.timestamp
    ): Long = database.withTransaction {
        val productToInsert = if (product.timestamp != timestamp) product.copy(timestamp = timestamp) else product
        val id = productDao.insert(productToInsert)
        val wh = warehouseId?.let { warehouseDao.getWarehouseById(it) } ?: ensureDefaultWarehouseInternal()
        warehouseStockDao.upsert(
            WarehouseStock(
                warehouseId = wh.id,
                productId = id,
                quantity = productToInsert.quantity,
                updatedAt = timestamp
            )
        )
        id
    }

    suspend fun updateProduct(product: Product) = productDao.update(product)

    suspend fun deleteProduct(product: Product) = database.withTransaction {
        inventoryMovementDao.deleteForProduct(product.id)
        warehouseStockDao.deleteForProduct(product.id)
        productDao.delete(product)
    }

    suspend fun getMovementsForProductList(productId: Long): List<InventoryMovement> =
        inventoryMovementDao.getAllMovements().filter { it.productId == productId }

    private suspend fun generateNextInvoiceNumberInternal(prefix: String): String {
        val maxSeq = invoiceDao.getAllInvoices()
            .asSequence()
            .filter { it.invoiceNumber.startsWith(prefix) }
            .mapNotNull { it.invoiceNumber.removePrefix(prefix).toIntOrNull() }
            .maxOrNull() ?: 1000
        return "$prefix${maxSeq + 1}"
    }

    // ==================== MULTI-ITEM SALES & PURCHASE INVOICES ====================
    suspend fun recordSaleInvoice(
        lines: List<InvoiceLineDraft>,
        warehouseId: Long? = null,
        partyId: Long? = null,
        cashBoxId: Long? = null,
        discount: Double = 0.0,
        paidAmount: Double? = null,
        isCash: Boolean = true,
        note: String = "",
        referenceNumber: String = "",
        isAiGenerated: Boolean = false,
        timestamp: Long = System.currentTimeMillis()
    ): InvoiceWithLines = database.withTransaction {
        require(lines.isNotEmpty()) { "يجب إضافة صنف واحد على الأقل للفاتورة" }

        val warehouse = warehouseId?.let { warehouseDao.getWarehouseById(it) } ?: ensureDefaultWarehouseInternal()
        val subtotal = lines.sumOf { it.quantity * it.unitPrice }
        val cleanDiscount = discount.coerceIn(0.0, subtotal)
        val totalAmount = max(0.0, subtotal - cleanDiscount)
        val actualPaid = (paidAmount ?: if (isCash) totalAmount else 0.0).coerceIn(0.0, totalAmount)
        val remaining = max(0.0, totalAmount - actualPaid)

        val party = when {
            partyId != null -> partyDao.getPartyById(partyId)
            remaining > 0.001 -> findOrCreateParty("عملاء مبيعات آجلة", PartyType.CUSTOMER)
            else -> null
        }
        val box = if (actualPaid > 0.001) {
            cashBoxId?.let { cashBoxDao.getCashBoxById(it) } ?: ensureDefaultCashBox()
        } else null

        val paymentStatus = when {
            remaining <= 0.001 -> PaymentStatus.CASH
            actualPaid <= 0.001 -> PaymentStatus.CREDIT
            else -> PaymentStatus.PARTIAL
        }

        val defaultCurrency = currencyDao.getDefaultCurrency()?.symbol?.ifBlank { "ر.ي" } ?: "ر.ي"
        val invoiceNumber = generateNextInvoiceNumberInternal("SL-")

        var totalCogs = 0.0
        val resolvedLines = mutableListOf<InvoiceLineItem>()

        for (draft in lines) {
            val product = productDao.getProductById(draft.productId)
                ?: throw IllegalArgumentException("الصنف ${draft.productName} غير موجود")
            adjustWarehouseStockInternal(warehouse.id, product.id, -draft.quantity, timestamp)
            totalCogs += draft.quantity * product.costPrice
            resolvedLines.add(
                InvoiceLineItem(
                    invoiceId = 0,
                    productId = product.id,
                    productName = product.name,
                    unit = draft.unit.ifBlank { product.unit },
                    quantity = draft.quantity,
                    unitPrice = draft.unitPrice,
                    costPriceAtTime = product.costPrice,
                    lineTotal = draft.quantity * draft.unitPrice
                )
            )
        }

        if (actualPaid > 0.001 && box != null) {
            cashBoxDao.updateBalance(box.id, actualPaid)
        }
        if (remaining > 0.001 && party != null) {
            partyDao.updateBalance(party.id, remaining)
        }

        val itemsSummary = resolvedLines.joinToString("، ") { "${it.quantity} ${it.unit} ${it.productName}" }
        val desc = note.ifBlank { "فاتورة مبيعات $invoiceNumber ($itemsSummary) - ${warehouse.name}" }
        val now = timestamp

        val cleanRef = com.example.data.model.ReferenceNumberUtils.normalizeReference(referenceNumber)

        val tx = TransactionRecord(
            type = TransactionType.PRODUCT_SALE,
            amount = totalAmount,
            cashBoxId = box?.id,
            partyId = party?.id,
            category = "مبيعات بضاعة",
            currency = defaultCurrency,
            description = desc,
            referenceNumber = cleanRef,
            timestamp = now,
            isAiGenerated = isAiGenerated
        )
        val txId = transactionDao.insert(tx)
        val savedTx = tx.copy(id = txId)

        val invoice = Invoice(
            invoiceNumber = invoiceNumber,
            type = InvoiceType.SALE,
            partyId = party?.id,
            partyName = party?.name,
            warehouseId = warehouse.id,
            warehouseName = warehouse.name,
            cashBoxId = box?.id,
            subtotal = subtotal,
            discount = cleanDiscount,
            totalAmount = totalAmount,
            paidAmount = actualPaid,
            remainingAmount = remaining,
            paymentStatus = paymentStatus,
            totalCostOfGoods = totalCogs,
            transactionId = txId,
            referenceNumber = cleanRef,
            note = desc,
            isAiGenerated = isAiGenerated,
            timestamp = now
        )
        val invoiceId = invoiceDao.insertInvoice(invoice)
        val savedInvoice = invoice.copy(id = invoiceId)
        transactionDao.updateInvoiceId(txId, invoiceId)

        val savedLines = resolvedLines.map { it.copy(invoiceId = invoiceId) }
        invoiceDao.insertLineItems(savedLines)

        for (line in savedLines) {
            inventoryMovementDao.insert(
                InventoryMovement(
                    productId = line.productId,
                    productName = line.productName,
                    type = InventoryMovementType.SALE,
                    quantity = line.quantity,
                    unitPrice = line.unitPrice,
                    totalPrice = line.lineTotal,
                    costPriceAtTime = line.costPriceAtTime,
                    partyId = party?.id,
                    partyName = party?.name,
                    cashBoxId = box?.id,
                    transactionId = txId,
                    warehouseId = warehouse.id,
                    warehouseName = warehouse.name,
                    invoiceId = invoiceId,
                    note = desc,
                    timestamp = now
                )
            )
        }

        val (jEntry, jLines) = com.example.domain.DoubleEntryEngine.createJournalEntryForSaleInvoice(
            transaction = savedTx,
            invoice = savedInvoice,
            cashBoxName = box?.name ?: "الصندوق الرئيسي",
            partyName = party?.name,
            currencySymbol = defaultCurrency
        )
        val jvId = journalEntryDao.insertEntry(jEntry)
        journalEntryDao.insertLineItems(jLines.map { it.copy(journalEntryId = jvId) })

        InvoiceWithLines(invoice = savedInvoice, lines = savedLines)
    }

    suspend fun recordPurchaseInvoice(
        lines: List<InvoiceLineDraft>,
        warehouseId: Long? = null,
        partyId: Long? = null,
        cashBoxId: Long? = null,
        discount: Double = 0.0,
        paidAmount: Double? = null,
        isCash: Boolean = true,
        note: String = "",
        referenceNumber: String = "",
        isAiGenerated: Boolean = false,
        timestamp: Long = System.currentTimeMillis()
    ): InvoiceWithLines = database.withTransaction {
        require(lines.isNotEmpty()) { "يجب إضافة صنف واحد على الأقل للفاتورة" }

        val warehouse = warehouseId?.let { warehouseDao.getWarehouseById(it) } ?: ensureDefaultWarehouseInternal()
        val subtotal = lines.sumOf { it.quantity * it.unitPrice }
        val cleanDiscount = discount.coerceIn(0.0, subtotal)
        val totalAmount = max(0.0, subtotal - cleanDiscount)
        val actualPaid = (paidAmount ?: if (isCash) totalAmount else 0.0).coerceIn(0.0, totalAmount)
        val remaining = max(0.0, totalAmount - actualPaid)

        val party = when {
            partyId != null -> partyDao.getPartyById(partyId)
            remaining > 0.001 -> findOrCreateParty("موردون مشتريات آجلة", PartyType.SUPPLIER)
            else -> null
        }
        val box = if (actualPaid > 0.001) {
            cashBoxId?.let { cashBoxDao.getCashBoxById(it) } ?: ensureDefaultCashBox()
        } else null

        val paymentStatus = when {
            remaining <= 0.001 -> PaymentStatus.CASH
            actualPaid <= 0.001 -> PaymentStatus.CREDIT
            else -> PaymentStatus.PARTIAL
        }

        val defaultCurrency = currencyDao.getDefaultCurrency()?.symbol?.ifBlank { "ر.ي" } ?: "ر.ي"
        val invoiceNumber = generateNextInvoiceNumberInternal("PR-")

        val discountRatio = if (subtotal > 0.001) totalAmount / subtotal else 1.0
        val resolvedLines = mutableListOf<InvoiceLineItem>()

        for (draft in lines) {
            val product = productDao.getProductById(draft.productId)
                ?: throw IllegalArgumentException("الصنف ${draft.productName} غير موجود")

            val effectiveUnitCost = draft.unitPrice * discountRatio
            val currentTotalQty = max(0.0, product.quantity)
            val currentVal = currentTotalQty * product.costPrice
            val addedVal = draft.quantity * effectiveUnitCost
            val newTotalAfterAdd = currentTotalQty + draft.quantity
            val newWeightedCost = if (newTotalAfterAdd > 0.001) (currentVal + addedVal) / newTotalAfterAdd else effectiveUnitCost

            adjustWarehouseStockInternal(warehouse.id, product.id, draft.quantity, timestamp)
            val syncedQty = warehouseStockDao.getTotalQuantityForProduct(product.id)
            productDao.updateQuantityAndCost(product.id, syncedQty, newWeightedCost)

            resolvedLines.add(
                InvoiceLineItem(
                    invoiceId = 0,
                    productId = product.id,
                    productName = product.name,
                    unit = draft.unit.ifBlank { product.unit },
                    quantity = draft.quantity,
                    unitPrice = draft.unitPrice,
                    costPriceAtTime = newWeightedCost,
                    lineTotal = draft.quantity * draft.unitPrice
                )
            )
        }

        if (actualPaid > 0.001 && box != null) {
            cashBoxDao.updateBalance(box.id, -actualPaid)
        }
        if (remaining > 0.001 && party != null) {
            partyDao.updateBalance(party.id, remaining)
        }

        val itemsSummary = resolvedLines.joinToString("، ") { "${it.quantity} ${it.unit} ${it.productName}" }
        val desc = note.ifBlank { "فاتورة مشتريات $invoiceNumber ($itemsSummary) - ${warehouse.name}" }
        val now = timestamp

        val cleanRef = com.example.data.model.ReferenceNumberUtils.normalizeReference(referenceNumber)

        val tx = TransactionRecord(
            type = TransactionType.PRODUCT_PURCHASE,
            amount = totalAmount,
            cashBoxId = box?.id,
            partyId = party?.id,
            category = "مشتريات وبضاعة",
            currency = defaultCurrency,
            description = desc,
            referenceNumber = cleanRef,
            timestamp = now,
            isAiGenerated = isAiGenerated
        )
        val txId = transactionDao.insert(tx)
        val savedTx = tx.copy(id = txId)

        val invoice = Invoice(
            invoiceNumber = invoiceNumber,
            type = InvoiceType.PURCHASE,
            partyId = party?.id,
            partyName = party?.name,
            warehouseId = warehouse.id,
            warehouseName = warehouse.name,
            cashBoxId = box?.id,
            subtotal = subtotal,
            discount = cleanDiscount,
            totalAmount = totalAmount,
            paidAmount = actualPaid,
            remainingAmount = remaining,
            paymentStatus = paymentStatus,
            totalCostOfGoods = totalAmount,
            transactionId = txId,
            referenceNumber = cleanRef,
            note = desc,
            isAiGenerated = isAiGenerated,
            timestamp = now
        )
        val invoiceId = invoiceDao.insertInvoice(invoice)
        val savedInvoice = invoice.copy(id = invoiceId)
        transactionDao.updateInvoiceId(txId, invoiceId)

        val savedLines = resolvedLines.map { it.copy(invoiceId = invoiceId) }
        invoiceDao.insertLineItems(savedLines)

        for (line in savedLines) {
            inventoryMovementDao.insert(
                InventoryMovement(
                    productId = line.productId,
                    productName = line.productName,
                    type = InventoryMovementType.PURCHASE,
                    quantity = line.quantity,
                    unitPrice = line.unitPrice,
                    totalPrice = line.lineTotal,
                    costPriceAtTime = line.costPriceAtTime,
                    partyId = party?.id,
                    partyName = party?.name,
                    cashBoxId = box?.id,
                    transactionId = txId,
                    warehouseId = warehouse.id,
                    warehouseName = warehouse.name,
                    invoiceId = invoiceId,
                    note = desc,
                    timestamp = now
                )
            )
        }

        val (jEntry, jLines) = com.example.domain.DoubleEntryEngine.createJournalEntryForPurchaseInvoice(
            transaction = savedTx,
            invoice = savedInvoice,
            cashBoxName = box?.name ?: "الصندوق الرئيسي",
            partyName = party?.name,
            currencySymbol = defaultCurrency
        )
        val jvId = journalEntryDao.insertEntry(jEntry)
        journalEntryDao.insertLineItems(jLines.map { it.copy(journalEntryId = jvId) })

        InvoiceWithLines(invoice = savedInvoice, lines = savedLines)
    }

    /**
     * Atomically updates an existing Sales or Purchase invoice inside a single Room transaction:
     * 1. Reverts the previous invoice's warehouse stock deltas, purchase weighted-cost contribution,
     *    cash-box balance delta, party balance delta, old inventory movements, line items, and journal entry.
     * 2. Validates and applies the updated warehouse, line items, discount, payment status/amounts,
     *    party, cash box, reference number, note, and timestamp while preserving invoice ID & invoiceNumber.
     * 3. Regenerates balanced double-entry journal lines and returns Result.failure (rolling back cleanly)
     *    if any validation or entity resolution fails.
     */
    suspend fun updateInvoice(
        invoiceId: Long,
        lines: List<InvoiceLineDraft>,
        warehouseId: Long? = null,
        partyId: Long? = null,
        cashBoxId: Long? = null,
        discount: Double = 0.0,
        paidAmount: Double? = null,
        isCash: Boolean = true,
        note: String = "",
        referenceNumber: String = "",
        timestamp: Long? = null
    ): Result<InvoiceWithLines> {
        return try {
            val updated = database.withTransaction {
                require(lines.isNotEmpty()) { "يجب إضافة صنف واحد على الأقل للفاتورة" }
                require(lines.all { it.quantity > 0.0 && it.unitPrice >= 0.0 }) {
                    "يجب أن تكون كميات البنود أكبر من صفر وأسعارها غير سالبة"
                }

                val existingWithLines = invoiceDao.getInvoiceWithLinesById(invoiceId)
                    ?: throw IllegalArgumentException("الفاتورة غير موجودة أو تم حذفها مسبقاً")
                val existing = existingWithLines.invoice
                require(existing.type == InvoiceType.SALE || existing.type == InvoiceType.PURCHASE) {
                    "يدعم التعديل حالياً فواتير المبيعات والمشتريات فقط"
                }

                // 1. Revert prior stock (and prior weighted cost contribution on purchases)
                if (existing.type == InvoiceType.SALE) {
                    for (oldLine in existingWithLines.lines) {
                        adjustWarehouseStockInternal(
                            existing.warehouseId,
                            oldLine.productId,
                            oldLine.quantity,
                            existing.timestamp
                        )
                    }
                } else {
                    val oldDiscountRatio = if (existing.subtotal > 0.001) {
                        existing.totalAmount / existing.subtotal
                    } else 1.0
                    for (oldLine in existingWithLines.lines) {
                        val product = productDao.getProductById(oldLine.productId)
                        if (product != null) {
                            val currentTotalQty = max(0.0, product.quantity)
                            val qtyRemaining = max(0.0, currentTotalQty - oldLine.quantity)
                            val restoredCost = if (qtyRemaining > 0.001) {
                                val currentVal = currentTotalQty * product.costPrice
                                val oldPurchaseVal = oldLine.quantity * (oldLine.unitPrice * oldDiscountRatio)
                                ((currentVal - oldPurchaseVal) / qtyRemaining).coerceAtLeast(0.0)
                            } else {
                                product.costPrice
                            }
                            adjustWarehouseStockInternal(
                                existing.warehouseId,
                                oldLine.productId,
                                -oldLine.quantity,
                                existing.timestamp
                            )
                            val syncedQty = warehouseStockDao.getTotalQuantityForProduct(product.id)
                            productDao.updateQuantityAndCost(product.id, syncedQty, restoredCost)
                        } else {
                            adjustWarehouseStockInternal(
                                existing.warehouseId,
                                oldLine.productId,
                                -oldLine.quantity,
                                existing.timestamp
                            )
                        }
                    }
                }

                // 2. Revert prior cash-box & party balances
                val cashRevertMultiplier = if (existing.type == InvoiceType.SALE) -1.0 else 1.0
                if (existing.paidAmount > 0.001) {
                    existing.cashBoxId?.let { cashBoxDao.updateBalance(it, existing.paidAmount * cashRevertMultiplier) }
                }
                if (existing.remainingAmount > 0.001) {
                    existing.partyId?.let { partyDao.updateBalance(it, -existing.remainingAmount) }
                }

                // 3. Remove prior movements, line items, and journal entry while keeping invoice & transaction IDs
                val existingTx = existing.transactionId?.let { transactionDao.getTransactionById(it) }
                inventoryMovementDao.deleteForInvoice(existing.id)
                existingTx?.let {
                    inventoryMovementDao.deleteForTransaction(it.id)
                    journalEntryDao.deleteEntryBySourceTransactionId(it.id)
                }
                invoiceDao.deleteLinesForInvoice(existing.id)

                // 4. Compute & apply updated invoice state
                val targetTimestamp = timestamp ?: existing.timestamp
                val warehouse = warehouseId?.let { warehouseDao.getWarehouseById(it) }
                    ?: warehouseDao.getWarehouseById(existing.warehouseId)
                    ?: ensureDefaultWarehouseInternal()

                val subtotal = lines.sumOf { it.quantity * it.unitPrice }
                val cleanDiscount = discount.coerceIn(0.0, subtotal)
                val totalAmount = max(0.0, subtotal - cleanDiscount)
                val actualPaid = (paidAmount ?: if (isCash) totalAmount else 0.0).coerceIn(0.0, totalAmount)
                val remaining = max(0.0, totalAmount - actualPaid)

                val isSale = existing.type == InvoiceType.SALE
                val party = when {
                    partyId != null -> partyDao.getPartyById(partyId)
                    remaining > 0.001 -> findOrCreateParty(
                        if (isSale) "عملاء مبيعات آجلة" else "موردون مشتريات آجلة",
                        if (isSale) PartyType.CUSTOMER else PartyType.SUPPLIER
                    )
                    else -> null
                }
                val box = if (actualPaid > 0.001) {
                    (cashBoxId ?: existing.cashBoxId)?.let { cashBoxDao.getCashBoxById(it) } ?: ensureDefaultCashBox()
                } else null

                val paymentStatus = when {
                    remaining <= 0.001 -> PaymentStatus.CASH
                    actualPaid <= 0.001 -> PaymentStatus.CREDIT
                    else -> PaymentStatus.PARTIAL
                }

                val defaultCurrency = existingTx?.currency?.ifBlank { null }
                    ?: currencyDao.getDefaultCurrency()?.symbol?.ifBlank { "ر.ي" }
                    ?: "ر.ي"

                val resolvedLines = mutableListOf<InvoiceLineItem>()
                var totalCogs = 0.0

                if (isSale) {
                    for (draft in lines) {
                        val product = productDao.getProductById(draft.productId)
                            ?: throw IllegalArgumentException("الصنف ${draft.productName} غير موجود")
                        adjustWarehouseStockInternal(warehouse.id, product.id, -draft.quantity, targetTimestamp)
                        totalCogs += draft.quantity * product.costPrice
                        resolvedLines.add(
                            InvoiceLineItem(
                                invoiceId = existing.id,
                                productId = product.id,
                                productName = product.name,
                                unit = draft.unit.ifBlank { product.unit },
                                quantity = draft.quantity,
                                unitPrice = draft.unitPrice,
                                costPriceAtTime = product.costPrice,
                                lineTotal = draft.quantity * draft.unitPrice
                            )
                        )
                    }
                    if (actualPaid > 0.001 && box != null) {
                        cashBoxDao.updateBalance(box.id, actualPaid)
                    }
                    if (remaining > 0.001 && party != null) {
                        partyDao.updateBalance(party.id, remaining)
                    }
                } else {
                    val discountRatio = if (subtotal > 0.001) totalAmount / subtotal else 1.0
                    for (draft in lines) {
                        val product = productDao.getProductById(draft.productId)
                            ?: throw IllegalArgumentException("الصنف ${draft.productName} غير موجود")

                        val effectiveUnitCost = draft.unitPrice * discountRatio
                        val currentTotalQty = max(0.0, product.quantity)
                        val currentVal = currentTotalQty * product.costPrice
                        val addedVal = draft.quantity * effectiveUnitCost
                        val newTotalAfterAdd = currentTotalQty + draft.quantity
                        val newWeightedCost = if (newTotalAfterAdd > 0.001) {
                            (currentVal + addedVal) / newTotalAfterAdd
                        } else effectiveUnitCost

                        adjustWarehouseStockInternal(warehouse.id, product.id, draft.quantity, targetTimestamp)
                        val syncedQty = warehouseStockDao.getTotalQuantityForProduct(product.id)
                        productDao.updateQuantityAndCost(product.id, syncedQty, newWeightedCost)

                        resolvedLines.add(
                            InvoiceLineItem(
                                invoiceId = existing.id,
                                productId = product.id,
                                productName = product.name,
                                unit = draft.unit.ifBlank { product.unit },
                                quantity = draft.quantity,
                                unitPrice = draft.unitPrice,
                                costPriceAtTime = newWeightedCost,
                                lineTotal = draft.quantity * draft.unitPrice
                            )
                        )
                    }
                    totalCogs = totalAmount
                    if (actualPaid > 0.001 && box != null) {
                        cashBoxDao.updateBalance(box.id, -actualPaid)
                    }
                    if (remaining > 0.001 && party != null) {
                        partyDao.updateBalance(party.id, remaining)
                    }
                }

                val itemsSummary = resolvedLines.joinToString("، ") { "${it.quantity} ${it.unit} ${it.productName}" }
                val autoPrefix = if (isSale) "فاتورة مبيعات" else "فاتورة مشتريات"
                val desc = note.trim().ifBlank { "$autoPrefix ${existing.invoiceNumber} ($itemsSummary) - ${warehouse.name}" }
                val cleanRef = com.example.data.model.ReferenceNumberUtils.normalizeReference(referenceNumber)

                val savedTx: TransactionRecord = if (existingTx != null) {
                    val updatedTx = existingTx.copy(
                        type = if (isSale) TransactionType.PRODUCT_SALE else TransactionType.PRODUCT_PURCHASE,
                        amount = totalAmount,
                        cashBoxId = box?.id,
                        partyId = party?.id,
                        category = if (isSale) "مبيعات بضاعة" else "مشتريات وبضاعة",
                        currency = defaultCurrency,
                        description = desc,
                        referenceNumber = cleanRef,
                        invoiceId = existing.id,
                        timestamp = targetTimestamp
                    )
                    transactionDao.update(updatedTx)
                    updatedTx
                } else {
                    val newTx = TransactionRecord(
                        type = if (isSale) TransactionType.PRODUCT_SALE else TransactionType.PRODUCT_PURCHASE,
                        amount = totalAmount,
                        cashBoxId = box?.id,
                        partyId = party?.id,
                        category = if (isSale) "مبيعات بضاعة" else "مشتريات وبضاعة",
                        currency = defaultCurrency,
                        description = desc,
                        referenceNumber = cleanRef,
                        invoiceId = existing.id,
                        timestamp = targetTimestamp,
                        isAiGenerated = existing.isAiGenerated
                    )
                    val newTxId = transactionDao.insert(newTx)
                    newTx.copy(id = newTxId)
                }

                val savedInvoice = existing.copy(
                    partyId = party?.id,
                    partyName = party?.name,
                    warehouseId = warehouse.id,
                    warehouseName = warehouse.name,
                    cashBoxId = box?.id,
                    subtotal = subtotal,
                    discount = cleanDiscount,
                    totalAmount = totalAmount,
                    paidAmount = actualPaid,
                    remainingAmount = remaining,
                    paymentStatus = paymentStatus,
                    totalCostOfGoods = totalCogs,
                    transactionId = savedTx.id,
                    referenceNumber = cleanRef,
                    note = desc,
                    timestamp = targetTimestamp
                )
                invoiceDao.updateInvoice(savedInvoice)
                invoiceDao.insertLineItems(resolvedLines)

                val movementType = if (isSale) InventoryMovementType.SALE else InventoryMovementType.PURCHASE
                for (line in resolvedLines) {
                    inventoryMovementDao.insert(
                        InventoryMovement(
                            productId = line.productId,
                            productName = line.productName,
                            type = movementType,
                            quantity = line.quantity,
                            unitPrice = line.unitPrice,
                            totalPrice = line.lineTotal,
                            costPriceAtTime = line.costPriceAtTime,
                            partyId = party?.id,
                            partyName = party?.name,
                            cashBoxId = box?.id,
                            transactionId = savedTx.id,
                            warehouseId = warehouse.id,
                            warehouseName = warehouse.name,
                            invoiceId = savedInvoice.id,
                            note = desc,
                            timestamp = targetTimestamp
                        )
                    )
                }

                val (jEntry, jLines) = if (isSale) {
                    com.example.domain.DoubleEntryEngine.createJournalEntryForSaleInvoice(
                        transaction = savedTx,
                        invoice = savedInvoice,
                        cashBoxName = box?.name ?: "الصندوق الرئيسي",
                        partyName = party?.name,
                        currencySymbol = defaultCurrency
                    )
                } else {
                    com.example.domain.DoubleEntryEngine.createJournalEntryForPurchaseInvoice(
                        transaction = savedTx,
                        invoice = savedInvoice,
                        cashBoxName = box?.name ?: "الصندوق الرئيسي",
                        partyName = party?.name,
                        currencySymbol = defaultCurrency
                    )
                }
                val jvId = journalEntryDao.insertEntry(jEntry)
                journalEntryDao.insertLineItems(jLines.map { it.copy(journalEntryId = jvId) })

                InvoiceWithLines(invoice = savedInvoice, lines = resolvedLines)
            }
            Result.success(updated)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Single-product sale convenience wrapper delegating to multi-item invoice engine.
     */
    suspend fun recordProductSale(
        productId: Long,
        quantity: Double,
        unitPrice: Double,
        partyId: Long?,
        cashBoxId: Long?,
        isCash: Boolean,
        note: String,
        warehouseId: Long? = null,
        referenceNumber: String = "",
        timestamp: Long = System.currentTimeMillis()
    ): Pair<Product, TransactionRecord> {
        val product = productDao.getProductById(productId)
            ?: throw IllegalArgumentException("المنتج غير موجود")
        val invoiceResult = recordSaleInvoice(
            lines = listOf(
                InvoiceLineDraft(
                    productId = product.id,
                    productName = product.name,
                    unit = product.unit,
                    quantity = quantity,
                    unitPrice = unitPrice
                )
            ),
            warehouseId = warehouseId,
            partyId = partyId,
            cashBoxId = cashBoxId,
            isCash = isCash,
            note = note,
            referenceNumber = referenceNumber,
            timestamp = timestamp
        )
        val updatedProduct = productDao.getProductById(productId) ?: product.copy(quantity = product.quantity - quantity)
        val savedTx = invoiceResult.invoice.transactionId?.let { transactionDao.getTransactionById(it) }
            ?: TransactionRecord(type = TransactionType.PRODUCT_SALE, amount = invoiceResult.invoice.totalAmount, referenceNumber = referenceNumber, timestamp = timestamp)
        return Pair(updatedProduct, savedTx)
    }

    /**
     * Single-product purchase convenience wrapper delegating to multi-item invoice engine.
     */
    suspend fun recordProductPurchase(
        productId: Long,
        quantity: Double,
        purchaseCost: Double,
        partyId: Long?,
        cashBoxId: Long?,
        isCash: Boolean,
        note: String,
        warehouseId: Long? = null,
        referenceNumber: String = "",
        timestamp: Long = System.currentTimeMillis()
    ): Pair<Product, TransactionRecord> {
        val product = productDao.getProductById(productId)
            ?: throw IllegalArgumentException("المنتج غير موجود")
        val invoiceResult = recordPurchaseInvoice(
            lines = listOf(
                InvoiceLineDraft(
                    productId = product.id,
                    productName = product.name,
                    unit = product.unit,
                    quantity = quantity,
                    unitPrice = purchaseCost
                )
            ),
            warehouseId = warehouseId,
            partyId = partyId,
            cashBoxId = cashBoxId,
            isCash = isCash,
            note = note,
            referenceNumber = referenceNumber,
            timestamp = timestamp
        )
        val updatedProduct = productDao.getProductById(productId) ?: product.copy(quantity = product.quantity + quantity)
        val savedTx = invoiceResult.invoice.transactionId?.let { transactionDao.getTransactionById(it) }
            ?: TransactionRecord(type = TransactionType.PRODUCT_PURCHASE, amount = invoiceResult.invoice.totalAmount, referenceNumber = referenceNumber, timestamp = timestamp)
        return Pair(updatedProduct, savedTx)
    }

    /**
     * Adjusts product stock in a specific warehouse (or default warehouse) to actual physical count.
     */
    suspend fun adjustProductStock(
        productId: Long,
        newPhysicalQuantity: Double,
        note: String,
        warehouseId: Long? = null,
        timestamp: Long = System.currentTimeMillis()
    ): Product? = database.withTransaction {
        val product = productDao.getProductById(productId) ?: return@withTransaction null
        val warehouse = warehouseId?.let { warehouseDao.getWarehouseById(it) } ?: ensureDefaultWarehouseInternal()
        ensureProductStockMigratedInternal(productId, warehouse.id)

        val currentInWh = warehouseStockDao.getStock(warehouse.id, productId)?.quantity ?: 0.0
        val diff = newPhysicalQuantity - currentInWh
        if (abs(diff) < 0.001) return@withTransaction product

        adjustWarehouseStockInternal(warehouse.id, productId, diff, timestamp)

        val movementType = if (diff > 0) {
            InventoryMovementType.ADJUSTMENT_ADD
        } else {
            InventoryMovementType.ADJUSTMENT_SUBTRACT
        }

        val movement = InventoryMovement(
            productId = productId,
            productName = product.name,
            type = movementType,
            quantity = abs(diff),
            unitPrice = product.costPrice,
            costPriceAtTime = product.costPrice,
            warehouseId = warehouse.id,
            warehouseName = warehouse.name,
            note = if (note.isNotBlank()) note else "تسوية جرد فعلي في ${warehouse.name}",
            timestamp = timestamp
        )
        inventoryMovementDao.insert(movement)

        productDao.getProductById(productId) ?: product.copy(quantity = product.quantity + diff)
    }
}

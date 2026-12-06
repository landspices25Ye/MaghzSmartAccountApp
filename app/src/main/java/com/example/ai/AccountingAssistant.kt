package com.example.ai

import com.example.data.model.AiMemoryFact
import com.example.data.model.AppCurrency
import com.example.data.model.CashBox
import com.example.data.model.ExpenseCategory
import com.example.data.model.MemoryCategory
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.Product
import com.example.data.model.ReferenceNumberUtils
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseStock
import com.example.data.repository.AccountingRepository
import com.example.localization.displayTitle
import java.text.DecimalFormat

data class AssistantResult(
    val reply: String,
    val executedTransaction: TransactionRecord? = null,
    val partyName: String? = null,
    val isSuccess: Boolean = true,
    val learnedMemory: AiMemoryFact? = null,
    val actionType: String = "CHAT",
    val batchItems: List<com.example.domain.BatchCommandItem> = emptyList(),
    val verificationReport: com.example.domain.BatchVerificationReport? = null
)

class AccountingAssistant(
    private val geminiService: GeminiAccountingService = GeminiAccountingService(),
    private val commandPreprocessor: CommandPreprocessor = CommandPreprocessor()
) {
    private val currencyFormat = DecimalFormat("#,##0.##")

    var sessionContext: AgentSessionContext = AgentSessionContext()
        private set

    fun resetSessionContext() {
        sessionContext = AgentSessionContext()
    }

    suspend fun processUserSpeechOrText(
        input: String,
        repository: AccountingRepository,
        existingParties: List<Party>,
        existingBoxes: List<CashBox>,
        existingCategories: List<ExpenseCategory> = emptyList(),
        existingCurrencies: List<AppCurrency> = emptyList(),
        activeMemories: List<AiMemoryFact> = emptyList(),
        conversationHistory: List<Pair<String, Boolean>> = emptyList(),
        isSubCommand: Boolean = false,
        existingProducts: List<Product> = emptyList(),
        existingWarehouses: List<Warehouse> = emptyList(),
        existingWarehouseStocks: List<WarehouseStock> = emptyList(),
        isEnglish: Boolean = false
    ): AssistantResult {
        val trimmed = input.trim()
        if (trimmed.isBlank()) {
            return AssistantResult(
                reply = if (isEnglish) {
                    "No command received. Try e.g.: 'Sold 5 coffee to Khalid at 85 ref INV-9' or 'Received 500 from Ahmed ref 105'."
                } else {
                    "لم أسمع أو أقرأ أي عملية. يمكنك التحدث أو كتابة المعاملة مثل: 'بعت 5 قهوة لخالد' أو 'استلمت 500 من محمد'."
                },
                isSuccess = false,
                actionType = "ERROR"
            )
        }

        val resolvedProducts = existingProducts.ifEmpty { repository.getAllProductsList() }
        val resolvedWarehouses = existingWarehouses.ifEmpty { repository.getAllWarehousesList() }
        val resolvedStocks = existingWarehouseStocks.ifEmpty { repository.getAllWarehouseStocksList() }

        if (!isSubCommand) {
            val detectedCommands = com.example.domain.BatchCommandsEngine.splitBatchText(trimmed)
            val isDirectiveBatch = com.example.domain.BatchCommandsEngine.containsBatchDirective(trimmed)
            if (detectedCommands.size > 1 || isDirectiveBatch) {
                return processBatchInternal(
                    fullPrompt = trimmed,
                    repository = repository,
                    existingParties = existingParties,
                    existingBoxes = existingBoxes,
                    existingCategories = existingCategories,
                    existingCurrencies = existingCurrencies,
                    activeMemories = activeMemories,
                    existingProducts = resolvedProducts,
                    existingWarehouses = resolvedWarehouses,
                    existingWarehouseStocks = resolvedStocks,
                    isEnglish = isEnglish
                )
            }
        }

        val defaultBox = existingBoxes.firstOrNull { it.isDefault } ?: repository.ensureDefaultCashBox()
        val defaultWarehouse = resolvedWarehouses.firstOrNull { it.isDefault } ?: repository.ensureDefaultWarehouse()
        val defaultCurrency = existingCurrencies.firstOrNull { it.isDefault } ?: repository.ensureDefaultCurrencies()
        val defaultCurrencySymbol = defaultCurrency.symbol.ifBlank { "ر.ي" }

        val expandedInput = SessionContextResolver.expandContextualReferences(trimmed, sessionContext)

        val partyNames = existingParties.map { it.name }
        val boxNames = existingBoxes.map { it.name }
        val categoryNames = existingCategories.map { it.name }
        val currencyStrings = existingCurrencies.map { "${it.name} (${it.symbol})" }
        val productNames = resolvedProducts.map { it.name }
        val warehouseNames = resolvedWarehouses.map { it.name }

        // Multi-turn clarification follow-up resolution when Turn-1 returned QUESTION
        if (!isSubCommand && sessionContext.pendingClarification != null) {
            val clarified = tryResolvePendingClarification(
                replyText = expandedInput,
                pending = sessionContext.pendingClarification!!,
                defaultCurrencySymbol = defaultCurrencySymbol,
                defaultCashBoxName = defaultBox.name,
                categoryNames = categoryNames,
                activeMemories = activeMemories,
                productNames = productNames,
                warehouseNames = warehouseNames,
                defaultWarehouseName = defaultWarehouse.name,
                partyNames = partyNames,
                boxNames = boxNames,
                isEnglish = isEnglish
            )
            if (clarified == null) {
                // Explicit cancellation or clear request to abort pending question
                if (isClarificationCancellation(expandedInput)) {
                    sessionContext = sessionContext.copy(pendingClarification = null)
                    return AssistantResult(
                        reply = if (isEnglish) "Cancelled the pending operation." else "تم إلغاء العملية المعلقة. كيف يمكنني مساعدتك الآن؟",
                        isSuccess = true,
                        actionType = "CHAT"
                    )
                }
            } else {
                val resolvedClarified = SessionContextResolver.applyContextFallback(clarified, expandedInput, sessionContext)
                return executePreResolvedIntent(
                    intent = resolvedClarified,
                    rawInput = "${sessionContext.pendingClarification!!.originalInput} — $expandedInput",
                    repository = repository,
                    existingParties = existingParties,
                    existingBoxes = existingBoxes,
                    existingCategories = existingCategories,
                    existingCurrencies = existingCurrencies,
                    activeMemories = activeMemories,
                    existingProducts = resolvedProducts,
                    existingWarehouses = resolvedWarehouses,
                    existingWarehouseStocks = resolvedStocks,
                    isEnglish = isEnglish
                )
            }
        }

        val partiesWithBalances = existingParties.map { p ->
            val role = if (p.type == PartyType.CUSTOMER) "عميل" else "مورد"
            val balanceDesc = if (p.balance != 0.0) "رصيده: ${currencyFormat.format(p.balance)} $defaultCurrencySymbol" else "حسابه خالص"
            "${p.name} ($role, $balanceDesc)"
        }

        val boxesWithBalances = existingBoxes.map { b ->
            "${b.name} (رصيده: ${currencyFormat.format(b.balance)} $defaultCurrencySymbol)"
        }

        val productsWithDetails = resolvedProducts.map { p ->
            "${p.name} (${p.unit}، الكمية: ${currencyFormat.format(p.quantity)}، التكلفة: ${currencyFormat.format(p.costPrice)}، البيع: ${currencyFormat.format(p.sellingPrice)})"
        }

        val warehousesWithDetails = resolvedWarehouses.map { w ->
            val stockCount = resolvedStocks.filter { it.warehouseId == w.id }.sumOf { it.quantity }
            "${w.name} (مخزون: ${currencyFormat.format(stockCount)})"
        }

        val aiIntent = geminiService.analyzeAccountingMessage(
            userInput = expandedInput,
            existingParties = partyNames,
            existingCashBoxes = boxNames,
            defaultCashBoxName = defaultBox.name,
            availableExpenseCategories = categoryNames,
            availableCurrencies = currencyStrings,
            defaultCurrencySymbol = defaultCurrencySymbol,
            activeMemories = activeMemories,
            conversationHistory = conversationHistory,
            partiesWithBalances = partiesWithBalances,
            cashBoxesWithBalances = boxesWithBalances,
            productsWithDetails = productsWithDetails,
            warehousesWithDetails = warehousesWithDetails,
            defaultWarehouseName = defaultWarehouse.name,
            sessionContextSummary = sessionContext.toPromptSummary(),
            isEnglish = isEnglish
        )

        if (!isSubCommand && aiIntent != null && aiIntent.action == "MULTI_COMMAND" && aiIntent.subCommands.isNotEmpty()) {
            return processBatchInternal(
                fullPrompt = aiIntent.subCommands.joinToString("\n"),
                repository = repository,
                existingParties = existingParties,
                existingBoxes = existingBoxes,
                existingCategories = existingCategories,
                existingCurrencies = existingCurrencies,
                activeMemories = activeMemories,
                existingProducts = resolvedProducts,
                existingWarehouses = resolvedWarehouses,
                existingWarehouseStocks = resolvedStocks,
                isEnglish = isEnglish
            )
        }

        val localIntent = LocalAccountingNLP.parse(
            input = expandedInput,
            defaultCurrencySymbol = defaultCurrencySymbol,
            defaultCashBoxName = defaultBox.name,
            availableCategories = categoryNames,
            activeMemories = activeMemories,
            availableProducts = productNames,
            availableWarehouses = warehouseNames,
            defaultWarehouseName = defaultWarehouse.name,
            availableParties = partyNames,
            availableCashBoxes = boxNames
        )

        val intent = reconcileGeminiWithLocalIntent(
            aiIntent = aiIntent,
            localIntent = localIntent,
            rawInput = expandedInput,
            defaultCashBoxName = defaultBox.name,
            defaultWarehouseName = defaultWarehouse.name
        )

        val resolvedIntent = SessionContextResolver.applyContextFallback(intent, expandedInput, sessionContext)

        // Prompt user cleanly if a transaction has an amount/party but lacks transactionType
        if (!isSubCommand && resolvedIntent.action == "TRANSACTION" && resolvedIntent.transactionType == null && resolvedIntent.amount > 0.0) {
            val askMsg = if (isEnglish) {
                "Should I record ${currencyFormat.format(resolvedIntent.amount)} $defaultCurrencySymbol${resolvedIntent.partyName?.let { " for $it" } ?: ""} as a customer receipt, supplier payment, opening balance, or expense?"
            } else {
                val partyHint = resolvedIntent.partyName?.let { " مع ($it)" } ?: ""
                "هل أسجل مبلغ ${currencyFormat.format(resolvedIntent.amount)} $defaultCurrencySymbol$partyHint كـ: **سند قبض** أم **دفع لمورد** أم **رصيد افتتاحي** أم **مصروف**؟"
            }
            sessionContext = sessionContext.copy(
                pendingClarification = PendingClarificationState(
                    originalInput = expandedInput,
                    partialIntent = resolvedIntent,
                    promptQuestion = askMsg
                )
            )
            return AssistantResult(
                reply = "❓ $askMsg",
                isSuccess = true,
                actionType = "QUESTION"
            )
        }

        val execResult = executePreResolvedIntent(
            intent = resolvedIntent,
            rawInput = expandedInput,
            repository = repository,
            existingParties = existingParties,
            existingBoxes = existingBoxes,
            existingCategories = existingCategories,
            existingCurrencies = existingCurrencies,
            activeMemories = activeMemories,
            existingProducts = resolvedProducts,
            existingWarehouses = resolvedWarehouses,
            existingWarehouseStocks = resolvedStocks,
            isEnglish = isEnglish
        )

        if (!isSubCommand && execResult.actionType == "QUESTION") {
            sessionContext = sessionContext.copy(
                pendingClarification = PendingClarificationState(
                    originalInput = expandedInput,
                    partialIntent = resolvedIntent,
                    promptQuestion = execResult.reply
                )
            )
        }
        return execResult
    }

    suspend fun executePreResolvedIntent(
        intent: ParsedAccountingIntent,
        rawInput: String,
        repository: AccountingRepository,
        existingParties: List<Party>,
        existingBoxes: List<CashBox>,
        existingCategories: List<ExpenseCategory> = emptyList(),
        existingCurrencies: List<AppCurrency> = emptyList(),
        activeMemories: List<AiMemoryFact> = emptyList(),
        existingProducts: List<Product> = emptyList(),
        existingWarehouses: List<Warehouse> = emptyList(),
        existingWarehouseStocks: List<WarehouseStock> = emptyList(),
        isEnglish: Boolean = false
    ): AssistantResult {
        val result = executePreResolvedIntentInternal(
            intent = intent,
            rawInput = rawInput,
            repository = repository,
            existingParties = existingParties,
            existingBoxes = existingBoxes,
            existingCategories = existingCategories,
            existingCurrencies = existingCurrencies,
            activeMemories = activeMemories,
            existingProducts = existingProducts,
            existingWarehouses = existingWarehouses,
            existingWarehouseStocks = existingWarehouseStocks,
            isEnglish = isEnglish
        )
        if (result.isSuccess && result.actionType !in listOf("CHAT", "QUESTION", "ERROR")) {
            sessionContext = SessionContextResolver.updateContext(sessionContext, intent, result.partyName)
        } else if (result.actionType == "REPORT") {
            sessionContext = SessionContextResolver.updateContext(sessionContext, intent, result.partyName)
                .copy(pendingClarification = null)
        }
        return result
    }

    private suspend fun executePreResolvedIntentInternal(
        intent: ParsedAccountingIntent,
        rawInput: String,
        repository: AccountingRepository,
        existingParties: List<Party>,
        existingBoxes: List<CashBox>,
        existingCategories: List<ExpenseCategory>,
        existingCurrencies: List<AppCurrency>,
        activeMemories: List<AiMemoryFact>,
        existingProducts: List<Product>,
        existingWarehouses: List<Warehouse>,
        existingWarehouseStocks: List<WarehouseStock>,
        isEnglish: Boolean = false
    ): AssistantResult {
        val trimmed = rawInput.trim()
        val resolvedProducts = existingProducts.ifEmpty { repository.getAllProductsList() }
        val resolvedWarehouses = existingWarehouses.ifEmpty { repository.getAllWarehousesList() }
        val resolvedStocks = existingWarehouseStocks.ifEmpty { repository.getAllWarehouseStocksList() }
        val defaultBox = existingBoxes.firstOrNull { it.isDefault } ?: repository.ensureDefaultCashBox()
        val defaultWarehouse = resolvedWarehouses.firstOrNull { it.isDefault } ?: repository.ensureDefaultWarehouse()
        val defaultCurrency = existingCurrencies.firstOrNull { it.isDefault } ?: repository.ensureDefaultCurrencies()
        val defaultCurrencySymbol = defaultCurrency.symbol.ifBlank { "ر.ي" }
        val categoryNames = existingCategories.map { it.name }
        val effectiveTimestamp = intent.transactionDateMillis ?: System.currentTimeMillis()
        val dateBadge = intent.transactionDateLabel?.let { " (بتاريخ $it)" } ?: ""

        // Handle auto-learning / memory recording if present
        var savedMemoryFact: AiMemoryFact? = null
        if (!intent.learnedMemoryFact.isNullOrBlank()) {
            val cat = try {
                if (!intent.learnedMemoryCategory.isNullOrBlank()) {
                    MemoryCategory.valueOf(intent.learnedMemoryCategory)
                } else {
                    MemoryCategory.GENERAL
                }
            } catch (e: Exception) {
                MemoryCategory.GENERAL
            }
            val key = intent.learnedMemoryKey?.ifBlank { null } ?: "معلومة محاسبية"
            val fact = intent.learnedMemoryFact

            // Check if already exists to avoid exact duplicates
            val isDuplicate = activeMemories.any { it.fact.equals(fact, ignoreCase = true) }
            if (!isDuplicate) {
                val newMemory = AiMemoryFact(
                    category = cat,
                    key = key,
                    fact = fact,
                    isAutoLearned = true,
                    isActive = true
                )
                val newId = repository.addAiMemory(newMemory)
                savedMemoryFact = newMemory.copy(id = newId)
            }
        }

        // 1. Explicit Memory Action
        if (intent.action == "REMEMBER") {
            return AssistantResult(
                reply = intent.replyMessage.ifBlank { "🧠 تم حفظ المعلومة بنجاح في ذاكرتي المحاسبية!" },
                isSuccess = true,
                learnedMemory = savedMemoryFact,
                actionType = "REMEMBER"
            )
        }

        // 2. Clarification Question from AI
        if (intent.action == "QUESTION") {
            return AssistantResult(
                reply = "❓ ${intent.replyMessage}",
                isSuccess = true,
                learnedMemory = savedMemoryFact,
                actionType = "QUESTION"
            )
        }

        // 3. Financial Advice vs Deterministic Balance/Summary Query
        if (intent.action == "ADVICE") {
            val replyText = intent.replyMessage.ifBlank {
                "💡 نصيحة محاسبية: حافظ على مطابقة الصندوق أسبوعياً ومراجعة ذمم العملاء المتأخرة بانتظام."
            }
            return AssistantResult(
                reply = replyText,
                isSuccess = true,
                learnedMemory = savedMemoryFact,
                actionType = "ADVICE"
            )
        }

        if (intent.action == "QUERY" || intent.action == "AUDIT" ||
            intent.action == "FINANCIAL_STATEMENTS" || intent.action == "TRIAL_BALANCE"
        ) {
            return executeRichReport(
                intent = intent,
                rawInput = trimmed,
                repository = repository,
                existingParties = existingParties,
                existingBoxes = existingBoxes,
                existingCategories = existingCategories,
                resolvedProducts = resolvedProducts,
                resolvedWarehouses = resolvedWarehouses,
                resolvedStocks = resolvedStocks,
                defaultCurrencySymbol = defaultCurrencySymbol,
                savedMemoryFact = savedMemoryFact,
                isEnglish = isEnglish
            )
        }

        // 3.2 Cash Box Reconciliation (تسوية ومطابقة الصندوق الفعلي)
        if (intent.action == "RECONCILE") {
            if (intent.hasExplicitQuantityOrAmount == false) {
                return AssistantResult(
                    reply = "⚠️ الرصيد الفعلي للصندوق مفقود لإتمام التسوية.",
                    isSuccess = false,
                    learnedMemory = savedMemoryFact,
                    actionType = "RECONCILE"
                )
            }
            val box = intent.cashBoxName?.takeIf { it.isNotBlank() }?.let { boxQ ->
                AccountingTaxonomy.findBestEntityMatch(boxQ, existingBoxes, allowContainerPrefixStrip = true) { it.name }
            } ?: defaultBox
            val actual = intent.amount
            val reconcileNote = BatchSchemaMapper.mergeNotes(intent.extraNotes) ?: "تسوية جرد فعلي عبر المساعد الذكي"
            val tx = repository.reconcileCashBox(box.id, actual, reconcileNote, timestamp = effectiveTimestamp)
            val replyMsg = if (tx != null) {
                "✅ تمت تسوية رصيد '${box.name}'$dateBadge بنجاح ليصبح مطابقاً للجرد الفعلي: ${currencyFormat.format(actual)} $defaultCurrencySymbol.\nتم إنشاء قيد التسوية وفروقات الجرد آلياً في دفتر اليومية."
            } else {
                "ℹ️ رصيد '${box.name}' مطابق بالفعل للجرد (${currencyFormat.format(box.balance)} $defaultCurrencySymbol) ولا يوجد أي فارق عجز أو فائض يحتاج لتسوية."
            }
            return AssistantResult(
                reply = replyMsg,
                executedTransaction = tx,
                isSuccess = true,
                learnedMemory = savedMemoryFact,
                actionType = "RECONCILE"
            )
        }

        // 3.31 Sales Invoices, Purchase Invoices, Warehouse Transfers, Stock Adjustments, Inventory Queries
        when (intent.action) {
            "SALE_INVOICE", "PURCHASE_INVOICE" -> {
                return SalesInventoryAssistantHelper.handleSaleOrPurchaseInvoice(
                    isSale = intent.action == "SALE_INVOICE",
                    intent = intent,
                    repository = repository,
                    existingParties = existingParties,
                    existingBoxes = existingBoxes,
                    existingProducts = resolvedProducts,
                    existingWarehouses = resolvedWarehouses,
                    defaultBox = defaultBox,
                    defaultWarehouse = defaultWarehouse,
                    defaultCurrencySymbol = defaultCurrencySymbol,
                    savedMemoryFact = savedMemoryFact,
                    fmt = currencyFormat,
                    isEnglish = isEnglish
                )
            }
            "WAREHOUSE_TRANSFER" -> {
                return SalesInventoryAssistantHelper.handleWarehouseTransfer(
                    intent = intent,
                    repository = repository,
                    existingProducts = resolvedProducts,
                    existingWarehouses = resolvedWarehouses,
                    defaultWarehouse = defaultWarehouse,
                    savedMemoryFact = savedMemoryFact,
                    fmt = currencyFormat
                )
            }
            "ADJUST_STOCK" -> {
                return SalesInventoryAssistantHelper.handleAdjustStock(
                    intent = intent,
                    repository = repository,
                    existingProducts = resolvedProducts,
                    existingWarehouses = resolvedWarehouses,
                    defaultWarehouse = defaultWarehouse,
                    savedMemoryFact = savedMemoryFact,
                    fmt = currencyFormat
                )
            }
            "INVENTORY_QUERY" -> {
                return executeRichReport(
                    intent = intent,
                    rawInput = trimmed,
                    repository = repository,
                    existingParties = existingParties,
                    existingBoxes = existingBoxes,
                    existingCategories = existingCategories,
                    resolvedProducts = resolvedProducts,
                    resolvedWarehouses = resolvedWarehouses,
                    resolvedStocks = resolvedStocks,
                    defaultCurrencySymbol = defaultCurrencySymbol,
                    savedMemoryFact = savedMemoryFact,
                    isEnglish = isEnglish
                )
            }
        }

        // 3.4 Entity Management (Add / Update / Delete Parties, Cash Boxes, Expense Categories, Transfers, Currencies, Products, Warehouses, Transactions)
        val isEntityAction = intent.action == "MANAGE_ENTITY" ||
                !intent.entityOperation.isNullOrBlank() ||
                intent.action in listOf(
                    "ADD_PARTY", "UPDATE_PARTY", "DELETE_PARTY",
                    "ADD_CASH_BOX", "UPDATE_CASH_BOX", "DELETE_CASH_BOX", "TRANSFER_CASH",
                    "ADD_EXPENSE_CATEGORY", "UPDATE_EXPENSE_CATEGORY", "DELETE_EXPENSE_CATEGORY",
                    "SET_DEFAULT_CURRENCY", "ADD_CURRENCY", "DELETE_TRANSACTION",
                    "ADD_PRODUCT", "UPDATE_PRODUCT", "DELETE_PRODUCT",
                    "ADD_WAREHOUSE", "UPDATE_WAREHOUSE", "DELETE_WAREHOUSE", "SET_DEFAULT_WAREHOUSE",
                    "PIN_SESSION_WAREHOUSE", "PIN_SESSION_CASH_BOX", "UNPIN_SESSION_CONTEXT"
                )

        if (isEntityAction) {
            val op = (intent.entityOperation ?: intent.action).uppercase()
            when (op) {
                "PIN_SESSION_WAREHOUSE" -> {
                    val targetWh = intent.warehouseName?.takeIf { it.isNotBlank() }?.let { wq ->
                        AccountingTaxonomy.findBestEntityMatch(wq, resolvedWarehouses, allowContainerPrefixStrip = true) { it.name }?.name ?: wq
                    } ?: defaultWarehouse.name
                    return AssistantResult(
                        reply = if (isEnglish) "📌 Pinned **$targetWh** as the active warehouse for this session."
                        else "📌 تم اعتماد وتثبيت **$targetWh** كمخزن رئيسي لهذه الجلسة.",
                        isSuccess = true,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                }
                "PIN_SESSION_CASH_BOX" -> {
                    val targetBox = intent.cashBoxName?.takeIf { it.isNotBlank() }?.let { bq ->
                        AccountingTaxonomy.findBestEntityMatch(bq, existingBoxes, allowContainerPrefixStrip = true) { it.name }?.name ?: bq
                    } ?: defaultBox.name
                    return AssistantResult(
                        reply = if (isEnglish) "📌 Pinned **$targetBox** as the active cash box for this session."
                        else "📌 تم اعتماد وتثبيت **$targetBox** كصندوق/حساب افتراضي لهذه الجلسة.",
                        isSuccess = true,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                }
                "UNPIN_SESSION_CONTEXT" -> {
                    return AssistantResult(
                        reply = if (isEnglish) "🔓 Session warehouse and cash box pins cleared."
                        else "🔓 تم إلغاء تثبيت المخزن والصندوق للجلسة والعودة للإعدادات الافتراضية.",
                        isSuccess = true,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                }
            }
            SalesInventoryAssistantHelper.handleProductOrWarehouseEntityOp(
                op = op,
                intent = intent,
                repository = repository,
                existingProducts = resolvedProducts,
                existingWarehouses = resolvedWarehouses,
                defaultWarehouse = defaultWarehouse,
                defaultCurrencySymbol = defaultCurrencySymbol,
                savedMemoryFact = savedMemoryFact,
                fmt = currencyFormat
            )?.let { return it }
            when {
                op in listOf("DELETE_TRANSACTION", "REVERT_TRANSACTION", "DELETE_LAST_TRANSACTION", "CANCEL_TRANSACTION") -> {
                    val allTx = repository.getAllTransactionsList()
                    val lastTx = allTx.maxByOrNull { it.timestamp }
                    if (lastTx != null) {
                        repository.deleteTransaction(lastTx)
                        return AssistantResult(
                            reply = "🗑️ تم إلغاء وحذف آخر عملية مالية بنجاح:\n• البيان: ${lastTx.description}\n• المبلغ: ${currencyFormat.format(lastTx.amount)} ${lastTx.currency}\n• تم إعادة ضبط أرصدة الصناديق والأطراف المرتبطة بها تلقائياً.",
                            isSuccess = true,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    } else {
                        return AssistantResult(
                            reply = "⚠️ لا توجد أي عمليات مالية مسجلة في السجل لحذفها.",
                            isSuccess = false,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    }
                }

                op in listOf("ADD_PARTY", "ADD_CUSTOMER", "ADD_SUPPLIER", "NEW_PARTY", "CREATE_PARTY", "NEW_CUSTOMER", "NEW_SUPPLIER") -> {
                    val pName = BatchSchemaMapper.cleanNonPlaceholder(intent.partyName)
                    if (pName == null) {
                        return AssistantResult(
                            reply = "⚠️ اسم العميل أو المورد مطلوب ولا يمكن إنشاء طرف باسم وهمي.",
                            isSuccess = false,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    }
                    val pType = intent.partyType ?: when {
                        op.contains("SUPPLIER") -> PartyType.SUPPLIER
                        op.contains("CUSTOMER") -> PartyType.CUSTOMER
                        else -> null
                    }
                    if (pType == null) {
                        return AssistantResult(
                            reply = "⚠️ يرجى تحديد نوع الطرف '$pName' (عميل أم مورد؟).",
                            isSuccess = false,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    }
                    val phone = intent.partyPhone?.trim() ?: ""
                    val initBal = intent.initialBalance
                    val preservedNotes = BatchSchemaMapper.mergeNotes(intent.extraNotes).orEmpty()
                    val existing = AccountingTaxonomy.findStrictEntityMatch(pName, existingParties, relaxAlPrefix = true) { it.name }
                    if (existing != null) {
                        return AssistantResult(
                            reply = "⚠️ الطرف '${existing.name}' موجود بالفعل في سجلاتك كرصيد: ${currencyFormat.format(existing.balance)} $defaultCurrencySymbol.",
                            isSuccess = true,
                            partyName = existing.name,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    }
                    val newParty = Party(
                        name = pName,
                        type = pType,
                        phone = phone,
                        balance = 0.0,
                        notes = preservedNotes,
                        createdAt = effectiveTimestamp
                    )
                    val partyId = repository.addParty(newParty)
                    var openingTx: TransactionRecord? = null
                    if (initBal > 0.001) {
                        val txToInsert = TransactionRecord(
                            type = if (pType == PartyType.CUSTOMER) TransactionType.CUSTOMER_NEW_DEBIT else TransactionType.SUPPLIER_NEW_CREDIT,
                            amount = initBal,
                            partyId = partyId,
                            currency = defaultCurrencySymbol,
                            description = BatchSchemaMapper.mergeNotes("رصيد افتتاحي: $pName", preservedNotes) ?: "رصيد افتتاحي: $pName",
                            timestamp = effectiveTimestamp,
                            isAiGenerated = true
                        )
                        val txId = repository.recordTransaction(txToInsert)
                        openingTx = txToInsert.copy(id = txId)
                    }
                    val role = if (pType == PartyType.CUSTOMER) "العميل" else "المورد"
                    val phoneText = if (phone.isNotBlank()) " ورقم الهاتف ($phone)" else ""
                    val balText = if (initBal != 0.0) " وبرصيد افتتاحي ${currencyFormat.format(initBal)} $defaultCurrencySymbol" else ""
                    val notesBadge = if (preservedNotes.isNotBlank()) "\n📝 الملاحظات المحفوظة: $preservedNotes" else ""
                    return AssistantResult(
                        reply = "✅ تم إضافة $role الجديد **$pName** بنجاح$phoneText$balText$dateBadge.$notesBadge",
                        executedTransaction = openingTx,
                        isSuccess = true,
                        partyName = pName,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                }

                op in listOf("UPDATE_PARTY", "EDIT_PARTY", "UPDATE_CUSTOMER", "UPDATE_SUPPLIER", "EDIT_CUSTOMER", "EDIT_SUPPLIER") -> {
                    val pName = intent.partyName?.trim() ?: ""
                    val matchedParty = AccountingTaxonomy.findBestEntityMatch(pName, existingParties) { it.name }
                    if (matchedParty != null) {
                        val newPhone = intent.partyPhone?.takeIf { it.isNotBlank() } ?: matchedParty.phone
                        val newName = intent.newName?.takeIf { it.isNotBlank() } ?: matchedParty.name
                        val mergedNotes = BatchSchemaMapper.mergeNotes(matchedParty.notes, intent.extraNotes).orEmpty()
                        val updatedParty = matchedParty.copy(
                            name = newName,
                            phone = newPhone,
                            notes = mergedNotes
                        )
                        repository.updateParty(updatedParty)
                        if (intent.amount > 0 || intent.initialBalance > 0) {
                            val newBal = if (intent.amount > 0) intent.amount else intent.initialBalance
                            repository.setPartyBalance(matchedParty.id, newBal)
                        }
                        val role = if (matchedParty.type == PartyType.CUSTOMER) "العميل" else "المورد"
                        return AssistantResult(
                            reply = "✅ تم تحديث بيانات $role **${matchedParty.name}** بنجاح.",
                            isSuccess = true,
                            partyName = newName,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    } else {
                        return AssistantResult(
                            reply = "⚠️ لم أجد عميلاً أو مورداً مطابقاً للاسم '$pName' لتعديله.",
                            isSuccess = false,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    }
                }

                op in listOf("DELETE_PARTY", "REMOVE_PARTY", "DELETE_CUSTOMER", "DELETE_SUPPLIER") -> {
                    val pName = intent.partyName?.trim() ?: ""
                    val matchedParty = AccountingTaxonomy.findBestEntityMatch(pName, existingParties) { it.name }
                    if (matchedParty != null) {
                        repository.deleteParty(matchedParty)
                        val role = if (matchedParty.type == PartyType.CUSTOMER) "العميل" else "المورد"
                        return AssistantResult(
                            reply = "🗑️ تم حذف $role **${matchedParty.name}** من النظام وسجل الحسابات بنجاح.",
                            isSuccess = true,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    } else {
                        return AssistantResult(
                            reply = "⚠️ لم يتم العثور على طرف بهذا الاسم لحذفه.",
                            isSuccess = false,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    }
                }

                op in listOf("ADD_CASH_BOX", "ADD_BOX", "ADD_BANK", "NEW_CASH_BOX", "NEW_BANK") -> {
                    val boxName = BatchSchemaMapper.cleanNonPlaceholder(intent.cashBoxName)
                    if (boxName == null) {
                        return AssistantResult(
                            reply = "⚠️ اسم الصندوق أو الحساب البنكي مطلوب لإنشائه.",
                            isSuccess = false,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    }
                    val initBal = if (intent.amount > 0.0) intent.amount else intent.initialBalance
                    val preservedNote = BatchSchemaMapper.mergeNotes(intent.extraNotes).orEmpty()
                    val existing = AccountingTaxonomy.findStrictEntityMatch(boxName, existingBoxes, relaxAlPrefix = true) { it.name }
                    if (existing != null) {
                        return AssistantResult(
                            reply = "⚠️ الصندوق أو الحساب البنكي '${existing.name}' موجود مسبقاً برصيد ${currencyFormat.format(existing.balance)} $defaultCurrencySymbol.",
                            isSuccess = true,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    }
                    val newBox = CashBox(
                        name = boxName,
                        balance = 0.0,
                        isDefault = false,
                        note = preservedNote,
                        createdAt = effectiveTimestamp
                    )
                    val boxId = repository.addCashBox(newBox)
                    var openingTx: TransactionRecord? = null
                    if (initBal > 0.001) {
                        val txToInsert = TransactionRecord(
                            type = TransactionType.INCOME,
                            amount = initBal,
                            cashBoxId = boxId,
                            currency = defaultCurrencySymbol,
                            description = BatchSchemaMapper.mergeNotes("رصيد افتتاحي للصندوق: $boxName", preservedNote) ?: "رصيد افتتاحي للصندوق: $boxName",
                            timestamp = effectiveTimestamp,
                            isAiGenerated = true
                        )
                        val txId = repository.recordTransaction(txToInsert)
                        openingTx = txToInsert.copy(id = txId)
                    }
                    val notesBadge = if (preservedNote.isNotBlank()) "\n📝 الملاحظات المحفوظة: $preservedNote" else ""
                    return AssistantResult(
                        reply = "✅ تم إنشاء الصندوق/الحساب البنكي الجديد **$boxName** برصيد ${currencyFormat.format(initBal)} $defaultCurrencySymbol$dateBadge بنجاح.$notesBadge",
                        executedTransaction = openingTx,
                        isSuccess = true,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                }

                op in listOf("UPDATE_CASH_BOX", "EDIT_CASH_BOX", "EDIT_BOX", "UPDATE_BOX") -> {
                    val boxName = intent.cashBoxName?.trim() ?: ""
                    val matchedBox = AccountingTaxonomy.findBestEntityMatch(boxName, existingBoxes, allowContainerPrefixStrip = true) { it.name }
                    if (matchedBox != null) {
                        if (intent.amount > 0) {
                            repository.setCashBoxBalance(matchedBox.id, intent.amount)
                        }
                        val mergedNote = BatchSchemaMapper.mergeNotes(matchedBox.note, intent.extraNotes).orEmpty()
                        val updatedName = intent.newName?.takeIf { it.isNotBlank() } ?: matchedBox.name
                        if (updatedName != matchedBox.name || mergedNote != matchedBox.note) {
                            repository.updateCashBox(matchedBox.copy(name = updatedName, note = mergedNote))
                        }
                        return AssistantResult(
                            reply = "✅ تم تحديث بيانات الصندوق **${matchedBox.name}** بنجاح.",
                            isSuccess = true,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    } else {
                        return AssistantResult(
                            reply = "⚠️ لم أجد صندوقاً بهذا الاسم لتعديله.",
                            isSuccess = false,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    }
                }

                op in listOf("DELETE_CASH_BOX", "REMOVE_CASH_BOX", "DELETE_BOX", "DELETE_BANK") -> {
                    val boxName = intent.cashBoxName?.trim() ?: ""
                    val matchedBox = AccountingTaxonomy.findBestEntityMatch(boxName, existingBoxes, allowContainerPrefixStrip = true) { it.name }
                    if (matchedBox != null) {
                        if (matchedBox.isDefault) {
                            return AssistantResult(
                                reply = "⚠️ لا يمكن حذف الصندوق الافتراضي الرئيسي للنظام.",
                                isSuccess = false,
                                learnedMemory = savedMemoryFact,
                                actionType = "MANAGE_ENTITY"
                            )
                        }
                        repository.deleteCashBox(matchedBox)
                        return AssistantResult(
                            reply = "🗑️ تم حذف الصندوق **${matchedBox.name}** بنجاح.",
                            isSuccess = true,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    } else {
                        return AssistantResult(
                            reply = "⚠️ لم أجد الصندوق المطلوب لحذفه.",
                            isSuccess = false,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    }
                }

                op in listOf("TRANSFER_CASH", "TRANSFER") -> {
                    if (intent.amount <= 0.0 || intent.hasExplicitQuantityOrAmount == false) {
                        return AssistantResult(
                            reply = "⚠️ مبلغ التحويل النقدي مطلوب ويجب أن يكون أكبر من صفر.",
                            isSuccess = false,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    }
                    val srcName = intent.cashBoxName?.trim() ?: ""
                    val dstName = intent.targetCashBoxName?.trim() ?: ""
                    val srcBox = AccountingTaxonomy.findBestEntityMatch(srcName, existingBoxes, allowContainerPrefixStrip = true) { it.name } ?: defaultBox
                    val dstBox = AccountingTaxonomy.findBestEntityMatch(dstName, existingBoxes, allowContainerPrefixStrip = true) { it.name }
                    if (dstBox == null) {
                        return AssistantResult(
                            reply = "⚠️ يرجى تحديد الصندوق أو الحساب البنكي المحول إليه بشكل واضح.",
                            isSuccess = false,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    }
                    if (srcBox.id == dstBox.id) {
                        return AssistantResult(
                            reply = "⚠️ لا يمكن التحويل لنفس الصندوق.",
                            isSuccess = false,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    }
                    val mergedDesc = BatchSchemaMapper.mergeNotes(
                        intent.description.ifBlank { "تحويل نقدي من ${srcBox.name} إلى ${dstBox.name}" },
                        intent.extraNotes
                    ) ?: "تحويل نقدي من ${srcBox.name} إلى ${dstBox.name}"
                    val tx = TransactionRecord(
                        type = TransactionType.TRANSFER,
                        amount = intent.amount,
                        cashBoxId = srcBox.id,
                        targetCashBoxId = dstBox.id,
                        description = mergedDesc,
                        currency = defaultCurrencySymbol,
                        timestamp = effectiveTimestamp,
                        isAiGenerated = true,
                        referenceNumber = ReferenceNumberUtils.normalizeReference(intent.referenceNumber)
                    )
                    val txId = repository.recordTransaction(tx)
                    return AssistantResult(
                        reply = "🔄 تم تحويل ${currencyFormat.format(intent.amount)} $defaultCurrencySymbol بنجاح من **${srcBox.name}** إلى **${dstBox.name}**$dateBadge.",
                        executedTransaction = tx.copy(id = txId),
                        isSuccess = true,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                }

                op in listOf("ADD_EXPENSE_CATEGORY", "ADD_CATEGORY", "CREATE_CATEGORY", "NEW_CATEGORY") -> {
                    val catName = BatchSchemaMapper.cleanNonPlaceholder(intent.category)
                        ?: BatchSchemaMapper.cleanNonPlaceholder(intent.newName)
                    if (catName == null) {
                        return AssistantResult(
                            reply = "⚠️ اسم بند/تصنيف المصروف مطلوب ولا توجد قيمة بديلة له.",
                            isSuccess = false,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    }
                    val preservedNote = BatchSchemaMapper.mergeNotes(intent.extraNotes) ?: "تم إنشاؤه عبر محاسب AI"
                    val budgetAmt = intent.monthlyBudget ?: 0.0
                    val existing = AccountingTaxonomy.findStrictEntityMatch(catName, existingCategories, relaxAlPrefix = true) { it.name }
                    if (existing != null) {
                        return AssistantResult(
                            reply = "⚠️ بند المصروف '${existing.name}' مسجل بالفعل في التصنيفات.",
                            isSuccess = true,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    }
                    val newCategory = ExpenseCategory(
                        name = catName,
                        iconTag = "receipt",
                        monthlyBudget = budgetAmt,
                        note = preservedNote
                    )
                    repository.addExpenseCategory(newCategory)
                    val budgetText = if (budgetAmt > 0.0) " بميزانية شهرية ${currencyFormat.format(budgetAmt)} $defaultCurrencySymbol" else ""
                    val notesBadge = if (!intent.extraNotes.isNullOrBlank()) "\n📝 الملاحظات المحفوظة: ${intent.extraNotes}" else ""
                    return AssistantResult(
                        reply = "✅ تم إضافة تصنيف وبند المصروفات الجديد **$catName**$budgetText بنجاح.$notesBadge",
                        isSuccess = true,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                }

                op in listOf("UPDATE_EXPENSE_CATEGORY", "EDIT_EXPENSE_CATEGORY", "UPDATE_CATEGORY", "RENAME_CATEGORY") -> {
                    val catName = intent.category.trim()
                    val matched = AccountingTaxonomy.findBestEntityMatch(catName, existingCategories) { it.name }
                    if (matched != null) {
                        val newName = intent.newName?.trim()?.takeIf { it.isNotBlank() } ?: matched.name
                        val updatedBudget = intent.monthlyBudget ?: matched.monthlyBudget
                        val mergedNote = BatchSchemaMapper.mergeNotes(matched.note, intent.extraNotes) ?: matched.note
                        repository.updateExpenseCategory(
                            matched.copy(
                                name = newName,
                                monthlyBudget = updatedBudget,
                                note = mergedNote
                            )
                        )
                        return AssistantResult(
                            reply = "✅ تم تحديث بند المصروف إلى **$newName** بنجاح.",
                            isSuccess = true,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    } else {
                        return AssistantResult(
                            reply = "⚠️ لم أجد بند مصروف بهذا الاسم لتعديله.",
                            isSuccess = false,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    }
                }

                op in listOf("DELETE_EXPENSE_CATEGORY", "DELETE_CATEGORY", "REMOVE_CATEGORY") -> {
                    val catName = intent.category.trim()
                    val matched = AccountingTaxonomy.findBestEntityMatch(catName, existingCategories) { it.name }
                    if (matched != null) {
                        repository.deleteExpenseCategory(matched)
                        return AssistantResult(
                            reply = "🗑️ تم حذف بند المصروف **${matched.name}** بنجاح.",
                            isSuccess = true,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    } else {
                        return AssistantResult(
                            reply = "⚠️ لم أجد بند مصروف بهذا الاسم لحذفه.",
                            isSuccess = false,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    }
                }

                op in listOf("ADD_CURRENCY", "NEW_CURRENCY") -> {
                    val currName = intent.currency.trim().ifBlank { "عملة جديدة" }
                    val newCurr = AppCurrency(
                        code = currName.take(3).uppercase(),
                        name = currName,
                        symbol = currName.take(3),
                        exchangeRate = 1.0,
                        isDefault = false
                    )
                    repository.addCurrency(newCurr)
                    return AssistantResult(
                        reply = "💱 تم إضافة العملة الجديدة **$currName** بنجاح.",
                        isSuccess = true,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                }

                op in listOf("SET_DEFAULT_CURRENCY", "CHANGE_CURRENCY") -> {
                    val currName = intent.currency.trim()
                    val matched = existingCurrencies.firstOrNull {
                        it.name.contains(currName, ignoreCase = true) ||
                        it.code.equals(currName, ignoreCase = true) ||
                        it.symbol.equals(currName, ignoreCase = true)
                    }
                    if (matched != null) {
                        repository.setDefaultCurrency(matched.id)
                        return AssistantResult(
                            reply = "💱 تم تعيين **${matched.name} (${matched.symbol})** كعملة افتراضية أساسية للتطبيق بنجاح.",
                            isSuccess = true,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    } else {
                        return AssistantResult(
                            reply = "⚠️ لم أجد عملة مطابقة لـ '$currName' في قائمة العملات المتاحة.",
                            isSuccess = false,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    }
                }

                else -> {
                    return AssistantResult(
                        reply = "⚠️ لم أتمكن من تحديد تفاصيل الكيان المراد إدارته بدقة. يمكنك مثلاً إخباري: 'أضف عميل ماجد رقمه 0501234567' أو 'عدل رصيد العميل ماجد إلى 500' أو 'أضف بنك الراجحي برصيد 5000' أو 'احذف آخر عملية'.",
                        isSuccess = false,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                }
            }
        }

        // 3.5 Deterministic In-Chat Rich Reports Engine
        if (intent.action == "REPORT") {
            return executeRichReport(
                intent = intent,
                rawInput = trimmed,
                repository = repository,
                existingParties = existingParties,
                existingBoxes = existingBoxes,
                existingCategories = existingCategories,
                resolvedProducts = resolvedProducts,
                resolvedWarehouses = resolvedWarehouses,
                resolvedStocks = resolvedStocks,
                defaultCurrencySymbol = defaultCurrencySymbol,
                savedMemoryFact = savedMemoryFact,
                isEnglish = isEnglish
            )
        }

        // 4. Executable Transaction
        if (intent.transactionType != null) {
            if (intent.amount <= 0 || intent.hasExplicitQuantityOrAmount == false) {
                return AssistantResult(
                    reply = "⚠️ مبلغ العملية مفقود أو يساوي صفر. يرجى تحديد مبلغ صحيح.",
                    isSuccess = false,
                    learnedMemory = savedMemoryFact,
                    actionType = "TRANSACTION"
                )
            }

            val requiresParty = intent.transactionType in setOf(
                TransactionType.CUSTOMER_RECEIPT,
                TransactionType.SUPPLIER_PAYMENT,
                TransactionType.CUSTOMER_NEW_DEBIT,
                TransactionType.SUPPLIER_NEW_CREDIT
            )
            val cleanedPartyName = BatchSchemaMapper.cleanNonPlaceholder(intent.partyName)
            if (requiresParty && cleanedPartyName == null) {
                return AssistantResult(
                    reply = "⚠️ اسم العميل أو المورد مطلوب لتنفيذ هذا السند (لا يُسمح باستخدام اسم افتراضي وهمي).",
                    isSuccess = false,
                    learnedMemory = savedMemoryFact,
                    actionType = "TRANSACTION"
                )
            }

            val chosenBox = if (!intent.cashBoxName.isNullOrBlank()) {
                AccountingTaxonomy.findBestEntityMatch(intent.cashBoxName, existingBoxes, allowContainerPrefixStrip = true) { it.name }
                    ?: repository.findOrCreateCashBox(intent.cashBoxName)
            } else {
                defaultBox
            }

            // Find or create party if applicable
            var matchedParty: Party? = null
            if (cleanedPartyName != null) {
                val partyType = intent.partyType ?: when (intent.transactionType) {
                    TransactionType.CUSTOMER_RECEIPT, TransactionType.CUSTOMER_NEW_DEBIT -> PartyType.CUSTOMER
                    TransactionType.SUPPLIER_PAYMENT, TransactionType.SUPPLIER_NEW_CREDIT -> PartyType.SUPPLIER
                    else -> PartyType.CUSTOMER
                }
                matchedParty = AccountingTaxonomy.findBestEntityMatch(cleanedPartyName, existingParties) { it.name }
                    ?: repository.findOrCreateParty(cleanedPartyName, partyType)
            }

            // Target cash box for transfers
            var targetBox: CashBox? = null
            if (intent.transactionType == TransactionType.TRANSFER) {
                val cleanedTarget = BatchSchemaMapper.cleanNonPlaceholder(intent.targetCashBoxName)
                if (cleanedTarget == null) {
                    return AssistantResult(
                        reply = "⚠️ يرجى تحديد الصندوق المستلم لإتمام التحويل النقدي.",
                        isSuccess = false,
                        learnedMemory = savedMemoryFact,
                        actionType = "TRANSACTION"
                    )
                }
                targetBox = AccountingTaxonomy.findBestEntityMatch(cleanedTarget, existingBoxes, allowContainerPrefixStrip = true) { it.name }
                    ?: repository.findOrCreateCashBox(cleanedTarget)
            }

            val finalCategory = if (intent.transactionType == TransactionType.EXPENSE) {
                if (intent.category.isNotBlank()) intent.category
                else LocalAccountingNLP.predictCategory(intent.description.ifBlank { trimmed }, categoryNames)
            } else {
                intent.category
            }

            val finalCurrency = intent.currency.ifBlank { defaultCurrencySymbol }
            val normalizedRef = ReferenceNumberUtils.normalizeReference(intent.referenceNumber)
            val mergedDesc = BatchSchemaMapper.mergeNotes(
                intent.description.ifBlank { intent.transactionType.displayTitle(isEnglish) },
                intent.extraNotes
            ) ?: intent.transactionType.displayTitle(isEnglish)

            val tx = TransactionRecord(
                type = intent.transactionType,
                amount = intent.amount,
                cashBoxId = chosenBox.id,
                targetCashBoxId = targetBox?.id,
                partyId = matchedParty?.id,
                category = finalCategory,
                currency = finalCurrency,
                description = mergedDesc,
                timestamp = effectiveTimestamp,
                isAiGenerated = true,
                referenceNumber = normalizedRef
            )

            val savedTxId = repository.recordTransaction(tx)

            val baseReply = if (intent.replyMessage.isNotBlank()) {
                intent.replyMessage
            } else {
                if (isEnglish) {
                    val catInfo = if (finalCategory.isNotBlank()) " [$finalCategory]" else ""
                    "Recorded ${intent.transactionType.displayTitle(true)} of ${currencyFormat.format(intent.amount)} $finalCurrency$catInfo in (${chosenBox.name})."
                } else {
                    val catInfo = if (finalCategory.isNotBlank()) " في بند [$finalCategory]" else ""
                    "تم تسجيل عملية ${intent.transactionType.titleAr} بمبلغ ${currencyFormat.format(intent.amount)} $finalCurrency$catInfo في (${chosenBox.name}) بنجاح."
                }
            }
            val refAppend = if (normalizedRef.isNotBlank()) {
                if (isEnglish) " • Ref #: $normalizedRef" else " • المرجع: $normalizedRef"
            } else ""
            val dateAppend = if (intent.transactionDateLabel != null && !baseReply.contains(intent.transactionDateLabel)) {
                if (isEnglish) " • Date: ${intent.transactionDateLabel}" else " • التاريخ: ${intent.transactionDateLabel}"
            } else ""

            val memoryAppend = if (savedMemoryFact != null) {
                if (isEnglish) "\n💡 (Saved to memory: ${savedMemoryFact.fact})"
                else "\n💡 (تم حفظ معلومة جديدة في الذاكرة: ${savedMemoryFact.fact})"
            } else ""

            return AssistantResult(
                reply = "✅ $baseReply$refAppend$dateAppend$memoryAppend",
                executedTransaction = tx.copy(id = savedTxId),
                partyName = matchedParty?.name,
                isSuccess = true,
                learnedMemory = savedMemoryFact,
                actionType = "TRANSACTION"
            )
        }

        // 5. General Chat / Help
        val defaultHelp = if (isEnglish) {
            "Welcome! I am your Smart AI Accountant.\nTry: 'Received 500 from Ahmed ref 105', 'Sold 5 coffee to Khalid at 85 ref INV-9', or 'Show receipt vouchers sorted by reference'."
        } else {
            "أهلاً بك! أنا محاسبك الذكي المتطور.\nأفهم حديثك المالي بالنص أو الصوت، وأتذكر تفضيلاتك وقواعدك المالية بدقة. جرب مثلاً: 'استلمت 500 من محمد مرجع 105' أو 'سندات القبض مرتبة حسب رقم المرجع'."
        }
        val reply = intent.replyMessage.ifBlank { defaultHelp }

        return AssistantResult(
            reply = reply,
            isSuccess = true,
            learnedMemory = savedMemoryFact,
            actionType = intent.action.ifBlank { "CHAT" }
        )
    }

    private suspend fun processBatchInternal(
        fullPrompt: String,
        repository: AccountingRepository,
        existingParties: List<Party>,
        existingBoxes: List<CashBox>,
        existingCategories: List<ExpenseCategory>,
        existingCurrencies: List<AppCurrency>,
        activeMemories: List<AiMemoryFact>,
        existingProducts: List<Product>,
        existingWarehouses: List<Warehouse>,
        existingWarehouseStocks: List<WarehouseStock> = emptyList(),
        isEnglish: Boolean = false
    ): AssistantResult {
        val resolvedProducts = existingProducts.ifEmpty { repository.getAllProductsList() }
        val resolvedWarehouses = existingWarehouses.ifEmpty { repository.getAllWarehousesList() }
        val resolvedStocks = existingWarehouseStocks.ifEmpty { repository.getAllWarehouseStocksList() }
        val defaultBox = existingBoxes.firstOrNull { it.isDefault } ?: repository.ensureDefaultCashBox()
        val defaultWarehouse = resolvedWarehouses.firstOrNull { it.isDefault } ?: repository.ensureDefaultWarehouse()
        val defaultCurrency = existingCurrencies.firstOrNull { it.isDefault } ?: repository.ensureDefaultCurrencies()
        val defaultCurrencySymbol = defaultCurrency.symbol.ifBlank { "ر.ي" }
        val categoryNames = existingCategories.map { it.name }

        val preprocessed = commandPreprocessor.processPrompt(
            userPrompt = fullPrompt,
            existingParties = existingParties.map { it.name },
            existingCashBoxes = existingBoxes.map { it.name },
            availableExpenseCategories = categoryNames,
            defaultCashBoxName = defaultBox.name,
            defaultCurrencySymbol = defaultCurrencySymbol,
            existingProducts = resolvedProducts.map { it.name },
            existingWarehouses = resolvedWarehouses.map { it.name },
            defaultWarehouseName = defaultWarehouse.name,
            initialSessionContext = sessionContext,
            activeMemories = activeMemories
        )

        if (preprocessed.atomizedCommands.isEmpty()) {
            return AssistantResult(
                reply = "⚠️ لم يتم استخراج أي عمليات واضحة من النص.",
                isSuccess = false,
                actionType = "CHAT"
            )
        }

        // Build full BatchCommandItem list & run single-pass BatchConflictAnalyzer + BatchInternalVerifier
        val (verifiedItems, verificationReport) = com.example.domain.BatchCommandsEngine.buildAndVerifyBatchItemsFromPreprocessed(
            preprocessed = preprocessed,
            defaultCurrencySymbol = defaultCurrencySymbol,
            defaultCashBoxName = defaultBox.name,
            availableCategories = categoryNames,
            products = resolvedProducts,
            warehouses = resolvedWarehouses,
            warehouseStocks = resolvedStocks,
            cashBoxes = existingBoxes,
            parties = existingParties
        )

        val allBlockedByVerifier = verifiedItems.isNotEmpty() && verifiedItems.all { it.hasBlockingWarning }
        if (allBlockedByVerifier) {
            val blockedItems = verifiedItems.map { item ->
                val reasons = item.warnings
                    .filter { it.severity == com.example.domain.ConflictSeverity.CRITICAL }
                    .joinToString(" | ") { it.message }
                item.copy(
                    status = com.example.domain.BatchCommandStatus.FAILED,
                    isLeftUnexecutedForReview = true,
                    executionMessage = "🚫 تم الحظر في طبقة التحقق الداخلي: $reasons"
                )
            }
            val blockReply = buildString {
                append("🛡️ **تم إيقاف الحزمة في طبقة التحقق الداخلي قبل التنفيذ (${verificationReport.blockedCount} تعارض/خطأ مانع):**\n")
                if (verificationReport.interCommandConflicts.isNotEmpty()) {
                    append("⛔ **التعارضات المنطقية بين العمليات:**\n")
                    verificationReport.interCommandConflicts.forEach { c -> append("• ${c.message}\n") }
                }
                append("\n")
                blockedItems.forEachIndexed { idx, item ->
                    append("⏸ ${idx + 1}. **${item.rawText}**\n   └ ${item.executionMessage}\n\n")
                }
                append("يمكنك **التعديل أو التجاوز أو الحذف** من زر **«مراجعة غير المنفذ (تعديل / تجاوز / حذف)»** أدناه.")
            }.trim()

            return AssistantResult(
                reply = blockReply,
                isSuccess = false,
                actionType = "VERIFICATION_BLOCKED",
                batchItems = blockedItems,
                verificationReport = verificationReport
            )
        }

        val summary = com.example.domain.BatchCommandsEngine.executeBatch(
            items = verifiedItems,
            assistant = this,
            repository = repository,
            parties = existingParties,
            cashBoxes = existingBoxes,
            expenseCategories = existingCategories,
            currencies = existingCurrencies,
            currencySymbol = defaultCurrencySymbol,
            retryFailedOnly = false,
            enforceInternalVerification = true,
            onProgress = { _, _, _ -> }
        )

        val lastCreatedTxId = summary.executedItemResults
            .lastOrNull { it.status == com.example.domain.BatchCommandStatus.SUCCESS && it.createdTransactionId != null }
            ?.createdTransactionId
        val lastTx = if (lastCreatedTxId != null) {
            repository.getAllTransactionsList().firstOrNull { it.id == lastCreatedTxId }
        } else null

        val importantWarnings = (
            verificationReport.interCommandConflicts.map { "• ${it.message}" } +
                summary.executedItemResults
                    .flatMap { item ->
                        item.warnings
                            .filter { it.severity != com.example.domain.ConflictSeverity.INFO }
                            .map { w -> "• [${item.rawText}]: ${w.message}" }
                    }
            ).distinct()

        val sb = StringBuilder()
        val reviewCount = summary.returnedForReviewItems.size
        sb.append("⚡ **تم تنفيذ الحزمة (${summary.totalCommands} أوامر | تغطية الأسطر: ${preprocessed.coveredSourceLines}/${preprocessed.totalSourceLines} | ✅ منفذ: ${summary.successfulCount} | ⏸️ للمراجعة بلا تنفيذ: $reviewCount):**\n")
        sb.append("${verificationReport.summaryMessage}\n")
        if (preprocessed.globalDirectives.isNotEmpty()) {
            sb.append("🧠 السياق المطبق: ${preprocessed.globalDirectives.joinToString(" • ")}\n")
        }
        if (importantWarnings.isNotEmpty()) {
            sb.append("⚠️ **ملاحظات التحقق الداخلي:**\n")
            importantWarnings.forEach { sb.append("$it\n") }
        }
        sb.append("\n")

        val succeededItems = summary.executedItemResults.filter { it.status == com.example.domain.BatchCommandStatus.SUCCESS }
        if (succeededItems.isNotEmpty()) {
            sb.append("✅ **الأوامر المنفذة بنجاح (${succeededItems.size}):**\n")
            succeededItems.forEachIndexed { index, item ->
                val msg = item.executionMessage?.replace("\n", " | ") ?: ""
                sb.append("✔ ${index + 1}. **${item.rawText}**\n   └ $msg\n\n")
            }
        }

        val reviewItems = summary.returnedForReviewItems
        if (reviewItems.isNotEmpty()) {
            sb.append("⏸️ **أوامر بقيت بلا تنفيذ — أُرجعت للمراجعة (تعديل / تجاوز / حذف) (${reviewItems.size}):**\n")
            reviewItems.forEachIndexed { index, item ->
                val msg = item.executionMessage?.replace("\n", " | ") ?: ""
                sb.append("⏸ ${index + 1}. **${item.rawText}**\n   └ $msg\n\n")
            }
        }

        if (summary.salesTotal > 0 || summary.purchasesTotal > 0 || summary.warehouseTransfersCount > 0 || summary.totalInflow > 0 || summary.totalOutflow > 0) {
            sb.append("📊 **الموجز المالي للحزمة:** ")
            if (summary.salesTotal > 0) sb.append("مبيعات: ${currencyFormat.format(summary.salesTotal)} $defaultCurrencySymbol  ")
            if (summary.purchasesTotal > 0) sb.append("مشتريات: ${currencyFormat.format(summary.purchasesTotal)} $defaultCurrencySymbol  ")
            if (summary.warehouseTransfersCount > 0) sb.append("تحويلات مخزنية: ${summary.warehouseTransfersCount}  ")
            if (summary.totalInflow > 0) sb.append("إجمالي الوارد: +${currencyFormat.format(summary.totalInflow)} $defaultCurrencySymbol  ")
            if (summary.totalOutflow > 0) sb.append("إجمالي الصادر: -${currencyFormat.format(summary.totalOutflow)} $defaultCurrencySymbol")
            sb.append("\nتم ترحيل كافة القيود المنفذة وتحديث المخزون والأرصدة.")
        }

        return AssistantResult(
            reply = sb.toString().trim(),
            executedTransaction = lastTx,
            isSuccess = summary.successfulCount > 0,
            actionType = "BATCH_EXECUTION",
            batchItems = summary.executedItemResults,
            verificationReport = verificationReport
        )
    }

    private suspend fun executeRichReport(
        intent: ParsedAccountingIntent,
        rawInput: String,
        repository: AccountingRepository,
        existingParties: List<Party>,
        existingBoxes: List<CashBox>,
        existingCategories: List<ExpenseCategory>,
        resolvedProducts: List<Product>,
        resolvedWarehouses: List<Warehouse>,
        resolvedStocks: List<WarehouseStock>,
        defaultCurrencySymbol: String,
        savedMemoryFact: AiMemoryFact?,
        isEnglish: Boolean = false
    ): AssistantResult {
        val reportRes = ChatReportEngine.executeReport(
            intent = intent,
            rawInput = rawInput,
            repository = repository,
            existingParties = existingParties,
            existingBoxes = existingBoxes,
            existingCategories = existingCategories,
            existingProducts = resolvedProducts,
            existingWarehouses = resolvedWarehouses,
            existingWarehouseStocks = resolvedStocks,
            defaultCurrencySymbol = defaultCurrencySymbol,
            isEnglish = isEnglish
        )
        return AssistantResult(
            reply = reportRes.replyText,
            partyName = reportRes.resolvedPartyName,
            isSuccess = reportRes.isSuccess,
            learnedMemory = savedMemoryFact,
            actionType = reportRes.actionType
        )
    }

    internal fun reconcileGeminiWithLocalIntent(
        aiIntent: ParsedAccountingIntent?,
        localIntent: ParsedAccountingIntent,
        rawInput: String,
        defaultCashBoxName: String,
        defaultWarehouseName: String
    ): ParsedAccountingIntent {
        if (aiIntent == null) return localIntent

        if (aiIntent.action in listOf("CHAT", "ADVICE", "QUESTION")) {
            val localReportOrQuery = localIntent.action in listOf(
                "REPORT", "QUERY", "INVENTORY_QUERY", "AUDIT", "FINANCIAL_STATEMENTS", "TRIAL_BALANCE"
            )
            val localTradeOrStock = localIntent.action in listOf(
                "SALE_INVOICE", "PURCHASE_INVOICE", "WAREHOUSE_TRANSFER", "ADJUST_STOCK"
            ) && (localIntent.productItems.isNotEmpty() || localIntent.amount > 0.0)
            val localEntity = localIntent.action == "MANAGE_ENTITY" && !localIntent.entityOperation.isNullOrBlank()
            val localTransaction = localIntent.action == "TRANSACTION" &&
                localIntent.transactionType != null &&
                localIntent.amount > 0.0
            if (localReportOrQuery || localTradeOrStock || localEntity || localTransaction) {
                return localIntent
            }
            return aiIntent
        }

        val normReportOverride = if (
            aiIntent.action == "REPORT" &&
            aiIntent.reportType == "VOUCHERS" &&
            AccountingTaxonomy.isExplicitInvoiceQuery(rawInput)
        ) {
            "SALES_PURCHASES_DETAILED"
        } else {
            aiIntent.reportType ?: localIntent.reportType
        }

        val mergedCashBox = when {
            aiIntent.isCashBoxExplicit && !aiIntent.cashBoxName.isNullOrBlank() -> aiIntent.cashBoxName
            localIntent.isCashBoxExplicit && !localIntent.cashBoxName.isNullOrBlank() -> localIntent.cashBoxName
            !aiIntent.cashBoxName.isNullOrBlank() -> aiIntent.cashBoxName
            else -> localIntent.cashBoxName
        }

        val mergedWarehouse = when {
            aiIntent.isWarehouseExplicit && !aiIntent.warehouseName.isNullOrBlank() -> aiIntent.warehouseName
            localIntent.isWarehouseExplicit && !localIntent.warehouseName.isNullOrBlank() -> localIntent.warehouseName
            !aiIntent.warehouseName.isNullOrBlank() -> aiIntent.warehouseName
            else -> localIntent.warehouseName
        }

        return aiIntent.copy(
            transactionType = aiIntent.transactionType ?: localIntent.transactionType,
            partyName = aiIntent.partyName?.takeIf { it.isNotBlank() } ?: localIntent.partyName,
            partyType = aiIntent.partyType ?: localIntent.partyType,
            partyPhone = aiIntent.partyPhone?.takeIf { it.isNotBlank() } ?: localIntent.partyPhone,
            cashBoxName = mergedCashBox,
            targetCashBoxName = aiIntent.targetCashBoxName?.takeIf { it.isNotBlank() } ?: localIntent.targetCashBoxName,
            warehouseName = mergedWarehouse,
            targetWarehouseName = aiIntent.targetWarehouseName?.takeIf { it.isNotBlank() } ?: localIntent.targetWarehouseName,
            category = aiIntent.category.ifBlank { localIntent.category },
            amount = if (aiIntent.amount > 0.0) aiIntent.amount else localIntent.amount,
            productItems = aiIntent.productItems.ifEmpty { localIntent.productItems },
            entityOperation = aiIntent.entityOperation?.takeIf { it.isNotBlank() } ?: localIntent.entityOperation,
            newName = aiIntent.newName?.takeIf { it.isNotBlank() } ?: localIntent.newName,
            transactionDateMillis = aiIntent.transactionDateMillis ?: localIntent.transactionDateMillis,
            transactionDateLabel = aiIntent.transactionDateLabel ?: localIntent.transactionDateLabel,
            referenceNumber = aiIntent.referenceNumber.ifBlank { localIntent.referenceNumber },
            reportType = normReportOverride,
            reportStartDateMillis = aiIntent.reportStartDateMillis ?: localIntent.reportStartDateMillis,
            reportEndDateMillis = aiIntent.reportEndDateMillis ?: localIntent.reportEndDateMillis,
            reportDateRangeLabel = aiIntent.reportDateRangeLabel ?: localIntent.reportDateRangeLabel,
            invoiceNumberFilter = aiIntent.invoiceNumberFilter?.takeIf { it.isNotBlank() } ?: localIntent.invoiceNumberFilter,
            tradeDirectionFilter = aiIntent.tradeDirectionFilter?.takeIf { it.isNotBlank() } ?: localIntent.tradeDirectionFilter,
            referenceFilter = aiIntent.referenceFilter?.takeIf { it.isNotBlank() } ?: localIntent.referenceFilter,
            voucherNumberFilter = aiIntent.voucherNumberFilter ?: localIntent.voucherNumberFilter,
            searchKeyword = aiIntent.searchKeyword?.takeIf { it.isNotBlank() } ?: localIntent.searchKeyword,
            isCashBoxExplicit = aiIntent.isCashBoxExplicit || localIntent.isCashBoxExplicit ||
                (!mergedCashBox.isNullOrBlank() && !AccountingTaxonomy.normalizedEquals(mergedCashBox, defaultCashBoxName, relaxAlPrefix = true)),
            isWarehouseExplicit = aiIntent.isWarehouseExplicit || localIntent.isWarehouseExplicit ||
                (!mergedWarehouse.isNullOrBlank() && !AccountingTaxonomy.normalizedEquals(mergedWarehouse, defaultWarehouseName, relaxAlPrefix = true))
        )
    }

    private fun isClarificationCancellation(text: String): Boolean {
        val norm = AccountingTaxonomy.normalizeForMatching(text)
        return norm in setOf(
            "الغاء", "إلغاء", "تجاهل", "لا", "لا شكرا", "توقف", "cancel", "abort", "ignore", "never mind", "no"
        )
    }

    private fun tryResolvePendingClarification(
        replyText: String,
        pending: PendingClarificationState,
        defaultCurrencySymbol: String,
        defaultCashBoxName: String,
        categoryNames: List<String>,
        activeMemories: List<AiMemoryFact>,
        productNames: List<String>,
        warehouseNames: List<String>,
        defaultWarehouseName: String,
        partyNames: List<String>,
        boxNames: List<String>,
        isEnglish: Boolean
    ): ParsedAccountingIntent? {
        if (isClarificationCancellation(replyText)) return null
        val norm = AccountingTaxonomy.normalizeForMatching(replyText)
        val tokens = norm.split(' ').filter { it.isNotBlank() }
        if (tokens.isEmpty() || tokens.size > 8) return null

        // Never hijack a brand-new report or query command
        val startsWithNewQuery = listOf("كم", "اعرض", "تقرير", "كشف", "جرد", "ارباح", "ميزان", "show", "report", "statement", "what is")
            .any { norm.startsWith(AccountingTaxonomy.normalizeForMatching(it)) }
        if (startsWithNewQuery) return null

        val base = pending.partialIntent

        val forcedReceipt = AccountingTaxonomy.hasAnyNormalized(
            replyText,
            listOf("قبض", "سند قبض", "تحصيل", "استلام من عميل", "من العميل", "receipt", "customer receipt")
        )
        val forcedSupplierPay = AccountingTaxonomy.hasAnyNormalized(
            replyText,
            listOf("دفع للمورد", "دفع لمورد", "سداد لمورد", "سداد للمورد", "صرف لمورد", "صرف للمورد", "للمورد", "supplier payment", "vendor payment")
        ) || norm == "دفع" || norm == "سداد"
        val forcedOpeningCustomer = AccountingTaxonomy.hasAnyNormalized(
            replyText,
            listOf("رصيد افتتاحي عميل", "رصيد افتتاحي", "ذمة عميل", "ذمة", "عليه", "opening balance", "customer opening")
        )
        val forcedOpeningSupplier = AccountingTaxonomy.hasAnyNormalized(
            replyText,
            listOf("رصيد افتتاحي مورد", "رصيد مورد", "التزام", "له علينا", "supplier opening")
        )
        val forcedExpense = AccountingTaxonomy.hasAnyNormalized(
            replyText,
            listOf("مصروف", "مصاريف", "مصروفات", "نفقات", "expense")
        )
        val forcedIncome = AccountingTaxonomy.hasAnyNormalized(
            replyText,
            listOf("ايراد", "إيراد", "فائده", "فائدة", "income")
        )
        val forcedCashMode = AccountingTaxonomy.hasAnyNormalized(replyText, listOf("نقدا", "نقد", "كاش", "cash"))
        val forcedCreditMode = AccountingTaxonomy.hasAnyNormalized(replyText, listOf("آجل", "اجل", "بالآجل", "بالاجل", "على الحساب", "credit"))

        val mergedParty = base.partyName ?: AccountingTaxonomy.findMatchingNameInText(replyText, partyNames)
        val mergedBox = AccountingTaxonomy.findMatchingNameInText(replyText, boxNames) ?: base.cashBoxName
        val mergedWh = AccountingTaxonomy.findMatchingNameInText(replyText, warehouseNames) ?: base.warehouseName
        val isBoxExplicitNow = AccountingTaxonomy.findMatchingNameInText(replyText, boxNames) != null || base.isCashBoxExplicit
        val isWhExplicitNow = AccountingTaxonomy.findMatchingNameInText(replyText, warehouseNames) != null || base.isWarehouseExplicit

        when {
            forcedReceipt && base.amount > 0.0 -> {
                return base.copy(
                    action = "TRANSACTION",
                    transactionType = TransactionType.CUSTOMER_RECEIPT,
                    partyName = mergedParty,
                    partyType = PartyType.CUSTOMER,
                    cashBoxName = mergedBox,
                    isCashBoxExplicit = isBoxExplicitNow,
                    replyMessage = ""
                )
            }
            forcedSupplierPay && base.amount > 0.0 -> {
                return base.copy(
                    action = "TRANSACTION",
                    transactionType = TransactionType.SUPPLIER_PAYMENT,
                    partyName = mergedParty,
                    partyType = PartyType.SUPPLIER,
                    cashBoxName = mergedBox,
                    isCashBoxExplicit = isBoxExplicitNow,
                    replyMessage = ""
                )
            }
            forcedOpeningCustomer && base.amount > 0.0 -> {
                return base.copy(
                    action = "TRANSACTION",
                    transactionType = TransactionType.CUSTOMER_NEW_DEBIT,
                    partyName = mergedParty,
                    partyType = PartyType.CUSTOMER,
                    cashBoxName = mergedBox,
                    isCashBoxExplicit = isBoxExplicitNow,
                    replyMessage = ""
                )
            }
            forcedOpeningSupplier && base.amount > 0.0 -> {
                return base.copy(
                    action = "TRANSACTION",
                    transactionType = TransactionType.SUPPLIER_NEW_CREDIT,
                    partyName = mergedParty,
                    partyType = PartyType.SUPPLIER,
                    cashBoxName = mergedBox,
                    isCashBoxExplicit = isBoxExplicitNow,
                    replyMessage = ""
                )
            }
            forcedExpense && base.amount > 0.0 -> {
                return base.copy(
                    action = "TRANSACTION",
                    transactionType = TransactionType.EXPENSE,
                    partyName = null,
                    cashBoxName = mergedBox,
                    isCashBoxExplicit = isBoxExplicitNow,
                    replyMessage = ""
                )
            }
            forcedIncome && base.amount > 0.0 -> {
                return base.copy(
                    action = "TRANSACTION",
                    transactionType = TransactionType.INCOME,
                    cashBoxName = mergedBox,
                    isCashBoxExplicit = isBoxExplicitNow,
                    replyMessage = ""
                )
            }
            (forcedCashMode || forcedCreditMode) && base.action in listOf("SALE_INVOICE", "PURCHASE_INVOICE") -> {
                return base.copy(
                    isCash = forcedCashMode,
                    partyName = mergedParty,
                    cashBoxName = mergedBox,
                    warehouseName = mergedWh,
                    isCashBoxExplicit = isBoxExplicitNow,
                    isWarehouseExplicit = isWhExplicitNow,
                    replyMessage = ""
                )
            }
        }

        // General re-parse of originalInput + clarification reply
        val combined = "${pending.originalInput} $replyText".trim()
        val combinedParsed = LocalAccountingNLP.parse(
            input = combined,
            defaultCurrencySymbol = defaultCurrencySymbol,
            defaultCashBoxName = defaultCashBoxName,
            availableCategories = categoryNames,
            activeMemories = activeMemories,
            availableProducts = productNames,
            availableWarehouses = warehouseNames,
            defaultWarehouseName = defaultWarehouseName,
            availableParties = partyNames,
            availableCashBoxes = boxNames
        )
        val isResolved = (combinedParsed.action == "TRANSACTION" && combinedParsed.transactionType != null && combinedParsed.amount > 0.0) ||
            (combinedParsed.action in listOf("SALE_INVOICE", "PURCHASE_INVOICE", "WAREHOUSE_TRANSFER", "ADJUST_STOCK") &&
                (combinedParsed.productItems.isNotEmpty() || combinedParsed.amount > 0.0)) ||
            (combinedParsed.action == "MANAGE_ENTITY" && !combinedParsed.entityOperation.isNullOrBlank())

        if (!isResolved) return null

        return combinedParsed.copy(
            partyName = combinedParsed.partyName ?: mergedParty,
            cashBoxName = if (combinedParsed.isCashBoxExplicit) combinedParsed.cashBoxName else (mergedBox ?: combinedParsed.cashBoxName),
            warehouseName = if (combinedParsed.isWarehouseExplicit) combinedParsed.warehouseName else (mergedWh ?: combinedParsed.warehouseName),
            isCashBoxExplicit = combinedParsed.isCashBoxExplicit || isBoxExplicitNow,
            isWarehouseExplicit = combinedParsed.isWarehouseExplicit || isWhExplicitNow,
            amount = if (combinedParsed.amount > 0.0) combinedParsed.amount else base.amount,
            replyMessage = if (isEnglish) "" else combinedParsed.replyMessage
        )
    }
}

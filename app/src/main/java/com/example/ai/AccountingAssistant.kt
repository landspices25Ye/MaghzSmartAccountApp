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

        var intent = geminiService.analyzeAccountingMessage(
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

        if (!isSubCommand && intent != null && intent.action == "MULTI_COMMAND" && intent.subCommands.isNotEmpty()) {
            return processBatchInternal(
                fullPrompt = intent.subCommands.joinToString("\n"),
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

        if (intent == null) {
            intent = LocalAccountingNLP.parse(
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
        } else if (intent.action in listOf("CHAT", "ADVICE", "QUESTION")) {
            val localInquiry = LocalAccountingNLP.parse(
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
            if (localInquiry.action in listOf("REPORT", "QUERY", "INVENTORY_QUERY", "AUDIT", "FINANCIAL_STATEMENTS", "TRIAL_BALANCE")) {
                intent = localInquiry
            }
        }

        val resolvedIntent = SessionContextResolver.applyContextFallback(intent, expandedInput, sessionContext)

        return executePreResolvedIntent(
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
            val box = existingBoxes.firstOrNull { it.name.equals(intent.cashBoxName, ignoreCase = true) } ?: defaultBox
            val actual = intent.amount
            val tx = repository.reconcileCashBox(box.id, actual, "تسوية جرد فعلي عبر المساعد الذكي", timestamp = effectiveTimestamp)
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
                    "ADD_WAREHOUSE", "UPDATE_WAREHOUSE", "DELETE_WAREHOUSE", "SET_DEFAULT_WAREHOUSE"
                )

        if (isEntityAction) {
            val op = (intent.entityOperation ?: intent.action).uppercase()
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
                    val pName = intent.partyName?.trim()?.ifBlank { null } ?: "طرف جديد"
                    val pType = intent.partyType ?: if (op.contains("SUPPLIER")) PartyType.SUPPLIER else PartyType.CUSTOMER
                    val phone = intent.partyPhone?.trim() ?: ""
                    val initBal = intent.initialBalance
                    val existing = existingParties.firstOrNull { it.name.equals(pName, ignoreCase = true) }
                    if (existing != null) {
                        return AssistantResult(
                            reply = "⚠️ الطرف '${existing.name}' موجود بالفعل في سجلاتك كرصيد: ${currencyFormat.format(existing.balance)} $defaultCurrencySymbol.",
                            isSuccess = true,
                            learnedMemory = savedMemoryFact,
                            actionType = "MANAGE_ENTITY"
                        )
                    }
                    val newParty = Party(
                        name = pName,
                        type = pType,
                        phone = phone,
                        balance = 0.0,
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
                            description = "رصيد افتتاحي: $pName",
                            timestamp = effectiveTimestamp,
                            isAiGenerated = true
                        )
                        val txId = repository.recordTransaction(txToInsert)
                        openingTx = txToInsert.copy(id = txId)
                    }
                    val role = if (pType == PartyType.CUSTOMER) "العميل" else "المورد"
                    val phoneText = if (phone.isNotBlank()) " ورقم الهاتف ($phone)" else ""
                    val balText = if (initBal != 0.0) " وبرصيد افتتاحي ${currencyFormat.format(initBal)} $defaultCurrencySymbol" else ""
                    return AssistantResult(
                        reply = "✅ تم إضافة $role الجديد **$pName** بنجاح$phoneText$balText$dateBadge.",
                        executedTransaction = openingTx,
                        isSuccess = true,
                        partyName = pName,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                }

                op in listOf("UPDATE_PARTY", "EDIT_PARTY", "UPDATE_CUSTOMER", "UPDATE_SUPPLIER", "EDIT_CUSTOMER", "EDIT_SUPPLIER") -> {
                    val pName = intent.partyName?.trim() ?: ""
                    val matchedParty = existingParties.firstOrNull { it.name.contains(pName, ignoreCase = true) }
                    if (matchedParty != null) {
                        val newPhone = intent.partyPhone?.takeIf { it.isNotBlank() } ?: matchedParty.phone
                        val newName = intent.newName?.takeIf { it.isNotBlank() } ?: matchedParty.name
                        val updatedParty = matchedParty.copy(
                            name = newName,
                            phone = newPhone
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
                    val matchedParty = existingParties.firstOrNull { it.name.contains(pName, ignoreCase = true) }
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
                    val boxName = intent.cashBoxName?.trim()?.ifBlank { null } ?: "صندوق جديد"
                    val initBal = if (intent.amount > 0.0) intent.amount else intent.initialBalance
                    val existing = existingBoxes.firstOrNull { it.name.equals(boxName, ignoreCase = true) }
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
                            description = "رصيد افتتاحي للصندوق: $boxName",
                            timestamp = effectiveTimestamp,
                            isAiGenerated = true
                        )
                        val txId = repository.recordTransaction(txToInsert)
                        openingTx = txToInsert.copy(id = txId)
                    }
                    return AssistantResult(
                        reply = "✅ تم إنشاء الصندوق/الحساب البنكي الجديد **$boxName** برصيد ${currencyFormat.format(initBal)} $defaultCurrencySymbol$dateBadge بنجاح.",
                        executedTransaction = openingTx,
                        isSuccess = true,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                }

                op in listOf("UPDATE_CASH_BOX", "EDIT_CASH_BOX", "EDIT_BOX", "UPDATE_BOX") -> {
                    val boxName = intent.cashBoxName?.trim() ?: ""
                    val matchedBox = existingBoxes.firstOrNull { it.name.contains(boxName, ignoreCase = true) }
                    if (matchedBox != null) {
                        if (intent.amount > 0) {
                            repository.setCashBoxBalance(matchedBox.id, intent.amount)
                        }
                        if (!intent.newName.isNullOrBlank()) {
                            repository.updateCashBox(matchedBox.copy(name = intent.newName))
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
                    val matchedBox = existingBoxes.firstOrNull { it.name.contains(boxName, ignoreCase = true) }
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
                    val srcName = intent.cashBoxName?.trim() ?: ""
                    val dstName = intent.targetCashBoxName?.trim() ?: ""
                    val srcBox = existingBoxes.firstOrNull { it.name.contains(srcName, ignoreCase = true) } ?: defaultBox
                    val dstBox = existingBoxes.firstOrNull { it.name.contains(dstName, ignoreCase = true) }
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
                    val tx = TransactionRecord(
                        type = TransactionType.TRANSFER,
                        amount = intent.amount,
                        cashBoxId = srcBox.id,
                        targetCashBoxId = dstBox.id,
                        description = intent.description.ifBlank { "تحويل نقدي من ${srcBox.name} إلى ${dstBox.name}" },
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
                    val catName = intent.category.trim().ifBlank { intent.description.trim() }.ifBlank { "بند مصروف جديد" }
                    val existing = existingCategories.firstOrNull { it.name.equals(catName, ignoreCase = true) }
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
                        note = "تم إنشاؤه عبر المحاسب الذكي"
                    )
                    repository.addExpenseCategory(newCategory)
                    return AssistantResult(
                        reply = "✅ تم إضافة تصنيف وبند المصروفات الجديد **$catName** بنجاح.",
                        isSuccess = true,
                        learnedMemory = savedMemoryFact,
                        actionType = "MANAGE_ENTITY"
                    )
                }

                op in listOf("UPDATE_EXPENSE_CATEGORY", "EDIT_EXPENSE_CATEGORY", "UPDATE_CATEGORY", "RENAME_CATEGORY") -> {
                    val catName = intent.category.trim()
                    val matched = existingCategories.firstOrNull { it.name.contains(catName, ignoreCase = true) }
                    if (matched != null) {
                        val newName = intent.newName?.trim()?.takeIf { it.isNotBlank() } ?: matched.name
                        repository.updateExpenseCategory(matched.copy(name = newName))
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
                    val matched = existingCategories.firstOrNull { it.name.contains(catName, ignoreCase = true) }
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
        if (intent.transactionType != null && intent.amount > 0) {
            val chosenBox = if (!intent.cashBoxName.isNullOrBlank()) {
                existingBoxes.firstOrNull { it.name.contains(intent.cashBoxName, ignoreCase = true) }
                    ?: repository.findOrCreateCashBox(intent.cashBoxName)
            } else {
                defaultBox
            }

            // Find or create party if applicable
            var matchedParty: Party? = null
            if (!intent.partyName.isNullOrBlank()) {
                val partyType = intent.partyType ?: when (intent.transactionType) {
                    TransactionType.CUSTOMER_RECEIPT, TransactionType.CUSTOMER_NEW_DEBIT -> PartyType.CUSTOMER
                    TransactionType.SUPPLIER_PAYMENT, TransactionType.SUPPLIER_NEW_CREDIT -> PartyType.SUPPLIER
                    else -> PartyType.CUSTOMER
                }
                matchedParty = existingParties.firstOrNull {
                    it.name.contains(intent.partyName, ignoreCase = true)
                } ?: repository.findOrCreateParty(intent.partyName, partyType)
            }

            // Target cash box for transfers
            var targetBox: CashBox? = null
            if (intent.transactionType == TransactionType.TRANSFER && !intent.targetCashBoxName.isNullOrBlank()) {
                targetBox = existingBoxes.firstOrNull {
                    it.name.contains(intent.targetCashBoxName, ignoreCase = true)
                } ?: repository.findOrCreateCashBox(intent.targetCashBoxName)
            }

            val finalCategory = if (intent.transactionType == TransactionType.EXPENSE) {
                if (intent.category.isNotBlank()) intent.category
                else LocalAccountingNLP.predictCategory(intent.description.ifBlank { trimmed }, categoryNames)
            } else {
                intent.category
            }

            val finalCurrency = intent.currency.ifBlank { defaultCurrencySymbol }
            val normalizedRef = ReferenceNumberUtils.normalizeReference(intent.referenceNumber)

            val tx = TransactionRecord(
                type = intent.transactionType,
                amount = intent.amount,
                cashBoxId = chosenBox.id,
                targetCashBoxId = targetBox?.id,
                partyId = matchedParty?.id,
                category = finalCategory,
                currency = finalCurrency,
                description = intent.description.ifBlank { intent.transactionType.displayTitle(isEnglish) },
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
            initialSessionContext = sessionContext
        )

        if (preprocessed.atomizedCommands.isEmpty()) {
            return AssistantResult(
                reply = "⚠️ لم يتم استخراج أي عمليات واضحة من النص.",
                isSuccess = false,
                actionType = "CHAT"
            )
        }

        // Build full BatchCommandItem list & run cumulative BatchConflictAnalyzer + BatchInternalVerifier
        val builtItems = com.example.domain.BatchCommandsEngine.buildBatchItemsFromPreprocessed(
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

        val (verifiedItems, verificationReport) = com.example.domain.BatchInternalVerifier.verifyCompiledBatch(
            items = builtItems,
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
}

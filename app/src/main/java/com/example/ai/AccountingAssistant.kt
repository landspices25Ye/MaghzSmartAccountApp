package com.example.ai

import com.example.data.model.AiMemoryFact
import com.example.data.model.AppCurrency
import com.example.data.model.CashBox
import com.example.data.model.ExpenseCategory
import com.example.data.model.MemoryCategory
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.Product
import com.example.data.model.TransactionRecord
import com.example.data.model.TransactionType
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseStock
import com.example.data.repository.AccountingRepository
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
        existingWarehouseStocks: List<WarehouseStock> = emptyList()
    ): AssistantResult {
        val trimmed = input.trim()
        if (trimmed.isBlank()) {
            return AssistantResult(
                reply = "لم أسمع أو أقرأ أي عملية. يمكنك التحدث أو كتابة المعاملة مثل: 'بعت 5 قهوة لخالد' أو 'استلمت 500 من محمد'.",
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
                    existingWarehouseStocks = resolvedStocks
                )
            }
        }

        val defaultBox = existingBoxes.firstOrNull { it.isDefault } ?: repository.ensureDefaultCashBox()
        val defaultWarehouse = resolvedWarehouses.firstOrNull { it.isDefault } ?: repository.ensureDefaultWarehouse()
        val defaultCurrency = existingCurrencies.firstOrNull { it.isDefault } ?: repository.ensureDefaultCurrencies()
        val defaultCurrencySymbol = defaultCurrency.symbol.ifBlank { "ر.س" }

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
            sessionContextSummary = sessionContext.toPromptSummary()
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
                existingWarehouseStocks = resolvedStocks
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
                defaultWarehouseName = defaultWarehouse.name
            )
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
            existingWarehouseStocks = resolvedStocks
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
        existingWarehouseStocks: List<WarehouseStock> = emptyList()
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
            existingWarehouseStocks = existingWarehouseStocks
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
        existingWarehouseStocks: List<WarehouseStock>
    ): AssistantResult {
        val trimmed = rawInput.trim()
        val resolvedProducts = existingProducts.ifEmpty { repository.getAllProductsList() }
        val resolvedWarehouses = existingWarehouses.ifEmpty { repository.getAllWarehousesList() }
        val resolvedStocks = existingWarehouseStocks.ifEmpty { repository.getAllWarehouseStocksList() }
        val defaultBox = existingBoxes.firstOrNull { it.isDefault } ?: repository.ensureDefaultCashBox()
        val defaultWarehouse = resolvedWarehouses.firstOrNull { it.isDefault } ?: repository.ensureDefaultWarehouse()
        val defaultCurrency = existingCurrencies.firstOrNull { it.isDefault } ?: repository.ensureDefaultCurrencies()
        val defaultCurrencySymbol = defaultCurrency.symbol.ifBlank { "ر.س" }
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

        // 3. Financial Query or Advice
        if (intent.action == "QUERY" || intent.action == "ADVICE") {
            val replyText = if (intent.replyMessage.isNotBlank() && !intent.replyMessage.contains("استعلام عن الأرصدة والموقف")) {
                intent.replyMessage
            } else {
                val totalCash = existingBoxes.sumOf { it.balance }
                val totalReceivables = existingParties.filter { it.type == PartyType.CUSTOMER && it.balance > 0 }.sumOf { it.balance }
                val totalPayables = existingParties.filter { it.type == PartyType.SUPPLIER && it.balance > 0 }.sumOf { it.balance }
                val netWorth = totalCash + totalReceivables - totalPayables

                """
                📊 ملخص موقفك المالي الحالي:
                💰 النقدية في الصناديق: ${currencyFormat.format(totalCash)} $defaultCurrencySymbol
                🟢 ما لك عند العملاء: ${currencyFormat.format(totalReceivables)} $defaultCurrencySymbol
                🔴 ما عليك للموردين: ${currencyFormat.format(totalPayables)} $defaultCurrencySymbol
                ⚖️ صافي القيمة المالية: ${currencyFormat.format(netWorth)} $defaultCurrencySymbol
                """.trimIndent()
            }
            return AssistantResult(
                reply = replyText,
                isSuccess = true,
                learnedMemory = savedMemoryFact,
                actionType = intent.action
            )
        }

        // 3.1 Comprehensive Audit Engine (التدقيق المالي الشامل وكشف الأخطاء)
        if (intent.action == "AUDIT") {
            val auditResult = repository.runAudit()
            val auditStatus = if (auditResult.isBalanced) "✅ ميزان المراجعة متوازن تماماً (${currencyFormat.format(auditResult.totalDebit)} $defaultCurrencySymbol)" else "⚠️ فارق غير متوازن: ${currencyFormat.format(auditResult.debitCreditDifference)} $defaultCurrencySymbol"
            val anomalyText = if (auditResult.anomalies.isEmpty()) {
                "🎉 الفحص المالي ممتاز: لا توجد أي أخطاء أو شذوذ حسابي أو صناديق مكشوفة!"
            } else {
                "🔍 تم رصد الملاحظات التالية:\n" + auditResult.anomalies.mapIndexed { idx, an ->
                    "${idx + 1}. [${an.severity.titleAr}] ${an.title}:\n   ${an.description}\n   💡 الإجراء المقترح: ${an.suggestedFix}"
                }.joinToString("\n\n")
            }
            val auditReply = """
                📋 تقرير التدقيق المالي الآلي (Audit Report):
                • الصناديق المفحوصة: ${auditResult.totalCashBoxesChecked}
                • الأطراف (العملاء والموردين): ${auditResult.totalPartiesChecked}
                • الحركات التشغيلية: ${auditResult.totalTransactionsAudited}
                • القيود المحاسبية المزدوجة: ${auditResult.totalJournalEntriesAudited}
                • توازن دفتر اليومية: $auditStatus

                $anomalyText
            """.trimIndent()
            return AssistantResult(
                reply = auditReply,
                isSuccess = true,
                learnedMemory = savedMemoryFact,
                actionType = "AUDIT"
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

        // 3.3 Financial Statements (القوائم المالية وميزان المراجعة)
        if (intent.action == "FINANCIAL_STATEMENTS" || intent.action == "TRIAL_BALANCE") {
            val summary = repository.getFinancialSummary()
            val statementsReply = """
                📊 القوائم والتقارير المالية (نظام القيد المزدوج):
                • إجمالي الأصول المتداولة: ${currencyFormat.format(summary.totalAssets)} $defaultCurrencySymbol
                • إجمالي الخصوم والالتزامات: ${currencyFormat.format(summary.totalLiabilities)} $defaultCurrencySymbol
                • رأس المال العامل (الأصول - الخصوم): ${currencyFormat.format(summary.workingCapital)} $defaultCurrencySymbol
                • الإيرادات والمبيعات: ${currencyFormat.format(summary.totalRevenue)} $defaultCurrencySymbol
                • المصروفات التشغيلية: ${currencyFormat.format(summary.totalExpenses)} $defaultCurrencySymbol
                • صافي الربح / الخسارة: ${currencyFormat.format(summary.netProfit)} $defaultCurrencySymbol
                • نسبة السيولة والتغطية: ${String.format("%.2f", summary.liquidityRatio)}
            """.trimIndent()
            return AssistantResult(
                reply = statementsReply,
                isSuccess = true,
                learnedMemory = savedMemoryFact,
                actionType = "REPORT"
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
                    fmt = currencyFormat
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
                return SalesInventoryAssistantHelper.handleInventoryQuery(
                    intent = intent,
                    repository = repository,
                    existingProducts = resolvedProducts,
                    existingWarehouses = resolvedWarehouses,
                    existingWarehouseStocks = resolvedStocks,
                    defaultCurrencySymbol = defaultCurrencySymbol,
                    savedMemoryFact = savedMemoryFact,
                    fmt = currencyFormat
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
                        isAiGenerated = true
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

        // 3.5 Financial Report Generation (Daily Summary, Party Statement, Cash in Hand, Custom)
        if (intent.action == "REPORT") {
            when (intent.reportType) {
                "DAILY" -> {
                    val cal = java.util.Calendar.getInstance().apply {
                        set(java.util.Calendar.HOUR_OF_DAY, 0)
                        set(java.util.Calendar.MINUTE, 0)
                        set(java.util.Calendar.SECOND, 0)
                        set(java.util.Calendar.MILLISECOND, 0)
                    }
                    val startOfDay = cal.timeInMillis
                    val endOfDay = System.currentTimeMillis()
                    val dailyTx = repository.getTransactionsBetween(startOfDay, endOfDay)
                    val totalIn = dailyTx.filter { it.type == TransactionType.CUSTOMER_RECEIPT || it.type == TransactionType.INCOME || it.type == TransactionType.PRODUCT_SALE }.sumOf { it.amount }
                    val totalOut = dailyTx.filter { it.type == TransactionType.SUPPLIER_PAYMENT || it.type == TransactionType.EXPENSE || it.type == TransactionType.PRODUCT_PURCHASE }.sumOf { it.amount }
                    val net = totalIn - totalOut

                    val reportAction = com.example.ui.viewmodel.ChatReportAction(
                        reportType = "DAILY",
                        reportTitle = "تقرير حركة اليوم",
                        totalIn = totalIn,
                        totalOut = totalOut,
                        netBalance = net,
                        count = dailyTx.size
                    )

                    val replyText = """
                        📊 **تقرير ملخص حركة اليوم:**
                        🟢 إجمالي المقبوضات (+): ${currencyFormat.format(totalIn)} $defaultCurrencySymbol
                        🔴 إجمالي المدفوعات والمصروفات (-): ${currencyFormat.format(totalOut)} $defaultCurrencySymbol
                        ⚖️ صافي حركة اليوم: ${currencyFormat.format(net)} $defaultCurrencySymbol
                        📝 عدد الحركات المنفذة اليوم: ${dailyTx.size} عملية

                        💡 يمكنك الآن استخراج التقرير وتصديره فوراً بصيغة PDF للطباعة أو Excel (CSV) من الأزرار التفاعلية أدناه:
                    """.trimIndent()

                    return AssistantResult(
                        reply = replyText,
                        isSuccess = true,
                        learnedMemory = savedMemoryFact,
                        actionType = reportAction.toActionTypeString()
                    )
                }

                "PARTY" -> {
                    val matchedParty = if (!intent.partyName.isNullOrBlank()) {
                        existingParties.firstOrNull { it.name.contains(intent.partyName, ignoreCase = true) }
                    } else existingParties.firstOrNull()

                    if (matchedParty != null) {
                        val partyTx = repository.getTransactionsForParty(matchedParty.id)
                        val isCustomer = matchedParty.type == PartyType.CUSTOMER
                        var totalDebit = 0.0
                        var totalCredit = 0.0

                        partyTx.forEach { tx ->
                            if (isCustomer) {
                                when (tx.type) {
                                    TransactionType.CUSTOMER_NEW_DEBIT, TransactionType.INCOME -> totalDebit += tx.amount
                                    TransactionType.CUSTOMER_RECEIPT -> totalCredit += tx.amount
                                    TransactionType.SETTLEMENT -> {
                                        if (tx.amount >= 0) totalDebit += tx.amount else totalCredit += -tx.amount
                                    }
                                    else -> totalDebit += tx.amount
                                }
                            } else {
                                when (tx.type) {
                                    TransactionType.SUPPLIER_NEW_CREDIT, TransactionType.EXPENSE -> totalCredit += tx.amount
                                    TransactionType.SUPPLIER_PAYMENT -> totalDebit += tx.amount
                                    TransactionType.SETTLEMENT -> {
                                        if (tx.amount >= 0) totalCredit += tx.amount else totalDebit += -tx.amount
                                    }
                                    else -> totalCredit += tx.amount
                                }
                            }
                        }

                        val role = if (isCustomer) "العميل" else "المورد"
                        val balanceSide = if (isCustomer) {
                            if (matchedParty.balance >= 0) "دين عليه (لنا عنده)" else "دين له (علينا له)"
                        } else {
                            if (matchedParty.balance >= 0) "دين له (علينا له)" else "دين عليه (لنا عنده)"
                        }
                        val balanceDesc = "${currencyFormat.format(Math.abs(matchedParty.balance))} $defaultCurrencySymbol ($balanceSide)"

                        val reportAction = com.example.ui.viewmodel.ChatReportAction(
                            reportType = "PARTY",
                            reportTitle = "كشف حساب $role: ${matchedParty.name}",
                            partyId = matchedParty.id,
                            partyName = matchedParty.name,
                            totalIn = totalDebit,
                            totalOut = totalCredit,
                            netBalance = matchedParty.balance,
                            count = partyTx.size
                        )

                        val replyText = """
                            👤 **كشف حساب $role: ${matchedParty.name}**
                            🟢 إجمالي مدين (عليه): ${currencyFormat.format(totalDebit)} $defaultCurrencySymbol
                            🔴 إجمالي دائن (له): ${currencyFormat.format(totalCredit)} $defaultCurrencySymbol
                            ⚖️ الرصيد الصافي: $balanceDesc
                            📝 إجمالي الحركات المسجلة: ${partyTx.size} حركة
                            ${if (matchedParty.phone.isNotBlank()) "📞 رقم التواصل: ${matchedParty.phone}" else ""}

                            💡 تم تجهيز كشف الحساب التفصيلي، يمكنك تصديره ومشاركته فوراً بملف PDF رسمي أو جدول Excel من الأزرار أدناه:
                        """.trimIndent()

                        return AssistantResult(
                            reply = replyText,
                            isSuccess = true,
                            learnedMemory = savedMemoryFact,
                            actionType = reportAction.toActionTypeString()
                        )
                    } else {
                        val replyText = "لم أجد طرفاً مطابقاً بالاسم المطلوب، يرجى كتابة اسم العميل أو المورد بدقة، أو اختر من القائمة لتصدير كشف حسابه."
                        return AssistantResult(
                            reply = replyText,
                            isSuccess = true,
                            learnedMemory = savedMemoryFact,
                            actionType = "CHAT"
                        )
                    }
                }

                "CASH" -> {
                    val matchedBox = existingBoxes.firstOrNull { !intent.cashBoxName.isNullOrBlank() && it.name.contains(intent.cashBoxName, ignoreCase = true) } ?: defaultBox
                    val boxTx = repository.getTransactionsForCashBox(matchedBox.id)
                    val totalIn = boxTx.filter { it.type == TransactionType.CUSTOMER_RECEIPT || it.type == TransactionType.INCOME }.sumOf { it.amount }
                    val totalOut = boxTx.filter { it.type == TransactionType.SUPPLIER_PAYMENT || it.type == TransactionType.EXPENSE }.sumOf { it.amount }

                    val reportAction = com.example.ui.viewmodel.ChatReportAction(
                        reportType = "CASH",
                        reportTitle = "كشف نقدية ${matchedBox.name}",
                        cashBoxId = matchedBox.id,
                        cashBoxName = matchedBox.name,
                        totalIn = totalIn,
                        totalOut = totalOut,
                        netBalance = matchedBox.balance,
                        count = boxTx.size
                    )

                    val replyText = """
                        💵 **كشف النقدية المتاحة في (${matchedBox.name}):**
                        💰 الرصيد المتوفر حالياً: ${currencyFormat.format(matchedBox.balance)} $defaultCurrencySymbol
                        🟢 إجمالي المقبوضات الواردة: ${currencyFormat.format(totalIn)} $defaultCurrencySymbol
                        🔴 إجمالي المدفوعات الصادرة: ${currencyFormat.format(totalOut)} $defaultCurrencySymbol
                        📝 عدد الحركات النقدية: ${boxTx.size} حركة

                        💡 تم إعداد كشف النقدية وجاهز للتصدير والطباعة كـ PDF أو Excel عبر الأزرار أدناه:
                    """.trimIndent()

                    return AssistantResult(
                        reply = replyText,
                        isSuccess = true,
                        learnedMemory = savedMemoryFact,
                        actionType = reportAction.toActionTypeString()
                    )
                }

                else -> {
                    val allTx = repository.getAllTransactionsList()
                    val totalIn = allTx.filter { it.type == TransactionType.CUSTOMER_RECEIPT || it.type == TransactionType.INCOME || it.type == TransactionType.PRODUCT_SALE }.sumOf { it.amount }
                    val totalOut = allTx.filter { it.type == TransactionType.SUPPLIER_PAYMENT || it.type == TransactionType.EXPENSE || it.type == TransactionType.PRODUCT_PURCHASE }.sumOf { it.amount }
                    val net = totalIn - totalOut
                    val totalCash = existingBoxes.sumOf { it.balance }
                    val totalReceivables = existingParties.filter { it.type == PartyType.CUSTOMER && it.balance > 0 }.sumOf { it.balance }
                    val totalPayables = existingParties.filter { it.type == PartyType.SUPPLIER && it.balance > 0 }.sumOf { it.balance }

                    val reportAction = com.example.ui.viewmodel.ChatReportAction(
                        reportType = "CUSTOM",
                        reportTitle = "التقرير المالي العام الشامل",
                        totalIn = totalIn,
                        totalOut = totalOut,
                        netBalance = net,
                        count = allTx.size
                    )

                    val replyText = """
                        📑 **التقرير المالي العام الشامل:**
                        💰 النقدية الإجمالية في الصناديق: ${currencyFormat.format(totalCash)} $defaultCurrencySymbol
                        🟢 إجمالي ديون العملاء (ما لك): ${currencyFormat.format(totalReceivables)} $defaultCurrencySymbol
                        🔴 إجمالي التزامات الموردين (ما عليك): ${currencyFormat.format(totalPayables)} $defaultCurrencySymbol
                        ⚖️ صافي الموقف المالي: ${currencyFormat.format(totalCash + totalReceivables - totalPayables)} $defaultCurrencySymbol
                        📝 إجمالي العمليات المسجلة: ${allTx.size} حركة

                        💡 يمكنك تصدير هذا التقرير الشامل ومشاركته بملف PDF رسمي أو جدول Excel أدناه:
                    """.trimIndent()

                    return AssistantResult(
                        reply = replyText,
                        isSuccess = true,
                        learnedMemory = savedMemoryFact,
                        actionType = reportAction.toActionTypeString()
                    )
                }
            }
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

            val tx = TransactionRecord(
                type = intent.transactionType,
                amount = intent.amount,
                cashBoxId = chosenBox.id,
                targetCashBoxId = targetBox?.id,
                partyId = matchedParty?.id,
                category = finalCategory,
                currency = finalCurrency,
                description = intent.description.ifBlank { intent.transactionType.titleAr },
                timestamp = effectiveTimestamp,
                isAiGenerated = true
            )

            val savedTxId = repository.recordTransaction(tx)

            val baseReply = if (intent.replyMessage.isNotBlank()) {
                intent.replyMessage
            } else {
                val catInfo = if (finalCategory.isNotBlank()) " في بند [$finalCategory]" else ""
                "تم تسجيل عملية ${intent.transactionType.titleAr} بمبلغ ${currencyFormat.format(intent.amount)} $finalCurrency$catInfo في (${chosenBox.name}) بنجاح."
            }
            val dateAppend = if (intent.transactionDateLabel != null && !baseReply.contains(intent.transactionDateLabel)) {
                " • التاريخ: ${intent.transactionDateLabel}"
            } else ""

            val memoryAppend = if (savedMemoryFact != null) "\n💡 (تم حفظ معلومة جديدة في الذاكرة: ${savedMemoryFact.fact})" else ""

            return AssistantResult(
                reply = "✅ $baseReply$dateAppend$memoryAppend",
                executedTransaction = tx.copy(id = savedTxId),
                partyName = matchedParty?.name,
                isSuccess = true,
                learnedMemory = savedMemoryFact,
                actionType = "TRANSACTION"
            )
        }

        // 5. General Chat / Help
        val defaultHelp = "أهلاً بك! أنا محاسبك الذكي المتطور.\nأفهم حديثك المالي بالنص أو الصوت، وأتذكر تفضيلاتك وقواعدك المالية بدقة. جرب مثلاً: 'استلمت 500 من محمد' أو 'تذكر أن خالد شريكي' أو 'كم رصيدي اليوم؟'."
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
        existingWarehouseStocks: List<WarehouseStock> = emptyList()
    ): AssistantResult {
        val resolvedProducts = existingProducts.ifEmpty { repository.getAllProductsList() }
        val resolvedWarehouses = existingWarehouses.ifEmpty { repository.getAllWarehousesList() }
        val resolvedStocks = existingWarehouseStocks.ifEmpty { repository.getAllWarehouseStocksList() }
        val defaultBox = existingBoxes.firstOrNull { it.isDefault } ?: repository.ensureDefaultCashBox()
        val defaultWarehouse = resolvedWarehouses.firstOrNull { it.isDefault } ?: repository.ensureDefaultWarehouse()
        val defaultCurrency = existingCurrencies.firstOrNull { it.isDefault } ?: repository.ensureDefaultCurrencies()
        val defaultCurrencySymbol = defaultCurrency.symbol.ifBlank { "ر.س" }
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

        val allBlockedByVerifier = verifiedItems.isNotEmpty() && verifiedItems.all { it.hasCriticalWarning }
        if (allBlockedByVerifier) {
            val blockedItems = verifiedItems.map { item ->
                val reasons = item.warnings
                    .filter { it.severity == com.example.domain.ConflictSeverity.CRITICAL }
                    .joinToString(" | ") { it.message }
                item.copy(
                    status = com.example.domain.BatchCommandStatus.FAILED,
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
                    append("✖ ${idx + 1}. **${item.rawText}**\n   └ ${item.executionMessage}\n\n")
                }
                append("يرجى تصحيح الأسطر المتعارضة أو مراجعتها من زر **«مراجعة وإعادة محاولة الفاشل»** أدناه قبل اعتمادها.")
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
        sb.append("⚡ **تم معالجة حزمة العمليات (${summary.totalCommands} أوامر | تغطية الأسطر: ${preprocessed.coveredSourceLines}/${preprocessed.totalSourceLines} | ناجح: ${summary.successfulCount} | متعثر/محجوب: ${summary.failedCount}):**\n")
        sb.append("${verificationReport.summaryMessage}\n")
        if (preprocessed.globalDirectives.isNotEmpty()) {
            sb.append("🧠 السياق المطبق: ${preprocessed.globalDirectives.joinToString(" • ")}\n")
        }
        if (importantWarnings.isNotEmpty()) {
            sb.append("⚠️ **نتائج التحقق الداخلي وتنبيهات المخزون:**\n")
            importantWarnings.forEach { sb.append("$it\n") }
        }
        sb.append("\n")

        summary.executedItemResults.forEachIndexed { index, item ->
            val icon = when (item.status) {
                com.example.domain.BatchCommandStatus.SUCCESS -> "✔"
                com.example.domain.BatchCommandStatus.FAILED -> "✖"
                else -> "•"
            }
            val msg = item.executionMessage?.replace("\n", " | ") ?: ""
            sb.append("$icon ${index + 1}. **${item.rawText}**\n   └ $msg\n\n")
        }

        if (summary.salesTotal > 0 || summary.purchasesTotal > 0 || summary.warehouseTransfersCount > 0 || summary.totalInflow > 0 || summary.totalOutflow > 0) {
            sb.append("📊 **الموجز المالي للحزمة:** ")
            if (summary.salesTotal > 0) sb.append("مبيعات: ${currencyFormat.format(summary.salesTotal)} $defaultCurrencySymbol  ")
            if (summary.purchasesTotal > 0) sb.append("مشتريات: ${currencyFormat.format(summary.purchasesTotal)} $defaultCurrencySymbol  ")
            if (summary.warehouseTransfersCount > 0) sb.append("تحويلات مخزنية: ${summary.warehouseTransfersCount}  ")
            if (summary.totalInflow > 0) sb.append("إجمالي الوارد: +${currencyFormat.format(summary.totalInflow)} $defaultCurrencySymbol  ")
            if (summary.totalOutflow > 0) sb.append("إجمالي الصادر: -${currencyFormat.format(summary.totalOutflow)} $defaultCurrencySymbol")
            sb.append("\nتم ترحيل كافة القيود المزدوجة وتحديث المخزون والأرصدة بدقة معالج الدفعات.")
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
}

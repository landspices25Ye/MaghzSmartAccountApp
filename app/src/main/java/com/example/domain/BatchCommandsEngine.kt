package com.example.domain

import com.example.ai.AccountingAssistant
import com.example.ai.LocalAccountingNLP
import com.example.ai.ParsedAccountingIntent
import com.example.ai.PreprocessedCommandsResult
import com.example.data.model.AppCurrency
import com.example.data.model.CashBox
import com.example.data.model.ExpenseCategory
import com.example.data.model.Party
import com.example.data.model.Product
import com.example.data.model.TransactionType
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseStock
import com.example.data.repository.AccountingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DecimalFormat

object BatchCommandsEngine {

    private val decimalFormat = DecimalFormat("#,##0.##")

    val PRESET_TEMPLATES = listOf(
        BatchPresetTemplate(
            id = "daily_sales",
            title = "تحصيلات مبيعات اليوم",
            description = "تسجيل مقبوضات نقدية من عدة عملاء دفعة واحدة",
            commands = listOf(
                "قبضت 450 ريال من العميل محمد علي نقد مبيعات",
                "استلمت 700 ريال من العميل شركة النور",
                "قبض 250 ريال من أحمد سالم سداد حساب"
            )
        ),
        BatchPresetTemplate(
            id = "daily_expenses",
            title = "مصروفات تشغيلية يومية",
            description = "تسجيل بنزين، ضيافة، وفواتير متنوعة دفعة واحدة",
            commands = listOf(
                "صرفت 65 ريال بنزين للسيارة من الصندوق الرئيسي",
                "صرف 30 ريال ضيافة وبوفيه شاي وقهوة",
                "سجل مصروف 120 ريال صيانة كهرباء ومعدات"
            )
        ),
        BatchPresetTemplate(
            id = "supplier_and_transfer",
            title = "سداد مورد وتحويل عهدة",
            description = "دفع مستحقات للموردين مع تحويل نقدية لصندوق العهدة",
            commands = listOf(
                "سددت للمورد مؤسسة الأمل 1200 ريال دفعة حساب",
                "حول 500 ريال من الصندوق الرئيسي إلى صندوق العهدة",
                "سداد 400 ريال للمورد شركة التوزيع"
            )
        ),
        BatchPresetTemplate(
            id = "tabular_customers",
            title = "جدول إضافة عملاء 📊",
            description = "إضافة قائمة عملاء مع أرصدتهم وتواريخهم من جدول أو نص متعدد الأسطر",
            commands = listOf(
                "ضيف العملاء التاليين مع أرصدتهم وتاريخ الرصيد كما في الجدول التالي:",
                "",
                "اسم العميل   الرصيد   تاريخ الرصيد",
                "العميل 1    56644    27-8-2026",
                "العميل 2    2300     27-8-2026",
                "العميل 3    5543     27-8-2026"
            )
        ),
        BatchPresetTemplate(
            id = "sales_purchases_warehouses",
            title = "مبيعات ومشتريات ومخازن 🏪",
            description = "إضافة مخزن، فاتورة مشتريات، فاتورة مبيعات، وتحويل بضاعة بين المخازن",
            commands = listOf(
                "أضف مخزن جديد باسم مخزن جدة في جدة",
                "اشتريت 10 كرتون قهوة عربية مختصة بسعر 50 من المورد شركة البن للمخزن الرئيسي",
                "حول 4 قهوة عربية مختصة من المخزن الرئيسي إلى مخزن جدة",
                "بعت 3 قهوة عربية مختصة للعميل خالد بسعر 85 من المخزن الرئيسي نقداً"
            )
        ),
        BatchPresetTemplate(
            id = "audit_and_reconcile",
            title = "تدقيق وجرد مالي",
            description = "إجراء جرد للصندوق مع تدقيق مالي شامل وميزان المراجعة",
            commands = listOf(
                "تسوية صندوق الصندوق الرئيسي بمبلغ 5000 ريال",
                "دقق الحسابات وافحص التوازن المالي",
                "استعرض ميزان المراجعة والقوائم المالية"
            )
        )
    )

    fun splitBatchText(input: String): List<String> {
        if (input.isBlank()) return emptyList()

        val rawLines = input.lines()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("#") && !it.startsWith("//") }

        val candidateCommands = mutableListOf<String>()

        for (line in rawLines) {
            val cleanLine = line
                .replace(Regex("""^[\s•\-\*]+"""), "")
                .replace(Regex("""^\d+[\.\-\)]\s*"""), "")
                .trim()

            if (cleanLine.isBlank()) continue

            if (cleanLine.contains(";") || cleanLine.contains("؛")) {
                val subParts = cleanLine.split(Regex("""[;؛]"""))
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                candidateCommands.addAll(subParts)
            } else if (rawLines.size == 1 && containsMultipleSentenceCommands(cleanLine)) {
                val splitParts = splitCompoundArabicSentence(cleanLine)
                if (splitParts.size > 1) {
                    candidateCommands.addAll(splitParts)
                } else {
                    candidateCommands.add(cleanLine)
                }
            } else {
                candidateCommands.add(cleanLine)
            }
        }

        return candidateCommands
    }

    private fun containsMultipleSentenceCommands(text: String): Boolean {
        val count = Regex("""(قبض|استلمت|صرفت|صرف|سددت|سداد|دين على|التزام|تحويل|حول|قيد|بعت|اشتريت|توريد|نقل|انقل)\s+\d+""").findAll(text).count()
        return count >= 2
    }

    private fun splitCompoundArabicSentence(text: String): List<String> {
        val regex = Regex("""(?<=\b)\s+(?:و\s+|ثم\s+)(?=(?:قبض|استلمت|صرفت|صرف|سددت|سداد|دين على|التزام|تحويل|حول|قيد|بعت|اشتريت|توريد|نقل|انقل|أضف)\b)""")
        val parts = text.split(regex).map { it.trim() }.filter { it.isNotBlank() }
        return if (parts.isNotEmpty()) parts else listOf(text)
    }

    fun preprocessLocalPromptDirectives(
        input: String,
        defaultCashBoxName: String = "الصندوق الرئيسي"
    ): Pair<String, List<String>> {
        val rawCommands = splitBatchText(input)
        if (rawCommands.isEmpty()) return Pair("لم يتم العثور على أوامر", emptyList())

        val directivesApplied = mutableListOf<String>()
        val lowerInput = input.lowercase()

        val isBatchAddCustomer = lowerInput.contains("ضيف العملاء") || lowerInput.contains("أضف العملاء") ||
                lowerInput.contains("اضف العملاء") || lowerInput.contains("إضافة عملاء") || lowerInput.contains("سجل العملاء")
        val isBatchAddSupplier = lowerInput.contains("ضيف الموردين") || lowerInput.contains("أضف الموردين") ||
                lowerInput.contains("اضف الموردين") || lowerInput.contains("إضافة موردين") || lowerInput.contains("سجل الموردين")

        val finalCommands = mutableListOf<String>()

        if (isBatchAddCustomer || isBatchAddSupplier) {
            val entityTypeLabel = if (isBatchAddCustomer) "عميل" else "مورد"
            directivesApplied.add("استخراج وتفكيك جدول إضافة الـ ${entityTypeLabel}ين")

            for (cmd in rawCommands) {
                if (cmd.contains("العملاء") || cmd.contains("الموردين") || cmd.contains("الرصيد") || cmd.contains("تاريخ")) {
                    if (!cmd.contains(Regex("""\d+"""))) continue
                }

                val numbers = Regex("""\d+(\.\d+)?""").findAll(cmd).map { it.value }.toList()
                if (numbers.isNotEmpty()) {
                    val amount = numbers.first()
                    val namePart = cmd.replace(Regex("""\d+[\.\-\/]?\d*[\.\-\/]?\d*"""), "")
                        .replace("ريال", "").replace("SAR", "").replace("$", "").trim()
                    val cleanName = if (namePart.isNotBlank()) namePart else "طرف جديد"

                    val explicitCmd = "أضف $entityTypeLabel جديد باسم $cleanName برصيد $amount"
                    finalCommands.add(explicitCmd)
                } else {
                    finalCommands.add(cmd)
                }
            }
        } else {
            val boxMatch = Regex("""(من صندوق|من خزينة|من حساب بنك|من بنك)\s+([^\n؛,]+)""", RegexOption.IGNORE_CASE).find(input)
            val boxOverride = boxMatch?.groupValues?.get(2)?.trim()

            val splitMatch = Regex("""(اقسم|قسم|مناصفة|بالنصف)\s+(?:المبلغ|المبالغ|بين)?\s+([^\n؛,و]+)\s+و\s+([^\n؛,]+)""", RegexOption.IGNORE_CASE).find(input)

            if (splitMatch != null) {
                val partyA = splitMatch.groupValues[2].trim()
                val partyB = splitMatch.groupValues[3].trim()
                directivesApplied.add("تقسيم المبالغ مناصفة بين $partyA و $partyB")

                for (cmd in rawCommands) {
                    if (cmd.contains("اقسم") || cmd.contains("قسم")) continue

                    val amountMatch = Regex("""\d+(\.\d+)?""").find(cmd)
                    if (amountMatch != null) {
                        val fullAmount = amountMatch.value.toDoubleOrNull() ?: 0.0
                        val halfAmount = fullAmount / 2.0
                        val formattedHalf = if (halfAmount % 1.0 == 0.0) halfAmount.toLong().toString() else String.format("%.2f", halfAmount)

                        finalCommands.add(cmd.replace(amountMatch.value, formattedHalf) + " للعميل $partyA")
                        finalCommands.add(cmd.replace(amountMatch.value, formattedHalf) + " للعميل $partyB")
                    } else {
                        finalCommands.add(cmd)
                    }
                }
            } else {
                for (cmd in rawCommands) {
                    var processedCmd = cmd
                    if (boxOverride != null && !cmd.contains("صندوق") && !cmd.contains("بنك") && !cmd.contains("مخزن")) {
                        processedCmd = "$cmd من صندوق $boxOverride"
                    }
                    finalCommands.add(processedCmd)
                }
                if (boxOverride != null) {
                    directivesApplied.add("تطبيق المورد على صندوق $boxOverride")
                }
            }
        }

        val summary = if (directivesApplied.isNotEmpty()) {
            "🧠 تم تحليل التوجيهات وتطبيق: " + directivesApplied.joinToString(" • ")
        } else {
            "تم تفكيك النص إلى ${finalCommands.size} أمر فردي صريح جاهز للتنفيذ"
        }

        return Pair(summary, if (finalCommands.isNotEmpty()) finalCommands else rawCommands)
    }

    suspend fun buildBatchItemsFromPreprocessed(
        preprocessed: PreprocessedCommandsResult,
        defaultCurrencySymbol: String,
        defaultCashBoxName: String,
        availableCategories: List<String>,
        products: List<Product> = emptyList(),
        warehouses: List<Warehouse> = emptyList(),
        warehouseStocks: List<WarehouseStock> = emptyList(),
        cashBoxes: List<CashBox> = emptyList(),
        parties: List<Party> = emptyList()
    ): List<BatchCommandItem> = withContext(Dispatchers.Default) {
        val prodNames = products.map { it.name }
        val whNames = warehouses.map { it.name }
        val defaultWhName = warehouses.firstOrNull { it.isDefault }?.name ?: "المخزن الرئيسي"

        val rawItems = preprocessed.atomizedCommands.map { atom ->
            val resolvedIntent = atom.parsedIntent ?: LocalAccountingNLP.parse(
                input = atom.commandText,
                defaultCurrencySymbol = defaultCurrencySymbol,
                defaultCashBoxName = defaultCashBoxName,
                availableCategories = availableCategories,
                availableProducts = prodNames,
                availableWarehouses = whNames,
                defaultWarehouseName = defaultWhName
            )
            BatchCommandItem(
                id = atom.id,
                rawText = atom.commandText,
                parsedIntent = resolvedIntent,
                sourceLineIndices = atom.sourceLineIndices,
                wasCompiledByAi = atom.wasCompiledByAi,
                isSelected = true,
                status = BatchCommandStatus.PENDING
            )
        }

        BatchConflictAnalyzer.analyze(
            items = rawItems,
            products = products,
            warehouses = warehouses,
            warehouseStocks = warehouseStocks,
            cashBoxes = cashBoxes,
            parties = parties,
            defaultCurrencySymbol = defaultCurrencySymbol
        )
    }

    suspend fun parseBatchItems(
        commands: List<String>,
        defaultCurrencySymbol: String,
        defaultCashBoxName: String,
        availableCategories: List<String>,
        assistant: AccountingAssistant? = null,
        repository: AccountingRepository? = null,
        parties: List<Party> = emptyList(),
        cashBoxes: List<CashBox> = emptyList(),
        currencies: List<AppCurrency> = emptyList(),
        expenseCategories: List<ExpenseCategory> = emptyList(),
        availableProducts: List<String> = emptyList(),
        availableWarehouses: List<String> = emptyList()
    ): List<BatchCommandItem> = withContext(Dispatchers.Default) {
        val defaultWhName = availableWarehouses.firstOrNull() ?: "المخزن الرئيسي"
        val result = mutableListOf<BatchCommandItem>()

        for ((index, cmd) in commands.withIndex()) {
            val intent = LocalAccountingNLP.parse(
                input = cmd,
                defaultCurrencySymbol = defaultCurrencySymbol,
                defaultCashBoxName = defaultCashBoxName,
                availableCategories = availableCategories,
                availableProducts = availableProducts,
                availableWarehouses = availableWarehouses,
                defaultWarehouseName = defaultWhName
            )

            result.add(
                BatchCommandItem(
                    rawText = cmd,
                    parsedIntent = intent,
                    sourceLineIndices = listOf(index + 1),
                    wasCompiledByAi = false,
                    isSelected = true,
                    status = BatchCommandStatus.PENDING
                )
            )
        }

        result
    }

    suspend fun executeBatch(
        items: List<BatchCommandItem>,
        assistant: AccountingAssistant,
        repository: AccountingRepository,
        parties: List<Party>,
        cashBoxes: List<CashBox>,
        expenseCategories: List<ExpenseCategory>,
        currencies: List<AppCurrency>,
        currencySymbol: String = "ر.س",
        retryFailedOnly: Boolean = false,
        onProgress: (currentIndex: Int, totalCount: Int, currentItem: BatchCommandItem) -> Unit
    ): BatchExecutionSummary = withContext(Dispatchers.IO) {
        val resultById = items.associateBy { it.id }.toMutableMap()

        val targetItems = items.filter { item ->
            item.isSelected && (
                !retryFailedOnly ||
                    item.status == BatchCommandStatus.FAILED ||
                    item.status == BatchCommandStatus.PENDING
                )
        }

        val totalToProcess = targetItems.size
        val reportBuilder = StringBuilder()

        for ((index, item) in targetItems.withIndex()) {
            val processingCopy = item.copy(status = BatchCommandStatus.PROCESSING)
            onProgress(index + 1, totalToProcess, processingCopy)

            try {
                val currentParties = repository.getAllPartiesList()
                val currentBoxes = repository.getAllCashBoxesList()
                val currentCategories = repository.getAllExpenseCategoriesList()
                val currentCurrencies = repository.getAllCurrenciesList()
                val activeMemories = repository.getActiveAiMemoriesList()
                val currentProducts = repository.getAllProductsList()
                val currentWarehouses = repository.getAllWarehousesList()
                val currentStocks = repository.getAllWarehouseStocksList()

                val assistantResult = if (item.parsedIntent != null && !item.isEdited) {
                    assistant.executePreResolvedIntent(
                        intent = item.parsedIntent,
                        rawInput = item.rawText,
                        repository = repository,
                        existingParties = currentParties,
                        existingBoxes = currentBoxes,
                        existingCategories = currentCategories,
                        existingCurrencies = currentCurrencies,
                        activeMemories = activeMemories,
                        existingProducts = currentProducts,
                        existingWarehouses = currentWarehouses,
                        existingWarehouseStocks = currentStocks
                    )
                } else {
                    assistant.processUserSpeechOrText(
                        input = item.rawText,
                        repository = repository,
                        existingParties = currentParties,
                        existingBoxes = currentBoxes,
                        existingCategories = currentCategories,
                        existingCurrencies = currentCurrencies,
                        activeMemories = activeMemories,
                        isSubCommand = true,
                        existingProducts = currentProducts,
                        existingWarehouses = currentWarehouses,
                        existingWarehouseStocks = currentStocks
                    )
                }

                val updatedItem = if (assistantResult.isSuccess) {
                    val tx = assistantResult.executedTransaction
                    reportBuilder.append("✔ ${index + 1}. [${item.rawText}]: ${assistantResult.reply}\n\n")
                    item.copy(
                        parsedIntent = if (tx != null && tx.amount > 0) item.parsedIntent?.copy(amount = tx.amount) else item.parsedIntent,
                        status = BatchCommandStatus.SUCCESS,
                        executionMessage = assistantResult.reply,
                        createdTransactionId = tx?.id
                    )
                } else {
                    reportBuilder.append("✖ ${index + 1}. [${item.rawText}]: ${assistantResult.reply}\n\n")
                    item.copy(
                        status = BatchCommandStatus.FAILED,
                        executionMessage = assistantResult.reply
                    )
                }

                resultById[item.id] = updatedItem
                onProgress(index + 1, totalToProcess, updatedItem)
            } catch (e: Exception) {
                val errorMsg = e.localizedMessage ?: "خطأ غير متوقع أثناء تنفيذ العملية"
                val failedItem = item.copy(
                    status = BatchCommandStatus.FAILED,
                    executionMessage = errorMsg
                )
                resultById[item.id] = failedItem
                onProgress(index + 1, totalToProcess, failedItem)
                reportBuilder.append("✖ ${index + 1}. [${item.rawText}]: $errorMsg\n\n")
            }
        }

        // Preserve skipped status for unselected items
        items.filter { !it.isSelected }.forEach { unselected ->
            resultById[unselected.id] = unselected.copy(
                status = BatchCommandStatus.SKIPPED,
                executionMessage = "تم استبعادها من الحزمة"
            )
        }

        val orderedResults = items.map { resultById[it.id] ?: it }
        val selectedResults = orderedResults.filter { it.isSelected }
        val successCount = selectedResults.count { it.status == BatchCommandStatus.SUCCESS }
        val failedCount = selectedResults.count { it.status == BatchCommandStatus.FAILED }
        val skippedCount = orderedResults.count { it.status == BatchCommandStatus.SKIPPED || !it.isSelected }

        var totalInflow = 0.0
        var totalOutflow = 0.0
        var salesTotal = 0.0
        var purchasesTotal = 0.0
        var transfersCount = 0

        for (resItem in selectedResults) {
            if (resItem.status != BatchCommandStatus.SUCCESS) continue
            val intent = resItem.parsedIntent
            val amt = intent?.amount ?: 0.0
            when {
                intent?.action == "SALE_INVOICE" || intent?.transactionType == TransactionType.PRODUCT_SALE -> {
                    salesTotal += amt
                    totalInflow += amt
                }
                intent?.action == "PURCHASE_INVOICE" || intent?.transactionType == TransactionType.PRODUCT_PURCHASE -> {
                    purchasesTotal += amt
                    totalOutflow += amt
                }
                intent?.action == "WAREHOUSE_TRANSFER" -> {
                    transfersCount++
                }
                intent?.transactionType == TransactionType.CUSTOMER_RECEIPT ||
                    intent?.transactionType == TransactionType.INCOME -> {
                    totalInflow += amt
                }
                intent?.transactionType == TransactionType.SUPPLIER_PAYMENT ||
                    intent?.transactionType == TransactionType.EXPENSE -> {
                    totalOutflow += amt
                }
            }
        }

        val summaryReport = buildString {
            appendLine("⚡ تقرير تنفيذ حزمة العمليات:")
            appendLine("• إجمالي العمليات في الحزمة: ${selectedResults.size} (معالجة الآن: $totalToProcess)")
            appendLine("• العمليات الناجحة: $successCount")
            appendLine("• العمليات المتعثرة: $failedCount")
            if (skippedCount > 0) appendLine("• العمليات المستبعدة: $skippedCount")
            if (salesTotal > 0) appendLine("• إجمالي فواتير المبيعات: ${decimalFormat.format(salesTotal)} $currencySymbol")
            if (purchasesTotal > 0) appendLine("• إجمالي فواتير المشتريات: ${decimalFormat.format(purchasesTotal)} $currencySymbol")
            if (transfersCount > 0) appendLine("• عدد التحويلات المخزنية: $transfersCount")
            appendLine("• إجمالي المقبوضات والمبيعات: ${decimalFormat.format(totalInflow)} $currencySymbol")
            appendLine("• إجمالي المدفوعات والمشتريات: ${decimalFormat.format(totalOutflow)} $currencySymbol")
            appendLine()
            appendLine("التفاصيل:")
            append(reportBuilder.toString())
        }.trimIndent()

        BatchExecutionSummary(
            totalCommands = selectedResults.size,
            successfulCount = successCount,
            failedCount = failedCount,
            totalInflow = totalInflow,
            totalOutflow = totalOutflow,
            executionReport = summaryReport,
            executedItemResults = orderedResults,
            skippedCount = skippedCount,
            salesTotal = salesTotal,
            purchasesTotal = purchasesTotal,
            warehouseTransfersCount = transfersCount
        )
    }
}

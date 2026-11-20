package com.example.ai

import com.example.BuildConfig
import com.example.data.model.PartyType
import com.example.data.model.TransactionType
import com.example.domain.BatchCommandsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

data class AtomizedCommand(
    val id: String = UUID.randomUUID().toString(),
    val commandText: String,
    val originalSegment: String? = null,
    val estimatedAction: String = "TRANSACTION",
    val inferredType: TransactionType? = null,
    val amount: Double = 0.0,
    val partyName: String? = null,
    val cashBoxName: String? = null,
    val category: String? = null,
    val note: String? = null,
    val parsedIntent: ParsedAccountingIntent? = null,
    val sourceLineIndices: List<Int> = emptyList(),
    val wasCompiledByAi: Boolean = false
)

data class PreprocessedCommandsResult(
    val rawPrompt: String,
    val userIntentSummary: String,
    val globalDirectives: List<String> = emptyList(),
    val atomizedCommands: List<AtomizedCommand>,
    val isProcessedByAi: Boolean = true,
    val totalSourceLines: Int = 0,
    val coveredSourceLines: Int = 0,
    val recoveredLinesCount: Int = 0,
    val chunksProcessed: Int = 1
)

internal data class SourceCommandLine(
    val lineIndex: Int,
    val rawText: String,
    val cleanText: String
)

internal data class InheritedBlockContext(
    val warehouseName: String? = null,
    val cashBoxName: String? = null,
    val partyName: String? = null,
    val partyType: PartyType? = null,
    val isCash: Boolean? = null,
    val splitParties: Pair<String, String>? = null,
    val tableEntityType: PartyType? = null
)

class CommandPreprocessor(
    private val preferencesManager: AiPreferencesManager? = null
) {
    companion object {
        private const val CHUNK_SIZE = 12
        private const val MAX_RETRIES = 2
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    /**
     * Compiles any single or large batch prompt into atomized, context-aware executable commands
     * with chunked Gemini processing, line-coverage verification (0 dropped lines), and rich local fallback.
     */
    suspend fun processPrompt(
        userPrompt: String,
        existingParties: List<String> = emptyList(),
        existingCashBoxes: List<String> = emptyList(),
        availableExpenseCategories: List<String> = emptyList(),
        defaultCashBoxName: String = "الصندوق الرئيسي",
        defaultCurrencySymbol: String = "ر.س",
        existingProducts: List<String> = emptyList(),
        existingWarehouses: List<String> = emptyList(),
        defaultWarehouseName: String = "المخزن الرئيسي",
        initialSessionContext: AgentSessionContext = AgentSessionContext(),
        onProgress: ((currentChunk: Int, totalChunks: Int, stageLabel: String) -> Unit)? = null
    ): PreprocessedCommandsResult = withContext(Dispatchers.IO) {
        val trimmedPrompt = userPrompt.trim()
        if (trimmedPrompt.isBlank()) {
            return@withContext PreprocessedCommandsResult(
                rawPrompt = userPrompt,
                userIntentSummary = "لم يتم تقديم نص للمعالجة",
                atomizedCommands = emptyList(),
                isProcessedByAi = false
            )
        }

        val prepared = prepareSourceLines(
            prompt = trimmedPrompt,
            existingWarehouses = existingWarehouses,
            existingCashBoxes = existingCashBoxes
        )

        val apiKey = preferencesManager?.getEffectiveApiKey() ?: BuildConfig.GEMINI_API_KEY
        if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY") {
            onProgress?.invoke(1, 1, "تحليل محلي ذكي للسياق والأوامر...")
            return@withContext processLocally(
                rawPrompt = trimmedPrompt,
                prepared = prepared,
                defaultCashBoxName = defaultCashBoxName,
                defaultCurrencySymbol = defaultCurrencySymbol,
                availableCategories = availableExpenseCategories,
                existingProducts = existingProducts,
                existingWarehouses = existingWarehouses,
                defaultWarehouseName = defaultWarehouseName,
                initialContext = initialSessionContext
            )
        }

        val selectedModel = preferencesManager?.getEffectiveModel() ?: AiPreferencesManager.DEFAULT_MODEL
        val substantiveLines = prepared.substantiveLines
        if (substantiveLines.isEmpty()) {
            return@withContext processLocally(
                rawPrompt = trimmedPrompt,
                prepared = prepared,
                defaultCashBoxName = defaultCashBoxName,
                defaultCurrencySymbol = defaultCurrencySymbol,
                availableCategories = availableExpenseCategories,
                existingProducts = existingProducts,
                existingWarehouses = existingWarehouses,
                defaultWarehouseName = defaultWarehouseName,
                initialContext = initialSessionContext
            )
        }

        val chunks = substantiveLines.chunked(CHUNK_SIZE)
        val totalChunks = chunks.size
        val allAtomized = mutableListOf<AtomizedCommand>()
        val allAiDirectives = mutableListOf<String>()
        allAiDirectives.addAll(prepared.directivesDescriptions)
        var summaryFromAi = ""
        var runningSession = initialSessionContext
        var aiSucceededChunks = 0

        for ((chunkIdx, chunkLines) in chunks.withIndex()) {
            onProgress?.invoke(
                chunkIdx + 1,
                totalChunks,
                if (totalChunks > 1) "جاري تحليل الحزمة ${chunkIdx + 1} من $totalChunks (${chunkLines.size} سطور)..." else "جاري التحليل الذكي وتطبيق السياق..."
            )

            val aiChunkResult = compileChunkWithGemini(
                chunkLines = chunkLines,
                globalContextDirectives = prepared.directiveHeaderText,
                runningSession = runningSession,
                existingParties = existingParties,
                existingCashBoxes = existingCashBoxes,
                availableExpenseCategories = availableExpenseCategories,
                defaultCashBoxName = defaultCashBoxName,
                defaultCurrencySymbol = defaultCurrencySymbol,
                existingProducts = existingProducts,
                existingWarehouses = existingWarehouses,
                defaultWarehouseName = defaultWarehouseName,
                apiKey = apiKey,
                selectedModel = selectedModel
            )

            if (aiChunkResult != null && aiChunkResult.commands.isNotEmpty()) {
                aiSucceededChunks++
                if (summaryFromAi.isBlank() && aiChunkResult.summary.isNotBlank()) {
                    summaryFromAi = aiChunkResult.summary
                }
                aiChunkResult.directives.forEach { d ->
                    if (d.isNotBlank() && d !in allAiDirectives) allAiDirectives.add(d)
                }

                // Verify completeness inside this chunk immediately
                val chunkCovered = aiChunkResult.commands.flatMap { it.sourceLineIndices }.toSet()
                val missingInChunk = chunkLines.filter { it.lineIndex !in chunkCovered }

                allAtomized.addAll(aiChunkResult.commands)

                if (missingInChunk.isNotEmpty()) {
                    val recovered = compileLinesLocally(
                        lines = missingInChunk,
                        blockContext = prepared.blockContext,
                        startingSession = runningSession,
                        defaultCashBoxName = defaultCashBoxName,
                        defaultCurrencySymbol = defaultCurrencySymbol,
                        availableCategories = availableExpenseCategories,
                        existingProducts = existingProducts,
                        existingWarehouses = existingWarehouses,
                        defaultWarehouseName = defaultWarehouseName
                    )
                    allAtomized.addAll(recovered.first)
                    runningSession = recovered.second
                }

                // Advance running session context from the last AI command
                aiChunkResult.commands.lastOrNull()?.parsedIntent?.let { lastIntent ->
                    runningSession = SessionContextResolver.updateContext(runningSession, lastIntent)
                }
            } else {
                // Chunk failed on network/API: seamless local fallback for THIS chunk only, preserving order!
                val localChunk = compileLinesLocally(
                    lines = chunkLines,
                    blockContext = prepared.blockContext,
                    startingSession = runningSession,
                    defaultCashBoxName = defaultCashBoxName,
                    defaultCurrencySymbol = defaultCurrencySymbol,
                    availableCategories = availableExpenseCategories,
                    existingProducts = existingProducts,
                    existingWarehouses = existingWarehouses,
                    defaultWarehouseName = defaultWarehouseName
                )
                allAtomized.addAll(localChunk.first)
                runningSession = localChunk.second
            }
        }

        // Global verification pass: sort by first sourceLineIndex & recover any uncovered source line
        val coveredAll = allAtomized.flatMap { it.sourceLineIndices }.toSet()
        val missingGlobal = substantiveLines.filter { it.lineIndex !in coveredAll }
        var recoveredCount = allAtomized.count { !it.wasCompiledByAi }

        if (missingGlobal.isNotEmpty()) {
            val extra = compileLinesLocally(
                lines = missingGlobal,
                blockContext = prepared.blockContext,
                startingSession = runningSession,
                defaultCashBoxName = defaultCashBoxName,
                defaultCurrencySymbol = defaultCurrencySymbol,
                availableCategories = availableExpenseCategories,
                existingProducts = existingProducts,
                existingWarehouses = existingWarehouses,
                defaultWarehouseName = defaultWarehouseName
            )
            allAtomized.addAll(extra.first)
            recoveredCount += extra.first.size
        }

        val orderedCommands = allAtomized.sortedBy { it.sourceLineIndices.minOrNull() ?: Int.MAX_VALUE }
        val finalCoveredCount = orderedCommands.flatMap { it.sourceLineIndices }.distinct().count { idx ->
            substantiveLines.any { it.lineIndex == idx }
        }.coerceAtLeast(if (orderedCommands.isNotEmpty()) substantiveLines.size else 0)

        val finalSummary = buildString {
            append(
                summaryFromAi.ifBlank {
                    "تم تحليل ${orderedCommands.size} أمر محاسبي/مخزني وتطبيق التوجيهات السياقية"
                }
            )
            if (totalChunks > 1) {
                append(" • (تمت معالجة $totalChunks حزم)")
            }
            if (recoveredCount > 0 && aiSucceededChunks > 0) {
                append(" • تم استكمال $recoveredCount سطر محلياً لضمان عدم إسقاط أي أمر")
            }
        }

        PreprocessedCommandsResult(
            rawPrompt = userPrompt,
            userIntentSummary = finalSummary,
            globalDirectives = allAiDirectives.distinct(),
            atomizedCommands = orderedCommands,
            isProcessedByAi = aiSucceededChunks > 0,
            totalSourceLines = substantiveLines.size,
            coveredSourceLines = finalCoveredCount,
            recoveredLinesCount = recoveredCount,
            chunksProcessed = totalChunks
        )
    }

    private data class AiChunkOutput(
        val summary: String,
        val directives: List<String>,
        val commands: List<AtomizedCommand>
    )

    private fun compileChunkWithGemini(
        chunkLines: List<SourceCommandLine>,
        globalContextDirectives: String,
        runningSession: AgentSessionContext,
        existingParties: List<String>,
        existingCashBoxes: List<String>,
        availableExpenseCategories: List<String>,
        defaultCashBoxName: String,
        defaultCurrencySymbol: String,
        existingProducts: List<String>,
        existingWarehouses: List<String>,
        defaultWarehouseName: String,
        apiKey: String,
        selectedModel: String
    ): AiChunkOutput? {
        val categoriesStr = if (availableExpenseCategories.isNotEmpty()) availableExpenseCategories.joinToString(", ") else "إيجار, فواتير, بنزين, رواتب, صيانة, ضيافة, مشتريات, نثرية"
        val partiesStr = if (existingParties.isNotEmpty()) existingParties.joinToString(", ") else "عميل, مورد"
        val boxesStr = if (existingCashBoxes.isNotEmpty()) existingCashBoxes.joinToString(", ") else defaultCashBoxName
        val productsStr = if (existingProducts.isNotEmpty()) existingProducts.joinToString(", ") else "أصناف عامة"
        val warehousesStr = if (existingWarehouses.isNotEmpty()) existingWarehouses.joinToString(", ") else defaultWarehouseName

        val numberedBody = chunkLines.joinToString("\n") { "[L${it.lineIndex}] ${it.rawText}" }
        val sessionLine = runningSession.toPromptSummary()

        val systemInstructionText = """
            أنت "مترجم ومفكك الدفعات المحاسبية الخبير" (Structured Batch Compiler).
            مهمتك: تحويل كل سطر مرقم [L#] إلى أمر ذري مهيكل (AtomizedCommand) يحتوي على نية تنفيذ مكتملة (parsedIntent).

            قاعدة حرجة غير قابلة للكسر:
            - ممنوع تماماً إسقاط أو دمج أو تجاهل أي سطر مرقم من [L${chunkLines.first().lineIndex}] إلى [L${chunkLines.last().lineIndex}].
            - يجب أن يظهر كل رقم سطر في حقل sourceLineIndices (مثال: [1] أو [2, 3]).
            - إذا طلب التوجيه العام أو السطر تقسيم مبلغ (مثل اقسم مناصفة بين أ و ب)، ولد أمرين يحمل كلاهما نفس رقم السطر في sourceLineIndices.
            - ورّث التوجيهات العامة وسياق الجلسة (المخزن، الصندوق، العميل/المورد، طريقة الدفع نقدي/آجل) لأي سطر لم يذكرها صراحةً.

            بيانات النظام:
            • الصناديق: $boxesStr (الافتراضي: $defaultCashBoxName)
            • المخازن: $warehousesStr (الافتراضي: $defaultWarehouseName)
            • الأصناف المسجلة: $productsStr
            • العملاء والموردون: $partiesStr
            • بنود المصروفات: $categoriesStr
            • العملة الافتراضية: $defaultCurrencySymbol
            ${if (sessionLine.isNotBlank()) "• $sessionLine" else ""}

            أعد JSON حصراً بدون أي markdown بهذا الشكل:
            {
              "userIntentSummary": "ملخص مختصر لنية المستخدم",
              "globalDirectives": ["قاعدة 1"],
              "atomizedCommands": [
                {
                  "sourceLineIndices": [1],
                  "commandText": "نص الأمر الكامل الواضح باللغة العربية متضمناً السياق الموروث",
                  "action": "SALE_INVOICE|PURCHASE_INVOICE|WAREHOUSE_TRANSFER|ADJUST_STOCK|TRANSACTION|MANAGE_ENTITY|RECONCILE|AUDIT|INVENTORY_QUERY",
                  "entityOperation": "ADD_PARTY|UPDATE_PARTY|ADD_PRODUCT|ADD_WAREHOUSE|ADD_CASH_BOX|TRANSFER_CASH|DELETE_TRANSACTION أو null",
                  "transactionType": "PRODUCT_SALE|PRODUCT_PURCHASE|CUSTOMER_RECEIPT|SUPPLIER_PAYMENT|EXPENSE|INCOME|CUSTOMER_NEW_DEBIT|SUPPLIER_NEW_CREDIT|TRANSFER أو null",
                  "partyName": "اسم الطرف أو null",
                  "partyType": "CUSTOMER|SUPPLIER أو null",
                  "phone": "رقم الهاتف أو null",
                  "cashBoxName": "اسم الصندوق أو $defaultCashBoxName",
                  "targetCashBoxName": "صندوق التحويل أو null",
                  "warehouseName": "اسم المخزن أو $defaultWarehouseName",
                  "targetWarehouseName": "المخزن المستلم للتحويل أو null",
                  "isCash": true,
                  "paidAmount": null,
                  "discount": 0.0,
                  "amount": 0.0,
                  "currency": "$defaultCurrencySymbol",
                  "category": "بند المصروف أو فارغ",
                  "newName": "اسم صنف/كيان جديد أو null",
                  "initialBalance": 0.0,
                  "productUnit": "الوحدة أو null",
                  "costPrice": null,
                  "sellingPrice": null,
                  "initialQuantity": 0.0,
                  "description": "وصف العملية",
                  "items": [
                    {"productName": "اسم الصنف", "quantity": 1.0, "unitPrice": null, "unit": ""}
                  ]
                }
              ]
            }
        """.trimIndent()

        val userPayload = buildString {
            if (globalContextDirectives.isNotBlank()) {
                append("التوجيهات العامة والجداول الترويسية المطبقة على الحزمة:\n")
                append(globalContextDirectives)
                append("\n\n")
            }
            append("الأسطر المراد تفكيكها بدقة دون إسقاط أي سطر:\n")
            append(numberedBody)
        }

        val requestJson = JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().apply {
                    put(JSONObject().apply { put("text", systemInstructionText) })
                })
            })
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply { put("text", userPayload) })
                    })
                })
            })
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
                put("temperature", 0.1)
                put("maxOutputTokens", 8192)
            })
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/$selectedModel:generateContent?key=$apiKey"
        val request = Request.Builder()
            .url(url)
            .post(requestJson.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val respBody = executeWithRetry(request) ?: return null
        return try {
            val jsonRoot = JSONObject(respBody)
            val candidates = jsonRoot.optJSONArray("candidates") ?: return null
            if (candidates.length() == 0) return null
            val rawText = candidates.getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
                .trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()

            val parsedJson = JSONObject(rawText)
            val summary = parsedJson.optString("userIntentSummary", "")
            val directivesArr = parsedJson.optJSONArray("globalDirectives") ?: JSONArray()
            val directives = mutableListOf<String>()
            for (i in 0 until directivesArr.length()) {
                directivesArr.optString(i)?.takeIf { it.isNotBlank() }?.let { directives.add(it) }
            }

            val commandsArr = parsedJson.optJSONArray("atomizedCommands") ?: JSONArray()
            val validIndices = chunkLines.map { it.lineIndex }.toSet()
            val commands = mutableListOf<AtomizedCommand>()

            for (i in 0 until commandsArr.length()) {
                val obj = commandsArr.optJSONObject(i) ?: continue
                val cmdText = obj.optString("commandText", "").trim()
                if (cmdText.isBlank()) continue

                val indices = mutableListOf<Int>()
                val idxArr = obj.optJSONArray("sourceLineIndices")
                if (idxArr != null) {
                    for (j in 0 until idxArr.length()) {
                        val idxVal = idxArr.optInt(j, -1)
                        if (idxVal in validIndices) indices.add(idxVal)
                    }
                }
                if (indices.isEmpty() && i < chunkLines.size) {
                    // Fallback line correlation if model omitted sourceLineIndices
                    indices.add(chunkLines[i].lineIndex)
                }

                val parsedIntent = jsonObjectToParsedIntent(
                    obj = obj,
                    fallbackCommandText = cmdText,
                    defaultCashBoxName = defaultCashBoxName,
                    defaultCurrencySymbol = defaultCurrencySymbol,
                    defaultWarehouseName = defaultWarehouseName
                )

                val computedAmount = if (parsedIntent.amount > 0.0) {
                    parsedIntent.amount
                } else if (parsedIntent.productItems.isNotEmpty()) {
                    parsedIntent.productItems.sumOf { (it.unitPrice ?: 0.0) * it.quantity }
                } else {
                    0.0
                }

                commands.add(
                    AtomizedCommand(
                        commandText = cmdText,
                        originalSegment = indices.firstOrNull()?.let { idx -> chunkLines.firstOrNull { it.lineIndex == idx }?.rawText },
                        estimatedAction = parsedIntent.action,
                        inferredType = parsedIntent.transactionType,
                        amount = computedAmount,
                        partyName = parsedIntent.partyName,
                        cashBoxName = parsedIntent.cashBoxName,
                        category = parsedIntent.category.takeIf { it.isNotBlank() },
                        note = parsedIntent.description.takeIf { it.isNotBlank() },
                        parsedIntent = parsedIntent.copy(amount = computedAmount),
                        sourceLineIndices = indices.distinct(),
                        wasCompiledByAi = true
                    )
                )
            }

            AiChunkOutput(summary = summary, directives = directives, commands = commands)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun jsonObjectToParsedIntent(
        obj: JSONObject,
        fallbackCommandText: String,
        defaultCashBoxName: String,
        defaultCurrencySymbol: String,
        defaultWarehouseName: String
    ): ParsedAccountingIntent {
        val action = obj.optString("action", "TRANSACTION").ifBlank { "TRANSACTION" }
        val typeStr = obj.optString("transactionType", "")
        val txType = try {
            if (typeStr.isNotBlank() && typeStr != "null") TransactionType.valueOf(typeStr.uppercase()) else null
        } catch (_: Exception) { null }

        val pTypeStr = obj.optString("partyType", "")
        val partyType = try {
            if (pTypeStr.isNotBlank() && pTypeStr != "null") PartyType.valueOf(pTypeStr.uppercase()) else null
        } catch (_: Exception) { null }

        val itemsList = mutableListOf<ParsedInvoiceItem>()
        val itemsJson = obj.optJSONArray("items")
        if (itemsJson != null) {
            for (k in 0 until itemsJson.length()) {
                val itemObj = itemsJson.optJSONObject(k) ?: continue
                val pName = itemObj.optString("productName", "").trim()
                if (pName.isNotBlank() && pName != "null") {
                    val uPrice = if (!itemObj.isNull("unitPrice")) itemObj.optDouble("unitPrice").takeIf { !it.isNaN() && it >= 0.0 } else null
                    itemsList.add(
                        ParsedInvoiceItem(
                            productName = pName,
                            quantity = itemObj.optDouble("quantity", 1.0).takeIf { !it.isNaN() && it > 0.0 } ?: 1.0,
                            unitPrice = uPrice,
                            unit = itemObj.optString("unit", "").takeIf { it != "null" } ?: ""
                        )
                    )
                }
            }
        }

        val isCashVal = if (obj.has("isCash") && !obj.isNull("isCash")) obj.optBoolean("isCash", true) else null
        val paidAmt = if (obj.has("paidAmount") && !obj.isNull("paidAmount")) obj.optDouble("paidAmount").takeIf { !it.isNaN() } else null

        val entityOp = obj.optString("entityOperation", "")
            .takeIf { it.isNotBlank() && it != "null" }
            ?.uppercase()

        return ParsedAccountingIntent(
            action = action,
            transactionType = txType,
            partyName = obj.optString("partyName", "").takeIf { it.isNotBlank() && it != "null" },
            partyType = partyType,
            partyPhone = obj.optString("phone", "").takeIf { it.isNotBlank() && it != "null" },
            cashBoxName = obj.optString("cashBoxName", "").takeIf { it.isNotBlank() && it != "null" } ?: defaultCashBoxName,
            targetCashBoxName = obj.optString("targetCashBoxName", "").takeIf { it.isNotBlank() && it != "null" },
            category = obj.optString("category", "").takeIf { it.isNotBlank() && it != "null" } ?: "",
            currency = obj.optString("currency", "").takeIf { it.isNotBlank() && it != "null" } ?: defaultCurrencySymbol,
            amount = obj.optDouble("amount", 0.0).takeIf { !it.isNaN() } ?: 0.0,
            description = obj.optString("description", "").takeIf { it.isNotBlank() && it != "null" } ?: fallbackCommandText,
            replyMessage = fallbackCommandText,
            entityOperation = entityOp,
            newName = obj.optString("newName", "").takeIf { it.isNotBlank() && it != "null" },
            initialBalance = obj.optDouble("initialBalance", obj.optDouble("amount", 0.0)).takeIf { !it.isNaN() } ?: 0.0,
            warehouseName = obj.optString("warehouseName", "").takeIf { it.isNotBlank() && it != "null" } ?: defaultWarehouseName,
            targetWarehouseName = obj.optString("targetWarehouseName", "").takeIf { it.isNotBlank() && it != "null" },
            productItems = itemsList,
            isCash = isCashVal,
            paidAmount = paidAmt,
            discount = obj.optDouble("discount", 0.0).takeIf { !it.isNaN() && it >= 0.0 } ?: 0.0,
            productUnit = obj.optString("productUnit", "").takeIf { it.isNotBlank() && it != "null" },
            costPrice = if (obj.has("costPrice") && !obj.isNull("costPrice")) obj.optDouble("costPrice").takeIf { !it.isNaN() } else null,
            sellingPrice = if (obj.has("sellingPrice") && !obj.isNull("sellingPrice")) obj.optDouble("sellingPrice").takeIf { !it.isNaN() } else null,
            initialQuantity = obj.optDouble("initialQuantity", 0.0).takeIf { !it.isNaN() } ?: 0.0
        )
    }

    private fun executeWithRetry(request: Request): String? {
        var attempt = 0
        var backoffMs = 650L
        while (attempt <= MAX_RETRIES) {
            try {
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        return response.body?.string()
                    }
                    val retryable = (response.code == 429 || response.code in 500..599) && attempt < MAX_RETRIES
                    if (!retryable) return null
                }
            } catch (_: java.io.IOException) {
                if (attempt >= MAX_RETRIES) return null
            }
            attempt++
            try {
                Thread.sleep(backoffMs)
            } catch (_: InterruptedException) {
                return null
            }
            backoffMs *= 2
        }
        return null
    }

    private data class PreparedLinesResult(
        val substantiveLines: List<SourceCommandLine>,
        val blockContext: InheritedBlockContext,
        val directivesDescriptions: List<String>,
        val directiveHeaderText: String
    )

    private fun prepareSourceLines(
        prompt: String,
        existingWarehouses: List<String>,
        existingCashBoxes: List<String>
    ): PreparedLinesResult {
        val rawSegments = BatchCommandsEngine.splitBatchText(prompt)
        val directivesDescriptions = mutableListOf<String>()
        val headerTextLines = mutableListOf<String>()

        var ctx = InheritedBlockContext()

        val lowerAll = prompt.lowercase()
        val isBatchAddCustomer = lowerAll.contains("ضيف العملاء") || lowerAll.contains("أضف العملاء") ||
            lowerAll.contains("اضف العملاء") || lowerAll.contains("إضافة عملاء") || lowerAll.contains("سجل العملاء")
        val isBatchAddSupplier = lowerAll.contains("ضيف الموردين") || lowerAll.contains("أضف الموردين") ||
            lowerAll.contains("اضف الموردين") || lowerAll.contains("إضافة موردين") || lowerAll.contains("سجل الموردين")

        if (isBatchAddCustomer) {
            ctx = ctx.copy(tableEntityType = PartyType.CUSTOMER)
            directivesDescriptions.add("استخراج جدول إضافة عملاء")
        } else if (isBatchAddSupplier) {
            ctx = ctx.copy(tableEntityType = PartyType.SUPPLIER)
            directivesDescriptions.add("استخراج جدول إضافة موردين")
        }

        // Global split directive
        val splitMatch = Regex("""(اقسم|قسم|مناصفة|بالنصف)\s+(?:المبلغ|المبالغ|بين)?\s+([^\n؛,و]+)\s+و\s+([^\n؛,]+)""", RegexOption.IGNORE_CASE).find(prompt)
        if (splitMatch != null) {
            val a = splitMatch.groupValues[2].trim()
            val b = splitMatch.groupValues[3].trim()
            ctx = ctx.copy(splitParties = a to b)
            directivesDescriptions.add("تقسيم المبالغ مناصفة بين $a و $b")
        }

        val substantive = mutableListOf<SourceCommandLine>()
        var lineCounter = 0

        for (seg in rawSegments) {
            val clean = seg.trim()
            if (clean.isBlank()) continue
            val lower = clean.lowercase()

            // Detect table header row or pure directive intro line (no digits and directive keywords)
            val hasDigits = Regex("""[0-9٠-٩]""").containsMatchIn(clean)
            val isTableHeader = !hasDigits && (
                (lower.contains("اسم") && (lower.contains("رصيد") || lower.contains("سعر") || lower.contains("كمية"))) ||
                    (lower.contains("العملاء") && (lower.contains("التاريخ") || lower.contains("الجدول"))) ||
                    (lower.contains("الموردين") && (lower.contains("التاريخ") || lower.contains("الجدول")))
                )
            val isDirectiveLine = !hasDigits && (
                lower.contains("اجعل") || lower.contains("سجل العمليات") || lower.contains("سجل التالي") ||
                    lower.contains("جميع العمليات") || lower.contains("كل العمليات") || lower.contains("كلها") ||
                    lower.contains("اقسم") || lower.contains("قسم ") ||
                    lower.endsWith(":")
                )

            if (isTableHeader || isDirectiveLine) {
                headerTextLines.add(clean)
                ctx = extractDirectiveUpdates(clean, ctx, existingWarehouses, existingCashBoxes, directivesDescriptions)
                continue
            }

            lineCounter++
            substantive.add(
                SourceCommandLine(
                    lineIndex = lineCounter,
                    rawText = seg,
                    cleanText = clean
                )
            )
        }

        // Also check preamble fragments inside the whole prompt if directives weren't standalone lines
        ctx = extractDirectiveUpdates(prompt, ctx, existingWarehouses, existingCashBoxes, directivesDescriptions)

        return PreparedLinesResult(
            substantiveLines = substantive,
            blockContext = ctx,
            directivesDescriptions = directivesDescriptions.distinct(),
            directiveHeaderText = headerTextLines.joinToString("\n")
        )
    }

    private fun extractDirectiveUpdates(
        text: String,
        current: InheritedBlockContext,
        existingWarehouses: List<String>,
        existingCashBoxes: List<String>,
        directivesOut: MutableList<String>
    ): InheritedBlockContext {
        var next = current
        val hasDirectSignal = text.contains("اجعل") || text.contains("كلها") || text.contains("جميع العمليات") ||
            text.contains("كل العمليات") || text.contains("سجل التالي") || text.contains("العمليات التالية") ||
            !Regex("""[0-9٠-٩]""").containsMatchIn(text)

        if (!hasDirectSignal) return next

        // Warehouse directive: check known warehouses first (longest match), then regex stopping before party/payment clauses
        val stopDirectiveWords = setOf(
            "للعميل", "العميل", "للمورد", "المورد", "بالآجل", "بالاجل", "بالأجل",
            "نقداً", "نقدا", "كاش", "آجل", "اجل", "على", "من", "في", "إلى", "الى"
        )
        val matchedKnownWh = existingWarehouses
            .sortedByDescending { it.length }
            .firstOrNull { text.contains(it, ignoreCase = true) }
        val whMatch = Regex("""(?:في|من|بـ?|المخزن هو|المستودع هو)\s*(مخزن\s+[^\n؛,.:]+|المخزن\s+[^\n؛,.:]+|مستودع\s+[^\n؛,.:]+)""").find(text)
        val foundWh = matchedKnownWh ?: whMatch?.groupValues?.get(1)?.trim()
            ?.takeWhile { it != ':' && it != '،' }
            ?.split(Regex("\\s+"))
            ?.takeWhile { it !in stopDirectiveWords }
            ?.take(3)
            ?.joinToString(" ")

        if (!foundWh.isNullOrBlank() && next.warehouseName == null) {
            next = next.copy(warehouseName = foundWh)
            directivesOut.add("المخزن الافتراضي للحزمة: $foundWh")
        }

        // Cashbox directive
        val matchedKnownBox = existingCashBoxes
            .sortedByDescending { it.length }
            .firstOrNull { text.contains(it, ignoreCase = true) }
        val boxMatch = Regex("""(?:من صندوق|في صندوق|من خزينة|من حساب بنك|من بنك|عن طريق بنك|الصندوق هو)\s+([^\n؛,.:]+)""").find(text)
        val foundBox = matchedKnownBox ?: boxMatch?.groupValues?.get(1)?.trim()
            ?.split(Regex("\\s+"))
            ?.takeWhile { it !in stopDirectiveWords }
            ?.take(3)
            ?.joinToString(" ")
        if (!foundBox.isNullOrBlank() && next.cashBoxName == null) {
            next = next.copy(cashBoxName = foundBox)
            directivesOut.add("الصندوق/البنك المعتمد: $foundBox")
        }

        // Party directive
        val custMatch = Regex("""(?:للعميل|العميل هو|باسم العميل)\s+([^\n؛,.:]+)""").find(text)
        val suppMatch = Regex("""(?:من المورد|للمورد|المورد هو)\s+([^\n؛,.:]+)""").find(text)
        if (custMatch != null && next.partyName == null) {
            val cName = custMatch.groupValues[1].trim().split(Regex("\\s+")).takeWhile { it !in listOf("نقداً", "نقدا", "آجل", "اجل", "بالآجل", "على") }.take(3).joinToString(" ")
            if (cName.isNotBlank()) {
                next = next.copy(partyName = cName, partyType = PartyType.CUSTOMER)
                directivesOut.add("العميل المحدد للحزمة: $cName")
            }
        } else if (suppMatch != null && next.partyName == null) {
            val sName = suppMatch.groupValues[1].trim().split(Regex("\\s+")).takeWhile { it !in listOf("نقداً", "نقدا", "آجل", "اجل", "بالآجل", "على") }.take(3).joinToString(" ")
            if (sName.isNotBlank()) {
                next = next.copy(partyName = sName, partyType = PartyType.SUPPLIER)
                directivesOut.add("المورد المحدد للحزمة: $sName")
            }
        }

        // Payment mode directive
        if (next.isCash == null) {
            val lower = text.lowercase()
            if (lower.contains("بالآجل") || lower.contains("بالاجل") || lower.contains("على الحساب") || lower.contains("آجل")) {
                next = next.copy(isCash = false)
                directivesOut.add("طريقة الدفع: آجل على الحساب")
            } else if (lower.contains("نقداً") || lower.contains("نقدا") || lower.contains("كاش")) {
                next = next.copy(isCash = true)
                directivesOut.add("طريقة الدفع: نقدي")
            }
        }

        return next
    }

    private fun processLocally(
        rawPrompt: String,
        prepared: PreparedLinesResult,
        defaultCashBoxName: String,
        defaultCurrencySymbol: String,
        availableCategories: List<String>,
        existingProducts: List<String>,
        existingWarehouses: List<String>,
        defaultWarehouseName: String,
        initialContext: AgentSessionContext
    ): PreprocessedCommandsResult {
        val (atomized, _) = compileLinesLocally(
            lines = prepared.substantiveLines,
            blockContext = prepared.blockContext,
            startingSession = initialContext,
            defaultCashBoxName = defaultCashBoxName,
            defaultCurrencySymbol = defaultCurrencySymbol,
            availableCategories = availableCategories,
            existingProducts = existingProducts,
            existingWarehouses = existingWarehouses,
            defaultWarehouseName = defaultWarehouseName
        )

        val summary = if (prepared.directivesDescriptions.isNotEmpty()) {
            "🧠 تم تحليل ${atomized.size} أمر وتطبيق: " + prepared.directivesDescriptions.joinToString(" • ")
        } else {
            "تم تفكيك النص إلى ${atomized.size} أمر فردي صريح جاهز للمعاينة"
        }

        return PreprocessedCommandsResult(
            rawPrompt = rawPrompt,
            userIntentSummary = summary,
            globalDirectives = prepared.directivesDescriptions.ifEmpty { listOf("تمت المعالجة وتوريث السياق محلياً") },
            atomizedCommands = atomized,
            isProcessedByAi = false,
            totalSourceLines = prepared.substantiveLines.size,
            coveredSourceLines = prepared.substantiveLines.size,
            recoveredLinesCount = 0,
            chunksProcessed = 1
        )
    }

    private fun compileLinesLocally(
        lines: List<SourceCommandLine>,
        blockContext: InheritedBlockContext,
        startingSession: AgentSessionContext,
        defaultCashBoxName: String,
        defaultCurrencySymbol: String,
        availableCategories: List<String>,
        existingProducts: List<String>,
        existingWarehouses: List<String>,
        defaultWarehouseName: String
    ): Pair<List<AtomizedCommand>, AgentSessionContext> {
        val out = mutableListOf<AtomizedCommand>()
        var session = startingSession
        val effectiveDefaultWh = blockContext.warehouseName ?: defaultWarehouseName
        val effectiveDefaultBox = blockContext.cashBoxName ?: defaultCashBoxName

        for (src in lines) {
            val raw = src.cleanText

            // Table row mode (Customer / Supplier batch import)
            if (blockContext.tableEntityType != null) {
                val numbers = Regex("""\d+(\.\d+)?""").findAll(raw).map { it.value }.toList()
                val roleLabel = if (blockContext.tableEntityType == PartyType.CUSTOMER) "عميل" else "مورد"
                val explicitText = if (numbers.isNotEmpty()) {
                    val amt = numbers.first()
                    val namePart = raw.replace(Regex("""\d+[\.\-\/]?\d*[\.\-\/]?\d*"""), "")
                        .replace("ريال", "").replace("SAR", "").replace("$", "").trim()
                        .ifBlank { "$roleLabel جديد" }
                    "أضف $roleLabel جديد باسم $namePart برصيد $amt"
                } else {
                    raw
                }
                val parsed = LocalAccountingNLP.parse(
                    input = explicitText,
                    defaultCurrencySymbol = defaultCurrencySymbol,
                    defaultCashBoxName = effectiveDefaultBox,
                    availableCategories = availableCategories,
                    availableProducts = existingProducts,
                    availableWarehouses = existingWarehouses,
                    defaultWarehouseName = effectiveDefaultWh
                )
                out.add(
                    AtomizedCommand(
                        commandText = explicitText,
                        originalSegment = src.rawText,
                        estimatedAction = parsed.action,
                        inferredType = parsed.transactionType,
                        amount = parsed.amount,
                        partyName = parsed.partyName,
                        cashBoxName = parsed.cashBoxName,
                        category = parsed.category.takeIf { it.isNotBlank() },
                        note = parsed.description,
                        parsedIntent = parsed,
                        sourceLineIndices = listOf(src.lineIndex),
                        wasCompiledByAi = false
                    )
                )
                session = SessionContextResolver.updateContext(session, parsed)
                continue
            }

            // Half-split directive
            val splitPair = blockContext.splitParties
            val amountMatch = if (splitPair != null) Regex("""\d+(\.\d+)?""").find(raw) else null
            if (splitPair != null && amountMatch != null) {
                val fullAmt = amountMatch.value.toDoubleOrNull() ?: 0.0
                val half = fullAmt / 2.0
                val halfStr = if (half % 1.0 == 0.0) half.toLong().toString() else String.format(java.util.Locale.US, "%.2f", half)
                val targets = listOf(splitPair.first, splitPair.second)
                for (targetParty in targets) {
                    val splitCmdText = applyBlockContextToCommandText(
                        cmdText = raw.replaceFirst(amountMatch.value, halfStr) + " للعميل $targetParty",
                        ctx = blockContext
                    )
                    val parsed = LocalAccountingNLP.parse(
                        input = splitCmdText,
                        defaultCurrencySymbol = defaultCurrencySymbol,
                        defaultCashBoxName = effectiveDefaultBox,
                        availableCategories = availableCategories,
                        availableProducts = existingProducts,
                        availableWarehouses = existingWarehouses,
                        defaultWarehouseName = effectiveDefaultWh
                    )
                    val contextualized = applyInheritedBlockDefaults(parsed, blockContext)
                    out.add(
                        AtomizedCommand(
                            commandText = splitCmdText,
                            originalSegment = src.rawText,
                            estimatedAction = contextualized.action,
                            inferredType = contextualized.transactionType,
                            amount = contextualized.amount,
                            partyName = contextualized.partyName,
                            cashBoxName = contextualized.cashBoxName,
                            category = contextualized.category.takeIf { it.isNotBlank() },
                            note = contextualized.description,
                            parsedIntent = contextualized,
                            sourceLineIndices = listOf(src.lineIndex),
                            wasCompiledByAi = false
                        )
                    )
                    session = SessionContextResolver.updateContext(session, contextualized)
                }
                continue
            }

            // Standard contextual expansion ("نفس العميل", "نفس المخزن", etc.)
            val expanded = SessionContextResolver.expandContextualReferences(raw, session)
            val contextualText = applyBlockContextToCommandText(expanded, blockContext)
            val baseParsed = LocalAccountingNLP.parse(
                input = contextualText,
                defaultCurrencySymbol = defaultCurrencySymbol,
                defaultCashBoxName = effectiveDefaultBox,
                availableCategories = availableCategories,
                availableProducts = existingProducts,
                availableWarehouses = existingWarehouses,
                defaultWarehouseName = effectiveDefaultWh
            )
            val withSession = SessionContextResolver.applyContextFallback(baseParsed, expanded, session)
            val finalIntent = applyInheritedBlockDefaults(withSession, blockContext)
            val computedAmount = if (finalIntent.amount > 0.0) {
                finalIntent.amount
            } else if (finalIntent.productItems.isNotEmpty()) {
                finalIntent.productItems.sumOf { (it.unitPrice ?: 0.0) * it.quantity }
            } else {
                0.0
            }
            val finalWithAmount = finalIntent.copy(amount = computedAmount)

            out.add(
                AtomizedCommand(
                    commandText = contextualText,
                    originalSegment = src.rawText,
                    estimatedAction = finalWithAmount.action,
                    inferredType = finalWithAmount.transactionType,
                    amount = finalWithAmount.amount,
                    partyName = finalWithAmount.partyName,
                    cashBoxName = finalWithAmount.cashBoxName,
                    category = finalWithAmount.category.takeIf { it.isNotBlank() },
                    note = finalWithAmount.description,
                    parsedIntent = finalWithAmount,
                    sourceLineIndices = listOf(src.lineIndex),
                    wasCompiledByAi = false
                )
            )
            session = SessionContextResolver.updateContext(session, finalWithAmount)
        }

        return Pair(out, session)
    }

    private fun applyBlockContextToCommandText(cmdText: String, ctx: InheritedBlockContext): String {
        val sb = StringBuilder(cmdText.trim())
        if (!ctx.cashBoxName.isNullOrBlank() &&
            !cmdText.contains("صندوق") && !cmdText.contains("بنك") && !cmdText.contains("خزينة")
        ) {
            sb.append(" من صندوق ").append(ctx.cashBoxName)
        }
        if (!ctx.warehouseName.isNullOrBlank() &&
            !cmdText.contains("مخزن") && !cmdText.contains("مستودع") &&
            (cmdText.contains("بعت") || cmdText.contains("اشتريت") || cmdText.contains("شراء") || cmdText.contains("بيع") || cmdText.contains("جرد"))
        ) {
            sb.append(" ").append(if (ctx.warehouseName.startsWith("ال")) "لـ${ctx.warehouseName}" else ctx.warehouseName)
        }
        if (!ctx.partyName.isNullOrBlank() &&
            !cmdText.contains("عميل") && !cmdText.contains("مورد") && !cmdText.contains("للعميل") && !cmdText.contains("للمورد")
        ) {
            val role = if (ctx.partyType == PartyType.SUPPLIER) "من المورد" else "للعميل"
            sb.append(" ").append(role).append(" ").append(ctx.partyName)
        }
        if (ctx.isCash == false && !cmdText.contains("نقد") && !cmdText.contains("كاش") && !cmdText.contains("آجل") && !cmdText.contains("اجل")) {
            sb.append(" بالآجل")
        } else if (ctx.isCash == true && !cmdText.contains("نقد") && !cmdText.contains("كاش") && !cmdText.contains("آجل") && !cmdText.contains("اجل")) {
            sb.append(" نقداً")
        }
        return sb.toString()
    }

    private fun applyInheritedBlockDefaults(
        intent: ParsedAccountingIntent,
        ctx: InheritedBlockContext
    ): ParsedAccountingIntent {
        return intent.copy(
            warehouseName = intent.warehouseName ?: ctx.warehouseName,
            cashBoxName = intent.cashBoxName ?: ctx.cashBoxName,
            partyName = intent.partyName ?: ctx.partyName,
            partyType = intent.partyType ?: ctx.partyType,
            isCash = intent.isCash ?: ctx.isCash
        )
    }
}

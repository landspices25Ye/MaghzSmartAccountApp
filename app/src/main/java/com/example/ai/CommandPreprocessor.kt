package com.example.ai

import com.example.BuildConfig
import com.example.data.model.PartyType
import com.example.data.model.ReferenceNumberUtils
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
    val wasCompiledByAi: Boolean = false,
    val preVerificationWarnings: List<com.example.domain.BatchCommandWarning> = emptyList()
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
    val chunksProcessed: Int = 1,
    val verificationReport: com.example.domain.BatchVerificationReport? = null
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
    val tableEntityType: PartyType? = null,
    val blockDateMillis: Long? = null,
    val blockDateLabel: String? = null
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
        defaultCurrencySymbol: String = "ر.ي",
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

        onProgress?.invoke(0, 1, "🛡️ تشغيل طبقة التحقق الداخلي قبل الإرسال للمحرك الذكي...")

        // Pre-compile every individual line deterministically first so the Internal Verification Layer
        // can inspect each command separately and detect cross-command logical conflicts BEFORE Gemini.
        val (preCompiledAtoms, _) = compileLinesLocally(
            lines = substantiveLines,
            blockContext = prepared.blockContext,
            startingSession = initialSessionContext,
            defaultCashBoxName = defaultCashBoxName,
            defaultCurrencySymbol = defaultCurrencySymbol,
            availableCategories = availableExpenseCategories,
            existingProducts = existingProducts,
            existingWarehouses = existingWarehouses,
            defaultWarehouseName = defaultWarehouseName
        )

        val preAiInputs = if (prepared.blockContext.splitParties != null && preCompiledAtoms.size > substantiveLines.size) {
            preCompiledAtoms.mapIndexed { idx, atom ->
                com.example.domain.PreAiLineInput(
                    lineIndex = atom.sourceLineIndices.firstOrNull() ?: (idx + 1),
                    rawText = atom.commandText,
                    preParsedIntent = atom.parsedIntent ?: ParsedAccountingIntent(action = "CHAT")
                )
            }
        } else {
            substantiveLines.map { line ->
                val matchingAtom = preCompiledAtoms.firstOrNull { line.lineIndex in it.sourceLineIndices }
                com.example.domain.PreAiLineInput(
                    lineIndex = line.lineIndex,
                    rawText = line.cleanText,
                    preParsedIntent = matchingAtom?.parsedIntent ?: ParsedAccountingIntent(action = "CHAT")
                )
            }
        }

        val preAiReport = com.example.domain.BatchInternalVerifier.verifyBeforeSmartEngine(
            lines = preAiInputs,
            existingProducts = existingProducts,
            existingWarehouses = existingWarehouses,
            existingCashBoxes = existingCashBoxes,
            existingParties = existingParties,
            isTabularMode = prepared.blockContext.tableEntityType != null
        )

        val blockedLineSet = preAiReport.excludedLineIndices
        val preVerifiedBlockedAtoms = preCompiledAtoms
            .filter { atom -> atom.sourceLineIndices.any { it in blockedLineSet } }
            .map { atom ->
                val lineWarnings = atom.sourceLineIndices.flatMap { idx -> preAiReport.perCommandFindings[idx].orEmpty() }
                atom.copy(preVerificationWarnings = lineWarnings.distinctBy { "${it.code}:${it.message}" })
            }

        val dispatchableLines = substantiveLines.filter { it.lineIndex !in blockedLineSet }
        val apiKey = preferencesManager?.getEffectiveApiKey() ?: BuildConfig.GEMINI_API_KEY
        if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY" || dispatchableLines.isEmpty()) {
            val localWithWarnings = preCompiledAtoms.map { atom ->
                val lineWarnings = atom.sourceLineIndices.flatMap { idx -> preAiReport.perCommandFindings[idx].orEmpty() }
                if (lineWarnings.isNotEmpty()) {
                    atom.copy(preVerificationWarnings = lineWarnings.distinctBy { "${it.code}:${it.message}" })
                } else atom
            }
            val localResult = processLocally(
                rawPrompt = trimmedPrompt,
                prepared = prepared,
                defaultCashBoxName = defaultCashBoxName,
                defaultCurrencySymbol = defaultCurrencySymbol,
                availableCategories = availableExpenseCategories,
                existingProducts = existingProducts,
                existingWarehouses = existingWarehouses,
                defaultWarehouseName = defaultWarehouseName,
                initialContext = initialSessionContext,
                precomputedAtoms = localWithWarnings,
                preVerificationReport = preAiReport
            )
            return@withContext localResult.copy(chunksProcessed = if (dispatchableLines.isEmpty()) 0 else 1)
        }

        val selectedModel = preferencesManager?.getEffectiveModel() ?: AiPreferencesManager.DEFAULT_MODEL
        val chunks = dispatchableLines.chunked(CHUNK_SIZE)
        val totalChunks = chunks.size
        val allAtomized = mutableListOf<AtomizedCommand>()
        allAtomized.addAll(preVerifiedBlockedAtoms)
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
                blockContext = prepared.blockContext,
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

                // Verify completeness inside this chunk immediately and sanitize any collapsed/ambiguous AI intents
                val sanitizedCommands = aiChunkResult.commands.map { atom ->
                    val sanitized = sanitizeAiCompiledAtom(
                        atom = atom,
                        blockContext = prepared.blockContext,
                        defaultCashBoxName = defaultCashBoxName,
                        defaultCurrencySymbol = defaultCurrencySymbol,
                        availableCategories = availableExpenseCategories,
                        existingProducts = existingProducts,
                        existingWarehouses = existingWarehouses,
                        defaultWarehouseName = defaultWarehouseName
                    )
                    val preWarnings = sanitized.sourceLineIndices.flatMap { idx -> preAiReport.perCommandFindings[idx].orEmpty() }
                    if (preWarnings.isNotEmpty()) {
                        sanitized.copy(preVerificationWarnings = preWarnings.distinctBy { "${it.code}:${it.message}" })
                    } else sanitized
                }
                val chunkCovered = sanitizedCommands.flatMap { it.sourceLineIndices }.toSet()
                val missingInChunk = chunkLines.filter { it.lineIndex !in chunkCovered }

                allAtomized.addAll(sanitizedCommands)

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
                    allAtomized.addAll(recovered.first.map { rec ->
                        val preW = rec.sourceLineIndices.flatMap { idx -> preAiReport.perCommandFindings[idx].orEmpty() }
                        if (preW.isNotEmpty()) rec.copy(preVerificationWarnings = preW.distinctBy { "${it.code}:${it.message}" }) else rec
                    })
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
                allAtomized.addAll(localChunk.first.map { lc ->
                    val preW = lc.sourceLineIndices.flatMap { idx -> preAiReport.perCommandFindings[idx].orEmpty() }
                    if (preW.isNotEmpty()) lc.copy(preVerificationWarnings = preW.distinctBy { "${it.code}:${it.message}" }) else lc
                })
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
            allAtomized.addAll(extra.first.map { ex ->
                val preW = ex.sourceLineIndices.flatMap { idx -> preAiReport.perCommandFindings[idx].orEmpty() }
                if (preW.isNotEmpty()) ex.copy(preVerificationWarnings = preW.distinctBy { "${it.code}:${it.message}" }) else ex
            })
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
            if (blockedLineSet.isNotEmpty()) {
                append(" • تم حجب ${blockedLineSet.size} أمر قبل الإرسال للذكاء الاصطناعي")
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
            chunksProcessed = totalChunks,
            verificationReport = preAiReport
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
        blockContext: InheritedBlockContext,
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
        val nowMs = System.currentTimeMillis()
        val todayIso = ArabicDateParser.formatIsoDate(nowMs)
        val todayLabel = ArabicDateParser.formatDateLabel(nowMs)

        val systemInstructionText = """
            أنت "مترجم ومفكك الدفعات المحاسبية الخبير" (Structured Batch Compiler).
            مهمتك: تحويل كل سطر مرقم [L#] إلى أمر ذري مهيكل (AtomizedCommand) يحتوي على نية تنفيذ مكتملة (parsedIntent).

            قواعد حرجة غير قابلة للكسر (منع الهلوسة والقص):
            - ممنوع تماماً إسقاط أو دمج أو تجاهل أو قص أي سطر مرقم من [L${chunkLines.first().lineIndex}] إلى [L${chunkLines.last().lineIndex}].
            - يجب الحفاظ على أسماء العملاء والموردين والأصناف والأرقام المدمجة في الأسماء (مثل "العميل 1") كاملة وحرفية دون اختصار أو حذف أو وضع "...".
            - لا تخترع أو تخمن مبالغ أو تواريخ غير مذكورة في النص الأصلي أو التوجيهات العامة.
            - التواريخ: تاريخ الجهاز اليوم هو $todayIso ($todayLabel). إذا ذكر السطر أو التوجيه العام تاريخاً (صريحاً مثل 27-8-2026 أو نسبياً مثل أمس) لأرصدة افتتاحية أو عمليات، ضعه في "transactionDate" بصيغة YYYY-MM-DD، وإلا فضعه null.
            - يجب أن يظهر كل رقم سطر في حقل sourceLineIndices (مثال: [1] أو [2, 3]).
            - إذا احتوى السطر الواحد [L#] على أكثر من عملية مستقلة (مثل: إضافة عميل ثم بيع له، أو قبض ثم صرف)، ففككه إلى عدة عناصر داخل atomizedCommands تحمل جميعها نفس رقم السطر في sourceLineIndices بالترتيب الصحيح.
            - إذا طلب التوجيه العام أو السطر تقسيم مبلغ (مثل اقسم مناصفة بين أ و ب)، ولد أمرين يحمل كلاهما نفس رقم السطر في sourceLineIndices.
            - ورّث التوجيهات العامة وسياق الجلسة (المخزن، الصندوق، العميل/المورد، طريقة الدفع نقدي/آجل، والتاريخ العام للحزمة) لأي سطر لم يذكرها صراحةً.

            بيانات النظام:
            • تاريخ اليوم: $todayIso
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
                  "commandText": "نص الأمر الكامل الواضح باللغة العربية كاملاً دون قص متضمناً السياق والتاريخ الموروث إن وجد",
                  "action": "SALE_INVOICE|PURCHASE_INVOICE|WAREHOUSE_TRANSFER|ADJUST_STOCK|TRANSACTION|MANAGE_ENTITY|RECONCILE|AUDIT|INVENTORY_QUERY",
                  "entityOperation": "ADD_PARTY|UPDATE_PARTY|ADD_PRODUCT|ADD_WAREHOUSE|ADD_CASH_BOX|TRANSFER_CASH|DELETE_TRANSACTION أو null",
                  "transactionType": "PRODUCT_SALE|PRODUCT_PURCHASE|CUSTOMER_RECEIPT|SUPPLIER_PAYMENT|EXPENSE|INCOME|CUSTOMER_NEW_DEBIT|SUPPLIER_NEW_CREDIT|TRANSFER أو null",
                  "partyName": "اسم الطرف كاملاً أو null",
                  "partyType": "CUSTOMER|SUPPLIER أو null",
                  "phone": "رقم الهاتف أو null",
                  "cashBoxName": "اسم الصندوق أو $defaultCashBoxName",
                  "targetCashBoxName": "صندوق التحويل أو null",
                  "warehouseName": "اسم المخزن أو $defaultWarehouseName",
                  "targetWarehouseName": "المخزن المستلم للتحويل أو null",
                  "transactionDate": "YYYY-MM-DD أو null",
                  "isCash": true,
                  "paidAmount": null,
                  "discount": 0.0,
                  "amount": 0.0,
                  "currency": "$defaultCurrencySymbol",
                  "category": "بند المصروف أو فارغ",
                  "newName": "اسم صنف/كيان جديد كاملاً أو null",
                  "initialBalance": 0.0,
                  "productUnit": "الوحدة أو null",
                  "costPrice": null,
                  "sellingPrice": null,
                  "initialQuantity": 0.0,
                  "referenceNumber": "رقم المرجع الورقي إن ذكر أو فارغ",
                  "description": "وصف العملية كاملاً",
                  "items": [
                    {"productName": "اسم الصنف كاملاً", "quantity": 1.0, "unitPrice": null, "unit": ""}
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
                if (indices.isEmpty()) {
                    if (chunkLines.size == 1) {
                        indices.add(chunkLines[0].lineIndex)
                    } else if (i < chunkLines.size) {
                        // Fallback line correlation if model omitted sourceLineIndices
                        indices.add(chunkLines[i].lineIndex)
                    } else {
                        indices.add(chunkLines.last().lineIndex)
                    }
                }

                val sourceRawLine = indices.firstOrNull()?.let { idx -> chunkLines.firstOrNull { it.lineIndex == idx }?.rawText }
                val parsedIntent = jsonObjectToParsedIntent(
                    obj = obj,
                    fallbackCommandText = cmdText,
                    rawSourceLine = sourceRawLine,
                    blockContext = blockContext,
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
                        originalSegment = sourceRawLine,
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
        rawSourceLine: String?,
        blockContext: InheritedBlockContext,
        defaultCashBoxName: String,
        defaultCurrencySymbol: String,
        defaultWarehouseName: String
    ): ParsedAccountingIntent {
        val rawAction = obj.optString("action", "TRANSACTION").ifBlank { "TRANSACTION" }.uppercase()
        val rawEntityOp = obj.optString("entityOperation", "")
            .takeIf { it.isNotBlank() && it != "null" }
            ?.uppercase()

        val action = when (rawAction) {
            "SALE", "SALE_INVOICES", "SELL" -> "SALE_INVOICE"
            "PURCHASE", "PURCHASE_INVOICES", "BUY" -> "PURCHASE_INVOICE"
            "STOCK_TRANSFER", "TRANSFER_STOCK" -> "WAREHOUSE_TRANSFER"
            "STOCK_ADJUST", "INVENTORY_ADJUST" -> "ADJUST_STOCK"
            "ADD_PARTY", "ADD_CUSTOMER", "ADD_SUPPLIER",
            "UPDATE_PARTY", "EDIT_PARTY", "DELETE_PARTY",
            "ADD_PRODUCT", "NEW_PRODUCT", "UPDATE_PRODUCT", "DELETE_PRODUCT",
            "ADD_WAREHOUSE", "NEW_WAREHOUSE", "UPDATE_WAREHOUSE", "DELETE_WAREHOUSE", "SET_DEFAULT_WAREHOUSE",
            "ADD_CASH_BOX", "NEW_CASH_BOX", "ADD_BANK", "UPDATE_CASH_BOX", "DELETE_CASH_BOX",
            "TRANSFER_CASH", "ADD_EXPENSE_CATEGORY", "DELETE_TRANSACTION" -> "MANAGE_ENTITY"
            else -> rawAction
        }

        val entityOp = (rawEntityOp ?: when (rawAction) {
            "ADD_PARTY", "ADD_CUSTOMER", "ADD_SUPPLIER",
            "UPDATE_PARTY", "EDIT_PARTY", "DELETE_PARTY",
            "ADD_PRODUCT", "NEW_PRODUCT", "UPDATE_PRODUCT", "DELETE_PRODUCT",
            "ADD_WAREHOUSE", "NEW_WAREHOUSE", "UPDATE_WAREHOUSE", "DELETE_WAREHOUSE", "SET_DEFAULT_WAREHOUSE",
            "ADD_CASH_BOX", "NEW_CASH_BOX", "ADD_BANK", "UPDATE_CASH_BOX", "DELETE_CASH_BOX",
            "TRANSFER_CASH", "ADD_EXPENSE_CATEGORY", "DELETE_TRANSACTION" -> rawAction
            else -> null
        })?.let { raw ->
            when (raw) {
                "ADD_CUSTOMER", "ADD_SUPPLIER" -> "ADD_PARTY"
                "EDIT_CUSTOMER", "EDIT_SUPPLIER", "EDIT_PARTY", "UPDATE_CUSTOMER", "UPDATE_SUPPLIER" -> "UPDATE_PARTY"
                "DELETE_CUSTOMER", "DELETE_SUPPLIER" -> "DELETE_PARTY"
                "ADD_BANK", "ADD_BANK_ACCOUNT", "NEW_BANK", "NEW_CASH_BOX" -> "ADD_CASH_BOX"
                "EDIT_CASH_BOX", "EDIT_BOX" -> "UPDATE_CASH_BOX"
                "DELETE_BOX", "DELETE_BANK" -> "DELETE_CASH_BOX"
                "ADD_CATEGORY" -> "ADD_EXPENSE_CATEGORY"
                "EDIT_CATEGORY", "EDIT_EXPENSE_CATEGORY", "UPDATE_CATEGORY" -> "UPDATE_EXPENSE_CATEGORY"
                "DELETE_CATEGORY" -> "DELETE_EXPENSE_CATEGORY"
                "DELETE_LAST_TRANSACTION", "REVERT_TRANSACTION", "CANCEL_TRANSACTION" -> "DELETE_TRANSACTION"
                "NEW_PRODUCT", "CREATE_PRODUCT" -> "ADD_PRODUCT"
                "EDIT_PRODUCT" -> "UPDATE_PRODUCT"
                "NEW_WAREHOUSE", "CREATE_WAREHOUSE" -> "ADD_WAREHOUSE"
                "EDIT_WAREHOUSE" -> "UPDATE_WAREHOUSE"
                else -> raw
            }
        }

        val typeStr = obj.optString("transactionType", "")
        val txType = try {
            if (typeStr.isNotBlank() && typeStr != "null") TransactionType.valueOf(typeStr.uppercase()) else null
        } catch (_: Exception) { null }

        val pTypeStr = obj.optString("partyType", "")
        val partyType = try {
            if (pTypeStr.isNotBlank() && pTypeStr != "null") PartyType.valueOf(pTypeStr.uppercase()) else null
        } catch (_: Exception) {
            when (rawEntityOp ?: rawAction) {
                "ADD_SUPPLIER", "UPDATE_SUPPLIER", "DELETE_SUPPLIER" -> PartyType.SUPPLIER
                "ADD_CUSTOMER", "UPDATE_CUSTOMER", "DELETE_CUSTOMER" -> PartyType.CUSTOMER
                else -> null
            }
        }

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

        val geminiDate = ArabicDateParser.parseIsoDate(obj.optString("transactionDate", ""))
        val sourceDateInfo = rawSourceLine?.let { ArabicDateParser.extractDateInfo(it) }
            ?.takeIf { it.timestampMillis != null }
            ?: ArabicDateParser.extractDateInfo(fallbackCommandText).takeIf { it.timestampMillis != null }
        val resolvedDateMillis = sourceDateInfo?.timestampMillis ?: geminiDate?.first ?: blockContext.blockDateMillis
        val resolvedDateLabel = sourceDateInfo?.formattedLabel ?: geminiDate?.second ?: blockContext.blockDateLabel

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
            initialQuantity = obj.optDouble("initialQuantity", 0.0).takeIf { !it.isNaN() } ?: 0.0,
            transactionDateMillis = resolvedDateMillis,
            transactionDateLabel = resolvedDateLabel,
            referenceNumber = ReferenceNumberUtils.normalizeReference(
                obj.optString("referenceNumber", "").takeIf { it.isNotBlank() && it != "null" }
                    ?: ReferenceNumberUtils.extractReferenceNumber(rawSourceLine ?: fallbackCommandText)
            )
        )
    }

    private fun sanitizeAiCompiledAtom(
        atom: AtomizedCommand,
        blockContext: InheritedBlockContext,
        defaultCashBoxName: String,
        defaultCurrencySymbol: String,
        availableCategories: List<String>,
        existingProducts: List<String>,
        existingWarehouses: List<String>,
        defaultWarehouseName: String
    ): AtomizedCommand {
        val aiIntent = atom.parsedIntent ?: return atom
        val looksBrokenOrDropped = aiIntent.action in listOf("CHAT", "QUESTION") ||
            (aiIntent.action == "TRANSACTION" && aiIntent.transactionType == null && aiIntent.amount <= 0.0) ||
            (aiIntent.action in listOf("SALE_INVOICE", "PURCHASE_INVOICE") && aiIntent.productItems.isEmpty())

        if (!looksBrokenOrDropped) return atom

        val localParsed = LocalAccountingNLP.parse(
            input = atom.originalSegment ?: atom.commandText,
            defaultCurrencySymbol = defaultCurrencySymbol,
            defaultCashBoxName = blockContext.cashBoxName ?: defaultCashBoxName,
            availableCategories = availableCategories,
            availableProducts = existingProducts,
            availableWarehouses = existingWarehouses,
            defaultWarehouseName = blockContext.warehouseName ?: defaultWarehouseName
        )
        if (localParsed.action in listOf("CHAT", "QUESTION")) return atom

        val resolved = applyInheritedBlockDefaults(localParsed, blockContext)
        val computedAmount = if (resolved.amount > 0.0) {
            resolved.amount
        } else if (resolved.productItems.isNotEmpty()) {
            resolved.productItems.sumOf { (it.unitPrice ?: 0.0) * it.quantity }
        } else 0.0
        val finalIntent = resolved.copy(amount = computedAmount)

        return atom.copy(
            estimatedAction = finalIntent.action,
            inferredType = finalIntent.transactionType,
            amount = computedAmount,
            partyName = finalIntent.partyName,
            cashBoxName = finalIntent.cashBoxName,
            category = finalIntent.category.takeIf { it.isNotBlank() },
            note = finalIntent.description,
            parsedIntent = finalIntent,
            wasCompiledByAi = false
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

        // Global split directive (supports both "بين أحمد و علي" and attached "بين أحمد وعلي")
        val splitMatch = Regex(
            """(اقسم|قسم|مناصفة|بالنصف)\s+(?:المبلغ|المبالغ|بين|\d+(?:\.\d+)?|مناصفة|بالنصف|\s)*?(?:بين\s+)?([^\n؛,]+?)\s+و\s*([^\n؛,]+)""",
            RegexOption.IGNORE_CASE
        ).find(prompt)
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
            val isHeaderDateDirective = clean.contains(Regex("""(?:تاريخ العمليات|تاريخ الأرصدة|تاريخ كل|جميع العمليات.*بتاريخ|اجعل.*بتاريخ|بتاريخ|تاريخ)[:\s]""")) &&
                clean.endsWith(":")
            val hasActionVerb = Regex("""(?:بعت|اشتريت|شريت|قبضت|استلمت|صرفت|سددت|دفعت|حول|حولت|انقل|نقل|أضف|اضف|ضيف|عدل|احذف|امسح|تسوية|دقق)""")
                .containsMatchIn(lower)
            val isPureContextHeader = rawSegments.size > 1 && !hasDigits && !hasActionVerb && (
                lower.contains("في مخزن") || lower.contains("في مستودع") ||
                    lower.contains("للعميل") || lower.contains("للمورد") ||
                    lower.contains("من صندوق") || lower.contains("بالآجل") || lower.contains("بالاجل")
                )
            val isDirectiveLine = (!hasDigits && (
                lower.contains("اجعل") || lower.contains("سجل العمليات") || lower.contains("سجل التالي") ||
                    lower.contains("جميع العمليات") || lower.contains("كل العمليات") || lower.contains("كلها") ||
                    lower.contains("اقسم") || lower.contains("قسم ") ||
                    lower.endsWith(":") || isPureContextHeader
                )) || isHeaderDateDirective

            if (isTableHeader || isDirectiveLine) {
                headerTextLines.add(clean)
                ctx = extractDirectiveUpdates(clean, ctx, existingWarehouses, existingCashBoxes, directivesDescriptions, allowDateDirective = true)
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
        ctx = extractDirectiveUpdates(prompt, ctx, existingWarehouses, existingCashBoxes, directivesDescriptions, allowDateDirective = false)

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
        directivesOut: MutableList<String>,
        allowDateDirective: Boolean = false
    ): InheritedBlockContext {
        var next = current
        val hasDirectSignal = text.contains("اجعل") || text.contains("كلها") || text.contains("جميع العمليات") ||
            text.contains("كل العمليات") || text.contains("سجل التالي") || text.contains("العمليات التالية") ||
            !Regex("""[0-9٠-٩]""").containsMatchIn(text) || allowDateDirective

        if (!hasDirectSignal) return next

        // Date directive on header lines (or explicit block-level date phrase)
        if (allowDateDirective && next.blockDateMillis == null) {
            val blockDateInfo = ArabicDateParser.extractDateInfo(text)
            if (blockDateInfo.timestampMillis != null && blockDateInfo.formattedLabel != null) {
                next = next.copy(
                    blockDateMillis = blockDateInfo.timestampMillis,
                    blockDateLabel = blockDateInfo.formattedLabel
                )
                directivesOut.add("تاريخ العمليات للحزمة: ${blockDateInfo.formattedLabel}")
            }
        }

        // Warehouse directive: check known warehouses first (longest match), then regex stopping before party/payment clauses
        val stopDirectiveWords = setOf(
            "للعميل", "العميل", "للمورد", "المورد", "بالآجل", "بالاجل", "بالأجل",
            "نقداً", "نقدا", "كاش", "آجل", "اجل", "على", "من", "في", "إلى", "الى",
            "بتاريخ", "تاريخ", "يوم", "ليوم"
        )
        val matchedKnownWh = existingWarehouses
            .sortedByDescending { it.length }
            .firstOrNull { text.contains(it, ignoreCase = true) }
        val whMatch = Regex("""(?:في|من|بـ?|المخزن هو|المستودع هو)\s*(مخزن\s+[^\n؛,.:]+|المخزن\s+[^\n؛,.:]+|مستودع\s+[^\n؛,.:]+)""").find(text)
        val foundWh = matchedKnownWh ?: whMatch?.groupValues?.get(1)?.trim()
            ?.takeWhile { it != ':' && it != '،' }
            ?.split(Regex("\\s+"))
            ?.takeWhile { it !in stopDirectiveWords }
            ?.take(8)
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
            ?.take(8)
            ?.joinToString(" ")
        if (!foundBox.isNullOrBlank() && next.cashBoxName == null) {
            next = next.copy(cashBoxName = foundBox)
            directivesOut.add("الصندوق/البنك المعتمد: $foundBox")
        }

        // Party directive
        val custMatch = Regex("""(?:للعميل|العميل هو|باسم العميل)\s+([^\n؛,.:]+)""").find(text)
        val suppMatch = Regex("""(?:من المورد|للمورد|المورد هو)\s+([^\n؛,.:]+)""").find(text)
        if (custMatch != null && next.partyName == null) {
            val cName = custMatch.groupValues[1].trim().split(Regex("\\s+"))
                .takeWhile { it !in listOf("نقداً", "نقدا", "آجل", "اجل", "بالآجل", "على", "بتاريخ", "تاريخ", "يوم") }
                .take(8).joinToString(" ")
            if (cName.isNotBlank()) {
                next = next.copy(partyName = cName, partyType = PartyType.CUSTOMER)
                directivesOut.add("العميل المحدد للحزمة: $cName")
            }
        } else if (suppMatch != null && next.partyName == null) {
            val sName = suppMatch.groupValues[1].trim().split(Regex("\\s+"))
                .takeWhile { it !in listOf("نقداً", "نقدا", "آجل", "اجل", "بالآجل", "على", "بتاريخ", "تاريخ", "يوم") }
                .take(8).joinToString(" ")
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
        initialContext: AgentSessionContext,
        precomputedAtoms: List<AtomizedCommand>? = null,
        preVerificationReport: com.example.domain.BatchVerificationReport? = null
    ): PreprocessedCommandsResult {
        val atomized = precomputedAtoms ?: compileLinesLocally(
            lines = prepared.substantiveLines,
            blockContext = prepared.blockContext,
            startingSession = initialContext,
            defaultCashBoxName = defaultCashBoxName,
            defaultCurrencySymbol = defaultCurrencySymbol,
            availableCategories = availableCategories,
            existingProducts = existingProducts,
            existingWarehouses = existingWarehouses,
            defaultWarehouseName = defaultWarehouseName
        ).first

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
            chunksProcessed = 1,
            verificationReport = preVerificationReport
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
                val roleLabel = if (blockContext.tableEntityType == PartyType.CUSTOMER) "عميل" else "مورد"
                val parsedRow = ArabicDateParser.parseTabularEntityRow(raw, roleLabel)
                val explicitText = if (parsedRow != null) {
                    if (parsedRow.dateLabel == null && !blockContext.blockDateLabel.isNullOrBlank()) {
                        "${parsedRow.explicitCommandText} بتاريخ ${blockContext.blockDateLabel}"
                    } else {
                        parsedRow.explicitCommandText
                    }
                } else {
                    raw
                }
                val baseParsed = LocalAccountingNLP.parse(
                    input = explicitText,
                    defaultCurrencySymbol = defaultCurrencySymbol,
                    defaultCashBoxName = effectiveDefaultBox,
                    availableCategories = availableCategories,
                    availableProducts = existingProducts,
                    availableWarehouses = existingWarehouses,
                    defaultWarehouseName = effectiveDefaultWh
                )
                val parsed = if (parsedRow != null) {
                    baseParsed.copy(
                        partyName = parsedRow.entityName,
                        partyType = blockContext.tableEntityType,
                        amount = parsedRow.balance,
                        initialBalance = parsedRow.balance,
                        transactionDateMillis = parsedRow.dateMillis ?: blockContext.blockDateMillis ?: baseParsed.transactionDateMillis,
                        transactionDateLabel = parsedRow.dateLabel ?: blockContext.blockDateLabel ?: baseParsed.transactionDateLabel
                    )
                } else {
                    applyInheritedBlockDefaults(baseParsed, blockContext)
                }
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
                val rawHasActionVerb = Regex("""(?:قبض|قبضت|استلم|استلمت|تحصيل|سدد|سددت|سداد|دفع|دفعت|صرف|صرفت|مصروف|باع|بعت|اشترى|اشتريت)""")
                    .containsMatchIn(raw)
                val isSupplierSplit = Regex("""(?:مورد|للمورد|سدد|سددت|سداد|دفع|دفعت)""").containsMatchIn(raw)
                val isExpenseSplit = Regex("""(?:صرف|صرفت|مصروف)""").containsMatchIn(raw)
                for (targetParty in targets) {
                    val baseSplitSentence = if (rawHasActionVerb) {
                        raw.replaceFirst(amountMatch.value, halfStr) +
                            if (isSupplierSplit) " للمورد $targetParty" else " للعميل $targetParty"
                    } else if (isSupplierSplit) {
                        "سددت $halfStr للمورد $targetParty"
                    } else if (isExpenseSplit) {
                        "صرفت $halfStr $targetParty"
                    } else {
                        "قبضت $halfStr من العميل $targetParty"
                    }
                    val splitCmdText = applyBlockContextToCommandText(
                        cmdText = baseSplitSentence,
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
            val preExpanded = LocalAccountingNLP.parse(
                input = expanded,
                defaultCurrencySymbol = defaultCurrencySymbol,
                defaultCashBoxName = effectiveDefaultBox,
                availableCategories = availableCategories,
                availableProducts = existingProducts,
                availableWarehouses = existingWarehouses,
                defaultWarehouseName = effectiveDefaultWh
            )
            val contextualText = applyBlockContextToCommandText(expanded, blockContext, preExpanded)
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

    private fun supportsWarehouseInheritance(intent: ParsedAccountingIntent): Boolean {
        return intent.action in setOf("SALE_INVOICE", "PURCHASE_INVOICE", "ADJUST_STOCK") ||
            intent.transactionType == TransactionType.PRODUCT_SALE ||
            intent.transactionType == TransactionType.PRODUCT_PURCHASE
    }

    private fun supportsPartyInheritance(intent: ParsedAccountingIntent, ctxPartyType: PartyType?): Boolean {
        return when {
            intent.action == "SALE_INVOICE" || intent.transactionType == TransactionType.PRODUCT_SALE ->
                ctxPartyType == null || ctxPartyType == PartyType.CUSTOMER
            intent.action == "PURCHASE_INVOICE" || intent.transactionType == TransactionType.PRODUCT_PURCHASE ->
                ctxPartyType == null || ctxPartyType == PartyType.SUPPLIER
            intent.transactionType == TransactionType.CUSTOMER_RECEIPT ||
                intent.transactionType == TransactionType.CUSTOMER_NEW_DEBIT ->
                ctxPartyType == null || ctxPartyType == PartyType.CUSTOMER
            intent.transactionType == TransactionType.SUPPLIER_PAYMENT ||
                intent.transactionType == TransactionType.SUPPLIER_NEW_CREDIT ->
                ctxPartyType == null || ctxPartyType == PartyType.SUPPLIER
            else -> false
        }
    }

    private fun supportsCashOrCreditInheritance(intent: ParsedAccountingIntent): Boolean {
        return intent.action in setOf("SALE_INVOICE", "PURCHASE_INVOICE") ||
            intent.transactionType == TransactionType.PRODUCT_SALE ||
            intent.transactionType == TransactionType.PRODUCT_PURCHASE
    }

    private fun supportsCashBoxInheritance(intent: ParsedAccountingIntent): Boolean {
        return intent.action in setOf("SALE_INVOICE", "PURCHASE_INVOICE", "TRANSACTION", "RECONCILE")
    }

    private fun applyBlockContextToCommandText(
        cmdText: String,
        ctx: InheritedBlockContext,
        preIntent: ParsedAccountingIntent? = null
    ): String {
        val sb = StringBuilder(cmdText.trim())
        val allowCashBox = preIntent == null || supportsCashBoxInheritance(preIntent)
        val allowWarehouse = preIntent?.let { supportsWarehouseInheritance(it) }
            ?: (cmdText.contains("بعت") || cmdText.contains("اشتريت") || cmdText.contains("شراء") || cmdText.contains("بيع") || cmdText.contains("جرد"))
        val allowParty = preIntent == null || supportsPartyInheritance(preIntent, ctx.partyType)
        val allowCashOrCredit = preIntent == null || supportsCashOrCreditInheritance(preIntent)

        if (allowCashBox && !ctx.cashBoxName.isNullOrBlank() &&
            !cmdText.contains("صندوق") && !cmdText.contains("بنك") && !cmdText.contains("خزينة")
        ) {
            sb.append(" من صندوق ").append(ctx.cashBoxName)
        }
        if (allowWarehouse && !ctx.warehouseName.isNullOrBlank() &&
            !cmdText.contains("مخزن") && !cmdText.contains("مستودع")
        ) {
            sb.append(" ").append(if (ctx.warehouseName.startsWith("ال")) "لـ${ctx.warehouseName}" else ctx.warehouseName)
        }
        if (allowParty && !ctx.partyName.isNullOrBlank() &&
            !cmdText.contains("عميل") && !cmdText.contains("مورد") && !cmdText.contains("للعميل") && !cmdText.contains("للمورد")
        ) {
            val role = if (ctx.partyType == PartyType.SUPPLIER) "من المورد" else "للعميل"
            sb.append(" ").append(role).append(" ").append(ctx.partyName)
        }
        if (allowCashOrCredit) {
            if (ctx.isCash == false && !cmdText.contains("نقد") && !cmdText.contains("كاش") && !cmdText.contains("آجل") && !cmdText.contains("اجل")) {
                sb.append(" بالآجل")
            } else if (ctx.isCash == true && !cmdText.contains("نقد") && !cmdText.contains("كاش") && !cmdText.contains("آجل") && !cmdText.contains("اجل")) {
                sb.append(" نقداً")
            }
        }
        if (!ctx.blockDateLabel.isNullOrBlank() && ArabicDateParser.extractDateInfo(cmdText).timestampMillis == null) {
            sb.append(" بتاريخ ").append(ctx.blockDateLabel)
        }
        return sb.toString()
    }

    private fun applyInheritedBlockDefaults(
        intent: ParsedAccountingIntent,
        ctx: InheritedBlockContext
    ): ParsedAccountingIntent {
        val allowWarehouse = supportsWarehouseInheritance(intent)
        val allowParty = supportsPartyInheritance(intent, ctx.partyType)
        val allowCashOrCredit = supportsCashOrCreditInheritance(intent)
        val allowCashBox = supportsCashBoxInheritance(intent)
        return intent.copy(
            warehouseName = if (allowWarehouse) (intent.warehouseName ?: ctx.warehouseName) else intent.warehouseName,
            cashBoxName = if (allowCashBox) (intent.cashBoxName ?: ctx.cashBoxName) else intent.cashBoxName,
            partyName = if (allowParty) (intent.partyName ?: ctx.partyName) else intent.partyName,
            partyType = if (allowParty) (intent.partyType ?: ctx.partyType) else intent.partyType,
            isCash = if (allowCashOrCredit) (intent.isCash ?: ctx.isCash) else intent.isCash,
            transactionDateMillis = intent.transactionDateMillis ?: ctx.blockDateMillis,
            transactionDateLabel = intent.transactionDateLabel ?: ctx.blockDateLabel
        )
    }
}

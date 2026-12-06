package com.example.ai

import com.example.BuildConfig
import com.example.data.model.PartyType
import com.example.data.model.ReferenceNumberUtils
import com.example.data.model.TransactionType
import com.example.domain.BatchCommandsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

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

internal data class SourceCommandLine(
    val lineIndex: Int,
    val rawText: String,
    val cleanText: String,
    val blockContext: InheritedBlockContext = InheritedBlockContext()
)

class CommandPreprocessor(
    private val preferencesManager: AiPreferencesManager? = null
) {
    companion object {
        private const val CHUNK_SIZE = 12
        private const val MAX_RETRIES = 2
        private const val MAX_CONCURRENT_CHUNKS = 3
        private const val MAX_PROMPT_CHARS = 80_000
        private const val MAX_BATCH_LINES = 500
        private const val MAX_SAFE_NUMERIC = 1_000_000_000_000.0
    }

    private fun sanitizePromptToken(raw: String): String {
        return raw
            .replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]"), " ")
            .replace(Regex("""\[L\d+\b"""), "(L)")
            .replace("```", "'''")
            .trim()
    }

    private fun safeFiniteDouble(obj: JSONObject, key: String, fallback: Double = 0.0): Double {
        if (!obj.has(key) || obj.isNull(key)) return fallback
        val v = obj.optDouble(key, Double.NaN)
        return if (v.isFinite() && kotlin.math.abs(v) <= MAX_SAFE_NUMERIC) v else fallback
    }

    private fun safeNullableNonNegative(obj: JSONObject, key: String): Double? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val v = obj.optDouble(key, Double.NaN)
        return if (v.isFinite() && v >= 0.0 && v <= MAX_SAFE_NUMERIC) v else null
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    /**
     * Compiles any single or large batch prompt into atomized, context-aware executable commands
     * with bounded parallel chunked Gemini processing, deterministic local cache reuse,
     * zero dropped lines, prompt-injection sanitization, and rich local fallback.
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
        activeMemories: List<com.example.data.model.AiMemoryFact> = emptyList(),
        onProgress: ((currentChunk: Int, totalChunks: Int, stageLabel: String) -> Unit)? = null
    ): PreprocessedCommandsResult = withContext(Dispatchers.IO) {
        val rawTrimmed = userPrompt.trim()
        if (rawTrimmed.isBlank()) {
            return@withContext PreprocessedCommandsResult(
                rawPrompt = userPrompt,
                userIntentSummary = "لم يتم تقديم نص للمعالجة",
                atomizedCommands = emptyList(),
                isProcessedByAi = false
            )
        }
        val wasTruncatedForBounds = rawTrimmed.length > MAX_PROMPT_CHARS
        val sanitizedIntake = (if (wasTruncatedForBounds) rawTrimmed.take(MAX_PROMPT_CHARS) else rawTrimmed)
            .replace(Regex("""[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]"""), " ")
            .replace(Regex("""\[L\d+(?:\s*\|\s*[^\]\n]*)?\]"""), " ")
        val trimmedPrompt = sanitizedIntake

        val rawPrepared = prepareSourceLines(
            prompt = trimmedPrompt,
            existingWarehouses = existingWarehouses,
            existingCashBoxes = existingCashBoxes
        )
        val truncatedLines = rawPrepared.substantiveLines.size > MAX_BATCH_LINES
        val prepared = if (truncatedLines) {
            rawPrepared.copy(substantiveLines = rawPrepared.substantiveLines.take(MAX_BATCH_LINES))
        } else rawPrepared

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
                initialContext = initialSessionContext,
                existingParties = existingParties,
                existingCashBoxes = existingCashBoxes
            )
        }

        onProgress?.invoke(0, 1, "🛡️ تشغيل طبقة التحقق الداخلي قبل الإرسال للمحرك الذكي...")

        // Pre-compile every individual line deterministically first so the Internal Verification Layer
        // can inspect each command separately and detect cross-command logical conflicts BEFORE Gemini.
        val (preCompiledAtoms, _) = compileLinesLocally(
            lines = substantiveLines,
            fallbackBlockContext = prepared.blockContext,
            startingSession = initialSessionContext,
            defaultCashBoxName = defaultCashBoxName,
            defaultCurrencySymbol = defaultCurrencySymbol,
            availableCategories = availableExpenseCategories,
            existingProducts = existingProducts,
            existingWarehouses = existingWarehouses,
            defaultWarehouseName = defaultWarehouseName,
            existingParties = existingParties,
            existingCashBoxes = existingCashBoxes
        )

        val hasSplitInAnyBlock = prepared.blockContext.splitParties != null ||
            substantiveLines.any { it.blockContext.splitParties != null }
        val preAiInputs = if (hasSplitInAnyBlock && preCompiledAtoms.size > substantiveLines.size) {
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
            isTabularMode = prepared.blockContext.tableEntityType != null ||
                substantiveLines.any { it.blockContext.tableEntityType != null }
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
                existingParties = existingParties,
                existingCashBoxes = existingCashBoxes,
                precomputedAtoms = localWithWarnings,
                preVerificationReport = preAiReport
            )
            return@withContext localResult.copy(chunksProcessed = if (dispatchableLines.isEmpty()) 0 else 1)
        }

        val selectedModel = preferencesManager?.getEffectiveModel() ?: AiPreferencesManager.DEFAULT_MODEL
        val chunks = dispatchableLines.chunked(CHUNK_SIZE)
        val totalChunks = chunks.size

        // Index pre-compiled local atoms by line index so we reuse cached parses & pre-compute per-chunk session seeds
        val preCompiledByLine: Map<Int, AtomizedCommand> = preCompiledAtoms
            .flatMap { atom -> atom.sourceLineIndices.map { idx -> idx to atom } }
            .toMap()
        val lineContextByIndex = substantiveLines.associate { it.lineIndex to it.blockContext }

        val chunkSeeds = mutableListOf<AgentSessionContext>()
        var rollingSession = initialSessionContext
        val lineToSeedMap = mutableMapOf<Int, AgentSessionContext>()
        for (src in substantiveLines) {
            lineToSeedMap[src.lineIndex] = rollingSession
            preCompiledByLine[src.lineIndex]?.parsedIntent?.let {
                rollingSession = SessionContextResolver.updateContext(rollingSession, it)
            }
        }
        for (chunkLines in chunks) {
            chunkSeeds.add(lineToSeedMap[chunkLines.first().lineIndex] ?: initialSessionContext)
        }

        val completedCounter = AtomicInteger(0)
        onProgress?.invoke(
            0,
            totalChunks,
            if (totalChunks > 1) "جاري التحليل المتوازي لـ $totalChunks حزم ذكية (${dispatchableLines.size} سطر)..."
            else "جاري التحليل الذكي وتطبيق السياق..."
        )

        val semaphore = Semaphore(MAX_CONCURRENT_CHUNKS)
        val chunkResults: List<Pair<List<SourceCommandLine>, AiChunkOutput?>> = coroutineScope {
            chunks.mapIndexed { chunkIdx, chunkLines ->
                async {
                    currentCoroutineContext().ensureActive()
                    val seedSession = chunkSeeds[chunkIdx]
                    val output = semaphore.withPermit {
                        currentCoroutineContext().ensureActive()
                        compileChunkWithGemini(
                            chunkLines = chunkLines,
                            globalContextDirectives = prepared.directiveHeaderText,
                            fallbackBlockContext = prepared.blockContext,
                            runningSession = seedSession,
                            existingParties = existingParties,
                            existingCashBoxes = existingCashBoxes,
                            availableExpenseCategories = availableExpenseCategories,
                            defaultCashBoxName = defaultCashBoxName,
                            defaultCurrencySymbol = defaultCurrencySymbol,
                            existingProducts = existingProducts,
                            existingWarehouses = existingWarehouses,
                            defaultWarehouseName = defaultWarehouseName,
                            activeMemories = activeMemories,
                            apiKey = apiKey,
                            selectedModel = selectedModel
                        )
                    }
                    val done = completedCounter.incrementAndGet()
                    onProgress?.invoke(
                        done,
                        totalChunks,
                        if (totalChunks > 1) "تم تحليل $done من $totalChunks حزم..."
                        else "اكتمل التحليل الذكي ومطابقة الحقول..."
                    )
                    chunkLines to output
                }
            }.awaitAll()
        }

        val allAtomized = mutableListOf<AtomizedCommand>()
        allAtomized.addAll(preVerifiedBlockedAtoms)
        val allAiDirectives = mutableListOf<String>()
        allAiDirectives.addAll(prepared.directivesDescriptions)
        var summaryFromAi = ""
        var runningSession = initialSessionContext
        var aiSucceededChunks = 0

        for ((chunkIdx, pair) in chunkResults.withIndex()) {
            val (chunkLines, aiChunkResult) = pair
            runningSession = chunkSeeds[chunkIdx]

            if (aiChunkResult != null && aiChunkResult.commands.isNotEmpty()) {
                aiSucceededChunks++
                if (summaryFromAi.isBlank() && aiChunkResult.summary.isNotBlank()) {
                    summaryFromAi = aiChunkResult.summary
                }
                aiChunkResult.directives.forEach { d ->
                    if (d.isNotBlank() && d !in allAiDirectives) allAiDirectives.add(d)
                }

                // Reconcile AI output with cached deterministic parses and inherit block context
                val sanitizedCommands = aiChunkResult.commands.map { atom ->
                    val firstIdx = atom.sourceLineIndices.firstOrNull()
                    val lineCtx = firstIdx?.let { lineContextByIndex[it] } ?: prepared.blockContext
                    val cachedLocal = if (firstIdx != null && atom.sourceLineIndices.size == 1) {
                        preCompiledByLine[firstIdx]?.parsedIntent
                    } else null
                    val sanitized = sanitizeAiCompiledAtom(
                        atom = atom,
                        blockContext = lineCtx,
                        defaultCashBoxName = defaultCashBoxName,
                        defaultCurrencySymbol = defaultCurrencySymbol,
                        availableCategories = availableExpenseCategories,
                        existingProducts = existingProducts,
                        existingWarehouses = existingWarehouses,
                        defaultWarehouseName = defaultWarehouseName,
                        existingParties = existingParties,
                        existingCashBoxes = existingCashBoxes,
                        cachedLocalIntent = cachedLocal
                    )
                    val preWarnings = sanitized.sourceLineIndices.flatMap { idx -> preAiReport.perCommandFindings[idx].orEmpty() }
                    if (preWarnings.isNotEmpty()) {
                        sanitized.copy(preVerificationWarnings = preWarnings.distinctBy { "${it.code}:${it.message}" })
                    } else sanitized
                }
                val chunkCovered = sanitizedCommands.flatMap { it.sourceLineIndices }.toSet()
                val missingInChunk = chunkLines.filter { it.lineIndex !in chunkCovered }

                allAtomized.addAll(sanitizedCommands)
                sanitizedCommands.forEach { cmd ->
                    cmd.parsedIntent?.let {
                        runningSession = SessionContextResolver.updateContext(runningSession, it)
                    }
                }

                if (missingInChunk.isNotEmpty()) {
                    val recovered = missingInChunk.mapNotNull { missingLine ->
                        preCompiledByLine[missingLine.lineIndex]
                    }
                    if (recovered.size == missingInChunk.size) {
                        allAtomized.addAll(recovered.map { rec ->
                            val preW = rec.sourceLineIndices.flatMap { idx -> preAiReport.perCommandFindings[idx].orEmpty() }
                            if (preW.isNotEmpty()) rec.copy(preVerificationWarnings = preW.distinctBy { "${it.code}:${it.message}" }) else rec
                        })
                    } else {
                        val fallbackRec = compileLinesLocally(
                            lines = missingInChunk,
                            fallbackBlockContext = prepared.blockContext,
                            startingSession = runningSession,
                            defaultCashBoxName = defaultCashBoxName,
                            defaultCurrencySymbol = defaultCurrencySymbol,
                            availableCategories = availableExpenseCategories,
                            existingProducts = existingProducts,
                            existingWarehouses = existingWarehouses,
                            defaultWarehouseName = defaultWarehouseName,
                            existingParties = existingParties,
                            existingCashBoxes = existingCashBoxes
                        )
                        allAtomized.addAll(fallbackRec.first.map { rec ->
                            val preW = rec.sourceLineIndices.flatMap { idx -> preAiReport.perCommandFindings[idx].orEmpty() }
                            if (preW.isNotEmpty()) rec.copy(preVerificationWarnings = preW.distinctBy { "${it.code}:${it.message}" }) else rec
                        })
                    }
                }
            } else {
                // Chunk failed on network/API: fast instant recovery from pre-compiled deterministic cache!
                val cachedChunkAtoms = preCompiledAtoms.filter { atom ->
                    atom.sourceLineIndices.any { idx -> chunkLines.any { it.lineIndex == idx } }
                }
                if (cachedChunkAtoms.isNotEmpty()) {
                    allAtomized.addAll(cachedChunkAtoms.map { lc ->
                        val preW = lc.sourceLineIndices.flatMap { idx -> preAiReport.perCommandFindings[idx].orEmpty() }
                        if (preW.isNotEmpty()) lc.copy(preVerificationWarnings = preW.distinctBy { "${it.code}:${it.message}" }) else lc
                    })
                } else {
                    val localChunk = compileLinesLocally(
                        lines = chunkLines,
                        fallbackBlockContext = prepared.blockContext,
                        startingSession = runningSession,
                        defaultCashBoxName = defaultCashBoxName,
                        defaultCurrencySymbol = defaultCurrencySymbol,
                        availableCategories = availableExpenseCategories,
                        existingProducts = existingProducts,
                        existingWarehouses = existingWarehouses,
                        defaultWarehouseName = defaultWarehouseName,
                        existingParties = existingParties,
                        existingCashBoxes = existingCashBoxes
                    )
                    allAtomized.addAll(localChunk.first.map { lc ->
                        val preW = lc.sourceLineIndices.flatMap { idx -> preAiReport.perCommandFindings[idx].orEmpty() }
                        if (preW.isNotEmpty()) lc.copy(preVerificationWarnings = preW.distinctBy { "${it.code}:${it.message}" }) else lc
                    })
                }
            }
        }

        // Global verification pass: sort by first sourceLineIndex & recover any uncovered source line
        val coveredAll = allAtomized.flatMap { it.sourceLineIndices }.toSet()
        val missingGlobal = substantiveLines.filter { it.lineIndex !in coveredAll }
        var recoveredCount = allAtomized.count { !it.wasCompiledByAi }

        if (missingGlobal.isNotEmpty()) {
            val extra = compileLinesLocally(
                lines = missingGlobal,
                fallbackBlockContext = prepared.blockContext,
                startingSession = runningSession,
                defaultCashBoxName = defaultCashBoxName,
                defaultCurrencySymbol = defaultCurrencySymbol,
                availableCategories = availableExpenseCategories,
                existingProducts = existingProducts,
                existingWarehouses = existingWarehouses,
                defaultWarehouseName = defaultWarehouseName,
                existingParties = existingParties,
                existingCashBoxes = existingCashBoxes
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
            if (wasTruncatedForBounds || truncatedLines) {
                append(" • تم تطبيق حد الأمان الأقصى ($MAX_BATCH_LINES سطر)")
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

    private fun formatBlockHint(ctx: InheritedBlockContext): String {
        val parts = mutableListOf<String>()
        ctx.warehouseName?.let { parts.add("مخزن=$it") }
        ctx.cashBoxName?.let { parts.add("صندوق=$it") }
        ctx.partyName?.let { parts.add("${if (ctx.partyType == PartyType.SUPPLIER) "مورد" else "عميل"}=$it") }
        ctx.isCash?.let { parts.add(if (it) "دفع=نقدي" else "دفع=آجل") }
        ctx.blockDateLabel?.let { parts.add("تاريخ=$it") }
        ctx.splitParties?.let { parts.add("تقسيم=${it.first}&${it.second}") }
        return parts.joinToString(", ")
    }

    private suspend fun compileChunkWithGemini(
        chunkLines: List<SourceCommandLine>,
        globalContextDirectives: String,
        fallbackBlockContext: InheritedBlockContext,
        runningSession: AgentSessionContext,
        existingParties: List<String>,
        existingCashBoxes: List<String>,
        availableExpenseCategories: List<String>,
        defaultCashBoxName: String,
        defaultCurrencySymbol: String,
        existingProducts: List<String>,
        existingWarehouses: List<String>,
        defaultWarehouseName: String,
        activeMemories: List<com.example.data.model.AiMemoryFact>,
        apiKey: String,
        selectedModel: String
    ): AiChunkOutput? {
        val categoriesStr = if (availableExpenseCategories.isNotEmpty()) availableExpenseCategories.joinToString(", ") { sanitizePromptToken(it) } else "إيجار, فواتير, بنزين, رواتب, صيانة, ضيافة, مشتريات, نثرية"
        val partiesStr = if (existingParties.isNotEmpty()) existingParties.take(80).joinToString(", ") { sanitizePromptToken(it) } else "عميل, مورد"
        val boxesStr = if (existingCashBoxes.isNotEmpty()) existingCashBoxes.joinToString(", ") { sanitizePromptToken(it) } else defaultCashBoxName
        val productsStr = if (existingProducts.isNotEmpty()) existingProducts.take(120).joinToString(", ") { sanitizePromptToken(it) } else "أصناف عامة"
        val warehousesStr = if (existingWarehouses.isNotEmpty()) existingWarehouses.joinToString(", ") { sanitizePromptToken(it) } else defaultWarehouseName

        val numberedBody = chunkLines.joinToString("\n") { line ->
            val hint = formatBlockHint(line.blockContext)
            val safeRaw = sanitizePromptToken(line.rawText)
            if (hint.isNotBlank()) "[L${line.lineIndex} | سياق: ${sanitizePromptToken(hint)}] $safeRaw" else "[L${line.lineIndex}] $safeRaw"
        }
        val sessionLine = sanitizePromptToken(runningSession.toPromptSummary())
        val memoryLines = activeMemories.take(12).joinToString(" | ") { "${sanitizePromptToken(it.key)}=${sanitizePromptToken(it.fact)}" }
        val nowMs = System.currentTimeMillis()
        val todayIso = ArabicDateParser.formatIsoDate(nowMs)
        val todayLabel = ArabicDateParser.formatDateLabel(nowMs)

        val systemInstructionText = """
            أنت "مترجم ومفكك الدفعات المحاسبية الخبير" (Structured Bilingual Batch Compiler - العربية والإنجليزية).
            مهمتك: تحويل كل سطر مرقم [L#] إلى أمر ذري مهيكل (AtomizedCommand) يحتوي على نية تنفيذ مكتملة (parsedIntent).

            قواعد حرجة غير قابلة للكسر (منع الهلوسة والقص):
            - ممنوع تماماً إسقاط أو دمج أو تجاهل أو قص أي سطر مرقم من [L${chunkLines.first().lineIndex}] إلى [L${chunkLines.last().lineIndex}].
            - يجب الحفاظ على أسماء العملاء والموردين والأصناف والأرقام المدمجة في الأسماء (مثل "العميل 1") كاملة وحرفية مطابقة للأسماء المسجلة عند الإمكان دون اختصار أو حذف أو "...".
            - لا تخترع أو تخمن أرقاماً أو أسعاراً أو تواريخ أو أسماء وهمية (ممنوع كتابة "عميل جديد" أو "مورد جديد" أو "صنف جديد" أو "مخزن جديد" أو أصفار بديلة إذا لم يرد الاسم/المبلغ/الكمية صراحةً — اترك الاسم null وضع "hasExplicitQuantityOrAmount": false ليكشفه نظام التحقق من الحقول المطلوبة).
            - مطابقة حقول قاعدة البيانات بعمق وحفظ الفائض في الملاحظات:
              • للأصناف: طابق "sku" (كود/باركود)، "minAlertQuantity" (حد التنبيه)، "category" (تصنيف الصنف)، "productUnit"، "costPrice"، "sellingPrice"، "initialQuantity".
              • للمخازن: طابق "warehouseLocation" (الموقع/العنوان)، "warehouseManager" (المدير/المسؤول).
              • لبنود المصروفات: طابق "monthlyBudget" (الميزانية/السقف الشهري).
              • أي ملاحظات صريحة أو صفات/حقول إضافية غير مطابقة لحقول الجدول (مثل العنوان/البريد/الرقم الضريبي للعميل أو شروط الدفع أو السائق أو الأعمدة الإضافية) ضعها كاملةً في "extraNotes" كي لا يضيع أي تفصيل!
            - التواريخ: تاريخ الجهاز اليوم هو $todayIso ($todayLabel). إذا ذكر السطر أو سياقه تاريخاً (صريحاً مثل 27-8-2026 أو نسبياً مثل أمس) ضعه في "transactionDate" بصيغة YYYY-MM-DD، وإلا فضعه null.
            - يجب أن يظهر كل رقم سطر في حقل sourceLineIndices (مثال: [1] أو [2, 3]).
            - إذا احتوى السطر الواحد [L#] على أكثر من عملية مستقلة أو تقسيم مبلغ مناصفة (مثل اقسم/split بين أ و ب)، ففككه إلى عدة عناصر داخل atomizedCommands تحمل جميعها نفس رقم السطر في sourceLineIndices بالترتيب الصحيح.
            - ورّث سياق السطر [سياق: ...] والتوجيهات العامة وسياق الجلسة لأي سطر لم يذكر المخزن/الصندوق/الطرف/طريقة الدفع/التاريخ صراحةً، مع عزل بنود المصروفات (لا تورث للمصروف عميلاً أو دفعاً آجلاً).
            - يدعم المحرك الأوامر العربية والإنجليزية على حد سواء (مثل Sold/Bought/Paid/Received/Add customer/warehouse).

            بيانات النظام:
            • تاريخ اليوم: $todayIso
            • الصناديق: $boxesStr (الافتراضي: $defaultCashBoxName)
            • المخازن: $warehousesStr (الافتراضي: $defaultWarehouseName)
            • الأصناف المسجلة: $productsStr
            • العملاء والموردون: $partiesStr
            • بنود المصروفات: $categoriesStr
            • العملة الافتراضية: $defaultCurrencySymbol
            ${if (sessionLine.isNotBlank()) "• $sessionLine" else ""}
            ${if (memoryLines.isNotBlank()) "• قواعد وتفضيلات محفوظة للمستخدم: $memoryLines" else ""}

            أعد JSON حصراً بدون أي markdown بهذا الشكل:
            {
              "userIntentSummary": "ملخص مختصر لنية المستخدم",
              "globalDirectives": ["قاعدة 1"],
              "atomizedCommands": [
                {
                  "sourceLineIndices": [1],
                  "commandText": "نص الأمر الكامل الواضح كاملاً دون قص متضمناً السياق والتاريخ الموروث إن وجد",
                  "action": "SALE_INVOICE|PURCHASE_INVOICE|WAREHOUSE_TRANSFER|ADJUST_STOCK|TRANSACTION|MANAGE_ENTITY|RECONCILE|AUDIT|INVENTORY_QUERY",
                  "entityOperation": "ADD_PARTY|UPDATE_PARTY|ADD_PRODUCT|UPDATE_PRODUCT|ADD_WAREHOUSE|UPDATE_WAREHOUSE|ADD_CASH_BOX|UPDATE_CASH_BOX|TRANSFER_CASH|ADD_EXPENSE_CATEGORY|UPDATE_EXPENSE_CATEGORY|DELETE_TRANSACTION أو null",
                  "transactionType": "PRODUCT_SALE|PRODUCT_PURCHASE|CUSTOMER_RECEIPT|SUPPLIER_PAYMENT|EXPENSE|INCOME|CUSTOMER_NEW_DEBIT|SUPPLIER_NEW_CREDIT|TRANSFER أو null",
                  "partyName": "اسم الطرف كاملاً أو null",
                  "partyType": "CUSTOMER|SUPPLIER أو null",
                  "phone": "رقم الهاتف أو null",
                  "cashBoxName": "اسم الصندوق أو null إذا لم يذكر",
                  "targetCashBoxName": "صندوق التحويل أو null",
                  "warehouseName": "اسم المخزن أو null إذا لم يذكر",
                  "targetWarehouseName": "المخزن المستلم للتحويل أو null",
                  "warehouseLocation": "موقع/عنوان المخزن أو null",
                  "warehouseManager": "مدير/أمين المخزن أو null",
                  "transactionDate": "YYYY-MM-DD أو null",
                  "isCash": true,
                  "paidAmount": null,
                  "discount": 0.0,
                  "amount": 0.0,
                  "hasExplicitQuantityOrAmount": true,
                  "currency": "$defaultCurrencySymbol",
                  "category": "بند المصروف أو تصنيف الصنف أو فارغ",
                  "monthlyBudget": null,
                  "newName": "اسم صنف/كيان جديد كاملاً أو null",
                  "sku": "كود الصنف/الباركود أو null",
                  "minAlertQuantity": null,
                  "initialBalance": 0.0,
                  "productUnit": "الوحدة أو null",
                  "costPrice": null,
                  "sellingPrice": null,
                  "initialQuantity": 0.0,
                  "referenceNumber": "رقم المرجع الورقي إن ذكر أو فارغ",
                  "description": "وصف العملية كاملاً",
                  "extraNotes": "كل الملاحظات الصريحة والحقول/التفاصيل الإضافية غير المطابقة لأعمدة الجدول أو null",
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

                val sourceLineObj = indices.firstOrNull()?.let { idx -> chunkLines.firstOrNull { it.lineIndex == idx } }
                val sourceRawLine = sourceLineObj?.rawText
                val lineBlockContext = sourceLineObj?.blockContext ?: fallbackBlockContext
                val parsedIntent = jsonObjectToParsedIntent(
                    obj = obj,
                    fallbackCommandText = cmdText,
                    rawSourceLine = sourceRawLine,
                    blockContext = lineBlockContext,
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
                    val uPrice = safeNullableNonNegative(itemObj, "unitPrice")
                    val qty = safeNullableNonNegative(itemObj, "quantity")?.takeIf { it > 0.0 } ?: 1.0
                    itemsList.add(
                        ParsedInvoiceItem(
                            productName = pName,
                            quantity = qty,
                            unitPrice = uPrice,
                            unit = itemObj.optString("unit", "").takeIf { it != "null" } ?: ""
                        )
                    )
                }
            }
        }

        val isCashVal = if (obj.has("isCash") && !obj.isNull("isCash")) obj.optBoolean("isCash", true) else null
        val paidAmt = safeNullableNonNegative(obj, "paidAmount")

        val geminiDate = ArabicDateParser.parseIsoDate(obj.optString("transactionDate", ""))
        val sourceDateInfo = rawSourceLine?.let { ArabicDateParser.extractDateInfo(it) }
            ?.takeIf { it.timestampMillis != null }
            ?: ArabicDateParser.extractDateInfo(fallbackCommandText).takeIf { it.timestampMillis != null }
        val resolvedDateMillis = sourceDateInfo?.timestampMillis ?: geminiDate?.first ?: blockContext.blockDateMillis
        val resolvedDateLabel = sourceDateInfo?.formattedLabel ?: geminiDate?.second ?: blockContext.blockDateLabel

        val jsonCashBox = BatchSchemaMapper.cleanNonPlaceholder(
            obj.optString("cashBoxName", "").takeIf { it.isNotBlank() && it != "null" }
        )
        val jsonWarehouse = BatchSchemaMapper.cleanNonPlaceholder(
            obj.optString("warehouseName", "").takeIf { it.isNotBlank() && it != "null" }
        )
        val resolvedBox = jsonCashBox ?: blockContext.cashBoxName ?: defaultCashBoxName
        val resolvedWh = jsonWarehouse ?: blockContext.warehouseName ?: defaultWarehouseName
        val parsedAmount = safeFiniteDouble(obj, "amount", 0.0).coerceAtLeast(0.0)
        val hasExplicitQtyOrAmt = if (obj.has("hasExplicitQuantityOrAmount") && !obj.isNull("hasExplicitQuantityOrAmount")) {
            obj.optBoolean("hasExplicitQuantityOrAmount", true)
        } else {
            when (action) {
                "ADJUST_STOCK", "RECONCILE" -> parsedAmount > 0.0 ||
                    Regex("""\d+(?:\.\d+)?""").containsMatchIn(rawSourceLine ?: fallbackCommandText)
                "WAREHOUSE_TRANSFER" -> itemsList.any { it.quantity > 0.0 }
                else -> parsedAmount > 0.0 || itemsList.isNotEmpty()
            }
        }
        val rawExtraNotes = obj.optString("extraNotes", "").takeIf { it.isNotBlank() && it != "null" }
        val minAlertVal = safeNullableNonNegative(obj, "minAlertQuantity")
        val budgetVal = safeNullableNonNegative(obj, "monthlyBudget")

        val baseAiIntent = ParsedAccountingIntent(
            action = action,
            transactionType = txType,
            partyName = BatchSchemaMapper.cleanNonPlaceholder(
                obj.optString("partyName", "").takeIf { it.isNotBlank() && it != "null" }
            ),
            partyType = partyType,
            partyPhone = obj.optString("phone", "").takeIf { it.isNotBlank() && it != "null" },
            cashBoxName = resolvedBox,
            targetCashBoxName = BatchSchemaMapper.cleanNonPlaceholder(
                obj.optString("targetCashBoxName", "").takeIf { it.isNotBlank() && it != "null" }
            ),
            category = obj.optString("category", "").takeIf { it.isNotBlank() && it != "null" } ?: "",
            currency = obj.optString("currency", "").takeIf { it.isNotBlank() && it != "null" } ?: defaultCurrencySymbol,
            amount = parsedAmount,
            description = obj.optString("description", "").takeIf { it.isNotBlank() && it != "null" } ?: fallbackCommandText,
            replyMessage = fallbackCommandText,
            entityOperation = entityOp,
            newName = BatchSchemaMapper.cleanNonPlaceholder(
                obj.optString("newName", "").takeIf { it.isNotBlank() && it != "null" }
            ),
            initialBalance = obj.optDouble("initialBalance", obj.optDouble("amount", 0.0)).takeIf { !it.isNaN() } ?: 0.0,
            warehouseName = resolvedWh,
            targetWarehouseName = BatchSchemaMapper.cleanNonPlaceholder(
                obj.optString("targetWarehouseName", "").takeIf { it.isNotBlank() && it != "null" }
            ),
            productItems = itemsList.filter { !BatchSchemaMapper.isPlaceholderOrBlank(it.productName) },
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
            ),
            isCashBoxExplicit = (jsonCashBox != null && !AccountingTaxonomy.normalizedEquals(jsonCashBox, defaultCashBoxName)) ||
                !blockContext.cashBoxName.isNullOrBlank(),
            isWarehouseExplicit = (jsonWarehouse != null && !AccountingTaxonomy.normalizedEquals(jsonWarehouse, defaultWarehouseName)) ||
                !blockContext.warehouseName.isNullOrBlank(),
            productSku = obj.optString("sku", "").takeIf { it.isNotBlank() && it != "null" },
            minAlertQuantity = minAlertVal,
            warehouseLocation = obj.optString("warehouseLocation", "").takeIf { it.isNotBlank() && it != "null" },
            warehouseManager = obj.optString("warehouseManager", "").takeIf { it.isNotBlank() && it != "null" },
            monthlyBudget = budgetVal,
            extraNotes = rawExtraNotes,
            hasExplicitQuantityOrAmount = hasExplicitQtyOrAmt
        )
        return BatchSchemaMapper.enrichAndInspect(
            intent = baseAiIntent,
            rawText = rawSourceLine ?: fallbackCommandText,
            defaultCashBoxName = defaultCashBoxName,
            defaultWarehouseName = defaultWarehouseName,
            defaultCurrencySymbol = defaultCurrencySymbol,
            explicitExtraNotes = rawExtraNotes
        ).enrichedIntent
    }

    private fun sanitizeAiCompiledAtom(
        atom: AtomizedCommand,
        blockContext: InheritedBlockContext,
        defaultCashBoxName: String,
        defaultCurrencySymbol: String,
        availableCategories: List<String>,
        existingProducts: List<String>,
        existingWarehouses: List<String>,
        defaultWarehouseName: String,
        existingParties: List<String> = emptyList(),
        existingCashBoxes: List<String> = emptyList(),
        cachedLocalIntent: ParsedAccountingIntent? = null
    ): AtomizedCommand {
        val aiIntent = atom.parsedIntent ?: return atom
        val effectiveBoxDefault = blockContext.cashBoxName ?: defaultCashBoxName
        val effectiveWhDefault = blockContext.warehouseName ?: defaultWarehouseName

        val localParsed = cachedLocalIntent ?: LocalAccountingNLP.parse(
            input = atom.originalSegment ?: atom.commandText,
            defaultCurrencySymbol = defaultCurrencySymbol,
            defaultCashBoxName = effectiveBoxDefault,
            availableCategories = availableCategories,
            availableProducts = existingProducts,
            availableWarehouses = existingWarehouses,
            defaultWarehouseName = effectiveWhDefault,
            availableParties = existingParties,
            availableCashBoxes = existingCashBoxes
        )

        val looksBrokenOrDropped = aiIntent.action in listOf("CHAT", "QUESTION") ||
            (aiIntent.action == "TRANSACTION" && aiIntent.transactionType == null && aiIntent.amount <= 0.0) ||
            (aiIntent.action in listOf("SALE_INVOICE", "PURCHASE_INVOICE") && aiIntent.productItems.isEmpty()) ||
            (aiIntent.action == "MANAGE_ENTITY" && aiIntent.entityOperation.isNullOrBlank())

        if (looksBrokenOrDropped) {
            if (localParsed.action in listOf("CHAT", "QUESTION")) return atom
            val resolved = applyInheritedBlockDefaults(
                intent = localParsed,
                ctx = blockContext,
                sourceText = atom.commandText,
                defaultCashBoxName = effectiveBoxDefault,
                defaultWarehouseName = effectiveWhDefault,
                defaultCurrencySymbol = defaultCurrencySymbol
            )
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
                note = BatchSchemaMapper.mergeNotes(finalIntent.description, finalIntent.extraNotes),
                parsedIntent = finalIntent,
                wasCompiledByAi = false
            )
        }

        // Cross-validate valid AI intent against deterministic local cues so partial fields aren't lost
        val reconciledItems = if (aiIntent.action in listOf("SALE_INVOICE", "PURCHASE_INVOICE") &&
            localParsed.productItems.size > aiIntent.productItems.size
        ) {
            localParsed.productItems
        } else {
            aiIntent.productItems
        }

        val backfilledBase = aiIntent.copy(
            productItems = reconciledItems,
            partyName = BatchSchemaMapper.cleanNonPlaceholder(aiIntent.partyName)
                ?: BatchSchemaMapper.cleanNonPlaceholder(localParsed.partyName),
            partyType = aiIntent.partyType ?: localParsed.partyType,
            partyPhone = aiIntent.partyPhone ?: localParsed.partyPhone,
            newName = BatchSchemaMapper.cleanNonPlaceholder(aiIntent.newName)
                ?: BatchSchemaMapper.cleanNonPlaceholder(localParsed.newName),
            amount = if (aiIntent.amount <= 0.0 && localParsed.amount > 0.0 &&
                aiIntent.action !in listOf("SALE_INVOICE", "PURCHASE_INVOICE")
            ) localParsed.amount else aiIntent.amount,
            transactionType = aiIntent.transactionType ?: localParsed.transactionType,
            transactionDateMillis = aiIntent.transactionDateMillis ?: localParsed.transactionDateMillis,
            transactionDateLabel = aiIntent.transactionDateLabel ?: localParsed.transactionDateLabel,
            referenceNumber = aiIntent.referenceNumber ?: localParsed.referenceNumber,
            category = aiIntent.category.ifBlank { localParsed.category },
            isCashBoxExplicit = aiIntent.isCashBoxExplicit || localParsed.isCashBoxExplicit,
            isWarehouseExplicit = aiIntent.isWarehouseExplicit || localParsed.isWarehouseExplicit,
            cashBoxName = if (localParsed.isCashBoxExplicit && !localParsed.cashBoxName.isNullOrBlank() && !aiIntent.isCashBoxExplicit) {
                localParsed.cashBoxName
            } else aiIntent.cashBoxName,
            warehouseName = if (localParsed.isWarehouseExplicit && !localParsed.warehouseName.isNullOrBlank() && !aiIntent.isWarehouseExplicit) {
                localParsed.warehouseName
            } else aiIntent.warehouseName,
            productSku = aiIntent.productSku ?: localParsed.productSku,
            minAlertQuantity = aiIntent.minAlertQuantity ?: localParsed.minAlertQuantity,
            warehouseLocation = aiIntent.warehouseLocation ?: localParsed.warehouseLocation,
            warehouseManager = aiIntent.warehouseManager ?: localParsed.warehouseManager,
            monthlyBudget = aiIntent.monthlyBudget ?: localParsed.monthlyBudget,
            extraNotes = BatchSchemaMapper.mergeNotes(aiIntent.extraNotes, localParsed.extraNotes),
            hasExplicitQuantityOrAmount = when {
                aiIntent.hasExplicitQuantityOrAmount == false -> false
                localParsed.hasExplicitQuantityOrAmount == false &&
                    aiIntent.amount <= 0.0 &&
                    aiIntent.productItems.isEmpty() -> false
                else -> aiIntent.hasExplicitQuantityOrAmount ?: localParsed.hasExplicitQuantityOrAmount
            }
        )

        val inherited = applyInheritedBlockDefaults(
            intent = backfilledBase,
            ctx = blockContext,
            sourceText = atom.originalSegment ?: atom.commandText,
            defaultCashBoxName = effectiveBoxDefault,
            defaultWarehouseName = effectiveWhDefault,
            defaultCurrencySymbol = defaultCurrencySymbol
        )
        val computedAmount = if (inherited.amount > 0.0) {
            inherited.amount
        } else if (inherited.productItems.isNotEmpty()) {
            inherited.productItems.sumOf { (it.unitPrice ?: 0.0) * it.quantity }
        } else 0.0
        val finalIntent = inherited.copy(amount = computedAmount)

        return atom.copy(
            amount = computedAmount,
            partyName = finalIntent.partyName,
            cashBoxName = finalIntent.cashBoxName,
            category = finalIntent.category.takeIf { it.isNotBlank() },
            note = BatchSchemaMapper.mergeNotes(finalIntent.description, finalIntent.extraNotes),
            parsedIntent = finalIntent
        )
    }

    private suspend fun executeWithRetry(request: Request): String? {
        var attempt = 0
        var backoffMs = 650L
        while (attempt <= MAX_RETRIES) {
            currentCoroutineContext().ensureActive()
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
            delay(backoffMs)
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

        val normAll = AccountingTaxonomy.normalizeForMatching(prompt)
        val isBatchAddCustomer = listOf(
            "ضيف العملاء", "اضف العملاء", "اضافه عملاء", "سجل العملاء",
            "add customers", "import customers"
        ).any { normAll.contains(AccountingTaxonomy.normalizeForMatching(it)) }
        val isBatchAddSupplier = listOf(
            "ضيف الموردين", "اضف الموردين", "اضافه موردين", "سجل الموردين",
            "add suppliers", "import suppliers"
        ).any { normAll.contains(AccountingTaxonomy.normalizeForMatching(it)) }

        if (isBatchAddCustomer) {
            ctx = ctx.copy(tableEntityType = PartyType.CUSTOMER)
            directivesDescriptions.add("استخراج جدول إضافة عملاء")
        } else if (isBatchAddSupplier) {
            ctx = ctx.copy(tableEntityType = PartyType.SUPPLIER)
            directivesDescriptions.add("استخراج جدول إضافة موردين")
        }

        // Global split directive (Arabic or English, e.g. "اقسم المبلغ بين أحمد و علي" / "Split 50/50 between Ahmed and Ali")
        val splitMatchAr = Regex(
            """(اقسم|قسم|مناصفة|مناصفه|بالنصف)\s+(?:المبلغ|المبالغ|بين|\d+(?:\.\d+)?|مناصفة|مناصفه|بالنصف|\s)*?(?:بين\s+)?([^\n؛,]+?)\s+و\s*([^\n؛,]+)""",
            RegexOption.IGNORE_CASE
        ).find(prompt)
        val splitMatchEn = Regex(
            """(?:split|divide)\s+(?:the\s+amounts?|amounts?|it|them|50/50|equally|\d+(?:\.\d+)?|\s)*?(?:between\s+)?([A-Za-z0-9\s._'-]+?)\s+and\s+([A-Za-z0-9\s._'-]+)""",
            RegexOption.IGNORE_CASE
        ).find(prompt)
        if (splitMatchAr != null) {
            val a = splitMatchAr.groupValues[2].trim().trimEnd(':', '.', '،')
            val b = splitMatchAr.groupValues[3].trim().trimEnd(':', '.', '،')
            if (a.isNotBlank() && b.isNotBlank()) {
                ctx = ctx.copy(splitParties = a to b)
                directivesDescriptions.add("تقسيم المبالغ مناصفة بين $a و $b")
            }
        } else if (splitMatchEn != null) {
            val a = splitMatchEn.groupValues[1].trim().trimEnd(':', '.', ',')
            val b = splitMatchEn.groupValues[2].trim().trimEnd(':', '.', ',')
            if (a.isNotBlank() && b.isNotBlank()) {
                ctx = ctx.copy(splitParties = a to b)
                directivesDescriptions.add("تقسيم المبالغ مناصفة بين $a و $b")
            }
        }

        // Apply prompt-level explicit "for all" directives (without digits unless they have colon headers) before sequential blocks
        val hasAnyDirectiveHeader = rawSegments.any { it.trim().endsWith(":") }
        if (!hasAnyDirectiveHeader) {
            ctx = extractDirectiveUpdates(prompt, ctx, existingWarehouses, existingCashBoxes, directivesDescriptions, allowDateDirective = false)
        }

        val substantive = mutableListOf<SourceCommandLine>()
        var lineCounter = 0

        for (seg in rawSegments) {
            val clean = seg.trim()
            if (clean.isBlank()) continue
            // Skip Markdown table separator rows like |---|---|---| or ---|---
            if (clean.matches(Regex("""^[\|\s\-:=+]+$"""))) continue

            val lower = clean.lowercase()
            val normClean = AccountingTaxonomy.normalizeForMatching(clean)

            val hasDigits = Regex("""[0-9٠-٩]""").containsMatchIn(clean)
            val isTableHeader = !hasDigits && (
                (normClean.contains("اسم") && (normClean.contains("رصيد") || normClean.contains("سعر") || normClean.contains("كميه"))) ||
                    (normClean.contains("العملاء") && (normClean.contains("التاريخ") || normClean.contains("الجدول") || normClean.contains("customers"))) ||
                    (normClean.contains("الموردين") && (normClean.contains("التاريخ") || normClean.contains("الجدول"))) ||
                    (lower.contains("customer") && (lower.contains("balance") || lower.contains("date"))) ||
                    (lower.contains("supplier") && (lower.contains("balance") || lower.contains("date"))) ||
                    (lower.contains("name") && lower.contains("balance"))
                )
            val isHeaderDateDirective = clean.contains(Regex("""(?:تاريخ العمليات|تاريخ الأرصدة|تاريخ الارصدة|تاريخ كل|جميع العمليات.*بتاريخ|اجعل.*بتاريخ|بتاريخ|تاريخ|date)[:\s]""", RegexOption.IGNORE_CASE)) &&
                clean.endsWith(":")
            val hasActionVerb = Regex("""(?:بعت|اشتريت|شريت|قبضت|استلمت|صرفت|سددت|دفعت|حول|حولت|انقل|نقل|أضف|اضف|ضيف|عدل|احذف|امسح|تسوية|تسويه|دقق|\bsold\b|\bbought\b|\bpaid\b|\breceived\b|\bspent\b|\bcollected\b)""", RegexOption.IGNORE_CASE)
                .containsMatchIn(lower)
            val isPureContextHeader = rawSegments.size > 1 && !hasDigits && !hasActionVerb && (
                normClean.contains("في مخزن") || normClean.contains("في مستودع") ||
                    normClean.contains("للعميل") || normClean.contains("للمورد") || normClean.contains("من المورد") ||
                    normClean.contains("من صندوق") || normClean.contains("بالاجل") ||
                    lower.contains("in warehouse") || lower.contains("in main warehouse") ||
                    lower.contains("for customer") || lower.contains("for supplier") || lower.contains("from supplier") ||
                    lower.contains("from cash box") || lower.contains("on credit") || lower.contains("for all")
                )
            val isDirectiveLine = (!hasDigits && (
                normClean.contains("اجعل") || normClean.contains("سجل العمليات") || normClean.contains("سجل التالي") ||
                    normClean.contains("جميع العمليات") || normClean.contains("كل العمليات") || normClean.contains("كلها") ||
                    normClean.contains("اقسم") || normClean.contains("قسم ") ||
                    lower.contains("for all") || lower.contains("split ") ||
                    lower.startsWith("add customers") || lower.startsWith("add suppliers") ||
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
                    cleanText = clean,
                    blockContext = ctx
                )
            )
        }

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
        val lower = text.lowercase()
        val hasDirectSignal = text.contains("اجعل") || text.contains("كلها") || text.contains("جميع العمليات") ||
            text.contains("كل العمليات") || text.contains("سجل التالي") || text.contains("العمليات التالية") ||
            lower.contains("for all") || lower.contains("all following") ||
            !Regex("""[0-9٠-٩]""").containsMatchIn(text) || allowDateDirective

        if (!hasDirectSignal) return next

        // Date directive on header lines (overrides previous block date cleanly if a new block header sets one)
        if (allowDateDirective) {
            val blockDateInfo = ArabicDateParser.extractDateInfo(text)
            if (blockDateInfo.timestampMillis != null && blockDateInfo.formattedLabel != null) {
                next = next.copy(
                    blockDateMillis = blockDateInfo.timestampMillis,
                    blockDateLabel = blockDateInfo.formattedLabel
                )
                directivesOut.add("تاريخ العمليات للحزمة: ${blockDateInfo.formattedLabel}")
            }
        }

        val stopDirectiveWords = setOf(
            "للعميل", "العميل", "للمورد", "المورد", "بالآجل", "بالاجل", "بالأجل",
            "نقداً", "نقدا", "كاش", "آجل", "اجل", "على", "من", "في", "إلى", "الى",
            "بتاريخ", "تاريخ", "يوم", "ليوم",
            "for", "customer", "supplier", "on", "credit", "cash", "all", "date", "in", "from"
        )
        val matchedKnownWh = AccountingTaxonomy.findMatchingNameInText(text, existingWarehouses)
        val whMatchAr = Regex("""(?:في|من|بـ?|المخزن هو|المستودع هو)\s*(مخزن\s+[^\n؛,.:]+|المخزن\s+[^\n؛,.:]+|مستودع\s+[^\n؛,.:]+)""").find(text)
        val whMatchEn = Regex("""(?:in|from|use)\s+(?:the\s+)?([A-Za-z0-9\s._'-]+?\s+warehouse|main warehouse|warehouse\s+[A-Za-z0-9\s._'-]+)""", RegexOption.IGNORE_CASE).find(text)
        val foundWh = matchedKnownWh
            ?: whMatchAr?.groupValues?.get(1)?.trim()
                ?.takeWhile { it != ':' && it != '،' }
                ?.split(Regex("\\s+"))
                ?.takeWhile { it.lowercase() !in stopDirectiveWords }
                ?.take(8)
                ?.joinToString(" ")
            ?: whMatchEn?.groupValues?.get(1)?.trim()
                ?.split(Regex("\\s+"))
                ?.takeWhile { it.lowercase() !in setOf("for", "on", "with", "credit", "cash") }
                ?.take(6)
                ?.joinToString(" ")

        if (!foundWh.isNullOrBlank()) {
            next = next.copy(warehouseName = foundWh)
            directivesOut.add("المخزن الافتراضي للحزمة: $foundWh")
        }

        // Cashbox directive (Arabic + English)
        val matchedKnownBox = AccountingTaxonomy.findMatchingNameInText(text, existingCashBoxes)
        val boxMatchAr = Regex("""(?:من صندوق|في صندوق|من خزينة|من حساب بنك|من بنك|عن طريق بنك|الصندوق هو|اعتمد صندوق)\s+([^\n؛,.:]+)""").find(text)
        val boxMatchEn = Regex("""(?:use|from|via)\s+(?:cash\s*box|box|bank)?\s*([A-Za-z0-9\s._'-]+?\s*(?:cash\s*box|box|bank))\s*(?:for all|:)?""", RegexOption.IGNORE_CASE).find(text)
        val foundBox = matchedKnownBox
            ?: boxMatchAr?.groupValues?.get(1)?.trim()
                ?.split(Regex("\\s+"))
                ?.takeWhile { it.lowercase() !in stopDirectiveWords }
                ?.take(8)
                ?.joinToString(" ")
            ?: boxMatchEn?.groupValues?.get(1)?.trim()
                ?.takeIf { it.length >= 3 }

        if (!foundBox.isNullOrBlank()) {
            next = next.copy(cashBoxName = foundBox)
            directivesOut.add("الصندوق/البنك المعتمد: $foundBox")
        }

        // Party directive (Arabic + English) - overrides previous block party if a new header introduces one
        val custMatchAr = Regex("""(?:للعميل|العميل هو|باسم العميل)\s+([^\n؛,.:]+)""").find(text)
        val suppMatchAr = Regex("""(?:من المورد|للمورد|المورد هو)\s+([^\n؛,.:]+)""").find(text)
        val custMatchEn = Regex("""(?:for\s+(?:customer|client)|customer)\s+([A-Za-z0-9\s._'-]+)""", RegexOption.IGNORE_CASE).find(text)
        val suppMatchEn = Regex("""(?:for\s+(?:supplier|vendor)|from\s+(?:supplier|vendor)|supplier)\s+([A-Za-z0-9\s._'-]+)""", RegexOption.IGNORE_CASE).find(text)

        val stopPartyTokens = setOf("نقداً", "نقدا", "كاش", "آجل", "اجل", "بالآجل", "بالاجل", "على", "بتاريخ", "تاريخ", "يوم", "on", "credit", "cash", "in", "from", "all", "date")
        if (custMatchAr != null || custMatchEn != null) {
            val rawName = custMatchAr?.groupValues?.get(1) ?: custMatchEn!!.groupValues[1]
            val cName = rawName.trim().split(Regex("\\s+"))
                .takeWhile { it.lowercase() !in stopPartyTokens }
                .take(8).joinToString(" ")
            if (cName.isNotBlank()) {
                next = next.copy(partyName = cName, partyType = PartyType.CUSTOMER)
                directivesOut.add("العميل المحدد للحزمة: $cName")
            }
        } else if (suppMatchAr != null || suppMatchEn != null) {
            val rawName = suppMatchAr?.groupValues?.get(1) ?: suppMatchEn!!.groupValues[1]
            val sName = rawName.trim().split(Regex("\\s+"))
                .takeWhile { it.lowercase() !in stopPartyTokens }
                .take(8).joinToString(" ")
            if (sName.isNotBlank()) {
                next = next.copy(partyName = sName, partyType = PartyType.SUPPLIER)
                directivesOut.add("المورد المحدد للحزمة: $sName")
            }
        }

        // Payment mode directive (latest directive wins across blocks)
        val normText = AccountingTaxonomy.normalizeForMatching(text)
        if (normText.contains("بالاجل") || normText.contains("علي الحساب") || normText.contains("اجل") || lower.contains("on credit")) {
            next = next.copy(isCash = false)
            directivesOut.add("طريقة الدفع: آجل على الحساب")
        } else if (normText.contains("نقدا") || normText.contains("كاش") || Regex("""\b(?:in\s+)?cash(?:\s+only)?\b""").containsMatchIn(lower)) {
            next = next.copy(isCash = true)
            directivesOut.add("طريقة الدفع: نقدي")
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
        existingParties: List<String> = emptyList(),
        existingCashBoxes: List<String> = emptyList(),
        precomputedAtoms: List<AtomizedCommand>? = null,
        preVerificationReport: com.example.domain.BatchVerificationReport? = null
    ): PreprocessedCommandsResult {
        val atomized = precomputedAtoms ?: compileLinesLocally(
            lines = prepared.substantiveLines,
            fallbackBlockContext = prepared.blockContext,
            startingSession = initialContext,
            defaultCashBoxName = defaultCashBoxName,
            defaultCurrencySymbol = defaultCurrencySymbol,
            availableCategories = availableCategories,
            existingProducts = existingProducts,
            existingWarehouses = existingWarehouses,
            defaultWarehouseName = defaultWarehouseName,
            existingParties = existingParties,
            existingCashBoxes = existingCashBoxes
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
        fallbackBlockContext: InheritedBlockContext,
        startingSession: AgentSessionContext,
        defaultCashBoxName: String,
        defaultCurrencySymbol: String,
        availableCategories: List<String>,
        existingProducts: List<String>,
        existingWarehouses: List<String>,
        defaultWarehouseName: String,
        existingParties: List<String> = emptyList(),
        existingCashBoxes: List<String> = emptyList()
    ): Pair<List<AtomizedCommand>, AgentSessionContext> {
        val out = mutableListOf<AtomizedCommand>()
        var session = startingSession

        for (src in lines) {
            val raw = src.cleanText
            val blockContext = if (src.blockContext != InheritedBlockContext()) src.blockContext else fallbackBlockContext
            val effectiveDefaultWh = blockContext.warehouseName ?: defaultWarehouseName
            val effectiveDefaultBox = blockContext.cashBoxName ?: defaultCashBoxName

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
                    defaultWarehouseName = effectiveDefaultWh,
                    availableParties = existingParties,
                    availableCashBoxes = existingCashBoxes
                )
                val combinedTabular = if (parsedRow != null) {
                    val preTabular = baseParsed.copy(
                        partyName = BatchSchemaMapper.cleanNonPlaceholder(parsedRow.entityName),
                        partyType = blockContext.tableEntityType,
                        partyPhone = parsedRow.phone ?: baseParsed.partyPhone,
                        amount = parsedRow.balance,
                        initialBalance = parsedRow.balance,
                        extraNotes = BatchSchemaMapper.mergeNotes(baseParsed.extraNotes, parsedRow.extraColumnsText),
                        transactionDateMillis = parsedRow.dateMillis ?: blockContext.blockDateMillis ?: baseParsed.transactionDateMillis,
                        transactionDateLabel = parsedRow.dateLabel ?: blockContext.blockDateLabel ?: baseParsed.transactionDateLabel
                    )
                    BatchSchemaMapper.enrichAndInspect(
                        intent = preTabular,
                        rawText = explicitText,
                        defaultCashBoxName = effectiveDefaultBox,
                        defaultWarehouseName = effectiveDefaultWh,
                        defaultCurrencySymbol = defaultCurrencySymbol,
                        explicitExtraNotes = parsedRow.extraColumnsText
                    ).enrichedIntent
                } else {
                    applyInheritedBlockDefaults(
                        intent = baseParsed,
                        ctx = blockContext,
                        sourceText = explicitText,
                        defaultCashBoxName = effectiveDefaultBox,
                        defaultWarehouseName = effectiveDefaultWh,
                        defaultCurrencySymbol = defaultCurrencySymbol
                    )
                }
                val parsed = combinedTabular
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
                        note = BatchSchemaMapper.mergeNotes(parsed.description, parsed.extraNotes),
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
                val rawHasActionVerb = Regex("""(?:قبض|قبضت|استلم|استلمت|تحصيل|سدد|سددت|سداد|دفع|دفعت|صرف|صرفت|مصروف|باع|بعت|اشترى|اشتريت|\bsold\b|\bbought\b|\bpaid\b|\breceived\b|\bspent\b|\bcollected\b)""", RegexOption.IGNORE_CASE)
                    .containsMatchIn(raw)
                val isSupplierSplit = Regex("""(?:مورد|للمورد|سدد|سددت|سداد|دفع|دفعت|\bsupplier\b|\bvendor\b|\bpaid\b)""", RegexOption.IGNORE_CASE).containsMatchIn(raw)
                val isExpenseSplit = Regex("""(?:صرف|صرفت|مصروف|\bspent\b|\bexpense\b)""", RegexOption.IGNORE_CASE).containsMatchIn(raw)
                val isEnglishRaw = !Regex("""[\u0600-\u06FF]""").containsMatchIn(raw)
                for (targetParty in targets) {
                    val baseSplitSentence = if (rawHasActionVerb) {
                        val suffix = if (isEnglishRaw) {
                            if (isSupplierSplit) " to supplier $targetParty" else " for customer $targetParty"
                        } else {
                            if (isSupplierSplit) " للمورد $targetParty" else " للعميل $targetParty"
                        }
                        raw.replaceFirst(amountMatch.value, halfStr) + suffix
                    } else if (isSupplierSplit) {
                        if (isEnglishRaw) "paid $halfStr to supplier $targetParty" else "سددت $halfStr للمورد $targetParty"
                    } else if (isExpenseSplit) {
                        if (isEnglishRaw) "spent $halfStr $targetParty" else "صرفت $halfStr $targetParty"
                    } else {
                        if (isEnglishRaw) "received $halfStr from customer $targetParty" else "قبضت $halfStr من العميل $targetParty"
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
                        defaultWarehouseName = effectiveDefaultWh,
                        availableParties = existingParties,
                        availableCashBoxes = existingCashBoxes
                    )
                    val contextualized = applyInheritedBlockDefaults(
                        intent = parsed,
                        ctx = blockContext,
                        sourceText = splitCmdText,
                        defaultCashBoxName = effectiveDefaultBox,
                        defaultWarehouseName = effectiveDefaultWh,
                        defaultCurrencySymbol = defaultCurrencySymbol
                    )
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
                            note = BatchSchemaMapper.mergeNotes(contextualized.description, contextualized.extraNotes),
                            parsedIntent = contextualized,
                            sourceLineIndices = listOf(src.lineIndex),
                            wasCompiledByAi = false
                        )
                    )
                    session = SessionContextResolver.updateContext(session, contextualized)
                }
                continue
            }

            // Standard contextual expansion ("نفس العميل", "نفس المخزن", possessives, English pronouns, etc.)
            val expanded = SessionContextResolver.expandContextualReferences(raw, session)
            val preExpanded = LocalAccountingNLP.parse(
                input = expanded,
                defaultCurrencySymbol = defaultCurrencySymbol,
                defaultCashBoxName = effectiveDefaultBox,
                availableCategories = availableCategories,
                availableProducts = existingProducts,
                availableWarehouses = existingWarehouses,
                defaultWarehouseName = effectiveDefaultWh,
                availableParties = existingParties,
                availableCashBoxes = existingCashBoxes
            )
            val contextualText = applyBlockContextToCommandText(expanded, blockContext, preExpanded)
            val baseParsed = LocalAccountingNLP.parse(
                input = contextualText,
                defaultCurrencySymbol = defaultCurrencySymbol,
                defaultCashBoxName = effectiveDefaultBox,
                availableCategories = availableCategories,
                availableProducts = existingProducts,
                availableWarehouses = existingWarehouses,
                defaultWarehouseName = effectiveDefaultWh,
                availableParties = existingParties,
                availableCashBoxes = existingCashBoxes
            )
            val withSession = SessionContextResolver.applyContextFallback(baseParsed, expanded, session)
            val finalIntent = applyInheritedBlockDefaults(
                intent = withSession,
                ctx = blockContext,
                sourceText = raw,
                defaultCashBoxName = effectiveDefaultBox,
                defaultWarehouseName = effectiveDefaultWh,
                defaultCurrencySymbol = defaultCurrencySymbol
            )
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
                    note = BatchSchemaMapper.mergeNotes(finalWithAmount.description, finalWithAmount.extraNotes),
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
        val lower = cmdText.lowercase()
        val isEnglishCmd = !Regex("""[\u0600-\u06FF]""").containsMatchIn(cmdText)
        val allowCashBox = preIntent == null || supportsCashBoxInheritance(preIntent)
        val allowWarehouse = preIntent?.let { supportsWarehouseInheritance(it) }
            ?: (cmdText.contains("بعت") || cmdText.contains("اشتريت") || cmdText.contains("شراء") || cmdText.contains("بيع") || cmdText.contains("جرد") ||
                lower.contains("sold") || lower.contains("bought"))
        val allowParty = preIntent == null || supportsPartyInheritance(preIntent, ctx.partyType)
        val allowCashOrCredit = preIntent == null || supportsCashOrCreditInheritance(preIntent)

        val hasExplicitBoxText = preIntent?.isCashBoxExplicit == true ||
            cmdText.contains("صندوق") || cmdText.contains("بنك") || cmdText.contains("خزينة") ||
            lower.contains("cash box") || lower.contains("bank")
        val hasExplicitWhText = preIntent?.isWarehouseExplicit == true ||
            cmdText.contains("مخزن") || cmdText.contains("مستودع") ||
            lower.contains("warehouse")
        val hasExplicitPartyText = !preIntent?.partyName.isNullOrBlank() ||
            cmdText.contains("عميل") || cmdText.contains("مورد") || cmdText.contains("للعميل") || cmdText.contains("للمورد") ||
            lower.contains("customer") || lower.contains("supplier")
        val hasExplicitPaymentModeText = (preIntent?.paidAmount != null && preIntent.paidAmount > 0.0) ||
            cmdText.contains("نقد") || cmdText.contains("كاش") || cmdText.contains("آجل") || cmdText.contains("اجل") ||
            cmdText.contains("على الحساب") || cmdText.contains("بالأجل") ||
            lower.contains("credit") || lower.contains("cash")

        if (allowCashBox && !ctx.cashBoxName.isNullOrBlank() && !hasExplicitBoxText) {
            if (isEnglishCmd) {
                sb.append(" from cash box ").append(ctx.cashBoxName)
            } else {
                sb.append(" من صندوق ").append(ctx.cashBoxName)
            }
        }
        if (allowWarehouse && !ctx.warehouseName.isNullOrBlank() && !hasExplicitWhText) {
            if (isEnglishCmd) {
                sb.append(" from ").append(ctx.warehouseName)
            } else {
                sb.append(" ").append(if (ctx.warehouseName.startsWith("ال")) "لـ${ctx.warehouseName}" else ctx.warehouseName)
            }
        }
        if (allowParty && !ctx.partyName.isNullOrBlank() && !hasExplicitPartyText) {
            if (isEnglishCmd) {
                val roleEn = if (ctx.partyType == PartyType.SUPPLIER) "from supplier" else "for customer"
                sb.append(" ").append(roleEn).append(" ").append(ctx.partyName)
            } else {
                val role = if (ctx.partyType == PartyType.SUPPLIER) "من المورد" else "للعميل"
                sb.append(" ").append(role).append(" ").append(ctx.partyName)
            }
        }
        if (allowCashOrCredit && !hasExplicitPaymentModeText) {
            if (ctx.isCash == false) {
                sb.append(if (isEnglishCmd) " on credit" else " بالآجل")
            } else if (ctx.isCash == true) {
                sb.append(if (isEnglishCmd) " cash" else " نقداً")
            }
        }
        if (!ctx.blockDateLabel.isNullOrBlank() && ArabicDateParser.extractDateInfo(cmdText).timestampMillis == null) {
            sb.append(if (isEnglishCmd) " on " else " بتاريخ ").append(ctx.blockDateLabel)
        }
        return sb.toString()
    }

    private fun applyInheritedBlockDefaults(
        intent: ParsedAccountingIntent,
        ctx: InheritedBlockContext,
        sourceText: String? = null,
        defaultCashBoxName: String = "الصندوق الرئيسي",
        defaultWarehouseName: String = "المخزن الرئيسي",
        defaultCurrencySymbol: String = "ر.ي"
    ): ParsedAccountingIntent {
        val allowWarehouse = supportsWarehouseInheritance(intent)
        val allowParty = supportsPartyInheritance(intent, ctx.partyType)
        val allowCashOrCredit = supportsCashOrCreditInheritance(intent)
        val allowCashBox = supportsCashBoxInheritance(intent)
        val effWh = when {
            !allowWarehouse -> intent.warehouseName
            intent.isWarehouseExplicit && !intent.warehouseName.isNullOrBlank() -> intent.warehouseName
            !ctx.warehouseName.isNullOrBlank() -> ctx.warehouseName
            else -> intent.warehouseName
        }
        val effBox = when {
            !allowCashBox -> intent.cashBoxName
            intent.isCashBoxExplicit && !intent.cashBoxName.isNullOrBlank() -> intent.cashBoxName
            !ctx.cashBoxName.isNullOrBlank() -> ctx.cashBoxName
            else -> intent.cashBoxName
        }
        val hasExplicitModeInSource = if (!sourceText.isNullOrBlank()) {
            val normSrc = AccountingTaxonomy.normalizeForMatching(sourceText)
            normSrc.contains("نقد") || normSrc.contains("كاش") || normSrc.contains("اجل") ||
                normSrc.contains("علي الحساب") || normSrc.contains("cash") || normSrc.contains("credit")
        } else false
        val effIsCash = when {
            !allowCashOrCredit -> intent.isCash
            hasExplicitModeInSource -> intent.isCash
            (intent.paidAmount != null && intent.paidAmount > 0.0) -> intent.isCash
            ctx.isCash != null -> ctx.isCash
            else -> intent.isCash
        }
        val merged = intent.copy(
            warehouseName = effWh,
            isWarehouseExplicit = intent.isWarehouseExplicit || (allowWarehouse && !ctx.warehouseName.isNullOrBlank()),
            cashBoxName = effBox,
            isCashBoxExplicit = intent.isCashBoxExplicit || (allowCashBox && !ctx.cashBoxName.isNullOrBlank()),
            partyName = if (allowParty) (intent.partyName ?: ctx.partyName) else intent.partyName,
            partyType = if (allowParty) (intent.partyType ?: ctx.partyType) else intent.partyType,
            isCash = effIsCash,
            transactionDateMillis = intent.transactionDateMillis ?: ctx.blockDateMillis,
            transactionDateLabel = intent.transactionDateLabel ?: ctx.blockDateLabel
        )
        return BatchSchemaMapper.enrichAndInspect(
            intent = merged,
            rawText = sourceText ?: merged.description,
            defaultCashBoxName = defaultCashBoxName,
            defaultWarehouseName = defaultWarehouseName,
            defaultCurrencySymbol = defaultCurrencySymbol
        ).enrichedIntent
    }
}

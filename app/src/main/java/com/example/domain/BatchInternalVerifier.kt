package com.example.domain

import com.example.ai.AccountingTaxonomy
import com.example.ai.ArabicDateParser
import com.example.ai.LocalAccountingNLP
import com.example.ai.ParsedAccountingIntent
import com.example.ai.SalesInventoryAssistantHelper
import com.example.data.model.CashBox
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.data.model.Product
import com.example.data.model.TransactionType
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseStock

enum class VerificationStage {
    PRE_AI_DISPATCH,
    PRE_EXECUTION
}

enum class VerificationStatus {
    PASSED,
    PASSED_WITH_WARNINGS,
    BLOCKED
}

data class BatchVerificationReport(
    val stage: VerificationStage,
    val status: VerificationStatus,
    val totalCommandsInspected: Int,
    val passedCount: Int,
    val warningCount: Int,
    val blockedCount: Int,
    val perCommandFindings: Map<Int, List<BatchCommandWarning>> = emptyMap(),
    val interCommandConflicts: List<BatchCommandWarning> = emptyList(),
    val excludedLineIndices: Set<Int> = emptySet(),
    val summaryMessage: String
) {
    val hasBlockingConflicts: Boolean
        get() = blockedCount > 0 || status == VerificationStatus.BLOCKED

    val hasAnyIssues: Boolean
        get() = warningCount > 0 || blockedCount > 0 || interCommandConflicts.isNotEmpty()
}

data class BatchAutoFixProposal(
    val fixedItems: List<BatchCommandItem>,
    val appliedFixesSummary: List<String>,
    val updatedInputText: String
)

data class PreAiLineInput(
    val lineIndex: Int,
    val rawText: String,
    val preParsedIntent: ParsedAccountingIntent
)

/**
 * Internal Verification Layer (طبقة التحقق الداخلي):
 * 1. Inspects every grouped command individually BEFORE dispatching to Gemini or executing.
 * 2. Detects logical conflicts across operations (duplicates, contradictory party roles,
 *    entity lifecycle delete-before-use, inverted creation order, self/circular transfers,
 *    conflicting payment modes, non-positive values, invalid dates, and chronological inversions).
 */
object BatchInternalVerifier {

    private val NEGATIVE_NUMBER_REGEX = Regex("""(?:^|[\s(:=])-(\d+(?:\.\d+)?)""")
    private val DATE_TOKEN_REGEX = Regex("""\b(\d{1,2})[-/](\d{1,2})[-/](\d{4})\b|\b(\d{4})[-/](\d{1,2})[-/](\d{1,2})\b""")

    /**
     * Stage 1: Inspects individual segmented commands and cross-command logic BEFORE calling Gemini.
     * Prevents malformed, self-contradictory, or logically conflicting commands from reaching the AI engine.
     */
    fun verifyBeforeSmartEngine(
        lines: List<PreAiLineInput>,
        existingProducts: List<String> = emptyList(),
        existingWarehouses: List<String> = emptyList(),
        existingCashBoxes: List<String> = emptyList(),
        existingParties: List<String> = emptyList(),
        isTabularMode: Boolean = false
    ): BatchVerificationReport {
        if (lines.isEmpty()) {
            return BatchVerificationReport(
                stage = VerificationStage.PRE_AI_DISPATCH,
                status = VerificationStatus.PASSED,
                totalCommandsInspected = 0,
                passedCount = 0,
                warningCount = 0,
                blockedCount = 0,
                summaryMessage = "لا توجد أوامر للفحص المبدئي"
            )
        }

        val perLineWarnings = mutableMapOf<Int, MutableList<BatchCommandWarning>>()
        fun addLineWarning(lineIndex: Int, warning: BatchCommandWarning) {
            val list = perLineWarnings.getOrPut(lineIndex) { mutableListOf() }
            if (list.none { it.code == warning.code && it.message == warning.message }) {
                list.add(warning)
            }
        }

        // 1. Inspect each command individually before AI dispatch
        for ((pos, entry) in lines.withIndex()) {
            val ordinal = pos + 1
            val raw = entry.rawText.trim()
            val intent = entry.preParsedIntent

            if (raw.isBlank()) {
                addLineWarning(
                    entry.lineIndex,
                    BatchCommandWarning(
                        "السطر #$ordinal فارغ ولا يحتوي على أمر قابل للتنفيذ",
                        ConflictSeverity.CRITICAL,
                        "EMPTY_COMMAND",
                        suggestion = "احذف السطر الفارغ أو اكتب عملية واضحة (مثل: صرفت 50 بنزين)"
                    )
                )
                continue
            }

            // Invalid calendar date check (e.g. 31-02-2026 or 35-13-2026)
            findInvalidDateWarning(raw)?.let { msg ->
                addLineWarning(
                    entry.lineIndex,
                    BatchCommandWarning(
                        msg,
                        ConflictSeverity.CRITICAL,
                        "INVALID_DATE",
                        suggestion = "صحّح التاريخ إلى يوم صالح في الشهر (مثلاً: 28-02-2026) أو احذف التاريخ لاعتماد تاريخ اليوم."
                    )
                )
            }

            // Negative value check (outside dates)
            if (hasNegativeNumericValue(raw)) {
                addLineWarning(
                    entry.lineIndex,
                    BatchCommandWarning(
                        "قيمة رقمية سالبة في الأمر #$ordinal — لا يُسمح بمبالغ أو كميات سالبة",
                        ConflictSeverity.CRITICAL,
                        "NEGATIVE_VALUE",
                        suggestion = "استبدل القيمة السالبة بقيمة موجبة وأوضح نوع الحركة (صرف/مرتجع/تعديل)."
                    )
                )
            }

            // Contradictory cash + credit on same line without partial payment marker (invoices only)
            if (!isTabularMode && hasContradictoryPaymentModes(raw, intent)) {
                addLineWarning(
                    entry.lineIndex,
                    BatchCommandWarning(
                        "تعارض في طريقة الدفع داخل الأمر #$ordinal (جمع بين 'نقداً' و'آجل' بدون تحديد دفعة جزئية)",
                        ConflictSeverity.CRITICAL,
                        "CONTRADICTORY_PAYMENT_MODE",
                        suggestion = "حدّد إما 'نقداً' أو 'بالآجل' فقط، أو اكتب المبلغ المدفوع (مثل: دفع منها 100 والباقي آجل)."
                    )
                )
            }

            // Self-transfer or non-positive quantities/amounts on locally parsed commands
            inspectIndividualIntent(
                intent = intent,
                rawText = raw,
                ordinal = ordinal,
                isPreAi = true,
                isTabularMode = isTabularMode
            ).forEach { w ->
                addLineWarning(entry.lineIndex, w)
            }
        }

        // 2. Inspect inter-command logical conflicts across all commands
        val interConflicts = inspectInterCommandConflicts(
            entries = lines.mapIndexed { idx, l -> Triple(idx + 1, l.lineIndex, l.rawText to l.preParsedIntent) },
            existingProductNames = existingProducts,
            existingWarehouseNames = existingWarehouses,
            existingCashBoxNames = existingCashBoxes,
            onAttachToLine = { lineKey, warning -> addLineWarning(lineKey, warning) }
        )

        val excludedIndices = perLineWarnings
            .filterValues { list -> list.any { it.severity == ConflictSeverity.CRITICAL } }
            .keys
            .toSet()

        val blockedCount = perLineWarnings.count { (_, list) -> list.any { it.severity == ConflictSeverity.CRITICAL } }
        val warningCount = perLineWarnings.count { (_, list) ->
            list.none { it.severity == ConflictSeverity.CRITICAL } && list.any { it.severity == ConflictSeverity.WARNING }
        }
        val passedCount = (lines.size - blockedCount - warningCount).coerceAtLeast(0)

        val status = when {
            blockedCount > 0 -> VerificationStatus.BLOCKED
            warningCount > 0 || interConflicts.isNotEmpty() -> VerificationStatus.PASSED_WITH_WARNINGS
            else -> VerificationStatus.PASSED
        }

        val summary = buildSummaryMessage(
            stage = VerificationStage.PRE_AI_DISPATCH,
            total = lines.size,
            passed = passedCount,
            warnings = warningCount,
            blocked = blockedCount,
            interConflictsCount = interConflicts.size
        )

        return BatchVerificationReport(
            stage = VerificationStage.PRE_AI_DISPATCH,
            status = status,
            totalCommandsInspected = lines.size,
            passedCount = passedCount,
            warningCount = warningCount,
            blockedCount = blockedCount,
            perCommandFindings = perLineWarnings.mapValues { it.value.toList() },
            interCommandConflicts = interConflicts,
            excludedLineIndices = excludedIndices,
            summaryMessage = summary
        )
    }

    /**
     * Stage 2: Runs after compilation/conflict simulation and BEFORE execution in BatchCommandsEngine.
     * Merges individual and inter-command logical checks directly into BatchCommandItem.warnings.
     */
    fun verifyCompiledBatch(
        items: List<BatchCommandItem>,
        products: List<Product>,
        warehouses: List<Warehouse>,
        warehouseStocks: List<WarehouseStock>,
        cashBoxes: List<CashBox>,
        parties: List<Party>
    ): Pair<List<BatchCommandItem>, BatchVerificationReport> {
        val activeIndexed = items.mapIndexedNotNull { idx, item ->
            if (item.isSelected) idx to item else null
        }

        if (activeIndexed.isEmpty()) {
            return items to BatchVerificationReport(
                stage = VerificationStage.PRE_EXECUTION,
                status = VerificationStatus.PASSED,
                totalCommandsInspected = 0,
                passedCount = 0,
                warningCount = 0,
                blockedCount = 0,
                summaryMessage = "لا توجد أوامر محددة للتحقق"
            )
        }

        val extraWarningsByPos = mutableMapOf<Int, MutableList<BatchCommandWarning>>()
        fun addExtra(posIdx: Int, warning: BatchCommandWarning) {
            val list = extraWarningsByPos.getOrPut(posIdx) { mutableListOf() }
            if (list.none { it.code == warning.code && it.message == warning.message }) {
                list.add(warning)
            }
        }

        // 1. Individual checks on each compiled item
        for ((ordinalIdx, pair) in activeIndexed.withIndex()) {
            val (itemIdx, item) = pair
            val intent = item.parsedIntent
            if (intent == null) {
                addExtra(
                    itemIdx,
                    BatchCommandWarning("تعذر تحليل الأمر #${ordinalIdx + 1} قبل التنفيذ", ConflictSeverity.CRITICAL, "UNPARSED")
                )
                continue
            }

            findInvalidDateWarning(item.rawText)?.let { msg ->
                addExtra(
                    itemIdx,
                    BatchCommandWarning(
                        msg,
                        ConflictSeverity.CRITICAL,
                        "INVALID_DATE",
                        suggestion = "صحّح التاريخ إلى يوم موجود في التقويم (مثلاً: 28-02-2026) أو أزل التاريخ لاعتماد تاريخ اليوم."
                    )
                )
            }
            if (hasNegativeNumericValue(item.rawText)) {
                addExtra(
                    itemIdx,
                    BatchCommandWarning(
                        "قيمة سالبة غير صالحة في الأمر #${ordinalIdx + 1}",
                        ConflictSeverity.CRITICAL,
                        "NEGATIVE_VALUE",
                        suggestion = "عدّل السطر لاستخدام رقم موجب (> 0) مع تحديد اتجاه العملية الصحيح."
                    )
                )
            }
            if (hasContradictoryPaymentModes(item.rawText, intent)) {
                addExtra(
                    itemIdx,
                    BatchCommandWarning(
                        "تعارض في طريقة الدفع داخل الأمر #${ordinalIdx + 1} (نقداً وآجل معاً بدون دفعة جزئية)",
                        ConflictSeverity.CRITICAL,
                        "CONTRADICTORY_PAYMENT_MODE",
                        suggestion = "أبقِ على 'نقداً' أو 'بالآجل' فقط، أو حدّد الدفعة المقدمة بوضوح (مثل: دفع منها 200)."
                    )
                )
            }

            inspectIndividualIntent(
                intent = intent,
                rawText = item.rawText,
                ordinal = ordinalIdx + 1,
                isPreAi = false,
                isTabularMode = false
            ).forEach { w ->
                addExtra(itemIdx, w)
            }
        }

        // 2. Inter-command logical conflicts across selected compiled items
        val entries = activeIndexed.mapIndexed { ordinalIdx, (itemIdx, item) ->
            Triple(ordinalIdx + 1, itemIdx, item.rawText to (item.parsedIntent ?: ParsedAccountingIntent(action = "CHAT")))
        }
        val interConflicts = inspectInterCommandConflicts(
            entries = entries,
            existingProductNames = products.map { it.name },
            existingWarehouseNames = warehouses.map { it.name },
            existingCashBoxNames = cashBoxes.map { it.name },
            onAttachToLine = { itemIdx, warning -> addExtra(itemIdx, warning) }
        )

        val mergedItems = items.mapIndexed { idx, item ->
            if (!item.isSelected) {
                item
            } else {
                val combined = (item.warnings + (extraWarningsByPos[idx] ?: emptyList()))
                    .distinctBy { "${it.code}:${it.message}" }
                item.copy(warnings = combined)
            }
        }

        val selectedAfter = mergedItems.filter { it.isSelected }
        val blockedCount = selectedAfter.count { it.hasBlockingWarning }
        val warningCount = selectedAfter.count { !it.hasBlockingWarning && !it.isBypassed && it.hasAnyWarning }
        val passedCount = (selectedAfter.size - blockedCount - warningCount).coerceAtLeast(0)

        val status = when {
            blockedCount > 0 -> VerificationStatus.BLOCKED
            warningCount > 0 || interConflicts.isNotEmpty() -> VerificationStatus.PASSED_WITH_WARNINGS
            else -> VerificationStatus.PASSED
        }

        val perFindings = mergedItems.mapIndexedNotNull { idx, item ->
            if (item.isSelected && item.warnings.isNotEmpty()) (idx + 1) to item.warnings else null
        }.toMap()

        val report = BatchVerificationReport(
            stage = VerificationStage.PRE_EXECUTION,
            status = status,
            totalCommandsInspected = selectedAfter.size,
            passedCount = passedCount,
            warningCount = warningCount,
            blockedCount = blockedCount,
            perCommandFindings = perFindings,
            interCommandConflicts = interConflicts,
            summaryMessage = buildSummaryMessage(
                stage = VerificationStage.PRE_EXECUTION,
                total = selectedAfter.size,
                passed = passedCount,
                warnings = warningCount,
                blocked = blockedCount,
                interConflictsCount = interConflicts.size
            )
        )

        return mergedItems to report
    }

    private fun inspectIndividualIntent(
        intent: ParsedAccountingIntent,
        rawText: String,
        ordinal: Int,
        isPreAi: Boolean,
        isTabularMode: Boolean
    ): List<BatchCommandWarning> {
        val out = mutableListOf<BatchCommandWarning>()
        val lower = rawText.lowercase()

        // Deep Room schema validation (rejects synthetic placeholder names & missing required fields)
        val schemaAnalysis = com.example.ai.BatchSchemaMapper.enrichAndInspect(
            intent = intent,
            rawText = rawText,
            isPreAi = isPreAi
        )
        com.example.ai.BatchSchemaMapper.toBatchWarnings(schemaAnalysis.missingFindings, ordinal).forEach { w ->
            if (out.none { it.code == w.code && it.message == w.message }) {
                out.add(w)
            }
        }
        val cleanIntent = schemaAnalysis.enrichedIntent

        when (cleanIntent.action) {
            "TRANSACTION" -> {
                if (cleanIntent.transactionType == TransactionType.TRANSFER) {
                    val src = cleanIntent.cashBoxName?.trim().orEmpty()
                    val dst = cleanIntent.targetCashBoxName?.trim().orEmpty()
                    if (src.isNotBlank() && dst.isNotBlank() &&
                        normalizeEntityToken(src) == normalizeEntityToken(dst)
                    ) {
                        out.add(
                            BatchCommandWarning(
                                "التحويل النقدي لنفس الصندوق ($src) غير منطقي في الأمر #$ordinal",
                                ConflictSeverity.CRITICAL,
                                "SELF_TRANSFER",
                                suggestion = "غيّر صندوق الاستلام ليختلف عن '$src' أو احذف أمر التحويل."
                            )
                        )
                    }
                }
            }

            "SALE_INVOICE", "PURCHASE_INVOICE" -> {
                for (line in cleanIntent.productItems) {
                    if (line.quantity <= 0.0) {
                        out.add(
                            BatchCommandWarning(
                                "كمية غير صالحة (${line.quantity}) للصنف '${line.productName}' في الأمر #$ordinal",
                                ConflictSeverity.CRITICAL,
                                "INVALID_QTY",
                                suggestion = "عدّل كمية '${line.productName}' إلى عدد موجب أكبر من صفر."
                            )
                        )
                    }
                    if ((line.unitPrice ?: 0.0) < 0.0) {
                        out.add(
                            BatchCommandWarning(
                                "سعر سالب غير صالح للصنف '${line.productName}' في الأمر #$ordinal",
                                ConflictSeverity.CRITICAL,
                                "NEGATIVE_VALUE",
                                suggestion = "عدّل سعر '${line.productName}' إلى قيمة موجبة."
                            )
                        )
                    }
                }
                if (cleanIntent.action == "SALE_INVOICE" && (lower.contains("من المورد") || lower.contains("للمورد") || lower.contains("from supplier") || lower.contains("to supplier"))) {
                    out.add(
                        BatchCommandWarning(
                            "تعارض منطقي: فاتورة مبيعات مع طرف بصيغة 'مورد' في الأمر #$ordinal",
                            ConflictSeverity.WARNING,
                            "ROLE_ACTION_MISMATCH",
                            suggestion = "استبدل 'للمورد/من المورد' بكلمة 'للعميل' إذا كانت بيعاً، أو استخدم 'اشتريت' إذا كانت شراءً."
                        )
                    )
                } else if (cleanIntent.action == "PURCHASE_INVOICE" && (lower.contains("للعميل") || lower.contains("من العميل") || lower.contains("for customer") || lower.contains("from customer"))) {
                    out.add(
                        BatchCommandWarning(
                            "تعارض منطقي: فاتورة مشتريات مع طرف بصيغة 'عميل' في الأمر #$ordinal",
                            ConflictSeverity.WARNING,
                            "ROLE_ACTION_MISMATCH",
                            suggestion = "استبدل 'للعميل/من العميل' بكلمة 'من المورد' إذا كانت شراءً، أو استخدم 'بعت' إذا كانت بيعاً."
                        )
                    )
                }
            }

            "WAREHOUSE_TRANSFER" -> {
                val srcWh = cleanIntent.warehouseName?.trim().orEmpty()
                val dstWh = cleanIntent.targetWarehouseName?.trim().orEmpty()
                if (srcWh.isNotBlank() && dstWh.isNotBlank() &&
                    normalizeEntityToken(srcWh) == normalizeEntityToken(dstWh)
                ) {
                    out.add(
                        BatchCommandWarning(
                            "المخزن المصدر والمستلم متطابقان ($srcWh) في الأمر #$ordinal",
                            ConflictSeverity.CRITICAL,
                            "SAME_WAREHOUSE",
                            suggestion = "حدّد مخزناً مستلماً مختلفاً عن '$srcWh' (مثلاً: من $srcWh إلى مخزن جدة)."
                        )
                    )
                }
            }

            "MANAGE_ENTITY" -> {
                val op = cleanIntent.entityOperation?.uppercase().orEmpty()
                if (op in setOf(
                        "DELETE_PARTY",
                        "DELETE_PRODUCT",
                        "DELETE_WAREHOUSE",
                        "DELETE_CASH_BOX",
                        "DELETE_EXPENSE_CATEGORY",
                        "DELETE_TRANSACTION"
                    )
                ) {
                    out.add(
                        BatchCommandWarning(
                            message = "عملية حذف حساسة ($op) في الأمر #$ordinal — تتطلب تأكيداً صريحاً قبل التنفيذ",
                            severity = ConflictSeverity.CRITICAL,
                            code = "DESTRUCTIVE_OPERATION",
                            suggestion = "راجع الأمر #$ordinal بعناية: اضغط «تجاوز التنبيه» إذا كنت متأكداً من الحذف، أو استبعد السطر للحماية.",
                            isBypassable = true
                        )
                    )
                }
                if (op == "TRANSFER_CASH" || op == "TRANSFER") {
                    val src = cleanIntent.cashBoxName?.trim().orEmpty()
                    val dst = cleanIntent.targetCashBoxName?.trim().orEmpty()
                    if (src.isNotBlank() && dst.isNotBlank() &&
                        normalizeEntityToken(src) == normalizeEntityToken(dst)
                    ) {
                        out.add(
                            BatchCommandWarning(
                                "التحويل النقدي لنفس الصندوق ($src) في الأمر #$ordinal",
                                ConflictSeverity.CRITICAL,
                                "SELF_TRANSFER",
                                suggestion = "اختر صندوق استلام مختلف عن '$src' أو احذف هذا الأمر."
                            )
                        )
                    }
                }
            }

            "CHAT", "QUESTION" -> {
                if (!isPreAi && !isTabularMode) {
                    out.add(
                        BatchCommandWarning(
                            "الأمر #$ordinal غير محدد كعملية محاسبية أو مخزنية واضحة",
                            ConflictSeverity.WARNING,
                            "AMBIGUOUS",
                            suggestion = "أعد صياغة السطر #$ordinal بصيغة عملية واضحة (بيع، شراء، قبض، صرف، أو تحويل)."
                        )
                    )
                }
            }
        }

        // Also detect raw self-transfer patterns before AI when LocalNLP didn't resolve entities
        val rawFromTo = Regex("""(?:من)\s+(مخزن\s+[^\s]+|المخزن\s+[^\s]+|صندوق\s+[^\s]+|الصندوق\s+[^\s]+)\s+(?:إلى|الى)\s+\1(?:\s|$)""", RegexOption.IGNORE_CASE)
        if (rawFromTo.containsMatchIn(rawText)) {
            out.add(
                BatchCommandWarning(
                    "تعارض ذاتي: المصدر والوجهة متطابقان في الأمر #$ordinal",
                    ConflictSeverity.CRITICAL,
                    "SELF_TRANSFER",
                    suggestion = "غيّر الوجهة في الأمر #$ordinal لتختلف عن المصدر أو احذف الأمر."
                )
            )
        }

        return out.distinctBy { "${it.code}:${it.message}" }
    }

    private fun inspectInterCommandConflicts(
        entries: List<Triple<Int, Int, Pair<String, ParsedAccountingIntent>>>,
        existingProductNames: List<String>,
        existingWarehouseNames: List<String>,
        existingCashBoxNames: List<String>,
        onAttachToLine: (lineKey: Int, warning: BatchCommandWarning) -> Unit
    ): List<BatchCommandWarning> {
        val interConflicts = mutableListOf<BatchCommandWarning>()

        fun recordConflict(lineKey: Int, warning: BatchCommandWarning) {
            if (interConflicts.none { it.code == warning.code && it.message == warning.message }) {
                interConflicts.add(warning)
            }
            onAttachToLine(lineKey, warning)
        }

        // Trackers across sequence
        val seenSignatures = mutableMapOf<String, Int>() // signature -> first ordinal
        val seenRefs = mutableMapOf<String, Int>() // normalized reference -> first ordinal
        val deletedParties = mutableSetOf<String>()
        val deletedWarehouses = mutableSetOf<String>()
        val deletedProducts = mutableSetOf<String>()
        val deletedCashBoxes = mutableSetOf<String>()

        val createdParties = mutableMapOf<String, Triple<Int, PartyType?, Double>>() // lowerName -> (ordinal, type, initialBal)
        val createdWarehouses = mutableMapOf<String, Int>() // lowerName -> ordinal
        val createdProducts = mutableMapOf<String, Int>() // lowerName -> ordinal
        val createdCashBoxes = mutableMapOf<String, Pair<Int, Double>>() // lowerName -> (ordinal, bal)

        val partyRoleSeen = mutableMapOf<String, Pair<PartyType, Int>>() // lowerName -> (role, firstOrdinal)
        val pendingTransfers = mutableListOf<Triple<Int, Int, Triple<String, String, String>>>() // (ordinal, lineKey, (src, dst, itemOrCash))

        val knownWhLower = existingWarehouseNames.map { normalizeEntityToken(it) }.toSet()
        val knownProdLower = existingProductNames.map { normalizeProductKey(it) }.toSet()
        val knownBoxLower = existingCashBoxNames.map { normalizeEntityToken(it) }.toSet()

        // First scan: collect where entities are explicitly CREATED so we can catch inverted-order usage before creation
        val creationPositionWh = mutableMapOf<String, Int>()
        val creationPositionProd = mutableMapOf<String, Int>()
        val creationPositionBox = mutableMapOf<String, Int>()
        val creationDateByEntity = mutableMapOf<String, Pair<Long, Int>>() // "party:key" / "prod:key" -> (millis, ordinal)

        for ((ordinal, _, pair) in entries) {
            val intent = pair.second
            if (intent.action == "MANAGE_ENTITY") {
                when (intent.entityOperation?.uppercase()) {
                    "ADD_WAREHOUSE", "NEW_WAREHOUSE" -> {
                        val n = (intent.warehouseName ?: intent.newName)?.let { normalizeEntityToken(it) }.orEmpty()
                        if (n.isNotBlank() && n !in creationPositionWh) creationPositionWh[n] = ordinal
                    }
                    "ADD_PRODUCT", "NEW_PRODUCT" -> {
                        val n = (intent.newName ?: intent.productItems.firstOrNull()?.productName)?.let { normalizeProductKey(it) }.orEmpty()
                        if (n.isNotBlank() && n !in creationPositionProd) creationPositionProd[n] = ordinal
                        if (n.isNotBlank() && intent.transactionDateMillis != null) {
                            creationDateByEntity["prod:$n"] = intent.transactionDateMillis to ordinal
                        }
                    }
                    "ADD_CASH_BOX", "ADD_BANK" -> {
                        val n = intent.cashBoxName?.let { normalizeEntityToken(it) }.orEmpty()
                        if (n.isNotBlank() && n !in creationPositionBox) creationPositionBox[n] = ordinal
                    }
                    "ADD_PARTY" -> {
                        val n = intent.partyName?.let { normalizePartyKey(it) }.orEmpty()
                        if (n.isNotBlank() && intent.transactionDateMillis != null) {
                            creationDateByEntity["party:$n"] = intent.transactionDateMillis to ordinal
                        }
                    }
                }
            }
        }

        val prodPurchaseDate = mutableMapOf<String, Pair<Long, Int>>() // prodKey -> (millis, ordinal)

        for ((ordinal, lineKey, pair) in entries) {
            val (rawText, intent) = pair
            val op = intent.entityOperation?.uppercase().orEmpty()

            // A. Duplicate Command Detection
            val sig = buildCommandSignature(intent, rawText)
            if (sig != null) {
                val firstOrd = seenSignatures[sig]
                if (firstOrd != null) {
                    recordConflict(
                        lineKey,
                        BatchCommandWarning(
                            "أمر مكرر مطابق منطقياً للأمر #$firstOrd — تحقق من عدم وجود تكرار مقصود",
                            ConflictSeverity.WARNING,
                            "DUPLICATE_COMMAND",
                            suggestion = "استبعد الأمر المكرر #$ordinal من المعاينة (أو اضغط «تطبيق الإصلاح المقترح»)، أو أضف وصفاً يميّزه إذا كان مقصوداً."
                        )
                    )
                } else {
                    seenSignatures[sig] = ordinal
                }
            }

            // A2. Duplicate Reference Number Detection across distinct commands in the batch
            val normRef = intent.referenceNumber?.trim()?.uppercase()?.takeIf { it.isNotBlank() }
            if (normRef != null) {
                val firstRefOrd = seenRefs[normRef]
                if (firstRefOrd != null && firstRefOrd != ordinal) {
                    recordConflict(
                        lineKey,
                        BatchCommandWarning(
                            "تعارض رقم المرجع '$normRef': مكرر مع الأمر #$firstRefOrd داخل نفس الحزمة",
                            ConflictSeverity.WARNING,
                            "DUPLICATE_REFERENCE",
                            suggestion = "عدّل رقم المرجع في الأمر #$ordinal ليكون فريداً ومنفصلاً عن الأمر #$firstRefOrd."
                        )
                    )
                } else {
                    seenRefs[normRef] = ordinal
                }
            }

            // B. Entity Lifecycle: Deleted Before Use + Duplicate Entity Creation
            if (intent.action == "MANAGE_ENTITY") {
                when (op) {
                    "DELETE_PARTY" -> {
                        val p = intent.partyName?.let { normalizePartyKey(it) }.orEmpty()
                        if (p.isNotBlank()) deletedParties.add(p)
                    }
                    "DELETE_WAREHOUSE" -> {
                        val w = (intent.warehouseName ?: intent.newName)?.let { normalizeEntityToken(it) }.orEmpty()
                        if (w.isNotBlank()) deletedWarehouses.add(w)
                    }
                    "DELETE_PRODUCT" -> {
                        val pr = (intent.newName ?: intent.productItems.firstOrNull()?.productName)?.let { normalizeProductKey(it) }.orEmpty()
                        if (pr.isNotBlank()) deletedProducts.add(pr)
                    }
                    "DELETE_CASH_BOX" -> {
                        val b = (intent.cashBoxName ?: intent.newName)?.let { normalizeEntityToken(it) }.orEmpty()
                        if (b.isNotBlank()) deletedCashBoxes.add(b)
                    }
                    "ADD_PARTY" -> {
                        val pName = intent.partyName?.trim().orEmpty()
                        val pKey = normalizePartyKey(pName)
                        if (pKey.isNotBlank()) {
                            deletedParties.remove(pKey)
                            val prev = createdParties[pKey]
                            if (prev != null) {
                                val (prevOrd, prevType, prevBal) = prev
                                val conflict = prevType != intent.partyType || kotlin.math.abs(prevBal - intent.initialBalance) > 0.01
                                recordConflict(
                                    lineKey,
                                    BatchCommandWarning(
                                        if (conflict) {
                                            "تعارض إضافة الطرف '$pName' مرتين (الأمر #$prevOrd والأمر #$ordinal) برصيد أو نوع مختلف"
                                        } else {
                                            "تكرار أمر إضافة الطرف '$pName' (ورد سابقاً في #$prevOrd)"
                                        },
                                        if (conflict) ConflictSeverity.CRITICAL else ConflictSeverity.WARNING,
                                        "DUPLICATE_ENTITY_CREATE",
                                        suggestion = if (conflict) {
                                            "وحّد نوع ورصيد '$pName' واحذف أحد سطري الإنشاء (#$prevOrd أو #$ordinal)."
                                        } else {
                                            "ألغِ تحديد سطر الإضافة المكرر #$ordinal لتجنب التكرار."
                                        }
                                    )
                                )
                            } else {
                                createdParties[pKey] = Triple(ordinal, intent.partyType, intent.initialBalance)
                            }
                        }
                    }
                    "ADD_WAREHOUSE", "NEW_WAREHOUSE" -> {
                        val wName = (intent.warehouseName ?: intent.newName)?.trim().orEmpty()
                        val wKey = normalizeEntityToken(wName)
                        if (wKey.isNotBlank()) {
                            deletedWarehouses.remove(wKey)
                            val prevOrd = createdWarehouses[wKey]
                            if (prevOrd != null) {
                                recordConflict(
                                    lineKey,
                                    BatchCommandWarning(
                                        "تكرار إنشاء المخزن '$wName' (ورد في الأمر #$prevOrd والأمر #$ordinal)",
                                        ConflictSeverity.WARNING,
                                        "DUPLICATE_ENTITY_CREATE",
                                        suggestion = "ألغِ تحديد أمر إنشاء المخزن المكرر #$ordinal واكتفِ بالأمر #$prevOrd."
                                    )
                                )
                            } else {
                                createdWarehouses[wKey] = ordinal
                            }
                        }
                    }
                    "ADD_PRODUCT", "NEW_PRODUCT" -> {
                        val prName = (intent.newName ?: intent.productItems.firstOrNull()?.productName)?.trim().orEmpty()
                        val prKey = normalizeProductKey(prName)
                        if (prKey.isNotBlank()) {
                            deletedProducts.remove(prKey)
                            val prevOrd = createdProducts[prKey]
                            if (prevOrd != null) {
                                recordConflict(
                                    lineKey,
                                    BatchCommandWarning(
                                        "تعارض: إنشاء الصنف '$prName' مرتين في الحزمة (#$prevOrd و #$ordinal)",
                                        ConflictSeverity.CRITICAL,
                                        "DUPLICATE_ENTITY_CREATE",
                                        suggestion = "احذف أو استبعد أمر إنشاء الصنف المكرر #$ordinal وراجع السعر/الكمية في #$prevOrd."
                                    )
                                )
                            } else {
                                createdProducts[prKey] = ordinal
                            }
                        }
                    }
                    "ADD_CASH_BOX", "ADD_BANK" -> {
                        val bName = intent.cashBoxName?.trim().orEmpty()
                        val bKey = normalizeEntityToken(bName)
                        if (bKey.isNotBlank()) {
                            deletedCashBoxes.remove(bKey)
                            val prev = createdCashBoxes[bKey]
                            if (prev != null) {
                                val (prevOrd, prevBal) = prev
                                val diffBal = kotlin.math.abs(prevBal - intent.amount) > 0.01
                                recordConflict(
                                    lineKey,
                                    BatchCommandWarning(
                                        "تعارض: إنشاء الصندوق '$bName' مرتين في الحزمة (#$prevOrd و #$ordinal)",
                                        if (diffBal) ConflictSeverity.CRITICAL else ConflictSeverity.WARNING,
                                        "DUPLICATE_ENTITY_CREATE",
                                        suggestion = "أبقِ على سطر إنشاء واحد للصندوق '$bName' برصيد افتتاحي موحد."
                                    )
                                )
                            } else {
                                createdCashBoxes[bKey] = ordinal to intent.amount
                            }
                        }
                    }
                }
            }

            // C. Check references to DELETED entities
            val refParty = intent.partyName?.trim().orEmpty()
            val refPartyKey = normalizePartyKey(refParty)
            if (refPartyKey.isNotBlank() && refPartyKey in deletedParties && op != "DELETE_PARTY") {
                recordConflict(
                    lineKey,
                    BatchCommandWarning(
                        "تعارض منطقي: استخدام الطرف '$refParty' في الأمر #$ordinal بعد أمر حذفه في نفس الحزمة",
                        ConflictSeverity.CRITICAL,
                        "ENTITY_DELETED_BEFORE_USE",
                        suggestion = "انقل أمر حذف الطرف '$refParty' إلى نهاية الحزمة بعد العملية #$ordinal، أو ألغِ تحديد أمر الحذف."
                    )
                )
            }
            listOfNotNull(intent.warehouseName, intent.targetWarehouseName).forEach { w ->
                val clean = w.trim()
                val wKey = normalizeEntityToken(clean)
                if (wKey.isNotBlank() && wKey in deletedWarehouses && op != "DELETE_WAREHOUSE") {
                    recordConflict(
                        lineKey,
                        BatchCommandWarning(
                            "تعارض منطقي: استخدام المخزن '$clean' في الأمر #$ordinal بعد أمر حذفه في نفس الحزمة",
                            ConflictSeverity.CRITICAL,
                            "ENTITY_DELETED_BEFORE_USE",
                            suggestion = "أخّر أمر حذف المخزن '$clean' لما بعد الأمر #$ordinal أو استبعد الحذف."
                        )
                    )
                }
            }
            listOfNotNull(intent.cashBoxName, intent.targetCashBoxName).forEach { b ->
                val clean = b.trim()
                val bKey = normalizeEntityToken(clean)
                if (bKey.isNotBlank() && bKey in deletedCashBoxes && op != "DELETE_CASH_BOX") {
                    recordConflict(
                        lineKey,
                        BatchCommandWarning(
                            "تعارض منطقي: استخدام الصندوق '$clean' في الأمر #$ordinal بعد أمر حذفه في نفس الحزمة",
                            ConflictSeverity.CRITICAL,
                            "ENTITY_DELETED_BEFORE_USE",
                            suggestion = "انقل أمر حذف الصندوق '$clean' إلى آخر الحزمة أو استبعده."
                        )
                    )
                }
            }
            intent.productItems.forEach { item ->
                val prKey = normalizeProductKey(item.productName)
                if (prKey.isNotBlank() && prKey in deletedProducts && op != "DELETE_PRODUCT") {
                    recordConflict(
                        lineKey,
                        BatchCommandWarning(
                            "تعارض منطقي: استخدام الصنف '${item.productName}' في الأمر #$ordinal بعد حذفه في نفس الحزمة",
                            ConflictSeverity.CRITICAL,
                            "ENTITY_DELETED_BEFORE_USE",
                            suggestion = "أخّر حذف الصنف '${item.productName}' لما بعد العملية #$ordinal أو استبعد أمر الحذف."
                        )
                    )
                }
            }

            // D. Logical Order Conflict: Using an unexisting Warehouse / Product / CashBox BEFORE a later ADD_* command in the SAME batch!
            val isAddWarehouseOp = intent.action == "MANAGE_ENTITY" && (op == "ADD_WAREHOUSE" || op == "NEW_WAREHOUSE")
            if (!isAddWarehouseOp) {
                listOfNotNull(intent.warehouseName, intent.targetWarehouseName).forEach { w ->
                    val wKey = normalizeEntityToken(w)
                    val createOrd = creationPositionWh[wKey]
                    if (wKey.isNotBlank() && createOrd != null && ordinal < createOrd && !warehouseMatchesKnown(wKey, knownWhLower)) {
                        recordConflict(
                            lineKey,
                            BatchCommandWarning(
                                "تعارض ترتيب منطقي: المخزن '$w' مستخدم في الأمر #$ordinal قبل أمر إنشائه في #$createOrd — قدم أمر الإنشاء أولاً",
                                ConflictSeverity.CRITICAL,
                                "LOGICAL_ORDER_CONFLICT",
                                suggestion = "انقل سطر إنشاء المخزن '$w' (#$createOrd) ليسبق الأمر #$ordinal (أو استخدم الإصلاح التلقائي لإعادة الترتيب)."
                            )
                        )
                    }
                }
            }

            val isAddProductOp = intent.action == "MANAGE_ENTITY" && (op == "ADD_PRODUCT" || op == "NEW_PRODUCT")
            if (!isAddProductOp) {
                intent.productItems.forEach { prodLine ->
                    val pKey = normalizeProductKey(prodLine.productName)
                    val createOrd = creationPositionProd[pKey]
                    if (pKey.isNotBlank() && createOrd != null && ordinal < createOrd && pKey !in knownProdLower) {
                        recordConflict(
                            lineKey,
                            BatchCommandWarning(
                                "تعارض ترتيب منطقي: الصنف '${prodLine.productName}' مستخدم في الأمر #$ordinal قبل أمر إضافته في #$createOrd",
                                ConflictSeverity.CRITICAL,
                                "LOGICAL_ORDER_CONFLICT",
                                suggestion = "قدّم سطر إضافة الصنف '${prodLine.productName}' (#$createOrd) قبل الأمر #$ordinal."
                            )
                        )
                    }
                }
            }

            val isAddBoxOp = intent.action == "MANAGE_ENTITY" && (op == "ADD_CASH_BOX" || op == "ADD_BANK")
            if (!isAddBoxOp) {
                listOfNotNull(intent.cashBoxName, intent.targetCashBoxName).forEach { b ->
                    val bKey = normalizeEntityToken(b)
                    val createOrd = creationPositionBox[bKey]
                    if (bKey.isNotBlank() && createOrd != null && ordinal < createOrd && !cashBoxMatchesKnown(bKey, knownBoxLower)) {
                        recordConflict(
                            lineKey,
                            BatchCommandWarning(
                                "تعارض ترتيب منطقي: الصندوق '$b' مستخدم في الأمر #$ordinal قبل أمر إنشائه في #$createOrd",
                                ConflictSeverity.CRITICAL,
                                "LOGICAL_ORDER_CONFLICT",
                                suggestion = "قدّم سطر إنشاء الصندوق '$b' (#$createOrd) قبل الأمر #$ordinal."
                            )
                        )
                    }
                }
            }

            // E. Party Role Conflict (same party used as both CUSTOMER and SUPPLIER in the same batch)
            if (refPartyKey.isNotBlank()) {
                val inferredRole: PartyType? = when {
                    intent.partyType != null -> intent.partyType
                    intent.action == "SALE_INVOICE" -> PartyType.CUSTOMER
                    intent.action == "PURCHASE_INVOICE" -> PartyType.SUPPLIER
                    intent.transactionType in listOf(TransactionType.CUSTOMER_RECEIPT, TransactionType.CUSTOMER_NEW_DEBIT) -> PartyType.CUSTOMER
                    intent.transactionType in listOf(TransactionType.SUPPLIER_PAYMENT, TransactionType.SUPPLIER_NEW_CREDIT) -> PartyType.SUPPLIER
                    else -> null
                }
                if (inferredRole != null) {
                    val prevRole = partyRoleSeen[refPartyKey]
                    if (prevRole != null && prevRole.first != inferredRole) {
                        val prevLabel = if (prevRole.first == PartyType.CUSTOMER) "عميل" else "مورد"
                        val currLabel = if (inferredRole == PartyType.CUSTOMER) "عميل" else "مورد"
                        recordConflict(
                            lineKey,
                            BatchCommandWarning(
                                "تعارض دور الطرف '$refParty': استُخدم كـ '$prevLabel' في #${prevRole.second} ثم كـ '$currLabel' في #$ordinal",
                                ConflictSeverity.CRITICAL,
                                "PARTY_ROLE_CONFLICT",
                                suggestion = "ميّز الاسمين بوضوح (مثلاً: 'العميل $refParty' و'المورد $refParty' أو اسم مختلف) لتفادي خلط حسابات العملاء والموردين."
                            )
                        )
                    } else if (prevRole == null) {
                        partyRoleSeen[refPartyKey] = inferredRole to ordinal
                    }
                }
            }

            // F. Date Chronology Conflict (dependent operation dated explicitly BEFORE creation/purchase date in same batch)
            val currentDate = intent.transactionDateMillis
            if (currentDate != null && !intent.transactionDateLabel.isNullOrBlank()) {
                if (refPartyKey.isNotBlank() && op != "ADD_PARTY") {
                    val cDate = creationDateByEntity["party:$refPartyKey"]
                    if (cDate != null && currentDate < cDate.first - 86_400_000L) {
                        recordConflict(
                            lineKey,
                            BatchCommandWarning(
                                "تعارض تاريخي: تاريخ العملية على '$refParty' في #$ordinal يسبق تاريخ تأسيسه في #${cDate.second}",
                                ConflictSeverity.WARNING,
                                "DATE_CHRONOLOGY_CONFLICT",
                                suggestion = "عدّل تاريخ الأمر #$ordinal ليكون بتاريخ أو بعد تاريخ التأسيس (#${cDate.second})، أو عدّل تاريخ التأسيس."
                            )
                        )
                    }
                }
                if (intent.action == "PURCHASE_INVOICE") {
                    intent.productItems.forEach { prodLine ->
                        val pKey = normalizeProductKey(prodLine.productName)
                        if (pKey.isNotBlank() && pKey !in prodPurchaseDate) {
                            prodPurchaseDate[pKey] = currentDate to ordinal
                        }
                    }
                } else if (intent.action == "SALE_INVOICE" || intent.action == "WAREHOUSE_TRANSFER") {
                    intent.productItems.forEach { prodLine ->
                        val pKey = normalizeProductKey(prodLine.productName)
                        val buyInfo = prodPurchaseDate[pKey] ?: creationDateByEntity["prod:$pKey"]
                        if (buyInfo != null && currentDate < buyInfo.first - 86_400_000L) {
                            recordConflict(
                                lineKey,
                                BatchCommandWarning(
                                    "تعارض تاريخي: تاريخ الصرف/البيع للصنف '${prodLine.productName}' في #$ordinal يسبق تاريخ شرائه/إضافته في #${buyInfo.second}",
                                    ConflictSeverity.WARNING,
                                    "DATE_CHRONOLOGY_CONFLICT",
                                    suggestion = "تأكد من ضبط تاريخ الشراء (#${buyInfo.second}) قبل تاريخ البيع/التحويل (#$ordinal)."
                                )
                            )
                        }
                    }
                }
            }

            // G. Circular Transfer Detection (A -> B and B -> A in the same batch for identical item/cash)
            if (intent.action == "WAREHOUSE_TRANSFER") {
                val src = intent.warehouseName?.let { normalizeEntityToken(it) }.orEmpty()
                val dst = intent.targetWarehouseName?.let { normalizeEntityToken(it) }.orEmpty()
                val prodKey = intent.productItems.firstOrNull()?.productName?.let { normalizeProductKey(it) }.orEmpty()
                if (src.isNotBlank() && dst.isNotBlank() && src != dst) {
                    val reverse = pendingTransfers.firstOrNull { (_, _, triple) ->
                        triple.first == dst && triple.second == src && triple.third == "wh:$prodKey"
                    }
                    if (reverse != null) {
                        recordConflict(
                            lineKey,
                            BatchCommandWarning(
                                "تحويل مخزني دائري متعاكس مع الأمر #${reverse.first} لنفس الصنف ('${intent.warehouseName}' ↔ '${intent.targetWarehouseName}')",
                                ConflictSeverity.WARNING,
                                "CIRCULAR_TRANSFER",
                                suggestion = "استبعد أحد التحويلين المتعاكسين (#${reverse.first} أو #$ordinal) أو احتفظ بصافي الكمية المنقولة فقط."
                            )
                        )
                    } else {
                        pendingTransfers.add(Triple(ordinal, lineKey, Triple(src, dst, "wh:$prodKey")))
                    }
                }
            } else if ((intent.action == "TRANSACTION" && intent.transactionType == TransactionType.TRANSFER) ||
                (intent.action == "MANAGE_ENTITY" && op == "TRANSFER_CASH")
            ) {
                val src = intent.cashBoxName?.let { normalizeEntityToken(it) }.orEmpty()
                val dst = intent.targetCashBoxName?.let { normalizeEntityToken(it) }.orEmpty()
                if (src.isNotBlank() && dst.isNotBlank() && src != dst) {
                    val reverse = pendingTransfers.firstOrNull { (_, _, triple) ->
                        triple.first == dst && triple.second == src && triple.third == "cash:${intent.amount}"
                    }
                    if (reverse != null) {
                        recordConflict(
                            lineKey,
                            BatchCommandWarning(
                                "تحويل نقدي دائري يلغي أثر الأمر #${reverse.first} بنفس المبلغ (${intent.amount})",
                                ConflictSeverity.WARNING,
                                "CIRCULAR_TRANSFER",
                                suggestion = "احذف أو استبعد التحويلين المتعاكسين (#${reverse.first} و #$ordinal) لعدم الحاجة لنقل المبلغ ذهاباً وإياباً."
                            )
                        )
                    } else {
                        pendingTransfers.add(Triple(ordinal, lineKey, Triple(src, dst, "cash:${intent.amount}")))
                    }
                }
            }
        }

        return interConflicts
    }

    private fun normalizeEntityToken(name: String): String {
        return AccountingTaxonomy.stripArabicAlPrefix(
            AccountingTaxonomy.normalizeEntityKey(name, stripContainerPrefix = true)
        )
    }

    private fun normalizePartyKey(name: String): String {
        return AccountingTaxonomy.stripArabicAlPrefix(
            AccountingTaxonomy.normalizeEntityKey(name)
        )
    }

    private fun normalizeProductKey(name: String): String {
        return AccountingTaxonomy.stripArabicAlPrefix(
            AccountingTaxonomy.normalizeEntityKey(name)
        )
    }

    private fun warehouseMatchesKnown(wKey: String, knownWhKeys: Set<String>): Boolean {
        val normTarget = normalizeEntityToken(wKey)
        return knownWhKeys.any { known ->
            val normKnown = normalizeEntityToken(known)
            normKnown == normTarget || known.contains(normTarget) || normTarget.contains(known)
        }
    }

    private fun cashBoxMatchesKnown(bKey: String, knownBoxKeys: Set<String>): Boolean {
        val normTarget = normalizeEntityToken(bKey)
        return knownBoxKeys.any { known ->
            val normKnown = normalizeEntityToken(known)
            normKnown == normTarget || known.contains(normTarget) || normTarget.contains(known)
        }
    }

    private fun hasNegativeNumericValue(raw: String): Boolean {
        val withoutDates = DATE_TOKEN_REGEX.replace(raw, " ")
        return NEGATIVE_NUMBER_REGEX.containsMatchIn(withoutDates)
    }

    private fun hasContradictoryPaymentModes(raw: String, intent: ParsedAccountingIntent? = null): Boolean {
        if (intent != null && intent.action == "TRANSACTION") return false
        val norm = AccountingTaxonomy.normalizeForMatching(raw)
        val isReceiptOrPayment = Regex("""(?:^|\s)(?:قبضت|قبض|استلمت|استلم|تحصيل|سددت|سداد|تسديد|دفعت\s+للمورد|\breceived\b|\bcollected\b|\bpaid\s+to\b)(?=\s|$)""")
            .containsMatchIn(norm)
        if (isReceiptOrPayment) return false
        val hasCash = Regex("""(?:^|\s)(?:نقدا|كاش|نقدي|\bin\s+cash\b|\bcash\b)(?=\s|$)""").containsMatchIn(norm)
        val hasCredit = Regex("""(?:^|\s)(?:بالاجل|اجل|علي الحساب|\bon\s+credit\b)(?=\s|$)""").containsMatchIn(norm)
        val hasPartial = Regex("""(?:دفع\s+(?:منها|منهم|\d)|دفعت\s+(?:منها|منهم|\d)|سدد\s+(?:منها|منهم|\d)|سددت\s+(?:منها|منهم|\d)|مدفوع|المدفوع|عربون|دفعه|والباقي|متبقي|\bpartial\b|\bdeposit\b|\bpaid\s+\d)""")
            .containsMatchIn(norm)
        return hasCash && hasCredit && !hasPartial
    }

    private fun findInvalidDateWarning(raw: String): String? {
        for (match in DATE_TOKEN_REGEX.findAll(raw)) {
            val day: Int
            val month: Int
            val year: Int
            if (match.groupValues[1].isNotBlank()) {
                day = match.groupValues[1].toIntOrNull() ?: continue
                month = match.groupValues[2].toIntOrNull() ?: continue
                year = match.groupValues[3].toIntOrNull() ?: continue
            } else {
                year = match.groupValues[4].toIntOrNull() ?: continue
                month = match.groupValues[5].toIntOrNull() ?: continue
                day = match.groupValues[6].toIntOrNull() ?: continue
            }
            if (month !in 1..12 || day !in 1..31 || year < 1990 || year > 2100) {
                return "تاريخ غير صالح (${match.value}) — يرجى تصحيح اليوم أو الشهر"
            }
            val maxDays = when (month) {
                4, 6, 9, 11 -> 30
                2 -> if ((year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)) 29 else 28
                else -> 31
            }
            if (day > maxDays) {
                return "تاريخ غير موجود تقويمياً (${match.value})"
            }
        }
        return null
    }

    private fun buildCommandSignature(intent: ParsedAccountingIntent, rawText: String): String? {
        if (intent.action in listOf("CHAT", "QUESTION")) {
            return "RAW:${AccountingTaxonomy.normalizeEntityKey(rawText)}"
        }
        val itemsSig = intent.productItems.joinToString(",") {
            "${normalizeProductKey(it.productName)}:${it.quantity}:${it.unitPrice ?: 0.0}"
        }
        val descSig = if (intent.productItems.isEmpty()) {
            AccountingTaxonomy.normalizeEntityKey(intent.description)
        } else ""
        return listOf(
            intent.action,
            intent.entityOperation.orEmpty(),
            intent.transactionType?.name.orEmpty(),
            AccountingTaxonomy.normalizeEntityKey(intent.category),
            intent.amount.toString(),
            intent.partyName?.let { normalizePartyKey(it) }.orEmpty(),
            intent.warehouseName?.let { normalizeEntityToken(it) }.orEmpty(),
            intent.targetWarehouseName?.let { normalizeEntityToken(it) }.orEmpty(),
            intent.cashBoxName?.let { normalizeEntityToken(it) }.orEmpty(),
            intent.targetCashBoxName?.let { normalizeEntityToken(it) }.orEmpty(),
            intent.newName?.let { normalizeProductKey(it) }.orEmpty(),
            itemsSig,
            descSig,
            intent.transactionDateLabel.orEmpty()
        ).joinToString("|")
    }

    /**
     * Generates a deterministic, safe 1-click auto-fix proposal for resolvable logical conflicts
     * across batch items (e.g., moving entity creations before usages, deferring deletions to end,
     * and deselecting redundant duplicate commands).
     */
    fun suggestAutoFixForBatch(items: List<BatchCommandItem>): BatchAutoFixProposal? {
        if (items.isEmpty()) return null
        val selectedWithWarnings = items.filter { it.isSelected }
        val warningCodes = selectedWithWarnings.flatMap { it.warnings }.map { it.code }.toSet()

        val hasLogicalOrder = "LOGICAL_ORDER_CONFLICT" in warningCodes
        val hasDeleteBeforeUse = "ENTITY_DELETED_BEFORE_USE" in warningCodes
        val hasDuplicateCmd = "DUPLICATE_COMMAND" in warningCodes
        val hasDuplicateCreate = "DUPLICATE_ENTITY_CREATE" in warningCodes
        val hasStockShortfall = "STOCK_SHORTFALL" in warningCodes

        // Detect if a purchase comes AFTER a sale/transfer of the same product causing STOCK_SHORTFALL
        val shortfallProducts = if (hasStockShortfall) {
            selectedWithWarnings
                .filter { it.warnings.any { w -> w.code == "STOCK_SHORTFALL" } }
                .flatMap { it.parsedIntent?.productItems.orEmpty() }
                .map { normalizeProductKey(it.productName) }
                .toSet()
        } else emptySet()

        val canFixStockOrder = hasStockShortfall && shortfallProducts.isNotEmpty() && run {
            var seenShortfallItem = false
            var purchaseAfter = false
            for (item in selectedWithWarnings) {
                if (item.warnings.any { it.code == "STOCK_SHORTFALL" }) seenShortfallItem = true
                if (seenShortfallItem && item.parsedIntent?.action == "PURCHASE_INVOICE" &&
                    item.parsedIntent.productItems.any { normalizeProductKey(it.productName) in shortfallProducts }
                ) {
                    purchaseAfter = true
                    break
                }
            }
            purchaseAfter
        }

        if (!hasLogicalOrder && !hasDeleteBeforeUse && !hasDuplicateCmd && !hasDuplicateCreate && !canFixStockOrder) {
            return null
        }

        val fixesApplied = mutableListOf<String>()
        val clearedCodes = setOf("LOGICAL_ORDER_CONFLICT", "ENTITY_DELETED_BEFORE_USE", "DUPLICATE_COMMAND", "DUPLICATE_ENTITY_CREATE")
        var working = items.map { item ->
            val hadClearedWarning = item.warnings.any { it.code in clearedCodes }
            item.copy(
                warnings = item.warnings.filterNot { it.code in clearedCodes },
                status = if (item.status == BatchCommandStatus.FAILED && hadClearedWarning) BatchCommandStatus.PENDING else item.status,
                executionMessage = if (item.status == BatchCommandStatus.FAILED && hadClearedWarning) null else item.executionMessage
            )
        }

        // 1. Move ADD_* operations before usages when LOGICAL_ORDER_CONFLICT is present
        if (hasLogicalOrder) {
            val createOps = setOf("ADD_WAREHOUSE", "NEW_WAREHOUSE", "ADD_PRODUCT", "NEW_PRODUCT", "ADD_CASH_BOX", "ADD_BANK", "ADD_PARTY")
            val creations = working.filter {
                it.isSelected && it.parsedIntent?.action == "MANAGE_ENTITY" && it.parsedIntent.entityOperation?.uppercase() in createOps
            }
            val others = working.filterNot { it in creations }
            if (creations.isNotEmpty() && working != creations + others) {
                working = creations + others
                fixesApplied.add("تقديم أوامر إنشاء الكيانات (${creations.size}) لبداية الحزمة قبل استخدامها")
            }
        }

        // 1b. Move SUPPLY / PURCHASE_INVOICE commands before SALE / WAREHOUSE_TRANSFER when buying happens after selling
        if (canFixStockOrder) {
            val createOps = setOf("ADD_WAREHOUSE", "NEW_WAREHOUSE", "ADD_PRODUCT", "NEW_PRODUCT", "ADD_CASH_BOX", "ADD_BANK", "ADD_PARTY")
            val creations = working.filter {
                it.isSelected && it.parsedIntent?.action == "MANAGE_ENTITY" && it.parsedIntent.entityOperation?.uppercase() in createOps
            }
            val stockPurchases = working.filter {
                it.isSelected && it !in creations &&
                    it.parsedIntent?.action == "PURCHASE_INVOICE" &&
                    it.parsedIntent.productItems.any { p -> normalizeProductKey(p.productName) in shortfallProducts }
            }
            val rest = working.filter { it !in creations && it !in stockPurchases }
            val reordered = creations + stockPurchases + rest
            if (stockPurchases.isNotEmpty() && reordered != working) {
                working = reordered.map { item ->
                    if (item.warnings.any { it.code == "STOCK_SHORTFALL" }) {
                        item.copy(warnings = item.warnings.filterNot { it.code == "STOCK_SHORTFALL" })
                    } else item
                }
                fixesApplied.add("تقديم فواتير الشراء (${stockPurchases.size}) لتسبق فواتير البيع والتحويل المخزني")
            }
        }

        // 2. Move DELETE_* operations to the end when ENTITY_DELETED_BEFORE_USE is present
        if (hasDeleteBeforeUse) {
            val deleteOps = setOf("DELETE_PARTY", "DELETE_WAREHOUSE", "DELETE_PRODUCT", "DELETE_CASH_BOX")
            val deletions = working.filter {
                it.isSelected && it.parsedIntent?.action == "MANAGE_ENTITY" && it.parsedIntent.entityOperation?.uppercase() in deleteOps
            }
            val nonDeletions = working.filterNot { it in deletions }
            if (deletions.isNotEmpty() && working != nonDeletions + deletions) {
                val confirmedDeletions = deletions.map { it.copy(isBypassed = true) }
                working = nonDeletions + confirmedDeletions
                fixesApplied.add("تأخير أوامر الحذف (${deletions.size}) إلى نهاية الحزمة بعد إتمام العمليات")
            }
        }

        // 3. Deselect duplicate commands or identical duplicate entity creations
        if (hasDuplicateCmd || hasDuplicateCreate) {
            val seenSigs = mutableSetOf<String>()
            var deselectedDupCount = 0
            working = working.map { item ->
                if (!item.isSelected) return@map item
                val intent = item.parsedIntent ?: return@map item
                val sig = buildCommandSignature(intent, item.rawText)
                val isDuplicateItem = (sig != null && !seenSigs.add(sig)) ||
                    item.warnings.any { it.code == "DUPLICATE_COMMAND" } ||
                    (item.warnings.any { it.code == "DUPLICATE_ENTITY_CREATE" && it.severity != ConflictSeverity.CRITICAL })
                if (isDuplicateItem) {
                    deselectedDupCount++
                    item.copy(isSelected = false, status = BatchCommandStatus.SKIPPED, executionMessage = null)
                } else item
            }
            if (deselectedDupCount > 0) {
                fixesApplied.add("استبعاد $deselectedDupCount أمر مكرر تلقائياً")
            }
        }

        if (fixesApplied.isEmpty()) return null

        val updatedText = working.filter { it.isSelected }.joinToString("\n") { it.rawText }
        return BatchAutoFixProposal(
            fixedItems = working,
            appliedFixesSummary = fixesApplied,
            updatedInputText = updatedText
        )
    }

    private fun buildSummaryMessage(
        stage: VerificationStage,
        total: Int,
        passed: Int,
        warnings: Int,
        blocked: Int,
        interConflictsCount: Int
    ): String {
        val stagePrefix = if (stage == VerificationStage.PRE_AI_DISPATCH) "فحص ما قبل المحرك الذكي" else "التحقق الداخلي قبل الاعتماد"
        return buildString {
            append("🛡️ $stagePrefix ($total أمر): ")
            when {
                blocked > 0 -> append("⛔ محجوب لتعارض/نقص حرج: $blocked • سليم: $passed")
                warnings > 0 || interConflictsCount > 0 -> append("⚠️ تنبيهات منطقية: ${maxOf(warnings, interConflictsCount)} • جاهز: $passed")
                else -> append("✅ اجتازت كافة الأوامر الفحص المنطقي والفردي ($passed/$total)")
            }
        }
    }
}

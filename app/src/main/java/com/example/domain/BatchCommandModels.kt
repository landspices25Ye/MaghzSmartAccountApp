package com.example.domain

import com.example.ai.ParsedAccountingIntent
import java.util.UUID

enum class BatchCommandStatus {
    PENDING,       // قيد الانتظار والمعاينة
    PROCESSING,    // جاري التنفيذ الآن
    SUCCESS,       // تم بنجاح
    FAILED,        // فشل التنفيذ أو حُجب
    SKIPPED        // تم استبعاده من قبل المستخدم
}

enum class ConflictSeverity {
    INFO,          // معلومة مفيدة (مثل إنشاء صنف أو طرف جديد تلقائياً)
    WARNING,       // تحذير (نقص مخزون، سعر 0، سحب على المكشوف)
    CRITICAL       // خطأ مانع أو تعارض يستدعي المراجعة أو التجاوز
}

object BatchSafetyPolicy {
    val HARD_INTEGRITY_CODES: Set<String> = setOf(
        "EMPTY_COMMAND",
        "UNPARSED",
        "MISSING_ITEMS",
        "INVALID_AMOUNT",
        "INVALID_QTY",
        "NEGATIVE_VALUE",
        "INVALID_DATE",
        "MISSING_ENTITY_NAME",
        "MISSING_REQUIRED_FIELD",
        "CREDIT_MISSING_PARTY",
        "MISSING_PRODUCT",
        "CONTRADICTORY_PAYMENT_MODE",
        "AMOUNT_OVERFLOW",
        "DISCOUNT_EXCEEDS_TOTAL"
    )

    fun isHardIntegrityCode(code: String): Boolean = code in HARD_INTEGRITY_CODES
}

data class BatchCommandWarning(
    val message: String,
    val severity: ConflictSeverity = ConflictSeverity.WARNING,
    val code: String = "GENERAL",
    val suggestion: String? = null,
    val isBypassable: Boolean = !BatchSafetyPolicy.isHardIntegrityCode(code)
) {
    val effectivelyBypassable: Boolean
        get() = isBypassable && !BatchSafetyPolicy.isHardIntegrityCode(code)
}

data class BatchCommandItem(
    val id: String = UUID.randomUUID().toString(),
    val rawText: String,
    val parsedIntent: ParsedAccountingIntent? = null,
    val sourceLineIndices: List<Int> = emptyList(),
    val warnings: List<BatchCommandWarning> = emptyList(),
    val wasCompiledByAi: Boolean = false,
    val isEdited: Boolean = false,
    val isSelected: Boolean = true,
    val isBypassed: Boolean = false,
    val isLeftUnexecutedForReview: Boolean = false,
    val status: BatchCommandStatus = BatchCommandStatus.PENDING,
    val executionMessage: String? = null,
    val createdTransactionId: Long? = null
) {
    val hasCriticalWarning: Boolean
        get() = warnings.any { it.severity == ConflictSeverity.CRITICAL }

    val hasNonBypassableCriticalWarning: Boolean
        get() = warnings.any { it.severity == ConflictSeverity.CRITICAL && !it.effectivelyBypassable }

    val hasBypassableCriticalWarning: Boolean
        get() = warnings.any { it.severity == ConflictSeverity.CRITICAL && it.effectivelyBypassable }

    val canBypass: Boolean
        get() = hasAnyWarning && !hasNonBypassableCriticalWarning

    val hasBlockingWarning: Boolean
        get() = hasNonBypassableCriticalWarning || (!isBypassed && hasCriticalWarning)

    val hasAnyWarning: Boolean
        get() = warnings.any { it.severity == ConflictSeverity.WARNING || it.severity == ConflictSeverity.CRITICAL }

    val needsPostExecutionReview: Boolean
        get() = isLeftUnexecutedForReview || status == BatchCommandStatus.FAILED
}

data class BatchPresetTemplate(
    val id: String,
    val title: String,
    val description: String,
    val commands: List<String>
)

data class BatchExecutionSummary(
    val totalCommands: Int,
    val successfulCount: Int,
    val failedCount: Int,
    val totalInflow: Double,
    val totalOutflow: Double,
    val executionReport: String,
    val executedItemResults: List<BatchCommandItem> = emptyList(),
    val skippedCount: Int = 0,
    val unexecutedForReviewCount: Int = 0,
    val salesTotal: Double = 0.0,
    val purchasesTotal: Double = 0.0,
    val warehouseTransfersCount: Int = 0,
    val rolledBackOnFailure: Boolean = false,
    val wasCancelled: Boolean = false,
    val durationMs: Long = 0L,
    val atomicModeUsed: Boolean = false
) {
    val returnedForReviewItems: List<BatchCommandItem>
        get() = executedItemResults.filter { it.needsPostExecutionReview }
}

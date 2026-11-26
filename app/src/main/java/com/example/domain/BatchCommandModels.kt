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

data class BatchCommandWarning(
    val message: String,
    val severity: ConflictSeverity = ConflictSeverity.WARNING,
    val code: String = "GENERAL",
    val suggestion: String? = null
)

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

    val hasBlockingWarning: Boolean
        get() = !isBypassed && hasCriticalWarning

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
    val warehouseTransfersCount: Int = 0
) {
    val returnedForReviewItems: List<BatchCommandItem>
        get() = executedItemResults.filter { it.needsPostExecutionReview }
}

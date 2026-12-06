package com.example.ui.components.batch

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.domain.BatchCommandWarning
import com.example.domain.ConflictSeverity
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.theme.PrimaryGreen
import com.example.ui.viewmodel.BatchConflictAlertEvent

private data class ConflictDisplayEntry(
    val warning: BatchCommandWarning,
    val contextLabel: String? = null
)

@Composable
fun InternalVerificationConflictDialog(
    event: BatchConflictAlertEvent,
    onApplyAutoFix: () -> Unit,
    onInspectAndEdit: () -> Unit,
    onExecuteValidOnly: (() -> Unit)? = null,
    onBypassAndExecuteAll: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val report = event.report
    val hasBlocking = report.hasBlockingConflicts

    val conflictEntries = remember(event, isEnglish) {
        val entries = mutableListOf<ConflictDisplayEntry>()
        val seenKeys = mutableSetOf<String>()

        report.interCommandConflicts.forEach { conflict ->
            val key = "${conflict.code}:${conflict.message}"
            if (seenKeys.add(key)) {
                entries.add(
                    ConflictDisplayEntry(
                        warning = conflict,
                        contextLabel = AppStrings.tr(isEnglish, "تعارض منطقي بين العمليات", "Cross-command logical conflict")
                    )
                )
            }
        }

        event.items.forEachIndexed { idx, item ->
            item.warnings
                .filter { it.severity == ConflictSeverity.CRITICAL || it.severity == ConflictSeverity.WARNING }
                .filter { it.code !in setOf("AUTO_WAREHOUSE", "AUTO_CASHBOX", "AUTO_PARTY", "AUTO_PRODUCT") }
                .forEach { warn ->
                    val key = "${warn.code}:${warn.message}"
                    if (seenKeys.add(key)) {
                        entries.add(
                            ConflictDisplayEntry(
                                warning = warn,
                                contextLabel = AppStrings.tr(
                                    isEnglish,
                                    "الأمر #${idx + 1}: ${item.rawText}",
                                    "Command #${idx + 1}: ${item.rawText}"
                                )
                            )
                        )
                    }
                }
        }
        entries.toList()
    }

    val headerAccent = if (hasBlocking) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary
    val headerContainer = if (hasBlocking) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
    } else {
        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
    }

    CompositionLocalProvider(LocalLayoutDirection provides if (isEnglish) LayoutDirection.Ltr else LayoutDirection.Rtl) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .heightIn(max = 640.dp)
                    .testTag("internal_verification_conflict_dialog"),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Header Banner
                    Surface(
                        color = headerContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = headerAccent.copy(alpha = 0.16f),
                                shape = CircleShape,
                                modifier = Modifier.size(42.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (hasBlocking) Icons.Default.Error else Icons.Default.Shield,
                                        contentDescription = AppStrings.tr(isEnglish, "تنبيه التحقق الداخلي", "Internal Verification Alert"),
                                        tint = headerAccent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (hasBlocking) {
                                        AppStrings.tr(isEnglish, "تعارض منطقي مانع في الأوامر المجمعة", "Blocking Batch Logic Conflict")
                                    } else {
                                        AppStrings.tr(isEnglish, "تنبيه منطقي من نظام التحقق الداخلي", "Internal Verification Warning")
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = report.summaryMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Conflict Cards with Correction Suggestions
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(max = 310.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        items(conflictEntries) { entry ->
                            val warn = entry.warning
                            val isCritical = warn.severity == ConflictSeverity.CRITICAL
                            val tint = if (isCritical) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary
                            val cardBg = if (isCritical) {
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                            } else {
                                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f)
                            }
                            val resolvedSuggestion = warn.suggestion ?: fallbackSuggestionForCode(warn.code, isEnglish)

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = cardBg),
                                border = BorderStroke(1.dp, tint.copy(alpha = 0.35f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isCritical) Icons.Default.Error else Icons.Default.Warning,
                                            contentDescription = null,
                                            tint = tint,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Surface(
                                            color = tint.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = if (isCritical) {
                                                    AppStrings.tr(isEnglish, "تعارض حرج", "Critical Conflict")
                                                } else {
                                                    AppStrings.tr(isEnglish, "تحذير منطقي", "Logic Warning")
                                                },
                                                color = tint,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        if (!entry.contextLabel.isNullOrBlank()) {
                                            Text(
                                                text = entry.contextLabel,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                    }

                                    Text(
                                        text = warn.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )

                                    Surface(
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Lightbulb,
                                                contentDescription = AppStrings.tr(isEnglish, "اقتراح التصحيح", "Suggested Fix"),
                                                tint = PrimaryGreen,
                                                modifier = Modifier
                                                    .size(15.dp)
                                                    .padding(top = 1.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "${AppStrings.tr(isEnglish, "اقتراح التصحيح", "Suggested Fix")}: $resolvedSuggestion",
                                                fontSize = 11.sp,
                                                lineHeight = 16.sp,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Auto-Fix Proposal Banner (when safe deterministic fix is available)
                    event.autoFixProposal?.let { proposal ->
                        Surface(
                            color = PrimaryGreen.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, PrimaryGreen.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("conflict_autofix_proposal_box")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.AutoFixHigh,
                                        contentDescription = null,
                                        tint = PrimaryGreen,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = AppStrings.tr(isEnglish, "إصلاح تلقائي مقترح جاهز للتطبيق:", "Suggested Auto-Fix Ready:"),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PrimaryGreen
                                    )
                                }
                                proposal.appliedFixesSummary.forEach { step ->
                                    Text(
                                        text = "• $step",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    // Action Buttons
                    val validExecutableCount = remember(event.items) {
                        event.items.count {
                            it.isSelected && !it.hasBlockingWarning &&
                                it.status != com.example.domain.BatchCommandStatus.SUCCESS
                        }
                    }
                    val bypassableCriticalCount = remember(event.items) {
                        event.items.count { it.isSelected && it.hasBypassableCriticalWarning }
                    }
                    val nonBypassableCriticalCount = remember(event.items) {
                        event.items.count { it.isSelected && it.hasNonBypassableCriticalWarning }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (nonBypassableCriticalCount > 0) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = AppStrings.tr(
                                        isEnglish,
                                        "🔒 يوجد $nonBypassableCriticalCount أمر بأخطاء إلزامية (حقل مطلوب/تاريخ/مبلغ) لا يمكن تجاوزها ويجب تعديلها.",
                                        "🔒 $nonBypassableCriticalCount command(s) have mandatory data errors that cannot be bypassed and must be edited."
                                    ),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }

                        if (event.autoFixProposal != null) {
                            Button(
                                onClick = onApplyAutoFix,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("apply_conflict_autofix_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen)
                            ) {
                                Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = AppStrings.tr(isEnglish, "تطبيق الإصلاح المقترح تلقائياً", "Apply Suggested Auto-Fix"),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if ((onExecuteValidOnly != null && validExecutableCount > 0) ||
                            (onBypassAndExecuteAll != null && bypassableCriticalCount > 0)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (onExecuteValidOnly != null && validExecutableCount > 0) {
                                    OutlinedButton(
                                        onClick = onExecuteValidOnly,
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .testTag("execute_valid_only_dialog_button"),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp)
                                    ) {
                                        Text(
                                            text = AppStrings.tr(
                                                isEnglish,
                                                "تنفيذ السليمة ($validExecutableCount) وإرجاع الباقي",
                                                "Run Valid ($validExecutableCount) & Hold Rest"
                                            ),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                                if (onBypassAndExecuteAll != null && bypassableCriticalCount > 0) {
                                    OutlinedButton(
                                        onClick = onBypassAndExecuteAll,
                                        modifier = Modifier
                                            .weight(if (onExecuteValidOnly != null && validExecutableCount > 0) 0.72f else 1f)
                                            .minimumInteractiveComponentSize()
                                            .testTag("bypass_all_conflicts_dialog_button"),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp)
                                    ) {
                                        Text(
                                            text = AppStrings.tr(isEnglish, "تجاوز وتنفيذ الكل", "Bypass & Run All"),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.tertiary
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .weight(0.38f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("dismiss_conflict_alert_button")
                            ) {
                                Text(AppStrings.tr(isEnglish, "إغلاق", "Close"), fontWeight = FontWeight.Medium)
                            }

                            OutlinedButton(
                                onClick = onInspectAndEdit,
                                modifier = Modifier
                                    .weight(0.62f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("inspect_conflict_batch_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(AppStrings.tr(isEnglish, "مراجعة وتعديل الأوامر", "Inspect & Edit Commands"), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun fallbackSuggestionForCode(code: String, isEnglish: Boolean): String = if (isEnglish) {
    when (code) {
        "PARTY_ROLE_CONFLICT" -> "Differentiate customer and supplier names or fix the operation type on the conflicting line."
        "LOGICAL_ORDER_CONFLICT" -> "Move the entity creation command before commands that reference it."
        "ENTITY_DELETED_BEFORE_USE" -> "Move the delete command to the end of the batch or exclude it."
        "DUPLICATE_ENTITY_CREATE" -> "Keep a single creation command with unified details and remove duplicates."
        "DUPLICATE_COMMAND" -> "Exclude the duplicate command or clarify if repetition is intentional."
        "CIRCULAR_TRANSFER" -> "Remove one of the opposing transfers or combine them into a net transfer."
        "DATE_CHRONOLOGY_CONFLICT" -> "Adjust dates so sales/transfers do not precede purchases or setup dates."
        "CONTRADICTORY_PAYMENT_MODE" -> "Specify one payment mode (cash or credit) or enter a partial payment amount."
        "INVALID_DATE" -> "Enter a valid calendar date (DD-MM-YYYY) or leave blank to use today's date."
        "SELF_TRANSFER", "SAME_WAREHOUSE" -> "Select a destination different from the source before executing."
        "STOCK_SHORTFALL" -> "Add a purchase invoice or adjust the requested quantity to match available stock."
        "CASH_OVERDRAFT" -> "Fund the cash box via a cash transfer or use another cash box with sufficient balance."
        else -> "Edit the conflicting line in the preview inspector or exclude it before proceeding."
    }
} else {
    when (code) {
        "PARTY_ROLE_CONFLICT" -> "ميّز بين العميل والمورد بأسماء مختلفة أو صحّح نوع العملية في السطر المتعارض."
        "LOGICAL_ORDER_CONFLICT" -> "قدّم أمر إنشاء الكيان ليسبق أوامر استخدامه في الترتيب."
        "ENTITY_DELETED_BEFORE_USE" -> "أخّر أمر الحذف إلى نهاية الحزمة أو استبعد أمر الحذف."
        "DUPLICATE_ENTITY_CREATE" -> "أبقِ على أمر إنشاء واحد ببيانات موحدة واستبعد التكرار."
        "DUPLICATE_COMMAND" -> "استبعد الأمر المكرر أو أضف تمييزاً واضحاً إذا كان التكرار مقصوداً."
        "CIRCULAR_TRANSFER" -> "احذف أحد التحويلين المتعاكسين أو استبدلهما بصافي الفرق."
        "DATE_CHRONOLOGY_CONFLICT" -> "اضبط التواريخ بحيث لا يسبق البيع أو التحويل تاريخ الشراء أو التأسيس."
        "CONTRADICTORY_PAYMENT_MODE" -> "حدّد طريقة دفع واحدة (نقداً أو بالآجل) أو اكتب قيمة الدفعة الجزئية."
        "INVALID_DATE" -> "أدخل تاريخاً صحيحاً تقويمياً بصيغة يوم-شهر-سنة أو اتركه فارغاً لاعتماد تاريخ اليوم."
        "SELF_TRANSFER", "SAME_WAREHOUSE" -> "حدّد وجهة تختلف عن المصدر قبل التنفيذ."
        "STOCK_SHORTFALL" -> "أضف فاتورة شراء أو عدّل الكمية المطلوبة لتتوافق مع الرصيد المتوفر."
        "CASH_OVERDRAFT" -> "موّل الصندوق بتحويل نقدي أو استخدم صندوقاً برصيد كافٍ."
        else -> "عدّل السطر المتعارض في شاشة المعاينة أو استبعده قبل المتابعة."
    }
}

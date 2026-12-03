package com.example.ui.components.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.localization.LocalIsEnglish
import com.example.ui.theme.PrimaryGreen

@Composable
fun AiQuickPromptsRow(
    onPromptSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isEnglish = LocalIsEnglish.current
    val prompts = if (isEnglish) {
        listOf(
            "🧾 Vouchers Report (Receipts & Payments)",
            "🧠 Smart Executive Analytics",
            "📦 Stock & Item Movements",
            "🔄 Product Trade by Party",
            "🛍️ Sales & Purchases Report",
            "⚡ Batch Commands",
            "📊 Daily Executive Summary",
            "💸 Monthly Expense Analysis",
            "📈 Profit & Loss Statement",
            "📒 Receivables & Payables",
            "🏪 Low Stock & Inventory Count",
            "⚖️ Trial Balance & Audit",
            "💵 Cash Boxes & Liquidity",
            "🛒 Sold 3 Arabic coffee to Khaled cash",
            "Received 500 from Mohammed"
        )
    } else {
        listOf(
            "🧾 تقرير السندات (قبض وصرف)",
            "🧠 التحليل المالي والتجاري الذكي",
            "📦 حركة صنف والمخزون والمستودعات",
            "🔄 حركة الأصناف مع الموردين والعملاء",
            "🛍️ تقرير المبيعات والمشتريات",
            "⚡ تنفيذ حزمة أوامر",
            "📊 تقرير اليوم الشامل",
            "💸 تحليل المصروفات هذا الشهر",
            "📈 تقرير الأرباح والخسائر",
            "📒 تقرير الديون والأرصدة",
            "🏪 تقرير جرد المخزون والنواقص",
            "⚖️ ميزان المراجعة والتدقيق",
            "💵 تقرير الصناديق والسيولة",
            "🛒 بعت 3 قهوة عربية للعميل خالد نقداً",
            "استلمت 500 من العميل محمد"
        )
    }

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(prompts) { prompt ->
            AssistChip(
                onClick = { onPromptSelected(prompt) },
                label = { Text(prompt, fontSize = 11.sp) },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    labelColor = MaterialTheme.colorScheme.onSurface
                ),
                border = AssistChipDefaults.assistChipBorder(
                    borderColor = PrimaryGreen.copy(alpha = 0.3f),
                    enabled = true
                )
            )
        }
    }
}

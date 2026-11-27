package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish

@Composable
fun SaveTemplateDialog(
    currentFilterSummary: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String) -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    var templateName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = AppStrings.tr(isEnglish, "حفظ كقالب تقرير مخصص", "Save as Custom Report Template"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = AppStrings.tr(
                        isEnglish,
                        "احفظ إعدادات هذا التقرير للرجوع إليها واستخراجها مستقبلاً بضغطة زر واحدة:",
                        "Save these report filters to reuse and export anytime with one tap:"
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            AppStrings.tr(isEnglish, "الإعدادات الحالية:", "Current Settings:"),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Text(currentFilterSummary, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                OutlinedTextField(
                    value = templateName,
                    onValueChange = { templateName = it },
                    label = { Text(AppStrings.tr(isEnglish, "اسم القالب", "Template Name")) },
                    placeholder = {
                        Text(
                            AppStrings.tr(
                                isEnglish,
                                "مثال: تقرير ديون العملاء الشهرية",
                                "e.g., Monthly Customer Receivables"
                            )
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("template_name_input"),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (templateName.isNotBlank()) {
                        onConfirm(templateName.trim())
                    }
                },
                enabled = templateName.isNotBlank(),
                modifier = Modifier.testTag("confirm_save_template_btn")
            ) {
                Text(AppStrings.tr(isEnglish, "حفظ القالب", "Save Template"))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel"))
            }
        }
    )
}

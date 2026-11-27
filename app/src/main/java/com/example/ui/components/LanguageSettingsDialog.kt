package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.localization.AppLanguage
import com.example.localization.LocalIsEnglish
import com.example.ui.theme.PrimaryGreen
import com.example.ui.viewmodel.AccountingViewModel

@Composable
fun LanguageSettingsDialog(
    viewModel: AccountingViewModel,
    onDismiss: () -> Unit
) {
    val currentLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val isEnglish = LocalIsEnglish.current

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.Language,
                contentDescription = if (isEnglish) "App Language" else "لغة التطبيق",
                tint = PrimaryGreen,
                modifier = Modifier.size(30.dp)
            )
        },
        title = {
            Text(
                text = if (isEnglish) "App Language (العربية / English)" else "لغة التطبيق (العربية / English)",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isEnglish) {
                        "Choose your preferred display, reports, and AI assistant language:"
                    } else {
                        "اختر لغة واجهة التطبيق والتقارير والمساعد الذكي:"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(2.dp))

                AppLanguage.entries.forEach { lang ->
                    val isSelected = currentLanguage == lang
                    val tag = when (lang) {
                        AppLanguage.SYSTEM -> "language_option_system"
                        AppLanguage.ARABIC -> "language_option_ar"
                        AppLanguage.ENGLISH -> "language_option_en"
                    }
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag(tag)
                            .clickable {
                                viewModel.setAppLanguage(lang)
                                onDismiss()
                            },
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = {
                                    viewModel.setAppLanguage(lang)
                                    onDismiss()
                                }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isEnglish) lang.labelEn else lang.labelAr,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 14.sp,
                                    color = if (isSelected) PrimaryGreen else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = when (lang) {
                                        AppLanguage.SYSTEM -> if (isEnglish) "Matches Android system language" else "يتبع لغة نظام الأندرويد تلقائياً"
                                        AppLanguage.ARABIC -> "واجهة عربية كاملة (RTL) وتقارير عربية"
                                        AppLanguage.ENGLISH -> "Full English UI (LTR) & English Reports"
                                    },
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("language_dialog_close_button")
            ) {
                Text(if (isEnglish) "Close" else "إغلاق")
            }
        }
    )
}

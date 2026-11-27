package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.security.BiometricAuthManager
import com.example.security.BiometricPreferences
import com.example.security.BiometricStatus

@Composable
fun BiometricSettingsDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isEnglish = LocalIsEnglish.current
    val activity = context as? FragmentActivity
    val preferences = remember { BiometricPreferences(context) }

    var isBiometricEnabled by remember { mutableStateOf(preferences.isBiometricEnabled) }
    var isLockOnBackgroundEnabled by remember { mutableStateOf(preferences.isLockOnBackgroundEnabled) }
    var testResultStatus by remember { mutableStateOf<String?>(null) }
    var isTestError by remember { mutableStateOf(false) }

    val biometricStatus = remember { BiometricAuthManager.checkBiometricStatus(context) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = AppStrings.tr(isEnglish, "إعدادات الأمان وقفل البصمة", "Security & Biometric Lock"),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    )
                    Text(
                        text = AppStrings.tr(isEnglish, "حماية البيانات المالية والحسابات", "Protect your financial records and accounts"),
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                // Biometric Status Card
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = when (biometricStatus) {
                        BiometricStatus.AVAILABLE -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                        else -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = when (biometricStatus) {
                                BiometricStatus.AVAILABLE -> Icons.Default.CheckCircle
                                else -> Icons.Default.Warning
                            },
                            contentDescription = null,
                            tint = when (biometricStatus) {
                                BiometricStatus.AVAILABLE -> Color(0xFF10B981)
                                else -> MaterialTheme.colorScheme.error
                            },
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = biometricStatus.displayDescription(isEnglish),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Toggle 1: Lock on App Launch
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = AppStrings.tr(isEnglish, "طلب البصمة عند فتح التطبيق", "Require Biometrics on Launch"),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Text(
                            text = AppStrings.tr(
                                isEnglish,
                                "تأمين الدفاتر المالية ومنع أي شخص من رؤية المبالغ عند التشغيل",
                                "Lock ledgers and prevent unauthorized viewing when opening the app"
                            ),
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                        )
                    }
                    Switch(
                        checked = isBiometricEnabled,
                        onCheckedChange = { checked ->
                            isBiometricEnabled = checked
                            preferences.isBiometricEnabled = checked
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Color(0xFF10B981)
                        ),
                        modifier = Modifier.testTag("biometric_enable_switch")
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                // Toggle 2: Lock on Background
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = AppStrings.tr(isEnglish, "القفل التلقائي عند مغادرة التطبيق", "Auto-Lock When Leaving App"),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Text(
                            text = AppStrings.tr(
                                isEnglish,
                                "طلب المصادقة مجدداً فور التبديل لتطبيق آخر",
                                "Require re-authentication immediately after switching apps"
                            ),
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                        )
                    }
                    Switch(
                        checked = isLockOnBackgroundEnabled,
                        onCheckedChange = { checked ->
                            isLockOnBackgroundEnabled = checked
                            preferences.isLockOnBackgroundEnabled = checked
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Color(0xFF10B981)
                        )
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Test Biometric Button
                OutlinedButton(
                    onClick = {
                        if (activity != null) {
                            testResultStatus = AppStrings.tr(isEnglish, "جاري اختبار المستشعر...", "Testing biometric sensor...")
                            isTestError = false
                            BiometricAuthManager.authenticate(
                                activity = activity,
                                title = AppStrings.tr(isEnglish, "اختبار بصمة الإصبع / الوجه", "Test Fingerprint / Face"),
                                subtitle = AppStrings.tr(isEnglish, "تأكيد عمل مستشعر البصمة بنجاح", "Verify biometric sensor functionality"),
                                negativeButtonText = AppStrings.tr(isEnglish, "إلغاء", "Cancel"),
                                onSuccess = {
                                    testResultStatus = AppStrings.tr(isEnglish, "نجح الاختبار! البصمة تعمل بشكل ممتاز ✅", "Test passed! Biometrics working properly ✅")
                                    isTestError = false
                                },
                                onError = { _, err ->
                                    testResultStatus = AppStrings.tr(isEnglish, "خطأ في الاختبار: $err ❌", "Test error: $err ❌")
                                    isTestError = true
                                },
                                onFailed = {
                                    testResultStatus = AppStrings.tr(isEnglish, "لم يتم التعرف على البصمة! ❌", "Biometric not recognized! ❌")
                                    isTestError = true
                                }
                            )
                        } else {
                            testResultStatus = AppStrings.tr(isEnglish, "النشاط الحالي لا يدعم نافذة البصمة", "Current activity does not support biometric prompt")
                            isTestError = true
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Fingerprint,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(AppStrings.tr(isEnglish, "تجربة البصمة الآن", "Test Biometrics Now"), fontWeight = FontWeight.Bold)
                }

                testResultStatus?.let { result ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = result,
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = if (isTestError) MaterialTheme.colorScheme.error else Color(0xFF10B981),
                            fontWeight = FontWeight.Bold
                        ),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF10B981)
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(AppStrings.tr(isEnglish, "تم الحفظ", "Done"), color = Color.White)
            }
        }
    )
}

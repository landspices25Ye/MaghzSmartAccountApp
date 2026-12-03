package com.example.ui.components

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.theme.PrimaryGreen

fun hasMicrophonePermission(context: Context): Boolean {
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED
}

tailrec fun Context.findActivityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityOrNull()
    else -> null
}

class PermissionPreferences(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var hasRequestedMicOnce: Boolean
        get() = prefs.getBoolean(KEY_REQUESTED_MIC_ONCE, false)
        set(value) = prefs.edit().putBoolean(KEY_REQUESTED_MIC_ONCE, value).apply()

    var hasPromptedMicOnLaunch: Boolean
        get() = prefs.getBoolean(KEY_PROMPTED_MIC_ON_LAUNCH, false)
        set(value) = prefs.edit().putBoolean(KEY_PROMPTED_MIC_ON_LAUNCH, value).apply()

    fun isMicPermanentlyDenied(context: Context): Boolean {
        if (hasMicrophonePermission(context)) return false
        if (!hasRequestedMicOnce) return false
        val activity = context.findActivityOrNull() ?: return false
        return !ActivityCompat.shouldShowRequestPermissionRationale(
            activity,
            Manifest.permission.RECORD_AUDIO
        )
    }

    companion object {
        private const val PREFS_NAME = "smart_accountant_permission_prefs"
        private const val KEY_REQUESTED_MIC_ONCE = "requested_mic_once"
        private const val KEY_PROMPTED_MIC_ON_LAUNCH = "prompted_mic_on_launch"
    }
}

fun openAppPermissionSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

/**
 * Prompts the user to grant microphone permission (Manifest.permission.RECORD_AUDIO)
 * when disabled, offering an informative explanation, direct OS permission prompt,
 * and an automatic fallback to App Settings when permanently denied.
 */
@Composable
fun MicrophonePermissionDialog(
    onDismiss: () -> Unit,
    onPermissionGranted: () -> Unit = {},
    onPermissionDenied: () -> Unit = {},
    isEnglishOverride: Boolean? = null
) {
    val context = LocalContext.current
    val isEnglish = isEnglishOverride ?: LocalIsEnglish.current
    val permPrefs = remember(context) { PermissionPreferences(context) }

    var isPermanentlyDenied by remember {
        mutableStateOf(permPrefs.isMicPermanentlyDenied(context))
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        permPrefs.hasRequestedMicOnce = true
        if (granted) {
            isPermanentlyDenied = false
            onPermissionGranted()
            onDismiss()
        } else {
            isPermanentlyDenied = permPrefs.isMicPermanentlyDenied(context)
            onPermissionDenied()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("microphone_permission_dialog"),
        icon = {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(PrimaryGreen.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = AppStrings.tr(isEnglish, "أيقونة إذن الميكروفون", "Microphone permission icon"),
                    tint = PrimaryGreen,
                    modifier = Modifier.size(30.dp)
                )
            }
        },
        title = {
            Text(
                text = AppStrings.tr(
                    isEnglish,
                    "إذن استخدام الميكروفون",
                    "Microphone Permission Required"
                ),
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (isPermanentlyDenied) {
                        AppStrings.tr(
                            isEnglish,
                            "تم رفض إذن الميكروفون مسبقاً من إعدادات النظام. لتفعيل الإملاء الصوتي المباشر وتسجيل العمليات بالصوت، يرجى تفعيل إذن الميكروفون من إعدادات التطبيق.",
                            "Microphone permission was previously denied. To use live voice dictation and voice accounting, please enable Microphone access from App Settings."
                        )
                    } else {
                        AppStrings.tr(
                            isEnglish,
                            "إذن الميكروفون غير مفعل حالياً. اسمح للتطبيق بالوصول إلى الميكروفون لتسجيل الفواتير وسندات القبض والصرف وطلب التقارير بصوتك فوراً.",
                            "Microphone access is currently disabled. Allow the app to use your microphone to dictate invoices, vouchers, and reports hands-free."
                        )
                    },
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 20.sp,
                    textAlign = TextAlign.Center
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.RecordVoiceOver,
                                contentDescription = null,
                                tint = PrimaryGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = AppStrings.tr(
                                    isEnglish,
                                    "إملاء السندات والفواتير باللغة العربية والإنجليزية",
                                    "Dictate vouchers and invoices in Arabic & English"
                                ),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = null,
                                tint = PrimaryGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = AppStrings.tr(
                                    isEnglish,
                                    "يعمل فقط عند الضغط على زر التحدث ولا يسجل في الخلفية",
                                    "Active only when you tap Speak; never records in background"
                                ),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (hasMicrophonePermission(context)) {
                        onPermissionGranted()
                        onDismiss()
                    } else if (isPermanentlyDenied) {
                        openAppPermissionSettings(context)
                        onDismiss()
                    } else {
                        permPrefs.hasRequestedMicOnce = true
                        val launched = runCatching {
                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }.isSuccess
                        if (!launched) {
                            openAppPermissionSettings(context)
                            onDismiss()
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("mic_permission_allow_button")
            ) {
                Icon(
                    imageVector = if (isPermanentlyDenied) Icons.Default.Settings else Icons.Default.Mic,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isPermanentlyDenied) {
                        AppStrings.tr(isEnglish, "فتح إعدادات التطبيق", "Open App Settings")
                    } else {
                        AppStrings.tr(isEnglish, "السماح بالميكروفون", "Allow Microphone")
                    },
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("mic_permission_later_button")
            ) {
                Text(AppStrings.tr(isEnglish, "لاحقاً", "Not Now"))
            }
        }
    )
}

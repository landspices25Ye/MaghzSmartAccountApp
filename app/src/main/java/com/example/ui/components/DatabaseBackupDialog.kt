package com.example.ui.components

import android.app.TimePickerDialog
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.backup.BackupCryptoManager
import com.example.data.backup.BackupFileInfo
import com.example.data.backup.BackupFormat
import com.example.data.backup.BackupScheduleConfig
import com.example.data.backup.BackupScheduleInterval
import com.example.data.backup.BackupScheduler
import com.example.data.backup.GoogleDriveBackupManager
import com.example.data.backup.LocalDatabaseBackupManager
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import com.example.ui.viewmodel.AccountingViewModel
import kotlinx.coroutines.launch
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DatabaseBackupDialog(
    viewModel: AccountingViewModel,
    onDismiss: () -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheduler = remember { BackupScheduler(context) }

    var isAutoBackupEnabled by remember { mutableStateOf(LocalDatabaseBackupManager.isAutoBackupEnabled(context)) }
    var selectedFormat by remember { mutableStateOf(BackupCryptoManager.getPreferredBackupFormat(context)) }
    var isEncryptionEnabled by remember { mutableStateOf(BackupCryptoManager.isEncryptionEnabled(context)) }
    var hasSavedPassphrase by remember { mutableStateOf(BackupCryptoManager.hasSavedPassphrase(context)) }
    var scheduleConfig by remember { mutableStateOf(scheduler.getScheduleConfig()) }

    var backupsList by remember { mutableStateOf<List<BackupFileInfo>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }

    var showPassphraseSetupDialog by remember { mutableStateOf(false) }
    var enableEncryptionAfterPassphrase by remember { mutableStateOf(false) }
    var enableScheduleAfterPassphrase by remember { mutableStateOf(false) }
    var launchDeviceExportAfterPassphrase by remember { mutableStateOf(false) }
    var cloudRefreshNonce by remember { mutableStateOf(0) }
    var pendingDrivePassphraseCallback by remember { mutableStateOf<(() -> Unit)?>(null) }

    var backupToRestore by remember { mutableStateOf<BackupFileInfo?>(null) }
    var externalUriToRestore by remember { mutableStateOf<Uri?>(null) }
    var externalUriIsEncrypted by remember { mutableStateOf(false) }
    var restorePassphraseInput by remember { mutableStateOf("") }
    var restoreErrorMessage by remember { mutableStateOf<String?>(null) }

    var backupToDelete by remember { mutableStateOf<BackupFileInfo?>(null) }
    var pendingFileToExportToDevice by remember { mutableStateOf<BackupFileInfo?>(null) }

    val dateFormat = remember(isEnglish) {
        SimpleDateFormat("dd MMM yyyy, hh:mm a", if (isEnglish) Locale.ENGLISH else Locale.forLanguageTag("ar"))
    }
    val sizeFormat = remember { DecimalFormat("#,##0.0", DecimalFormatSymbols(Locale.ENGLISH)) }

    fun refreshAllState() {
        scope.launch {
            isLoading = true
            backupsList = LocalDatabaseBackupManager.listAvailableBackups(context)
            scheduleConfig = scheduler.getScheduleConfig()
            hasSavedPassphrase = BackupCryptoManager.hasSavedPassphrase(context)
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        refreshAllState()
    }

    // SAF OpenDocument: import .db, .db.enc, .json, .json.enc without broad storage permissions
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                externalUriIsEncrypted = LocalDatabaseBackupManager.isBackupUriEncrypted(context, uri)
                restorePassphraseInput = if (externalUriIsEncrypted) {
                    BackupCryptoManager.getSavedPassphrase(context) ?: ""
                } else ""
                restoreErrorMessage = null
                externalUriToRestore = uri
            }
        }
    }

    // SAF CreateDocument: save fresh encrypted/plain Room DB backup directly to device storage
    val exportNewBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                isLoading = true
                val pass = if (isEncryptionEnabled) BackupCryptoManager.getSavedPassphrase(context) else null
                val result = LocalDatabaseBackupManager.createAndExportBackupToUri(
                    context = context,
                    repository = viewModel.repository,
                    targetUri = uri,
                    format = selectedFormat,
                    encrypt = isEncryptionEnabled,
                    passphrase = pass
                )
                isLoading = false
                if (result.isSuccess) {
                    val kb = sizeFormat.format((result.getOrNull() ?: 0) / 1024.0)
                    val encLabel = if (isEncryptionEnabled) {
                        AppStrings.tr(isEnglish, " (مشفرة AES-256)", " (AES-256 Encrypted)")
                    } else ""
                    Toast.makeText(
                        context,
                        AppStrings.tr(
                            isEnglish,
                            "تم حفظ النسخة في ذاكرة الجهاز$encLabel ($kb KB) ✓",
                            "Backup saved to device storage$encLabel ($kb KB) ✓"
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        result.exceptionOrNull()?.localizedMessage ?: AppStrings.tr(
                            isEnglish,
                            "فشل الحفظ في ذاكرة الجهاز",
                            "Failed to save backup to device storage"
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    // SAF CreateDocument: export an existing local backup item to device storage
    val exportExistingBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        val source = pendingFileToExportToDevice
        pendingFileToExportToDevice = null
        if (uri != null && source != null) {
            scope.launch {
                isLoading = true
                val res = LocalDatabaseBackupManager.exportExistingBackupToUri(context, source.file, uri)
                isLoading = false
                if (res.isSuccess) {
                    Toast.makeText(
                        context,
                        AppStrings.tr(isEnglish, "تم حفظ الملف في ذاكرة الجهاز بنجاح ✓", "File saved to device storage ✓"),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        res.exceptionOrNull()?.localizedMessage ?: AppStrings.tr(isEnglish, "فشل التصدير", "Export failed"),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    fun updateSchedule(newConfig: BackupScheduleConfig) {
        val applied = scheduler.saveAndApplySchedule(newConfig)
        scheduleConfig = applied
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(PrimaryGreen.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Backup,
                        contentDescription = null,
                        tint = PrimaryGreen,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(AppStrings.tr(isEnglish, "النسخ الاحتياطي والتشفير", "Backup & Encryption"), fontWeight = FontWeight.Bold)
                    Text(
                        AppStrings.tr(
                            isEnglish,
                            "حفظ وتشفير محلياً وعلى Google Drive",
                            "Save & encrypt locally and on Google Drive"
                        ),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 490.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 1. Format + AES-256 Encryption Card
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Storage,
                                    contentDescription = null,
                                    tint = PrimaryGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = AppStrings.tr(isEnglish, "صيغة النسخ والتشفير", "Backup Format & Encryption"),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                FilterChip(
                                    selected = selectedFormat == BackupFormat.ROOM_DB,
                                    onClick = {
                                        selectedFormat = BackupFormat.ROOM_DB
                                        BackupCryptoManager.setPreferredBackupFormat(context, BackupFormat.ROOM_DB)
                                        updateSchedule(scheduleConfig.copy(backupFormat = BackupFormat.ROOM_DB))
                                    },
                                    label = { Text(backupFormatLabel(BackupFormat.ROOM_DB, isEnglish), fontSize = 11.sp) },
                                    modifier = Modifier.testTag("format_room_db_chip")
                                )
                                FilterChip(
                                    selected = selectedFormat == BackupFormat.JSON,
                                    onClick = {
                                        selectedFormat = BackupFormat.JSON
                                        BackupCryptoManager.setPreferredBackupFormat(context, BackupFormat.JSON)
                                        updateSchedule(scheduleConfig.copy(backupFormat = BackupFormat.JSON))
                                    },
                                    label = { Text(backupFormatLabel(BackupFormat.JSON, isEnglish), fontSize = 11.sp) },
                                    modifier = Modifier.testTag("format_json_chip")
                                )
                            }

                            HorizontalDivider()

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = if (isEncryptionEnabled) Icons.Default.Lock else Icons.Default.LockOpen,
                                            contentDescription = null,
                                            tint = if (isEncryptionEnabled) PrimaryGreen else MaterialTheme.colorScheme.outline,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = AppStrings.tr(isEnglish, "تشفير ملف القاعدة (AES-256)", "Encrypt Backup File (AES-256)"),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                    }
                                    Text(
                                        text = when {
                                            isEncryptionEnabled && hasSavedPassphrase -> AppStrings.tr(
                                                isEnglish,
                                                "مفعل — يتم تشفير القاعدة بكلمة المرور المحفوظة قبل الحفظ",
                                                "Enabled — backup encrypted with saved passphrase before saving"
                                            )
                                            isEncryptionEnabled -> AppStrings.tr(
                                                isEnglish,
                                                "مفعل — يرجى تعيين كلمة مرور التشفير",
                                                "Enabled — please set an encryption passphrase"
                                            )
                                            else -> AppStrings.tr(
                                                isEnglish,
                                                "حماية ملف القاعدة بكلمة مرور قبل الحفظ في ذاكرة الجهاز",
                                                "Protect your backup file with a passphrase before saving"
                                            )
                                        },
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.outline
                                    )
                                }

                                Switch(
                                    checked = isEncryptionEnabled,
                                    onCheckedChange = { enable ->
                                        if (enable && !BackupCryptoManager.hasSavedPassphrase(context)) {
                                            enableEncryptionAfterPassphrase = true
                                            showPassphraseSetupDialog = true
                                        } else {
                                            isEncryptionEnabled = enable
                                            BackupCryptoManager.setEncryptionEnabled(context, enable)
                                            updateSchedule(scheduleConfig.copy(encryptDatabase = enable))
                                        }
                                    },
                                    modifier = Modifier.testTag("encryption_toggle_switch")
                                )
                            }

                            if (isEncryptionEnabled) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(
                                        onClick = {
                                            enableEncryptionAfterPassphrase = true
                                            showPassphraseSetupDialog = true
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.testTag("change_passphrase_btn")
                                    ) {
                                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (hasSavedPassphrase) {
                                                AppStrings.tr(isEnglish, "تغيير كلمة مرور التشفير", "Change Encryption Passphrase")
                                            } else {
                                                AppStrings.tr(isEnglish, "تعيين كلمة مرور", "Set Passphrase")
                                            },
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Scheduled Backup Card
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.Schedule,
                                            contentDescription = null,
                                            tint = if (scheduleConfig.enabled) MoneyIncomeGreen else MaterialTheme.colorScheme.outline,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = AppStrings.tr(isEnglish, "جدولة النسخ الاحتياطي المحلي", "Scheduled Local Backup"),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    }
                                    Text(
                                        text = AppStrings.tr(
                                            isEnglish,
                                            "نسخ تلقائي مجدول لقاعدة Room في مواعيد ثابتة",
                                            "Automatic scheduled Room DB backups on a fixed interval"
                                        ),
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.outline
                                    )
                                }

                                Switch(
                                    checked = scheduleConfig.enabled,
                                    onCheckedChange = { enabled ->
                                        if (enabled && isEncryptionEnabled && !BackupCryptoManager.hasSavedPassphrase(context)) {
                                            enableScheduleAfterPassphrase = true
                                            enableEncryptionAfterPassphrase = true
                                            showPassphraseSetupDialog = true
                                        } else {
                                            updateSchedule(
                                                scheduleConfig.copy(
                                                    enabled = enabled,
                                                    encryptDatabase = isEncryptionEnabled,
                                                    backupFormat = selectedFormat
                                                )
                                            )
                                        }
                                    },
                                    modifier = Modifier.testTag("scheduled_backup_toggle_switch")
                                )
                            }

                            AnimatedVisibility(visible = scheduleConfig.enabled) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = AppStrings.tr(isEnglish, "التكرار:", "Frequency:"),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        BackupScheduleInterval.entries.forEach { interval ->
                                            FilterChip(
                                                selected = scheduleConfig.interval == interval,
                                                onClick = {
                                                    updateSchedule(scheduleConfig.copy(interval = interval))
                                                },
                                                label = { Text(scheduleIntervalLabel(interval, isEnglish), fontSize = 10.sp) },
                                                modifier = Modifier.testTag("schedule_interval_${interval.name.lowercase()}")
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        val timeLabel = formatScheduleTime(scheduleConfig.hour, scheduleConfig.minute, isEnglish)
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Default.AccessTime,
                                                contentDescription = null,
                                                tint = PrimaryGreen,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = AppStrings.tr(isEnglish, "وقت التنفيذ: $timeLabel", "Run Time: $timeLabel"),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                TimePickerDialog(
                                                    context,
                                                    { _, selectedHour, selectedMinute ->
                                                        updateSchedule(
                                                            scheduleConfig.copy(
                                                                hour = selectedHour,
                                                                minute = selectedMinute
                                                            )
                                                        )
                                                    },
                                                    scheduleConfig.hour,
                                                    scheduleConfig.minute,
                                                    false
                                                ).show()
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier.testTag("schedule_time_picker_btn")
                                        ) {
                                            Text(AppStrings.tr(isEnglish, "تعديل الوقت", "Change Time"), fontSize = 10.sp)
                                        }
                                    }

                                    if (scheduleConfig.nextRunTimestamp > 0L) {
                                        Text(
                                            text = AppStrings.tr(
                                                isEnglish,
                                                "الموعد القادم: ${dateFormat.format(Date(scheduleConfig.nextRunTimestamp))}",
                                                "Next Run: ${dateFormat.format(Date(scheduleConfig.nextRunTimestamp))}"
                                            ),
                                            fontSize = 10.sp,
                                            color = PrimaryGreen,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    if (scheduleConfig.lastRunTimestamp > 0L) {
                                        Text(
                                            text = AppStrings.tr(
                                                isEnglish,
                                                "آخر تشغيل (${dateFormat.format(Date(scheduleConfig.lastRunTimestamp))}): ${scheduleConfig.lastRunMessage}",
                                                "Last Run (${dateFormat.format(Date(scheduleConfig.lastRunTimestamp))}): ${scheduleConfig.lastRunMessage}"
                                            ),
                                            fontSize = 10.sp,
                                            color = if (scheduleConfig.lastRunSuccess) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.error
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            scope.launch {
                                                isLoading = true
                                                val res = scheduler.executeScheduledBackup(afterExecution = false)
                                                if (res.isSuccess) {
                                                    Toast.makeText(
                                                        context,
                                                        AppStrings.tr(isEnglish, "تم تنفيذ النسخ المجدول الآن ✓", "Scheduled backup completed ✓"),
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                } else {
                                                    Toast.makeText(
                                                        context,
                                                        res.exceptionOrNull()?.localizedMessage ?: AppStrings.tr(
                                                            isEnglish,
                                                            "فشل النسخ المجدول",
                                                            "Scheduled backup failed"
                                                        ),
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                                refreshAllState()
                                                cloudRefreshNonce++
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("run_scheduled_now_btn"),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(AppStrings.tr(isEnglish, "تشغيل النسخ المجدول الآن", "Run Scheduled Backup Now"), fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Auto Backup On Changes Switch
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = if (isAutoBackupEnabled) MoneyIncomeGreen else Color.Gray,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = AppStrings.tr(isEnglish, "النسخ التلقائي عند العمليات", "Auto-Backup on Changes"),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                                Text(
                                    text = AppStrings.tr(
                                        isEnglish,
                                        "حفظ نسخة تلقائية كل 12 ساعة أو كل 3 عمليات جديدة",
                                        "Automatically save every 12 hours or every 3 new entries"
                                    ),
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }

                            Switch(
                                checked = isAutoBackupEnabled,
                                onCheckedChange = {
                                    isAutoBackupEnabled = it
                                    LocalDatabaseBackupManager.setAutoBackupEnabled(context, it)
                                    if (it) {
                                        scope.launch {
                                            val pass = if (isEncryptionEnabled) BackupCryptoManager.getSavedPassphrase(context) else null
                                            val encryptNow = isEncryptionEnabled && !pass.isNullOrBlank()
                                            val backupInfo = LocalDatabaseBackupManager.performBackup(
                                                context = context,
                                                repository = viewModel.repository,
                                                isAuto = true,
                                                format = selectedFormat,
                                                encrypt = encryptNow,
                                                passphrase = pass
                                            )
                                            GoogleDriveBackupManager.syncBackupToDriveIfAutoEnabled(
                                                context = context,
                                                backupInfo = backupInfo,
                                                isEnglish = isEnglish
                                            )
                                            refreshAllState()
                                            cloudRefreshNonce++
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("auto_backup_toggle_switch")
                            )
                        }
                    }
                }

                // 4. Primary Action Buttons
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (isEncryptionEnabled && !BackupCryptoManager.hasSavedPassphrase(context)) {
                                        enableEncryptionAfterPassphrase = true
                                        showPassphraseSetupDialog = true
                                    } else {
                                        scope.launch {
                                            isLoading = true
                                            val pass = if (isEncryptionEnabled) BackupCryptoManager.getSavedPassphrase(context) else null
                                            val backupInfo = LocalDatabaseBackupManager.performBackup(
                                                context = context,
                                                repository = viewModel.repository,
                                                isAuto = false,
                                                format = selectedFormat,
                                                encrypt = isEncryptionEnabled,
                                                passphrase = pass
                                            )
                                            val driveSyncRes = GoogleDriveBackupManager.syncBackupToDriveIfAutoEnabled(
                                                context = context,
                                                backupInfo = backupInfo,
                                                isEnglish = isEnglish
                                            )
                                            val encNote = if (isEncryptionEnabled) {
                                                AppStrings.tr(isEnglish, " ومشفرة AES-256", " (AES-256 encrypted)")
                                            } else ""
                                            val driveNote = if (driveSyncRes?.isSuccess == true) {
                                                AppStrings.tr(isEnglish, " + Google Drive", " + Google Drive")
                                            } else ""
                                            Toast.makeText(
                                                context,
                                                AppStrings.tr(
                                                    isEnglish,
                                                    "تم إنشاء النسخة الاحتياطية$encNote$driveNote بنجاح ✓",
                                                    "Backup created$encNote$driveNote ✓"
                                                ),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            refreshAllState()
                                            cloudRefreshNonce++
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("create_manual_backup_btn"),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(AppStrings.tr(isEnglish, "نسخ فوري الآن", "Backup Now"), fontSize = 11.sp)
                            }

                            OutlinedButton(
                                onClick = {
                                    if (isEncryptionEnabled && !BackupCryptoManager.hasSavedPassphrase(context)) {
                                        enableEncryptionAfterPassphrase = true
                                        launchDeviceExportAfterPassphrase = true
                                        showPassphraseSetupDialog = true
                                    } else {
                                        val suggested = LocalDatabaseBackupManager.generateExportFilename(
                                            format = selectedFormat,
                                            isEncrypted = isEncryptionEnabled
                                        )
                                        exportNewBackupLauncher.launch(suggested)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("export_to_device_storage_btn"),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(AppStrings.tr(isEnglish, "حفظ في ذاكرة الجهاز", "Save to Device"), fontSize = 11.sp)
                            }
                        }

                        OutlinedButton(
                            onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("import_backup_file_btn"),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                AppStrings.tr(
                                    isEnglish,
                                    "استيراد واستعادة نسخة (.db / .enc / .json) من الجهاز",
                                    "Import & Restore Backup (.db / .enc / .json)"
                                ),
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                // 4b. Optional Encrypted Google Drive Backup Card
                item {
                    GoogleDriveBackupCard(
                        viewModel = viewModel,
                        selectedFormat = selectedFormat,
                        isEncryptionEnabled = isEncryptionEnabled,
                        hasSavedPassphrase = hasSavedPassphrase,
                        dateFormat = dateFormat,
                        sizeFormat = sizeFormat,
                        refreshNonce = cloudRefreshNonce,
                        onRequestPassphraseSetup = { onPassphraseReady ->
                            enableEncryptionAfterPassphrase = true
                            pendingDrivePassphraseCallback = onPassphraseReady
                            showPassphraseSetupDialog = true
                        },
                        onLocalBackupsChanged = {
                            refreshAllState()
                        },
                        onSaveViaSystemPicker = {
                            if (isEncryptionEnabled && !BackupCryptoManager.hasSavedPassphrase(context)) {
                                enableEncryptionAfterPassphrase = true
                                launchDeviceExportAfterPassphrase = true
                                showPassphraseSetupDialog = true
                            } else {
                                val suggested = LocalDatabaseBackupManager.generateExportFilename(
                                    format = selectedFormat,
                                    isEncrypted = isEncryptionEnabled
                                )
                                exportNewBackupLauncher.launch(suggested)
                            }
                        }
                    )
                }

                // 5. Backups List Header
                item {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = AppStrings.tr(
                                isEnglish,
                                "النسخ المحفوظة محلياً (${backupsList.size}):",
                                "Local Backups (${backupsList.size}):"
                            ),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        }
                    }
                }

                if (backupsList.isEmpty() && !isLoading) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    AppStrings.tr(isEnglish, "لا توجد نسخ احتياطية مسجلة بعد", "No backups recorded yet"),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    AppStrings.tr(
                                        isEnglish,
                                        "اضغط 'نسخ فوري الآن' أو فعّل الجدولة لحماية قاعدة البيانات",
                                        "Tap 'Backup Now' or enable scheduling to protect your database"
                                    ),
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                    }
                } else {
                    items(backupsList, key = { it.filename }) { backup ->
                        BackupCardItem(
                            backup = backup,
                            dateFormat = dateFormat,
                            sizeFormat = sizeFormat,
                            onRestore = {
                                restorePassphraseInput = if (backup.isEncrypted) {
                                    BackupCryptoManager.getSavedPassphrase(context) ?: ""
                                } else ""
                                restoreErrorMessage = null
                                backupToRestore = backup
                            },
                            onSaveToDevice = {
                                pendingFileToExportToDevice = backup
                                exportExistingBackupLauncher.launch(backup.filename)
                            },
                            onShare = { LocalDatabaseBackupManager.shareBackupFile(context, backup.file) },
                            onDelete = { backupToDelete = backup }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.testTag("close_backup_dialog_btn")
            ) {
                Text(AppStrings.tr(isEnglish, "تم", "Done"))
            }
        }
    )

    // Passphrase Setup / Change Dialog
    if (showPassphraseSetupDialog) {
        SetBackupPassphraseDialog(
            onDismiss = {
                showPassphraseSetupDialog = false
                enableEncryptionAfterPassphrase = false
                enableScheduleAfterPassphrase = false
                launchDeviceExportAfterPassphrase = false
                pendingDrivePassphraseCallback = null
            },
            onSave = { passphrase ->
                BackupCryptoManager.savePassphrase(context, passphrase)
                hasSavedPassphrase = true
                if (enableEncryptionAfterPassphrase) {
                    isEncryptionEnabled = true
                    BackupCryptoManager.setEncryptionEnabled(context, true)
                }
                val newSchedule = scheduleConfig.copy(
                    enabled = if (enableScheduleAfterPassphrase) true else scheduleConfig.enabled,
                    encryptDatabase = if (enableEncryptionAfterPassphrase) true else scheduleConfig.encryptDatabase,
                    backupFormat = selectedFormat
                )
                updateSchedule(newSchedule)

                val shouldExportNow = launchDeviceExportAfterPassphrase
                val driveCallback = pendingDrivePassphraseCallback
                showPassphraseSetupDialog = false
                enableEncryptionAfterPassphrase = false
                enableScheduleAfterPassphrase = false
                launchDeviceExportAfterPassphrase = false
                pendingDrivePassphraseCallback = null

                Toast.makeText(
                    context,
                    AppStrings.tr(isEnglish, "تم حفظ كلمة مرور التشفير AES-256 بأمان ✓", "AES-256 encryption passphrase saved ✓"),
                    Toast.LENGTH_SHORT
                ).show()
                if (shouldExportNow) {
                    val suggested = LocalDatabaseBackupManager.generateExportFilename(
                        format = selectedFormat,
                        isEncrypted = true
                    )
                    exportNewBackupLauncher.launch(suggested)
                }
                driveCallback?.invoke()
            }
        )
    }

    // Restore confirmation dialog for local file (supports AES-256 decryption prompt)
    if (backupToRestore != null) {
        val b = backupToRestore!!
        var showPass by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = {
                backupToRestore = null
                restoreErrorMessage = null
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (b.isEncrypted) {
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = null,
                            tint = PrimaryGreen,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(AppStrings.tr(isEnglish, "تأكيد استعادة البيانات", "Confirm Data Restore"), fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(AppStrings.tr(isEnglish, "هل أنت متأكد من استعادة النسخة الاحتياطية بتاريخ:", "Restore backup from:"))
                    Text(dateFormat.format(Date(b.timestamp)), fontWeight = FontWeight.Bold, color = PrimaryGreen)
                    Text(
                        AppStrings.tr(
                            isEnglish,
                            "الصيغة: ${backupFormatLabel(b.format, false)} • ${b.transactionCount} حركة • ${b.partyCount} طرف",
                            "Format: ${backupFormatLabel(b.format, true)} • ${b.transactionCount} txns • ${b.partyCount} parties"
                        )
                    )

                    if (b.isEncrypted) {
                        OutlinedTextField(
                            value = restorePassphraseInput,
                            onValueChange = {
                                restorePassphraseInput = it
                                restoreErrorMessage = null
                            },
                            label = { Text(AppStrings.tr(isEnglish, "كلمة مرور فك التشفير", "Decryption Passphrase")) },
                            singleLine = true,
                            visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            trailingIcon = {
                                IconButton(onClick = { showPass = !showPass }) {
                                    Icon(
                                        imageVector = if (showPass) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = AppStrings.tr(isEnglish, "إظهار أو إخفاء كلمة المرور", "Show or hide passphrase")
                                    )
                                }
                            },
                            isError = restoreErrorMessage != null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("restore_passphrase_input")
                        )
                    }

                    if (restoreErrorMessage != null) {
                        Text(
                            text = restoreErrorMessage!!,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Text(
                        AppStrings.tr(
                            isEnglish,
                            "تنبيه: سيتم استبدال البيانات الحالية بالبيانات الموجودة في النسخة الاحتياطية.",
                            "Warning: Current data will be replaced by the selected backup."
                        ),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val result = LocalDatabaseBackupManager.restoreBackup(
                                context = context,
                                repository = viewModel.repository,
                                backupFile = b.file,
                                passphrase = if (b.isEncrypted) restorePassphraseInput else null
                            )
                            if (result.isSuccess) {
                                viewModel.refreshFinancialStatements()
                                Toast.makeText(
                                    context,
                                    result.getOrNull() ?: AppStrings.tr(isEnglish, "تمت الاستعادة بنجاح ✓", "Restore completed ✓"),
                                    Toast.LENGTH_LONG
                                ).show()
                                backupToRestore = null
                                restoreErrorMessage = null
                            } else {
                                restoreErrorMessage = result.exceptionOrNull()?.localizedMessage ?: AppStrings.tr(
                                    isEnglish,
                                    "فشل الاستعادة",
                                    "Restore failed"
                                )
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen),
                    modifier = Modifier.testTag("confirm_restore_btn")
                ) {
                    Text(AppStrings.tr(isEnglish, "نعم، استعد البيانات", "Yes, Restore Data"))
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        backupToRestore = null
                        restoreErrorMessage = null
                    }
                ) {
                    Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel"))
                }
            }
        )
    }

    // Restore confirmation dialog for external picked file (handles .db, .db.enc, .json, .json.enc)
    if (externalUriToRestore != null) {
        val uri = externalUriToRestore!!
        var showPass by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = {
                externalUriToRestore = null
                restoreErrorMessage = null
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (externalUriIsEncrypted) {
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = null,
                            tint = PrimaryGreen,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(AppStrings.tr(isEnglish, "استعادة من ملف خارجي", "Restore from External File"), fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        AppStrings.tr(
                            isEnglish,
                            "هل ترغب في استعادة قاعدة البيانات من الملف المختار؟ سيتم استبدال البيانات الحالية بمحتوى النسخة.",
                            "Restore the database from the selected file? Current data will be overwritten."
                        )
                    )
                    if (externalUriIsEncrypted) {
                        OutlinedTextField(
                            value = restorePassphraseInput,
                            onValueChange = {
                                restorePassphraseInput = it
                                restoreErrorMessage = null
                            },
                            label = { Text(AppStrings.tr(isEnglish, "كلمة مرور فك التشفير", "Decryption Passphrase")) },
                            singleLine = true,
                            visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            trailingIcon = {
                                IconButton(onClick = { showPass = !showPass }) {
                                    Icon(
                                        imageVector = if (showPass) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = AppStrings.tr(isEnglish, "إظهار أو إخفاء كلمة المرور", "Show or hide passphrase")
                                    )
                                }
                            },
                            isError = restoreErrorMessage != null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("restore_external_passphrase_input")
                        )
                    }
                    if (restoreErrorMessage != null) {
                        Text(
                            text = restoreErrorMessage!!,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val result = LocalDatabaseBackupManager.restoreBackupFromUri(
                                context = context,
                                repository = viewModel.repository,
                                uri = uri,
                                passphrase = if (externalUriIsEncrypted) restorePassphraseInput else null
                            )
                            if (result.isSuccess) {
                                viewModel.refreshFinancialStatements()
                                Toast.makeText(
                                    context,
                                    result.getOrNull() ?: AppStrings.tr(isEnglish, "تمت الاستعادة بنجاح ✓", "Restore completed ✓"),
                                    Toast.LENGTH_LONG
                                ).show()
                                externalUriToRestore = null
                                restoreErrorMessage = null
                                refreshAllState()
                            } else {
                                restoreErrorMessage = result.exceptionOrNull()?.localizedMessage ?: AppStrings.tr(
                                    isEnglish,
                                    "فشل الاستعادة",
                                    "Restore failed"
                                )
                            }
                        }
                    },
                    modifier = Modifier.testTag("confirm_external_restore_btn")
                ) {
                    Text(AppStrings.tr(isEnglish, "استعادة الآن", "Restore Now"))
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        externalUriToRestore = null
                        restoreErrorMessage = null
                    }
                ) {
                    Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel"))
                }
            }
        )
    }

    // Delete confirmation dialog
    if (backupToDelete != null) {
        val b = backupToDelete!!
        AlertDialog(
            onDismissRequest = { backupToDelete = null },
            title = { Text(AppStrings.tr(isEnglish, "حذف النسخة الاحتياطية", "Delete Backup"), fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    AppStrings.tr(
                        isEnglish,
                        "هل أنت متأكد من رغبتك في حذف ملف النسخة الاحتياطية (${b.filename})؟",
                        "Are you sure you want to delete backup file (${b.filename})?"
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        LocalDatabaseBackupManager.deleteBackup(b.file)
                        backupToDelete = null
                        refreshAllState()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(AppStrings.tr(isEnglish, "حذف", "Delete"))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { backupToDelete = null }) {
                    Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel"))
                }
            }
        )
    }
}

@Composable
private fun SetBackupPassphraseDialog(
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    var passphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = PrimaryGreen)
                Spacer(modifier = Modifier.width(8.dp))
                Text(AppStrings.tr(isEnglish, "تعيين كلمة مرور التشفير", "Set Encryption Passphrase"), fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = AppStrings.tr(
                        isEnglish,
                        "تُستخدم كلمة المرور لتشفير قاعدة البيانات بخوارزمية AES-256 قبل حفظها على الجهاز أو عند النسخ المجدول.",
                        "Used to encrypt your database with AES-256 before saving to device storage or during scheduled backups."
                    ),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.outline
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = {
                        passphrase = it
                        errorMsg = null
                    },
                    label = { Text(AppStrings.tr(isEnglish, "كلمة المرور (4 أحرف على الأقل)", "Passphrase (min 4 characters)")) },
                    singleLine = true,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(
                                imageVector = if (showPass) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = AppStrings.tr(isEnglish, "إظهار أو إخفاء", "Show or hide")
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("setup_passphrase_input")
                )
                OutlinedTextField(
                    value = confirmPassphrase,
                    onValueChange = {
                        confirmPassphrase = it
                        errorMsg = null
                    },
                    label = { Text(AppStrings.tr(isEnglish, "تأكيد كلمة المرور", "Confirm Passphrase")) },
                    singleLine = true,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("setup_confirm_passphrase_input")
                )
                if (errorMsg != null) {
                    Text(
                        text = errorMsg!!,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = passphrase.trim()
                    when {
                        trimmed.length < 4 -> errorMsg = AppStrings.tr(
                            isEnglish,
                            "يرجى إدخال كلمة مرور من 4 أحرف على الأقل",
                            "Please enter at least 4 characters"
                        )
                        trimmed != confirmPassphrase.trim() -> errorMsg = AppStrings.tr(
                            isEnglish,
                            "كلمتا المرور غير متطابقتين",
                            "Passphrases do not match"
                        )
                        else -> onSave(trimmed)
                    }
                },
                modifier = Modifier.testTag("save_passphrase_btn")
            ) {
                Text(AppStrings.tr(isEnglish, "حفظ وتفعيل", "Save & Enable"))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel"))
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BackupCardItem(
    backup: BackupFileInfo,
    dateFormat: SimpleDateFormat,
    sizeFormat: DecimalFormat,
    onRestore: () -> Unit,
    onSaveToDevice: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val originColor = when {
        backup.isScheduled -> Color(0xFF7B1FA2)
        backup.isAuto -> PrimaryGreen
        else -> Color(0xFF1976D2)
    }
    val originLabel = when {
        backup.isScheduled -> AppStrings.tr(isEnglish, "مجدول", "Scheduled")
        backup.isAuto -> AppStrings.tr(isEnglish, "تلقائي", "Auto")
        else -> AppStrings.tr(isEnglish, "يدوي", "Manual")
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(originColor.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when {
                            backup.isEncrypted -> Icons.Default.Lock
                            backup.isScheduled -> Icons.Default.Schedule
                            backup.isAuto -> Icons.Default.CloudDownload
                            else -> Icons.Default.Save
                        },
                        contentDescription = null,
                        tint = originColor,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = dateFormat.format(Date(backup.timestamp)),
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Surface(
                            color = originColor.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = originLabel,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                color = originColor,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = if (backup.format == BackupFormat.ROOM_DB) "Room DB" else "JSON",
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                        if (backup.isEncrypted) {
                            Surface(
                                color = PrimaryGreen.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    text = AppStrings.tr(isEnglish, "مشفر AES-256", "AES-256 Encrypted"),
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PrimaryGreen,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = AppStrings.tr(
                            isEnglish,
                            "${backup.transactionCount} حركة • ${backup.partyCount} طرف • ${sizeFormat.format(backup.sizeBytes / 1024.0)} KB",
                            "${backup.transactionCount} txns • ${backup.partyCount} parties • ${sizeFormat.format(backup.sizeBytes / 1024.0)} KB"
                        ),
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                OutlinedButton(
                    onClick = onRestore,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(AppStrings.tr(isEnglish, "استعادة", "Restore"), fontSize = 10.sp)
                }

                IconButton(onClick = onSaveToDevice) {
                    Icon(
                        Icons.Default.Download,
                        contentDescription = AppStrings.tr(isEnglish, "حفظ في ذاكرة الجهاز", "Save to device storage"),
                        tint = PrimaryGreen,
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(onClick = onShare) {
                    Icon(
                        Icons.Default.Share,
                        contentDescription = AppStrings.tr(isEnglish, "مشاركة", "Share"),
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = AppStrings.tr(isEnglish, "حذف", "Delete"),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

private fun backupFormatLabel(format: BackupFormat, isEnglish: Boolean): String = if (!isEnglish) {
    format.labelAr
} else {
    when (format) {
        BackupFormat.ROOM_DB -> "Room DB (.db)"
        BackupFormat.JSON -> "JSON File"
    }
}

private fun scheduleIntervalLabel(interval: BackupScheduleInterval, isEnglish: Boolean): String = if (!isEnglish) {
    interval.labelAr
} else {
    when (interval) {
        BackupScheduleInterval.EVERY_12_HOURS -> "Every 12 Hours"
        BackupScheduleInterval.DAILY -> "Daily"
        BackupScheduleInterval.EVERY_3_DAYS -> "Every 3 Days"
        BackupScheduleInterval.WEEKLY -> "Weekly"
    }
}

private fun formatScheduleTime(hour24: Int, minute: Int, isEnglish: Boolean): String {
    val isPm = hour24 >= 12
    val hour12 = when {
        hour24 == 0 -> 12
        hour24 > 12 -> hour24 - 12
        else -> hour24
    }
    val period = if (isEnglish) {
        if (isPm) "PM" else "AM"
    } else {
        if (isPm) "م" else "ص"
    }
    return String.format(Locale.ENGLISH, "%02d:%02d %s", hour12, minute, period)
}

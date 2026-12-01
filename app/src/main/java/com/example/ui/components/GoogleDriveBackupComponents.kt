package com.example.ui.components

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.backup.BackupCryptoManager
import com.example.data.backup.BackupFormat
import com.example.data.backup.CloudBackupFileInfo
import com.example.data.backup.DriveAccountHint
import com.example.data.backup.DriveAuthOutcome
import com.example.data.backup.DriveSyncStatusMonitor
import com.example.data.backup.GoogleDriveAuthHelper
import com.example.data.backup.GoogleDriveBackupConfig
import com.example.data.backup.GoogleDriveBackupManager
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import com.example.ui.viewmodel.AccountingViewModel
import kotlinx.coroutines.launch
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date

private enum class PendingDriveAction {
    CONNECT,
    REFRESH_LIST,
    UPLOAD_NOW,
    RESTORE_FILE,
    DELETE_FILE
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoogleDriveBackupCard(
    viewModel: AccountingViewModel,
    selectedFormat: BackupFormat,
    isEncryptionEnabled: Boolean,
    hasSavedPassphrase: Boolean,
    dateFormat: SimpleDateFormat,
    sizeFormat: DecimalFormat,
    refreshNonce: Int,
    onRequestPassphraseSetup: (onPassphraseReady: () -> Unit) -> Unit,
    onLocalBackupsChanged: () -> Unit,
    onSaveViaSystemPicker: () -> Unit = {}
) {
    val isEnglish = LocalIsEnglish.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val syncSnapshot by viewModel.driveSyncStatus.collectAsStateWithLifecycle()

    var driveConfig by remember { mutableStateOf(GoogleDriveBackupManager.getConfig(context)) }
    var cloudBackups by remember { mutableStateOf<List<CloudBackupFileInfo>>(emptyList()) }
    var isBusy by remember { mutableStateOf(false) }
    var authStatusMessage by remember { mutableStateOf<String?>(null) }
    var driveErrorMessage by remember { mutableStateOf<String?>(null) }
    var lastAccountHint by remember { mutableStateOf(DriveAccountHint()) }
    var lastAttemptedAction by remember { mutableStateOf(PendingDriveAction.CONNECT) }

    var pendingAction by remember { mutableStateOf<PendingDriveAction?>(null) }
    var pendingCloudRestore by remember { mutableStateOf<CloudBackupFileInfo?>(null) }
    var pendingCloudRestorePass by remember { mutableStateOf("") }
    var pendingCloudDelete by remember { mutableStateOf<CloudBackupFileInfo?>(null) }

    var cloudBackupToRestore by remember { mutableStateOf<CloudBackupFileInfo?>(null) }
    var cloudRestorePassphrase by remember { mutableStateOf("") }
    var cloudRestoreError by remember { mutableStateOf<String?>(null) }

    var cloudBackupToDelete by remember { mutableStateOf<CloudBackupFileInfo?>(null) }
    var showDisconnectConfirm by remember { mutableStateOf(false) }

    suspend fun runWithToken(token: String, action: PendingDriveAction) {
        when (action) {
            PendingDriveAction.CONNECT -> {
                val res = GoogleDriveBackupManager.completeDriveConnection(
                    context = context,
                    accessToken = token,
                    isEnglish = isEnglish,
                    accountHint = lastAccountHint
                )
                driveConfig = GoogleDriveBackupManager.getConfig(context)
                if (res.isSuccess) {
                    driveErrorMessage = null
                    val listRes = GoogleDriveBackupManager.listCloudBackups(context, token)
                    cloudBackups = listRes.getOrDefault(emptyList())
                    Toast.makeText(
                        context,
                        AppStrings.tr(isEnglish, "تم ربط حساب Google Drive بنجاح ✓", "Google Drive connected successfully ✓"),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    val err = res.exceptionOrNull()?.localizedMessage ?: AppStrings.tr(
                        isEnglish,
                        "تعذر ربط Google Drive",
                        "Failed to connect Google Drive"
                    )
                    driveErrorMessage = err
                }
            }
            PendingDriveAction.REFRESH_LIST -> {
                val listRes = GoogleDriveBackupManager.listCloudBackups(context, token)
                if (listRes.isSuccess) {
                    driveErrorMessage = null
                    cloudBackups = listRes.getOrDefault(emptyList())
                } else {
                    driveErrorMessage = listRes.exceptionOrNull()?.localizedMessage ?: AppStrings.tr(
                        isEnglish,
                        "تعذر تحديث قائمة Drive",
                        "Failed to load Drive backups"
                    )
                }
                driveConfig = GoogleDriveBackupManager.getConfig(context)
            }
            PendingDriveAction.UPLOAD_NOW -> {
                val pass = BackupCryptoManager.getSavedPassphrase(context)
                val shouldEncrypt = isEncryptionEnabled || driveConfig.encryptCloudBackups
                val res = GoogleDriveBackupManager.uploadFreshBackupToDrive(
                    context = context,
                    repository = viewModel.repository,
                    accessToken = token,
                    format = selectedFormat,
                    encrypt = shouldEncrypt,
                    passphrase = pass,
                    isAuto = false,
                    isScheduled = false,
                    isEnglish = isEnglish
                )
                driveConfig = GoogleDriveBackupManager.getConfig(context)
                if (res.isSuccess) {
                    driveErrorMessage = null
                    val listRes = GoogleDriveBackupManager.listCloudBackups(context, token)
                    if (listRes.isSuccess) {
                        cloudBackups = listRes.getOrDefault(emptyList())
                    }
                    onLocalBackupsChanged()
                    Toast.makeText(
                        context,
                        AppStrings.tr(
                            isEnglish,
                            "تم إنشاء النسخة المشفرة ورفعها إلى Google Drive ✓",
                            "Encrypted backup created & uploaded to Google Drive ✓"
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    driveErrorMessage = res.exceptionOrNull()?.localizedMessage ?: AppStrings.tr(
                        isEnglish,
                        "فشل الرفع إلى Google Drive",
                        "Google Drive upload failed"
                    )
                }
            }
            PendingDriveAction.RESTORE_FILE -> {
                val target = pendingCloudRestore ?: return
                val res = GoogleDriveBackupManager.restoreFromCloudBackup(
                    context = context,
                    repository = viewModel.repository,
                    accessToken = token,
                    fileId = target.fileId,
                    passphrase = if (target.isEncrypted) pendingCloudRestorePass else null
                )
                if (res.isSuccess) {
                    driveErrorMessage = null
                    viewModel.refreshFinancialStatements()
                    cloudBackupToRestore = null
                    cloudRestoreError = null
                    pendingCloudRestore = null
                    onLocalBackupsChanged()
                    Toast.makeText(
                        context,
                        res.getOrNull() ?: AppStrings.tr(isEnglish, "تمت الاستعادة من Google Drive بنجاح ✓", "Restored from Google Drive ✓"),
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    cloudRestoreError = res.exceptionOrNull()?.localizedMessage ?: AppStrings.tr(
                        isEnglish,
                        "فشل استعادة النسخة السحابية",
                        "Failed to restore cloud backup"
                    )
                }
            }
            PendingDriveAction.DELETE_FILE -> {
                val target = pendingCloudDelete ?: return
                val res = GoogleDriveBackupManager.deleteCloudBackup(token, target.fileId)
                pendingCloudDelete = null
                if (res.isSuccess) {
                    driveErrorMessage = null
                    cloudBackups = cloudBackups.filterNot { it.fileId == target.fileId }
                    Toast.makeText(
                        context,
                        AppStrings.tr(isEnglish, "تم حذف النسخة من Google Drive", "Cloud backup deleted"),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    driveErrorMessage = res.exceptionOrNull()?.localizedMessage ?: AppStrings.tr(
                        isEnglish,
                        "تعذر الحذف من Drive",
                        "Drive delete failed"
                    )
                }
            }
        }
    }

    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val action = pendingAction ?: PendingDriveAction.CONNECT
        pendingAction = null
        scope.launch {
            isBusy = true
            authStatusMessage = AppStrings.tr(
                isEnglish,
                "جاري التحقق من صلاحية Google Drive...",
                "Verifying Google Drive authorization..."
            )
            val tokenRes = GoogleDriveAuthHelper.extractAccessTokenFromResult(
                context = context,
                resultCode = result.resultCode,
                resultData = result.data,
                isEnglish = isEnglish
            )
            if (tokenRes.isSuccess) {
                runWithToken(tokenRes.getOrThrow(), action)
            } else {
                driveErrorMessage = tokenRes.exceptionOrNull()?.localizedMessage ?: AppStrings.tr(
                    isEnglish,
                    "لم يتم منح صلاحية Google Drive",
                    "Google Drive permission was not granted"
                )
            }
            authStatusMessage = null
            isBusy = false
        }
    }

    fun executeDriveAction(action: PendingDriveAction, forceAccountPicker: Boolean = false) {
        scope.launch {
            lastAttemptedAction = action
            driveErrorMessage = null
            isBusy = true
            authStatusMessage = if (action == PendingDriveAction.CONNECT || forceAccountPicker) {
                AppStrings.tr(isEnglish, "جاري اختيار الحساب وتفويض Google Drive...", "Selecting account & authorizing Google Drive...")
            } else {
                AppStrings.tr(isEnglish, "جاري الاتصال بـ Google Drive...", "Connecting to Google Drive...")
            }
            val outcome = if (action == PendingDriveAction.CONNECT || forceAccountPicker) {
                GoogleDriveAuthHelper.signInAndAuthorize(
                    context = context,
                    isEnglish = isEnglish,
                    forceAccountPicker = forceAccountPicker
                )
            } else {
                GoogleDriveAuthHelper.authorize(
                    context = context,
                    isEnglish = isEnglish,
                    accountHint = lastAccountHint
                )
            }
            when (outcome) {
                is DriveAuthOutcome.Authorized -> {
                    lastAccountHint = outcome.accountHint
                    runWithToken(outcome.accessToken, action)
                    authStatusMessage = null
                    isBusy = false
                }
                is DriveAuthOutcome.NeedsResolution -> {
                    lastAccountHint = outcome.accountHint
                    pendingAction = action
                    authStatusMessage = null
                    isBusy = false
                    consentLauncher.launch(IntentSenderRequest.Builder(outcome.pendingIntent.intentSender).build())
                }
                is DriveAuthOutcome.Error -> {
                    authStatusMessage = null
                    isBusy = false
                    driveErrorMessage = outcome.message
                }
            }
        }
    }

    LaunchedEffect(refreshNonce) {
        driveConfig = GoogleDriveBackupManager.getConfig(context)
        DriveSyncStatusMonitor.refresh(context)
        if (driveConfig.isConnected) {
            val silentToken = GoogleDriveAuthHelper.authorizeSilentToken(context)
            if (!silentToken.isNullOrBlank()) {
                val res = GoogleDriveBackupManager.listCloudBackups(context, silentToken)
                if (res.isSuccess) {
                    cloudBackups = res.getOrDefault(emptyList())
                }
            }
        } else {
            cloudBackups = emptyList()
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("google_drive_backup_card"),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (driveConfig.isConnected) {
                PrimaryGreen.copy(alpha = 0.08f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            }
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(
                                if (driveConfig.isConnected) PrimaryGreen.copy(alpha = 0.16f)
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (driveConfig.isConnected) Icons.Default.CloudDone else Icons.Default.CloudUpload,
                            contentDescription = null,
                            tint = if (driveConfig.isConnected) PrimaryGreen else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = AppStrings.tr(isEnglish, "النسخ السحابي عبر Google Drive", "Google Drive Cloud Backup"),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        val connectedAccountLabel = listOf(driveConfig.accountName, driveConfig.accountEmail)
                            .filter { it.isNotBlank() }
                            .distinct()
                            .joinToString(" • ")
                        Text(
                            text = if (driveConfig.isConnected) {
                                connectedAccountLabel.ifBlank {
                                    AppStrings.tr(isEnglish, "حساب Google مرتبط بنجاح", "Google Account linked")
                                }
                            } else {
                                AppStrings.tr(
                                    isEnglish,
                                    "خيار إضافي لحفظ نسخة مشفرة سحابياً بجانب النسخ المحلي",
                                    "Optional encrypted cloud backup alongside local storage"
                                )
                            },
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }

                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Surface(
                        color = if (driveConfig.isConnected) MoneyIncomeGreen.copy(alpha = 0.14f)
                        else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = if (driveConfig.isConnected) {
                                AppStrings.tr(isEnglish, "متصل", "Connected")
                            } else {
                                AppStrings.tr(isEnglish, "غير مرتبط", "Not Linked")
                            },
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (driveConfig.isConnected) MoneyIncomeGreen else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            RoomDriveSyncDetailsCard(
                snapshot = syncSnapshot,
                dateFormat = dateFormat
            )

            if (isBusy && !authStatusMessage.isNullOrBlank()) {
                Text(
                    text = authStatusMessage!!,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("gdrive_status_text")
                )
            }

            AnimatedVisibility(visible = !driveErrorMessage.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gdrive_error_banner")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = AppStrings.tr(isEnglish, "خطأ الاتصال بـ Google Drive", "Google Drive connection error"),
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(18.dp)
                            )
                            Text(
                                text = driveErrorMessage.orEmpty(),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { driveErrorMessage = null },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = AppStrings.tr(isEnglish, "إغلاق التنبيه", "Dismiss error"),
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        val cloudProjectId = remember(context) { GoogleDriveAuthHelper.resolveCloudProjectId(context) }
                        if (!cloudProjectId.isNullOrBlank()) {
                            Text(
                                text = AppStrings.tr(
                                    isEnglish,
                                    "تلميح الإعداد: مشروع السحابة ($cloudProjectId) ← Google Auth Platform ← Audience ← أضف بريدك في Test users لتجاوز خطأ access_denied.",
                                    "Setup tip: Cloud project ($cloudProjectId) → Google Auth Platform → Audience → add your email under Test users to resolve access_denied."
                                ),
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedButton(
                                onClick = { executeDriveAction(lastAttemptedAction, forceAccountPicker = false) },
                                enabled = !isBusy,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("gdrive_retry_btn"),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(AppStrings.tr(isEnglish, "إعادة المحاولة", "Retry"), fontSize = 11.sp)
                            }

                            OutlinedButton(
                                onClick = { executeDriveAction(PendingDriveAction.CONNECT, forceAccountPicker = true) },
                                enabled = !isBusy,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("gdrive_switch_account_btn"),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(AppStrings.tr(isEnglish, "اختيار حساب آخر", "Switch Account"), fontSize = 11.sp)
                            }

                            OutlinedButton(
                                onClick = onSaveViaSystemPicker,
                                enabled = !isBusy,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("gdrive_system_picker_fallback_btn"),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    AppStrings.tr(
                                        isEnglish,
                                        "حفظ في Drive عبر مستكشف النظام",
                                        "Save via System Drive Picker"
                                    ),
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }

            if (!driveConfig.isConnected) {
                Text(
                    text = AppStrings.tr(
                        isEnglish,
                        "يتم إنشاء مجلد خاص (${com.example.data.backup.GoogleDriveRestClient.BACKUP_FOLDER_NAME}) في حسابك وتشفير قاعدة البيانات بـ AES-256 قبل الرفع.",
                        "Creates a dedicated folder (${com.example.data.backup.GoogleDriveRestClient.BACKUP_FOLDER_NAME}) on your Drive with AES-256 encryption before upload."
                    ),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = { executeDriveAction(PendingDriveAction.CONNECT) },
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("connect_gdrive_btn"),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(AppStrings.tr(isEnglish, "ربط حساب Google Drive", "Connect Google Drive"), fontSize = 12.sp)
                }

                OutlinedButton(
                    onClick = onSaveViaSystemPicker,
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("connect_gdrive_system_picker_btn"),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        AppStrings.tr(
                            isEnglish,
                            "حفظ لـ Google Drive عبر مستكشف الجهاز (بديل فوري)",
                            "Save to Google Drive via System Picker (Instant Alternative)"
                        ),
                        fontSize = 11.sp
                    )
                }
            } else {
                HorizontalDivider()

                // Auto-sync Drive switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = AppStrings.tr(isEnglish, "المزامنة التلقائية مع Drive", "Auto-sync to Google Drive"),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp
                        )
                        Text(
                            text = AppStrings.tr(
                                isEnglish,
                                "رفع النسخ التلقائية والمجدولة تلقائياً بجانب النسخ المحلي",
                                "Automatically upload auto & scheduled backups alongside local copies"
                            ),
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                    Switch(
                        checked = driveConfig.autoUploadEnabled,
                        onCheckedChange = { enabled ->
                            GoogleDriveBackupManager.setAutoUploadEnabled(context, enabled)
                            driveConfig = GoogleDriveBackupManager.getConfig(context)
                        },
                        modifier = Modifier.testTag("gdrive_auto_sync_switch")
                    )
                }

                // Cloud AES-256 encryption switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = if (driveConfig.encryptCloudBackups) PrimaryGreen else MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = AppStrings.tr(isEnglish, "تشفير سحابي AES-256 قبل الرفع", "AES-256 Encrypt Cloud Uploads"),
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp
                            )
                        }
                        Text(
                            text = if (driveConfig.encryptCloudBackups && !hasSavedPassphrase && !BackupCryptoManager.hasSavedPassphrase(context)) {
                                AppStrings.tr(isEnglish, "يتطلب تعيين كلمة مرور التشفير", "Requires setting an encryption passphrase")
                            } else {
                                AppStrings.tr(
                                    isEnglish,
                                    "تشفير النسخة على الجهاز قبل إرسالها إلى Google Drive",
                                    "Encrypted locally on-device before leaving to Google Drive"
                                )
                            },
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                    Switch(
                        checked = driveConfig.encryptCloudBackups,
                        onCheckedChange = { enabled ->
                            if (enabled && !BackupCryptoManager.hasSavedPassphrase(context)) {
                                onRequestPassphraseSetup {
                                    GoogleDriveBackupManager.setEncryptCloudBackups(context, true)
                                    driveConfig = GoogleDriveBackupManager.getConfig(context)
                                }
                            } else {
                                GoogleDriveBackupManager.setEncryptCloudBackups(context, enabled)
                                driveConfig = GoogleDriveBackupManager.getConfig(context)
                            }
                        },
                        modifier = Modifier.testTag("gdrive_encrypt_switch")
                    )
                }

                if (driveConfig.lastSyncTimestamp > 0L) {
                    Text(
                        text = AppStrings.tr(
                            isEnglish,
                            "آخر مزامنة (${dateFormat.format(Date(driveConfig.lastSyncTimestamp))}): ${driveConfig.lastSyncMessage}",
                            "Last sync (${dateFormat.format(Date(driveConfig.lastSyncTimestamp))}): ${driveConfig.lastSyncMessage}"
                        ),
                        fontSize = 10.sp,
                        color = if (driveConfig.lastSyncSuccess) PrimaryGreen else MaterialTheme.colorScheme.error
                    )
                }

                // Drive actions
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = {
                            val needsPass = (driveConfig.encryptCloudBackups || isEncryptionEnabled) &&
                                !BackupCryptoManager.hasSavedPassphrase(context)
                            if (needsPass) {
                                onRequestPassphraseSetup {
                                    executeDriveAction(PendingDriveAction.UPLOAD_NOW)
                                }
                            } else {
                                executeDriveAction(PendingDriveAction.UPLOAD_NOW)
                            }
                        },
                        enabled = !isBusy,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("gdrive_upload_now_btn"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(AppStrings.tr(isEnglish, "رفع نسخة لـ Drive", "Upload to Drive"), fontSize = 11.sp)
                    }

                    OutlinedButton(
                        onClick = { executeDriveAction(PendingDriveAction.REFRESH_LIST) },
                        enabled = !isBusy,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("gdrive_refresh_list_btn"),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = AppStrings.tr(isEnglish, "تحديث سحابة Drive", "Refresh Drive list"),
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    OutlinedButton(
                        onClick = { executeDriveAction(PendingDriveAction.CONNECT, forceAccountPicker = true) },
                        enabled = !isBusy,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("gdrive_switch_account_connected_btn"),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            Icons.Default.SwapHoriz,
                            contentDescription = AppStrings.tr(isEnglish, "تغيير حساب Google", "Switch Google account"),
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    OutlinedButton(
                        onClick = { showDisconnectConfirm = true },
                        enabled = !isBusy,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("gdrive_disconnect_btn"),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            Icons.Default.LinkOff,
                            contentDescription = AppStrings.tr(isEnglish, "فصل Google Drive", "Disconnect Google Drive"),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                // Cloud backups list inside Google Drive card
                AnimatedVisibility(visible = cloudBackups.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        HorizontalDivider()
                        Text(
                            text = AppStrings.tr(
                                isEnglish,
                                "النسخ المحفوظة في Google Drive (${cloudBackups.size}):",
                                "Google Drive Backups (${cloudBackups.size}):"
                            ),
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                        cloudBackups.take(8).forEach { cloudFile ->
                            CloudBackupCardRow(
                                backup = cloudFile,
                                dateFormat = dateFormat,
                                sizeFormat = sizeFormat,
                                onRestore = {
                                    cloudRestorePassphrase = if (cloudFile.isEncrypted) {
                                        BackupCryptoManager.getSavedPassphrase(context) ?: ""
                                    } else ""
                                    cloudRestoreError = null
                                    cloudBackupToRestore = cloudFile
                                },
                                onDelete = { cloudBackupToDelete = cloudFile }
                            )
                        }
                    }
                }
            }
        }
    }

    // Restore from Google Drive dialog
    if (cloudBackupToRestore != null) {
        val cb = cloudBackupToRestore!!
        var showPass by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = {
                cloudBackupToRestore = null
                cloudRestoreError = null
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CloudDownload, contentDescription = null, tint = PrimaryGreen)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        AppStrings.tr(isEnglish, "استعادة من Google Drive", "Restore from Google Drive"),
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        AppStrings.tr(
                            isEnglish,
                            "سيتم تنزيل النسخة السحابية واستبدال البيانات الحالية بمحتواها:",
                            "This will download the cloud backup and replace current app data:"
                        ),
                        fontSize = 11.5.sp
                    )
                    Text(
                        text = "${cb.filename}\n${dateFormat.format(Date(cb.timestamp))}",
                        fontWeight = FontWeight.Bold,
                        color = PrimaryGreen,
                        fontSize = 11.sp
                    )
                    if (cb.isEncrypted) {
                        OutlinedTextField(
                            value = cloudRestorePassphrase,
                            onValueChange = {
                                cloudRestorePassphrase = it
                                cloudRestoreError = null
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
                            isError = cloudRestoreError != null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("cloud_restore_passphrase_input")
                        )
                    }
                    if (cloudRestoreError != null) {
                        Text(
                            text = cloudRestoreError!!,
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
                        pendingCloudRestore = cb
                        pendingCloudRestorePass = cloudRestorePassphrase
                        executeDriveAction(PendingDriveAction.RESTORE_FILE)
                    },
                    enabled = !isBusy,
                    modifier = Modifier.testTag("confirm_cloud_restore_btn")
                ) {
                    Text(AppStrings.tr(isEnglish, "تنزيل واستعادة", "Download & Restore"))
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        cloudBackupToRestore = null
                        cloudRestoreError = null
                    }
                ) {
                    Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel"))
                }
            }
        )
    }

    // Delete cloud backup confirmation
    if (cloudBackupToDelete != null) {
        val cb = cloudBackupToDelete!!
        AlertDialog(
            onDismissRequest = { cloudBackupToDelete = null },
            title = { Text(AppStrings.tr(isEnglish, "حذف نسخة Google Drive", "Delete Drive Backup"), fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    AppStrings.tr(
                        isEnglish,
                        "هل تريد حذف (${cb.filename}) من Google Drive؟ لن تتأثر النسخ المحلية.",
                        "Delete (${cb.filename}) from Google Drive? Local backups remain untouched."
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingCloudDelete = cb
                        cloudBackupToDelete = null
                        executeDriveAction(PendingDriveAction.DELETE_FILE)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(AppStrings.tr(isEnglish, "حذف", "Delete"))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { cloudBackupToDelete = null }) {
                    Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel"))
                }
            }
        )
    }

    // Disconnect Google Drive confirmation
    if (showDisconnectConfirm) {
        AlertDialog(
            onDismissRequest = { showDisconnectConfirm = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(AppStrings.tr(isEnglish, "فصل Google Drive", "Disconnect Google Drive"), fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Text(
                    AppStrings.tr(
                        isEnglish,
                        "سيتم إيقاف المزامنة السحابية مع بقاء كافة النسخ المحلية والملفات السابقة في Drive آمنة.",
                        "Cloud auto-sync will stop. Existing local backups and previously uploaded Drive files remain safe."
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisconnectConfirm = false
                        scope.launch {
                            isBusy = true
                            GoogleDriveBackupManager.disconnect(context)
                            driveConfig = GoogleDriveBackupManager.getConfig(context)
                            cloudBackups = emptyList()
                            isBusy = false
                            Toast.makeText(
                                context,
                                AppStrings.tr(isEnglish, "تم فصل حساب Google Drive", "Google Drive disconnected"),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(AppStrings.tr(isEnglish, "فصل الحساب", "Disconnect"))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showDisconnectConfirm = false }) {
                    Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel"))
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CloudBackupCardRow(
    backup: CloudBackupFileInfo,
    dateFormat: SimpleDateFormat,
    sizeFormat: DecimalFormat,
    onRestore: () -> Unit,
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = if (backup.timestamp > 0L) dateFormat.format(Date(backup.timestamp)) else backup.filename,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Surface(color = originColor.copy(alpha = 0.14f), shape = RoundedCornerShape(4.dp)) {
                        Text(
                            text = originLabel,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            color = originColor,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(4.dp)) {
                        Text(
                            text = if (backup.format == BackupFormat.ROOM_DB) "Room DB" else "JSON",
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                    if (backup.isEncrypted) {
                        Surface(color = PrimaryGreen.copy(alpha = 0.14f), shape = RoundedCornerShape(4.dp)) {
                            Text(
                                text = AppStrings.tr(isEnglish, "مشفر AES-256", "AES-256"),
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
                        "${backup.transactionCount} حركة • ${sizeFormat.format(backup.sizeBytes / 1024.0)} KB",
                        "${backup.transactionCount} txns • ${sizeFormat.format(backup.sizeBytes / 1024.0)} KB"
                    ),
                    fontSize = 9.5.sp,
                    color = MaterialTheme.colorScheme.outline
                )
            }

            OutlinedButton(
                onClick = onRestore,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.testTag("restore_cloud_backup_btn")
            ) {
                Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(3.dp))
                Text(AppStrings.tr(isEnglish, "استعادة", "Restore"), fontSize = 10.sp)
            }

            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = AppStrings.tr(isEnglish, "حذف من Google Drive", "Delete from Google Drive"),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

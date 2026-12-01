package com.example.data.backup

import android.content.Context
import com.example.data.repository.AccountingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

internal data class DriveUploadMetadata(
    val format: BackupFormat,
    val isEncrypted: Boolean,
    val isAuto: Boolean,
    val isScheduled: Boolean,
    val timestamp: Long,
    val transactionCount: Int,
    val cashBoxCount: Int,
    val partyCount: Int
)

internal class GoogleDriveRestClient(
    private val httpClient: OkHttpClient = defaultHttpClient,
    private val apiBaseUrl: String = DEFAULT_API_BASE_URL,
    private val uploadBaseUrl: String = DEFAULT_UPLOAD_BASE_URL
) {
    companion object {
        const val DEFAULT_API_BASE_URL = "https://www.googleapis.com/drive/v3"
        const val DEFAULT_UPLOAD_BASE_URL = "https://www.googleapis.com/upload/drive/v3"
        const val BACKUP_FOLDER_NAME = "Smart Accountant Backups"
        const val FOLDER_MIME_TYPE = "application/vnd.google-apps.folder"
        const val MAX_DOWNLOAD_BYTES = 100L * 1024L * 1024L

        private val defaultHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(25, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .build()
        }
    }

    private fun escapeDriveQueryLiteral(value: String): String {
        return value.replace("\\", "\\\\").replace("'", "\\'")
    }

    private fun encodeParam(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun parseRfc3339Millis(raw: String): Long {
        if (raw.isBlank()) return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'"
        )
        for (pattern in patterns) {
            try {
                val fmt = SimpleDateFormat(pattern, Locale.ENGLISH).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = fmt.parse(raw)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return 0L
    }

    internal fun parseGoogleApiError(bodyStr: String, statusCode: Int, fallback: String): String {
        val parsed = try {
            val root = JSONObject(bodyStr)
            val errObj = root.optJSONObject("error")
            val message = errObj?.optString("message", "").orEmpty().trim()
            val errorsArr = errObj?.optJSONArray("errors")
            val reason = if (errorsArr != null && errorsArr.length() > 0) {
                errorsArr.optJSONObject(0)?.optString("reason", "").orEmpty().trim()
            } else {
                ""
            }
            message to reason
        } catch (_: Exception) {
            "" to ""
        }
        val apiMessage = parsed.first
        val reason = parsed.second

        return when {
            statusCode == 401 -> {
                "Google Drive session expired or unauthorized (401). Please reconnect or switch account."
            }
            statusCode == 403 && (reason.equals("accessNotConfigured", ignoreCase = true) ||
                apiMessage.contains("has not been used", ignoreCase = true) ||
                apiMessage.contains("is disabled", ignoreCase = true)) -> {
                "Google Drive API is not enabled on the Google Cloud project (403 accessNotConfigured)."
            }
            statusCode == 403 && (reason.contains("Quota", ignoreCase = true) ||
                apiMessage.contains("quota", ignoreCase = true)) -> {
                "Google Drive storage or rate quota exceeded (403). Please try again later."
            }
            apiMessage.isNotBlank() && reason.isNotBlank() -> {
                "$fallback ($statusCode • $reason): $apiMessage"
            }
            apiMessage.isNotBlank() -> {
                "$fallback ($statusCode): $apiMessage"
            }
            else -> "$fallback ($statusCode)"
        }
    }

    fun fetchUserInfo(accessToken: String): Result<Pair<String, String>> {
        val url = "$apiBaseUrl/about?fields=${encodeParam("user(displayName,emailAddress)")}"
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        return try {
            httpClient.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return Result.failure(IllegalStateException(parseGoogleApiError(bodyStr, resp.code, "Drive user query failed")))
                }
                val userObj = JSONObject(bodyStr).optJSONObject("user")
                    ?: return Result.failure(IllegalStateException("Missing user info in Drive response"))
                val name = userObj.optString("displayName", "")
                val email = userObj.optString("emailAddress", "")
                Result.success(name to email)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun findOrCreateBackupFolder(accessToken: String): Result<String> {
        val safeName = escapeDriveQueryLiteral(BACKUP_FOLDER_NAME)
        val query = "name='$safeName' and mimeType='$FOLDER_MIME_TYPE' and trashed=false"
        val findUrl = "$apiBaseUrl/files?q=${encodeParam(query)}&spaces=drive&fields=${encodeParam("files(id,name)")}&pageSize=5"

        val findReq = Request.Builder()
            .url(findUrl)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        try {
            httpClient.newCall(findReq).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return Result.failure(IllegalStateException(parseGoogleApiError(bodyStr, resp.code, "Drive folder lookup failed")))
                }
                val files = JSONObject(bodyStr).optJSONArray("files")
                if (files != null && files.length() > 0) {
                    val existingId = files.optJSONObject(0)?.optString("id").orEmpty()
                    if (existingId.isNotBlank()) return Result.success(existingId)
                }
            }
        } catch (e: Exception) {
            return Result.failure(e)
        }

        val createMeta = JSONObject().apply {
            put("name", BACKUP_FOLDER_NAME)
            put("mimeType", FOLDER_MIME_TYPE)
            put("description", "Smart Accountant encrypted & automated database backups")
        }.toString()

        val createReq = Request.Builder()
            .url("$apiBaseUrl/files?fields=id,name")
            .header("Authorization", "Bearer $accessToken")
            .post(createMeta.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        return try {
            httpClient.newCall(createReq).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return Result.failure(IllegalStateException(parseGoogleApiError(bodyStr, resp.code, "Drive folder create failed")))
                }
                val newId = JSONObject(bodyStr).optString("id")
                if (newId.isBlank()) {
                    Result.failure(IllegalStateException("Drive returned empty folder id"))
                } else {
                    Result.success(newId)
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun uploadBackupBytes(
        accessToken: String,
        folderId: String,
        filename: String,
        bytes: ByteArray,
        metadata: DriveUploadMetadata
    ): Result<CloudBackupFileInfo> {
        val metaJson = JSONObject().apply {
            put("name", filename)
            if (folderId.isNotBlank()) {
                put("parents", org.json.JSONArray().put(folderId))
            }
            put("appProperties", JSONObject().apply {
                put("app", "SmartAccountant")
                put("format", metadata.format.name)
                put("isEncrypted", metadata.isEncrypted.toString())
                put("isAuto", metadata.isAuto.toString())
                put("isScheduled", metadata.isScheduled.toString())
                put("timestamp", metadata.timestamp.toString())
                put("txCount", metadata.transactionCount.toString())
                put("boxCount", metadata.cashBoxCount.toString())
                put("partyCount", metadata.partyCount.toString())
            })
        }.toString()

        val contentMime = if (!metadata.isEncrypted && metadata.format == BackupFormat.JSON) {
            "application/json"
        } else {
            "application/octet-stream"
        }

        val multipartBody = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metaJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .addPart(bytes.toRequestBody(contentMime.toMediaType()))
            .build()

        val fields = encodeParam("id,name,size,modifiedTime,createdTime,appProperties,webViewLink")
        val uploadReq = Request.Builder()
            .url("$uploadBaseUrl/files?uploadType=multipart&fields=$fields")
            .header("Authorization", "Bearer $accessToken")
            .post(multipartBody)
            .build()

        return try {
            httpClient.newCall(uploadReq).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return Result.failure(IllegalStateException(parseGoogleApiError(bodyStr, resp.code, "Drive upload failed")))
                }
                val item = parseCloudFileJson(JSONObject(bodyStr), fallbackSize = bytes.size.toLong(), fallbackMeta = metadata)
                Result.success(item)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun listBackupFiles(accessToken: String, folderId: String): Result<List<CloudBackupFileInfo>> {
        val safeFolderId = escapeDriveQueryLiteral(folderId)
        val query = "'$safeFolderId' in parents and trashed=false and mimeType!='$FOLDER_MIME_TYPE'"
        val fields = encodeParam("files(id,name,size,modifiedTime,createdTime,appProperties,webViewLink)")
        val url = "$apiBaseUrl/files?q=${encodeParam(query)}&orderBy=${encodeParam("modifiedTime desc")}&pageSize=50&fields=$fields"

        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        return try {
            httpClient.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return Result.failure(IllegalStateException(parseGoogleApiError(bodyStr, resp.code, "Drive list failed")))
                }
                val arr = JSONObject(bodyStr).optJSONArray("files")
                val list = mutableListOf<CloudBackupFileInfo>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val name = obj.optString("name", "")
                        if (name.endsWith(".db") || name.endsWith(".db.enc") ||
                            name.endsWith(".json") || name.endsWith(".json.enc")
                        ) {
                            list.add(parseCloudFileJson(obj))
                        }
                    }
                }
                Result.success(list.sortedByDescending { it.timestamp })
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun downloadBackupBytes(accessToken: String, fileId: String): Result<ByteArray> {
        val encodedId = encodeParam(fileId)
        val req = Request.Builder()
            .url("$apiBaseUrl/files/$encodedId?alt=media")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        return try {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errBody = resp.body?.string().orEmpty()
                    return Result.failure(IllegalStateException(parseGoogleApiError(errBody, resp.code, "Drive download failed")))
                }
                val len = resp.body?.contentLength() ?: -1L
                if (len > MAX_DOWNLOAD_BYTES) {
                    return Result.failure(IllegalStateException("Cloud backup file exceeds maximum size limit"))
                }
                val bytes = resp.body?.bytes()
                    ?: return Result.failure(IllegalStateException("Empty Drive response"))
                if (bytes.size.toLong() > MAX_DOWNLOAD_BYTES) {
                    return Result.failure(IllegalStateException("Cloud backup file exceeds maximum size limit"))
                }
                Result.success(bytes)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun deleteFile(accessToken: String, fileId: String): Result<Unit> {
        val encodedId = encodeParam(fileId)
        val req = Request.Builder()
            .url("$apiBaseUrl/files/$encodedId")
            .header("Authorization", "Bearer $accessToken")
            .delete()
            .build()
        return try {
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful || resp.code == 404) {
                    Result.success(Unit)
                } else {
                    val errBody = resp.body?.string().orEmpty()
                    Result.failure(IllegalStateException(parseGoogleApiError(errBody, resp.code, "Drive delete failed")))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseCloudFileJson(
        obj: JSONObject,
        fallbackSize: Long = 0L,
        fallbackMeta: DriveUploadMetadata? = null
    ): CloudBackupFileInfo {
        val id = obj.optString("id", "")
        val name = obj.optString("name", "")
        val size = obj.optString("size", "").toLongOrNull() ?: fallbackSize
        val props = obj.optJSONObject("appProperties")

        val isEnc = props?.optString("isEncrypted")?.toBooleanStrictOrNull()
            ?: fallbackMeta?.isEncrypted
            ?: name.endsWith(".enc")

        val format = props?.optString("format")?.let { raw ->
            try { BackupFormat.valueOf(raw) } catch (_: Exception) { null }
        } ?: fallbackMeta?.format
            ?: if (name.contains(".json")) BackupFormat.JSON else BackupFormat.ROOM_DB

        val isSched = props?.optString("isScheduled")?.toBooleanStrictOrNull()
            ?: fallbackMeta?.isScheduled
            ?: name.startsWith("scheduled_backup_")
        val isAuto = isSched || (props?.optString("isAuto")?.toBooleanStrictOrNull()
            ?: fallbackMeta?.isAuto
            ?: name.startsWith("auto_backup_"))

        val ts = props?.optString("timestamp")?.toLongOrNull()
            ?: fallbackMeta?.timestamp
            ?: parseRfc3339Millis(obj.optString("modifiedTime", "").ifBlank { obj.optString("createdTime", "") })

        val txCount = props?.optString("txCount")?.toIntOrNull() ?: fallbackMeta?.transactionCount ?: 0
        val boxCount = props?.optString("boxCount")?.toIntOrNull() ?: fallbackMeta?.cashBoxCount ?: 0
        val partyCount = props?.optString("partyCount")?.toIntOrNull() ?: fallbackMeta?.partyCount ?: 0
        val link = obj.optString("webViewLink", "")

        return CloudBackupFileInfo(
            fileId = id,
            filename = name,
            timestamp = ts,
            sizeBytes = size,
            isAuto = isAuto,
            isScheduled = isSched,
            transactionCount = txCount,
            cashBoxCount = boxCount,
            partyCount = partyCount,
            isEncrypted = isEnc,
            format = format,
            webViewLink = link
        )
    }
}

/**
 * Manages Google Drive encrypted cloud backup preferences, upload/download/restore flows,
 * and automatic synchronization alongside local Room backups.
 */
object GoogleDriveBackupManager {

    private const val PREFS_NAME = "smart_accountant_gdrive_backup_prefs"
    private const val KEY_CONNECTED = "gdrive_connected"
    private const val KEY_ACCOUNT_EMAIL = "gdrive_account_email"
    private const val KEY_ACCOUNT_NAME = "gdrive_account_name"
    private const val KEY_FOLDER_ID = "gdrive_folder_id"
    private const val KEY_AUTO_UPLOAD = "gdrive_auto_upload"
    private const val KEY_ENCRYPT_CLOUD = "gdrive_encrypt_cloud"
    private const val KEY_LAST_SYNC_TIME = "gdrive_last_sync_time"
    private const val KEY_LAST_SYNC_SUCCESS = "gdrive_last_sync_success"
    private const val KEY_LAST_SYNC_MESSAGE = "gdrive_last_sync_message"
    private const val KEY_LAST_SYNC_FILENAME = "gdrive_last_sync_filename"

    private const val MAX_CLOUD_AUTO_RETENTION = 14
    private val restClient = GoogleDriveRestClient()

    fun getConfig(context: Context): GoogleDriveBackupConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return GoogleDriveBackupConfig(
            isConnected = prefs.getBoolean(KEY_CONNECTED, false),
            accountEmail = prefs.getString(KEY_ACCOUNT_EMAIL, "") ?: "",
            accountName = prefs.getString(KEY_ACCOUNT_NAME, "") ?: "",
            folderId = prefs.getString(KEY_FOLDER_ID, "") ?: "",
            autoUploadEnabled = prefs.getBoolean(KEY_AUTO_UPLOAD, true),
            encryptCloudBackups = prefs.getBoolean(KEY_ENCRYPT_CLOUD, true),
            lastSyncTimestamp = prefs.getLong(KEY_LAST_SYNC_TIME, 0L),
            lastSyncSuccess = prefs.getBoolean(KEY_LAST_SYNC_SUCCESS, true),
            lastSyncMessage = prefs.getString(KEY_LAST_SYNC_MESSAGE, "") ?: "",
            lastSyncedFilename = prefs.getString(KEY_LAST_SYNC_FILENAME, "") ?: ""
        )
    }

    fun isConnectedAndAutoSyncEnabled(context: Context): Boolean {
        val cfg = getConfig(context)
        return cfg.isConnected && cfg.autoUploadEnabled
    }

    fun setAutoUploadEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_UPLOAD, enabled)
            .apply()
        DriveSyncStatusMonitor.refresh(context)
    }

    fun setEncryptCloudBackups(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENCRYPT_CLOUD, enabled)
            .apply()
        DriveSyncStatusMonitor.refresh(context)
    }

    internal fun saveConnectedState(
        context: Context,
        email: String,
        name: String,
        folderId: String
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_CONNECTED, true)
            .putString(KEY_ACCOUNT_EMAIL, email)
            .putString(KEY_ACCOUNT_NAME, name)
            .putString(KEY_FOLDER_ID, folderId)
            .apply()
        DriveSyncStatusMonitor.refresh(context)
    }

    fun recordSyncOutcome(
        context: Context,
        timestamp: Long,
        success: Boolean,
        message: String,
        filename: String = ""
    ) {
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_SYNC_TIME, timestamp)
            .putBoolean(KEY_LAST_SYNC_SUCCESS, success)
            .putString(KEY_LAST_SYNC_MESSAGE, message)
        if (filename.isNotBlank()) {
            editor.putString(KEY_LAST_SYNC_FILENAME, filename)
        }
        editor.apply()
        if (success) {
            DriveSyncStatusMonitor.markPendingSync(context, false)
        } else {
            DriveSyncStatusMonitor.refresh(context)
        }
    }

    suspend fun disconnect(context: Context) = withContext(Dispatchers.IO) {
        val token = GoogleDriveAuthHelper.authorizeSilentToken(context)
        GoogleDriveAuthHelper.revokeTokenBestEffort(token)
        GoogleDriveAuthHelper.clearCredentialStateBestEffort(context)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_CONNECTED, false)
            .remove(KEY_ACCOUNT_EMAIL)
            .remove(KEY_ACCOUNT_NAME)
            .remove(KEY_FOLDER_ID)
            .remove(KEY_LAST_SYNC_MESSAGE)
            .remove(KEY_LAST_SYNC_FILENAME)
            .apply()
        DriveSyncStatusMonitor.markPendingSync(context, false)
    }

    suspend fun completeDriveConnection(
        context: Context,
        accessToken: String,
        isEnglish: Boolean = false,
        accountHint: DriveAccountHint = DriveAccountHint()
    ): Result<GoogleDriveBackupConfig> = withContext(Dispatchers.IO) {
        val userInfoRes = restClient.fetchUserInfo(accessToken)
        val (fetchedName, fetchedEmail) = userInfoRes.getOrElse { "" to "" }
        val resolvedName = fetchedName.ifBlank { accountHint.displayName }
        val resolvedEmail = fetchedEmail.ifBlank { accountHint.email }

        val folderRes = restClient.findOrCreateBackupFolder(accessToken)
        if (folderRes.isFailure) {
            return@withContext Result.failure(
                folderRes.exceptionOrNull() ?: IllegalStateException(
                    if (isEnglish) "Failed to access Google Drive backup folder"
                    else "تعذر إنشاء أو قراءة مجلد النسخ الاحتياطي في Google Drive"
                )
            )
        }
        val folderId = folderRes.getOrThrow()
        saveConnectedState(context, email = resolvedEmail, name = resolvedName, folderId = folderId)
        Result.success(getConfig(context))
    }

    private fun ensureFolderIdWithToken(context: Context, accessToken: String): Result<String> {
        val cached = getConfig(context).folderId
        if (cached.isNotBlank()) return Result.success(cached)
        val folderRes = restClient.findOrCreateBackupFolder(accessToken)
        folderRes.onSuccess { fid ->
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_FOLDER_ID, fid)
                .apply()
        }
        return folderRes
    }

    suspend fun listCloudBackups(
        context: Context,
        accessToken: String
    ): Result<List<CloudBackupFileInfo>> = withContext(Dispatchers.IO) {
        val folderRes = ensureFolderIdWithToken(context, accessToken)
        val folderId = folderRes.getOrElse { return@withContext Result.failure(it) }
        val listRes = restClient.listBackupFiles(accessToken, folderId)
        if (listRes.isFailure) {
            // Folder may have been deleted in Drive; clear cache and retry once
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().remove(KEY_FOLDER_ID).apply()
            val refreshedFolder = restClient.findOrCreateBackupFolder(accessToken)
                .getOrElse { return@withContext listRes }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_FOLDER_ID, refreshedFolder).apply()
            return@withContext restClient.listBackupFiles(accessToken, refreshedFolder)
        }
        listRes
    }

    suspend fun uploadLocalBackupToDrive(
        context: Context,
        backupInfo: BackupFileInfo,
        accessToken: String,
        isEnglish: Boolean = false
    ): Result<CloudBackupFileInfo> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        DriveSyncStatusMonitor.setSyncing(context, true)
        try {
            if (!backupInfo.file.exists()) {
                val msg = if (isEnglish) "Local backup file not found" else "ملف النسخة المحلية غير موجود"
                recordSyncOutcome(context, now, false, msg)
                return@withContext Result.failure(IllegalStateException(msg))
            }

            val config = getConfig(context)
            val rawBytes = backupInfo.file.readBytes()
            val alreadyEncrypted = BackupCryptoManager.isEncrypted(rawBytes)

            val uploadBytes: ByteArray
            val uploadFilename: String
            val uploadedEncrypted: Boolean

            if (config.encryptCloudBackups && !alreadyEncrypted) {
                val pass = BackupCryptoManager.getSavedPassphrase(context)
                if (pass.isNullOrBlank()) {
                    val msg = if (isEnglish) {
                        "Set an AES-256 passphrase before encrypted cloud upload"
                    } else {
                        "يرجى تعيين كلمة مرور التشفير AES-256 قبل الرفع إلى Google Drive"
                    }
                    recordSyncOutcome(context, now, false, msg)
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                uploadBytes = BackupCryptoManager.encrypt(
                    plainBytes = rawBytes,
                    passphrase = pass,
                    format = backupInfo.format,
                    isAuto = backupInfo.isAuto,
                    isScheduled = backupInfo.isScheduled,
                    timestamp = backupInfo.timestamp,
                    transactionCount = backupInfo.transactionCount,
                    cashBoxCount = backupInfo.cashBoxCount,
                    partyCount = backupInfo.partyCount
                )
                uploadFilename = if (backupInfo.filename.endsWith(".enc")) backupInfo.filename else "${backupInfo.filename}.enc"
                uploadedEncrypted = true
            } else {
                uploadBytes = rawBytes
                uploadFilename = backupInfo.filename
                uploadedEncrypted = alreadyEncrypted
            }

            var folderId = ensureFolderIdWithToken(context, accessToken)
                .getOrElse { err ->
                    recordSyncOutcome(context, now, false, err.localizedMessage ?: "Folder error")
                    return@withContext Result.failure(err)
                }

            val meta = DriveUploadMetadata(
                format = backupInfo.format,
                isEncrypted = uploadedEncrypted,
                isAuto = backupInfo.isAuto,
                isScheduled = backupInfo.isScheduled,
                timestamp = backupInfo.timestamp,
                transactionCount = backupInfo.transactionCount,
                cashBoxCount = backupInfo.cashBoxCount,
                partyCount = backupInfo.partyCount
            )

            var uploadRes = restClient.uploadBackupBytes(accessToken, folderId, uploadFilename, uploadBytes, meta)
            if (uploadRes.isFailure) {
                // Retry once after re-resolving folder in case folder was removed on Drive
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().remove(KEY_FOLDER_ID).apply()
                folderId = restClient.findOrCreateBackupFolder(accessToken).getOrElse { folderId }
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(KEY_FOLDER_ID, folderId).apply()
                uploadRes = restClient.uploadBackupBytes(accessToken, folderId, uploadFilename, uploadBytes, meta)
            }

            uploadRes.onSuccess { uploaded ->
                if (backupInfo.isAuto || backupInfo.isScheduled) {
                    cleanOldAutoCloudBackups(accessToken, folderId)
                }
                val encNote = if (uploadedEncrypted) " (AES-256)" else ""
                val okMsg = if (isEnglish) {
                    "Synced $uploadFilename$encNote"
                } else {
                    "تم رفع $uploadFilename$encNote"
                }
                recordSyncOutcome(context, now, true, okMsg, uploadFilename)
            }.onFailure { err ->
                recordSyncOutcome(
                    context,
                    now,
                    false,
                    err.localizedMessage ?: if (isEnglish) "Drive sync failed" else "فشل الرفع إلى Drive"
                )
            }
            uploadRes
        } catch (e: Exception) {
            val errMsg = e.localizedMessage ?: if (isEnglish) "Drive sync failed" else "تعذر المزامنة مع Drive"
            recordSyncOutcome(context, now, false, errMsg)
            Result.failure(e)
        } finally {
            DriveSyncStatusMonitor.setSyncing(context, false)
        }
    }

    /**
     * Automatically mirrors a newly created local backup to Google Drive if connected and auto-sync is enabled.
     * Returns null when Drive sync is not enabled.
     */
    suspend fun syncBackupToDriveIfAutoEnabled(
        context: Context,
        backupInfo: BackupFileInfo,
        isEnglish: Boolean = false
    ): Result<CloudBackupFileInfo>? = withContext(Dispatchers.IO) {
        if (!isConnectedAndAutoSyncEnabled(context)) return@withContext null
        if (!DriveSyncStatusMonitor.checkNetworkOnline(context)) {
            DriveSyncStatusMonitor.markPendingSync(context, true)
            val offlineMsg = if (isEnglish) {
                "Offline — Room backup saved locally, waiting for internet to sync"
            } else {
                "غير متصل — تم حفظ نسخة Room محلياً وبانتظار الإنترنت للمزامنة"
            }
            recordSyncOutcome(context, System.currentTimeMillis(), false, offlineMsg)
            return@withContext Result.failure(IllegalStateException(offlineMsg))
        }

        DriveSyncStatusMonitor.setSyncing(context, true)
        try {
            val token = GoogleDriveAuthHelper.authorizeSilentToken(context)
            if (token.isNullOrBlank()) {
                val msg = if (isEnglish) {
                    "Google Drive authorization expired — reconnect to resume auto-sync"
                } else {
                    "انتهى تفويض Google Drive — يرجى إعادة الربط لاستئناف المزامنة"
                }
                DriveSyncStatusMonitor.markPendingSync(context, true)
                recordSyncOutcome(context, System.currentTimeMillis(), false, msg)
                return@withContext Result.failure(IllegalStateException(msg))
            }
            uploadLocalBackupToDrive(context, backupInfo, token, isEnglish)
        } finally {
            DriveSyncStatusMonitor.setSyncing(context, false)
        }
    }

    suspend fun syncPendingBackupIfOnline(
        context: Context,
        repository: AccountingRepository,
        isEnglish: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        if (!isConnectedAndAutoSyncEnabled(context)) return@withContext false
        if (!DriveSyncStatusMonitor.hasPendingSync(context)) return@withContext false
        if (!DriveSyncStatusMonitor.checkNetworkOnline(context)) return@withContext false

        val backupInfo = LocalDatabaseBackupManager.performBackup(
            context = context,
            repository = repository,
            isAuto = true
        )
        syncBackupToDriveIfAutoEnabled(context, backupInfo, isEnglish)?.isSuccess == true
    }

    suspend fun uploadFreshBackupToDrive(
        context: Context,
        repository: AccountingRepository,
        accessToken: String,
        format: BackupFormat,
        encrypt: Boolean,
        passphrase: String?,
        isAuto: Boolean = false,
        isScheduled: Boolean = false,
        isEnglish: Boolean = false
    ): Result<CloudBackupFileInfo> = withContext(Dispatchers.IO) {
        val effectiveEncrypt = encrypt || getConfig(context).encryptCloudBackups
        val resolvedPass = passphrase?.takeIf { it.isNotBlank() } ?: BackupCryptoManager.getSavedPassphrase(context)
        if (effectiveEncrypt && resolvedPass.isNullOrBlank()) {
            return@withContext Result.failure(
                IllegalStateException(
                    if (isEnglish) "Please set an AES-256 encryption passphrase first"
                    else "يرجى تعيين كلمة مرور التشفير AES-256 أولاً"
                )
            )
        }
        val localInfo = LocalDatabaseBackupManager.performBackup(
            context = context,
            repository = repository,
            isAuto = isAuto,
            format = format,
            encrypt = effectiveEncrypt,
            passphrase = resolvedPass,
            isScheduled = isScheduled
        )
        uploadLocalBackupToDrive(context, localInfo, accessToken, isEnglish)
    }

    suspend fun restoreFromCloudBackup(
        context: Context,
        repository: AccountingRepository,
        accessToken: String,
        fileId: String,
        passphrase: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val rawRes = restClient.downloadBackupBytes(accessToken, fileId)
        val rawBytes = rawRes.getOrElse { return@withContext Result.failure(it) }
        try {
            LocalDatabaseBackupManager.restoreFromRawBytes(context, repository, rawBytes, passphrase)
        } catch (e: BackupDecryptionException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteCloudBackup(
        accessToken: String,
        fileId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        restClient.deleteFile(accessToken, fileId)
    }

    private fun cleanOldAutoCloudBackups(accessToken: String, folderId: String) {
        try {
            val allFiles = restClient.listBackupFiles(accessToken, folderId).getOrNull() ?: return
            val autoFiles = allFiles.filter { it.isAuto || it.isScheduled }.sortedByDescending { it.timestamp }
            if (autoFiles.size > MAX_CLOUD_AUTO_RETENTION) {
                autoFiles.drop(MAX_CLOUD_AUTO_RETENTION).forEach { old ->
                    restClient.deleteFile(accessToken, old.fileId)
                }
            }
        } catch (_: Exception) {
        }
    }
}
